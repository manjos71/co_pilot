package ai.gcodeflow

import java.text.Normalizer

enum class Verdict { ACCEPT, MAYBE, REJECT }

enum class SemaforoStatus {
    BAD,      // Ruim -> Vermelho
    REGULAR,  // Regular / Atenção -> Amarelo
    GOOD,     // Bom -> Verde
    PURPLE,   // Endereço Indesejado -> Roxo
    BROWN,    // Tempo de Embarque Excessivo (inDrive) -> Marrom
}

data class Evaluation(
    val perKm: Double,
    val perHour: Double,
    val totalKm: Double,
    val totalMin: Int,
    val score: Int,
    val verdict: Verdict,
    val kmStatus: SemaforoStatus,
    val hourStatus: SemaforoStatus,
    val ratingStatus: SemaforoStatus,
    val overallStatus: SemaforoStatus,
    val badReason: String? = null,
    val matchedBlacklist: String? = null,
    val inDriveMinOffer: Double? = null,
    val inDriveIdealOffer: Double? = null,
    val inDriveMinPerKm: Double? = null,
    val inDriveIdealPerKm: Double? = null,
    val hasUnwantedLocation: Boolean = false,
    val unwantedLocationEffect: String = "purple_bg",
    val isPickupExcessive: Boolean = false,
    val inDrivePickupExcessEffect: String = "brown_bg",
    val inDrivePickupMin: Int = 0,
    /** Ruim/atenção/boa pelas métricas, antes do fundo roxo/marrom tomar o lugar (contorno da tarja roxa). */
    val baseStatus: SemaforoStatus = overallStatus,
)

object DecisionEngine {
    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    /** Normaliza texto removendo acentos e convertendo para minúsculas para busca robusta */
    fun normalizeForSearch(input: String): String {
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        return diacriticsRegex.replace(nfd, "").lowercase().trim()
    }

    @Volatile private var cachedZoneMapsJson: String? = null
    @Volatile private var cachedBlacklist: List<String>? = null
    @Volatile private var cachedRules: List<AddressRule> = emptyList()

    /** Regras de endereço só são reconstruídas quando as configurações mudam (antes: a cada oferta). */
    private fun rulesFor(settings: Settings): List<AddressRule> {
        if (settings.zoneMapsJson === cachedZoneMapsJson && settings.blacklistedAddresses === cachedBlacklist) {
            return cachedRules
        }
        val activeRules = mutableListOf<AddressRule>()
        if (!settings.zoneMapsJson.isNullOrBlank()) {
            try {
                val mapsArr = org.json.JSONArray(settings.zoneMapsJson)
                for (i in 0 until mapsArr.length()) {
                    val mapObj = mapsArr.optJSONObject(i) ?: continue
                    val enabled = mapObj.optBoolean("enabled", true)
                    if (!enabled) continue
                    val rulesArr = mapObj.optJSONArray("rules")
                    fun names(k: String) = mapObj.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it).trim() } }
                        ?.filter { it.isNotEmpty() } ?: emptyList()
                    val realHoods = names("neighborhoods")
                    val fakeHoods = names("fakeNeighborhoods")
                    if (rulesArr != null) {
                        for (j in 0 until rulesArr.length()) {
                            val rObj = rulesArr.optJSONObject(j) ?: continue
                            val street = rObj.optString("street", "").trim()
                            // Rua ignorada: continua na lista do mapa, mas não deixa a tarja roxa
                            if (street.isNotEmpty() && !rObj.optBoolean("ignored", false)) {
                                activeRules.add(AddressRule(
                                    street = street,
                                    city = rObj.optString("city", "").ifEmpty { null },
                                    operator = rObj.optString("operator", "").ifEmpty { null },
                                    number = if (rObj.has("number") && !rObj.isNull("number")) rObj.optInt("number") else null,
                                    matchType = rObj.optString("matchType", "contains"),
                                    // Sem bairro real (mapa antigo) não confere: só os fictícios barrariam o bairro verdadeiro
                                    neighborhoods = (realHoods + rObj.optString("neighborhood", "").trim()).filter { it.isNotEmpty() }
                                        .let { real -> if (real.isEmpty()) emptyList() else (real + fakeHoods).distinct() },
                                ))
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        } else if (settings.blacklistedAddresses.isNotEmpty()) {
            activeRules.addAll(settings.blacklistedAddresses.map { AddressRule.parse(it) })
        }
        cachedRules = activeRules
        cachedZoneMapsJson = settings.zoneMapsJson
        cachedBlacklist = settings.blacklistedAddresses
        return activeRules
    }

    /**
     * Regra de área de risco que o endereço [address] aciona sozinho (sem o resto da oferta), ou null. Usada na releitura
     * da corrida aceita ([RiskRecheck]): o endereço que chega depois da oferta (navegação, edição) diz qual trecho é.
     */
    fun riskRule(address: String?, settings: Settings): AddressRule? {
        if (address.isNullOrBlank()) return null
        val norm = listOf(normalizeForSearch(address))
        return rulesFor(settings).firstOrNull { it.matchesOffer(norm) }
    }

    /** inDrive sempre; 99 quando o card é "Negocia" (motorista pode contrapropor, como no inDrive). */
    fun isNegotiable(offer: Offer): Boolean {
        if (offer.source.equals("inDrive", ignoreCase = true)) return true
        if (!offer.source.equals("99", ignoreCase = true)) return false
        return offer.rawTexts.any { it.contains("negocia", ignoreCase = true) }
    }

    /**
     * Taxa de serviço que a plataforma desconta da tarifa (%): só o inDrive — a da oferta ("Pagamento do serviço 1%"),
     * a do card ([feePctOverride]) ou a padrão das Configurações. Uber e 99 já mostram o valor do motorista.
     */
    fun serviceFeePct(offer: Offer, settings: Settings, feePctOverride: Double? = null): Double {
        if (!offer.source.equals("inDrive", ignoreCase = true)) return 0.0
        return (feePctOverride ?: Store.offerFeePct(offer.source, offer.rawTexts) ?: settings.inDriveFeePct).coerceIn(0.0, 50.0)
    }

    /**
     * [extra]: ganho a mais fora da tarifa, somado ao R$/km e ao R$/h. Ninguém passa a campanha da 99 aqui: o semáforo
     * avalia só a corrida (pedido de 20/12); o bônus fica no selo à parte da tarja.
     * [forceRisk]: descrição de uma regra de área de risco que vale para esta oferta por decisão fora do mapa (rua incluída
     * agora pelos Correios, [RiskLearn]; regra já gravada no card, na releitura); sem outra regra acionada, fica com ela.
     */
    fun evaluate(offer: Offer, settings: Settings, feePctOverride: Double? = null, extra: Double = 0.0, forceRisk: String? = null): Evaluation {
        val cfg = settings.getThresholdsFor(offer.source)

        val totalKm = (offer.pickupKm + offer.tripKm).coerceAtLeast(0.1)
        val totalMin = (offer.pickupMin + offer.tripMin).coerceAtLeast(1)
        // Card sem distância ou sem tempo (campo não preenchido): R$/km ou R$/h desconhecido (0), sem cor nos gatilhos
        val kmUnknown = offer.pickupKm + offer.tripKm <= 0.0
        val minUnknown = offer.tripMinUnknown || offer.pickupMin + offer.tripMin <= 0

        // inDrive: o semáforo avalia o que fica com o motorista (tarifa − taxa de serviço)
        val keep = 1.0 - serviceFeePct(offer, settings, feePctOverride) / 100.0
        val netPrice = offer.price * keep + extra.coerceAtLeast(0.0)
        val perKm = if (kmUnknown) 0.0 else netPrice / totalKm
        // Minutos da viagem desconhecidos (card compacto da 99): R$/hora não é calculado (0 = desconhecido)
        val perHour = if (minUnknown) 0.0 else netPrice / (totalMin / 60.0)

        // 1. Verificação do Banco de Dados de Endereços Indesejados e Mapas Delimitados
        var matchedBlacklist: String? = null
        val activeRules = rulesFor(settings)

        if (activeRules.isNotEmpty() && offer.rawTexts.isNotEmpty()) {
            // Normaliza os textos UMA vez (antes era refeito para cada regra x texto)
            val normTexts = offer.rawTexts.map { normalizeForSearch(it) }
            for (rule in activeRules) {
                if (rule.matchesOffer(normTexts)) {
                    matchedBlacklist = rule.displayDescription()
                    break
                }
            }
        }

        if (matchedBlacklist == null && forceRisk != null) matchedBlacklist = forceRisk

        // 2. Semáforo $/Km
        val kmStatus = when {
            kmUnknown -> SemaforoStatus.REGULAR
            perKm < cfg.kmRuim -> SemaforoStatus.BAD
            perKm >= cfg.kmBom -> SemaforoStatus.GOOD
            else -> SemaforoStatus.REGULAR
        }

        // 3. Semáforo $/Hora
        val hourStatus = when {
            minUnknown -> SemaforoStatus.REGULAR
            perHour < cfg.horaRuim -> SemaforoStatus.BAD
            perHour >= cfg.horaBom -> SemaforoStatus.GOOD
            else -> SemaforoStatus.REGULAR
        }

        // 4. Semáforo Nota do Passageiro
        val ratingStatus = if (offer.rating != null) {
            when {
                offer.rating < cfg.notaRuim -> SemaforoStatus.BAD
                offer.rating >= cfg.notaBom -> SemaforoStatus.GOOD
                else -> SemaforoStatus.REGULAR
            }
        } else {
            SemaforoStatus.REGULAR
        }

        // 5. Avaliação de Gatilhos Customizados de Cor pelo Usuário
        val hasUnwantedLocation = matchedBlacklist != null
        val isInDrive = offer.source.equals("inDrive", ignoreCase = true)
        val isPickupExcessive = isInDrive && offer.pickupMin > settings.inDriveMaxPickupMin

        // Gatilhos para Fundo Vermelho (BAD)
        val redByKm = !kmUnknown && settings.redTriggers.contains("km") && kmStatus == SemaforoStatus.BAD
        val redByHour = !minUnknown && settings.redTriggers.contains("hour") && hourStatus == SemaforoStatus.BAD
        val redByRating = settings.redTriggers.contains("rating") && ratingStatus == SemaforoStatus.BAD
        val isRed = redByKm || redByHour || redByRating

        // Critérios para Fundo Verde (GOOD)
        val greenByKm = kmUnknown || !settings.greenTriggers.contains("km") || kmStatus == SemaforoStatus.GOOD
        val greenByHour = minUnknown || !settings.greenTriggers.contains("hour") || hourStatus == SemaforoStatus.GOOD
        val greenByRating = !settings.greenTriggers.contains("rating") || (offer.rating == null || ratingStatus == SemaforoStatus.GOOD)
        val isGreen = !isRed && settings.greenTriggers.isNotEmpty() && greenByKm && greenByHour && greenByRating

        // Status base derivado das métricas
        val baseMetricsStatus = when {
            isRed -> SemaforoStatus.BAD
            isGreen -> SemaforoStatus.GOOD
            else -> SemaforoStatus.REGULAR
        }

        // 6. Status Geral da Tarja (considera efeito de fundo Roxo / Marrom / Cores Base)
        val overallStatus = when {
            hasUnwantedLocation && settings.unwantedLocationEffect.equals("purple_bg", ignoreCase = true) -> SemaforoStatus.PURPLE
            isPickupExcessive && settings.inDrivePickupExcessEffect.equals("brown_bg", ignoreCase = true) -> SemaforoStatus.BROWN
            else -> baseMetricsStatus
        }

        // 7. Motivos detalhados da avaliação
        val reasons = mutableListOf<String>()
        if (hasUnwantedLocation) {
            reasons.add("Área de Risco ($matchedBlacklist)")
        }
        if (isPickupExcessive) {
            reasons.add("Embarque Distante (${offer.pickupMin} min > ${settings.inDriveMaxPickupMin} min)")
        }
        if (redByHour && redByKm) {
            reasons.add("R$/Hora e R$/Km")
        } else if (redByHour) {
            reasons.add("R$/Hora")
        } else if (redByKm) {
            reasons.add("R$/Km")
        }
        if (redByRating && offer.rating != null) {
            reasons.add("Nota Baixa (★ %.2f)".format(offer.rating))
        }
        val badReason = if (reasons.isNotEmpty()) reasons.joinToString(" • ") else null

        val verdict = when (overallStatus) {
            SemaforoStatus.GOOD -> Verdict.ACCEPT
            SemaforoStatus.REGULAR -> Verdict.MAYBE
            SemaforoStatus.BAD, SemaforoStatus.PURPLE, SemaforoStatus.BROWN -> Verdict.REJECT
        }

        val sKm = (perKm / cfg.kmBom * 60.0).coerceIn(0.0, 100.0)
        val sHour = (perHour / cfg.horaBom * 60.0).coerceIn(0.0, 100.0)
        val score = (0.5 * sKm + 0.5 * sHour).toInt().coerceIn(0, 100)

        val totalHours = totalMin / 60.0
        // Corrida NEGOCIÁVEL (inDrive, ou 99 "Negocia"): calcula a oferta mínima e o valor ideal de contraproposta
        val negotiable = isNegotiable(offer)
        // Contraproposta já com a taxa: ofertando o mínimo, sobra ao motorista o R$/h mínimo; ofertando o ideal, o ideal
        // (a tarja arredonda para cima, em reais inteiros). R$/km das caixas = o que fica com o motorista.
        val inDriveMinOffer = if (negotiable && !offer.tripMinUnknown && keep > 0) (cfg.horaRuim * totalHours / keep) else null
        val inDriveIdealOffer = if (negotiable && !offer.tripMinUnknown && keep > 0) (cfg.horaBom * totalHours / keep) else null
        val inDriveMinPerKm = if (negotiable && inDriveMinOffer != null) (kotlin.math.ceil(inDriveMinOffer) * keep / totalKm) else null
        val inDriveIdealPerKm = if (negotiable && inDriveIdealOffer != null) (kotlin.math.ceil(inDriveIdealOffer) * keep / totalKm) else null

        return Evaluation(
            perKm = perKm,
            perHour = perHour,
            totalKm = totalKm,
            totalMin = totalMin,
            score = score,
            verdict = verdict,
            kmStatus = kmStatus,
            hourStatus = hourStatus,
            ratingStatus = ratingStatus,
            overallStatus = overallStatus,
            baseStatus = baseMetricsStatus,
            badReason = badReason,
            matchedBlacklist = matchedBlacklist,
            inDriveMinOffer = inDriveMinOffer,
            inDriveIdealOffer = inDriveIdealOffer,
            inDriveMinPerKm = inDriveMinPerKm,
            inDriveIdealPerKm = inDriveIdealPerKm,
            hasUnwantedLocation = hasUnwantedLocation,
            unwantedLocationEffect = settings.unwantedLocationEffect,
            isPickupExcessive = isPickupExcessive,
            inDrivePickupExcessEffect = settings.inDrivePickupExcessEffect,
            inDrivePickupMin = offer.pickupMin,
        )
    }
}

/**
 * Regra de endereço indesejado baseada em:
 * - Nome do Logradouro
 * - & Município (opcional, exigência conjunta)
 * - Condição de número delimitando trecho do logradouro: < ou > que número (ex: "< 500", "> 1000") ou todos os números.
 * - Tipo de Correspondência: "contains" (padrão com limite de palavras) ou "exact" (nome exato da via).
 */
data class AddressRule(
    val street: String,
    val city: String? = null,
    val operator: String? = null, // "<", "<=", ">", ">=" ou null (todos)
    val number: Int? = null,
    val matchType: String = "contains", // "contains" (padrão) ou "exact"
    /**
     * Bairros do mapa da regra: os reais (capturados no contorno) + os nomes fictícios que a plataforma dá a eles
     * (ex.: Jardim Hebron informado como "Tremembé" ou "Jaçanã"). A rua só vale com um desses bairros na oferta, ou
     * sem bairro citado; com outro bairro é coincidência de nome. Vazio = não confere o bairro.
     */
    val neighborhoods: List<String> = emptyList(),
) {
    fun displayDescription(): String {
        val sb = StringBuilder(street.trim())
        if (!city.isNullOrBlank()) {
            sb.append(" & ").append(city.trim())
        }
        if (!operator.isNullOrBlank() && number != null) {
            sb.append(" (nº $operator $number)")
        }
        if (matchType.equals("exact", ignoreCase = true)) {
            sb.append(" [Exato]")
        }
        return sb.toString()
    }

    // Normalização e regex compiladas uma única vez por regra (antes: a cada texto avaliado)
    private val normStreet: String by lazy { DecisionEngine.normalizeForSearch(street) }
    private val normCity: String? by lazy { city?.let { DecisionEngine.normalizeForSearch(it) } }
    private val isExact: Boolean by lazy { matchType.equals("exact", ignoreCase = true) }
    private val streetPattern: Regex by lazy {
        if (isExact) {
            // Exige que o logradouro termine com delimitador comum de endereço (vírgula, número, nº, hífen, parêntese, ou fim de linha)
            Regex("""(?:\b|^)${Regex.escape(normStreet)}(?:\s*,|\s+\d+|\s+n[ºo°]?\s*|\s*-|\s*\(|\s*$)""", RegexOption.IGNORE_CASE)
        } else {
            // Padrão "contém" com limite estrito de palavra (\b) para não confundir "Rua A" com "Rua Anhumas" ou "Rua Arara"
            wordPattern
        }
    }
    private val wordPattern: Regex by lazy {
        Regex("""(?:\b|^)${Regex.escape(normStreet)}(?:\b|$)""", RegexOption.IGNORE_CASE)
    }

    fun matches(rawText: String): Boolean = matchesNormalized(DecisionEngine.normalizeForSearch(rawText))

    fun matchesNormalized(normRaw: String): Boolean = matchesOffer(listOf(normRaw))

    /**
     * A oferta (textos já normalizados) cai nesta regra? A rua e o número são procurados linha a linha; o município,
     * na oferta inteira, e só reprova quando a oferta cita OUTRA cidade. Nome com abreviação (R., Av.) ou uma letra
     * trocada também vale.
     */
    fun matchesOffer(normTexts: List<String>): Boolean {
        if (normStreet.length < 2) return false
        var hit = false
        // O OCR quebra o endereço em linhas ("Rua Leovergília Rodrigues da" / "Conceição, 331"): procura também no
        // texto juntado (inDrive no tablet, 01/12 — a tarja roxa não subia)
        // Valor em dinheiro não é endereço: "R$19,20" virava "r 19 20" e caía na "Rua 19" (99, 03/12)
        val clean = normTexts.map { moneyRegex.replace(it, " ") }
        val lines = if (clean.size > 1) clean + clean.joinToString(" ") else clean
        for (line in lines) {
            val end = streetEnd(line) ?: continue
            if (!neighborhoodOk(clean, line, end)) return false
            if (operator.isNullOrBlank() || number == null) { hit = true; break }
            val n = numberAfterStreetRegex.find(line.substring(end))?.groupValues?.get(1)?.toIntOrNull()
            val ok = n == null || when (operator) {
                "<" -> n < number
                "<=" -> n <= number
                ">" -> n > number
                ">=" -> n >= number
                else -> true
            }
            if (ok) { hit = true; break }
        }
        if (!hit) return false
        val c = normCity
        if (c.isNullOrBlank() || c.length < 3) return true
        val all = normTexts.joinToString(" \n ")
        if (all.contains(c)) return true
        val cited = stateCityRegex.findAll(all).map { it.groupValues[1].trim() }.toList()
        return cited.isEmpty() || cited.any { it.endsWith(c) }
    }

    private val knownNeighborhoods: List<List<String>> by lazy {
        neighborhoods.map { n -> tokenRegex.findAll(DecisionEngine.normalizeForSearch(n)).map { canonical(it.value) }.toList() }
            .filter { it.isNotEmpty() }
    }

    /**
     * O bairro citado logo depois da rua é um dos do mapa (real ou fictício)? Sem bairro citado também vale. Lê no
     * texto todo separado por item ("Rua X, 12" / "Jardim Hebron" vêm em itens diferentes no OCR).
     */
    private fun neighborhoodOk(texts: List<String>, line: String, end: Int): Boolean {
        if (knownNeighborhoods.isEmpty()) return true
        val sep = texts.joinToString(" | ")
        val rest = streetEnd(sep)?.let { sep.substring(it) } ?: line.substring(end)
        val cited = citedNeighborhood(rest) ?: return true
        return knownNeighborhoods.any { sameNeighborhood(cited, it) }
    }

    /** Primeiro nome depois da rua que não é número, complemento, cidade ou estado; null = a oferta não cita bairro. */
    private fun citedNeighborhood(rest: String): List<String>? {
        val segs = rest.split(segmentSplitRegex).map { it.trim() }.filter { it.isNotEmpty() }
        for ((i, seg) in segs.withIndex()) {
            if (i > 5) return null
            if (seg.any { it.isDigit() }) {
                if (legRegex.containsMatchIn(seg)) return null // "19 min", "6,1 km": acabou o endereço
                continue // número da casa, CEP, "Bloco 2"
            }
            val toks = tokenRegex.findAll(seg).map { canonical(it.value) }.toList()
            if (toks.isEmpty() || toks.first() in complementWords) continue
            if (toks.first() in streetTypes) return null // já é outro endereço
            val name = toks.joinToString(" ")
            if (name.length < 3 || name == normCity || name in stateOrCountry) return null
            return toks
        }
        return null
    }

    private fun sameNeighborhood(a: List<String>, b: List<String>): Boolean {
        if (a == b) return true
        // "Hebron" × "Jardim Hebron": um contém o outro em palavras inteiras
        val (short, long) = if (a.size <= b.size) a to b else b to a
        if (short.size < long.size && (0..long.size - short.size).any { long.subList(it, it + short.size) == short } &&
            short.sumOf { it.length } >= 4) return true
        return a.size == b.size && a.indices.all { k -> a[k] == b[k] || (a[k].length >= 5 && oneEditApart(a[k], b[k])) }
    }

    /** Onde termina o nome da rua na linha: nome exato; senão (regra "contém") com abreviação ou uma letra trocada. */
    private fun streetEnd(line: String): Int? {
        if (line.contains(normStreet)) streetPattern.find(line)?.let { return it.range.last + 1 }
        if (isExact) return null
        return fuzzyEnd(line, ruleTokens) ?: ruleTokensNoType?.let { fuzzyEnd(line, it, standalone = true) }
    }

    private val ruleTokens: List<String> by lazy { tokenRegex.findAll(normStreet).map { canonical(it.value) }.toList() }
    private val ruleTokensNoType: List<String>? by lazy {
        ruleTokens.takeIf { it.size >= 3 && it.first() in streetTypes }?.drop(1)
    }

    /**
     * [standalone]: nome sem o tipo ("João Batista, 120" para a regra "Rua João Batista") só vale com o número da casa
     * logo depois e sem outra palavra colada antes. Bairro com o mesmo nome ("Vila São João Batista", "Chácara Santa
     * Fé", ", Santa Fé, Guarulhos") e outro tipo de via ("Avenida da Paz" para a regra "Rua da Paz") não valem (03/12).
     */
    private fun fuzzyEnd(line: String, rule: List<String>, standalone: Boolean = false): Int? {
        if (rule.isEmpty()) return null
        val toks = tokenRegex.findAll(line).toList()
        val budget = if (rule.sumOf { it.length } >= 15) 2 else 1
        for (i in 0..toks.size - rule.size) {
            if (standalone && i > 0) {
                val prev = toks[i - 1]
                val gap = line.substring(prev.range.last + 1, toks[i].range.first)
                if (gap.isBlank() || canonical(prev.value) in streetTypes) continue
            }
            var edits = 0
            var ok = true
            for (k in rule.indices) {
                val t = canonical(toks[i + k].value)
                val r = rule[k]
                if (t == r) continue
                if (t.length >= 5 && r.length >= 5 && oneEditApart(t, r)) { edits++; if (edits > budget) { ok = false; break } }
                else { ok = false; break }
            }
            if (!ok) continue
            val end = toks[i + rule.size - 1].range.last + 1
            if (standalone && !houseNumberAfterRegex.containsMatchIn(line.substring(end))) continue
            return end
        }
        return null
    }

    companion object {
        private val tokenRegex = Regex("[a-z0-9]+")
        private val moneyRegex = Regex("""r\$\s*\d[\d.,]*""")
        private val segmentSplitRegex = Regex("""[,()\-–|/]""")
        private val legRegex = Regex("""\d\s*(min|km|m)\b""")
        private val complementWords = setOf(
            "bloco", "bl", "apto", "apartamento", "ap", "casa", "fundos", "portao", "lote", "lt", "quadra", "qd",
            "loja", "sala", "proximo", "esquina", "perto", "entrada", "principal", "frente", "andar",
        )
        private val stateOrCountry = setOf(
            "sp", "estado de sao paulo", "state of sao paulo", "sao paulo", "brasil", "brazil",
        )
        private val houseNumberAfterRegex = Regex("""^\s*,?\s*(?:n[ºo°]?\.?\s*)?\d{1,5}\b""")
        private val stateCityRegex = Regex("""([a-z][a-z ]{2,40}?)\s*[-–,/]\s*sp\b""")
        private val streetTypes = setOf("rua", "avenida", "travessa", "alameda", "estrada", "viela", "praca", "rodovia", "largo")
        private val abbreviations = mapOf(
            "r" to "rua", "av" to "avenida", "avda" to "avenida", "tv" to "travessa", "trav" to "travessa",
            "al" to "alameda", "est" to "estrada", "estr" to "estrada", "pca" to "praca", "pc" to "praca",
            "rod" to "rodovia", "lgo" to "largo", "dr" to "doutor", "prof" to "professor", "sta" to "santa",
            "sto" to "santo", "pe" to "padre", "cel" to "coronel", "gen" to "general", "eng" to "engenheiro",
            "jd" to "jardim", "jardim" to "jardim", "vl" to "vila", "pres" to "presidente", "dep" to "deputado",
        )
        private fun canonical(t: String) = abbreviations[t] ?: t

        /** Distância de edição ≤ 1 (uma letra trocada, a mais ou a menos). */
        fun oneEditApart(a: String, b: String): Boolean {
            if (a == b) return true
            if (kotlin.math.abs(a.length - b.length) > 1) return false
            var i = 0
            var j = 0
            var diff = 0
            while (i < a.length && j < b.length) {
                if (a[i] == b[j]) { i++; j++; continue }
                if (++diff > 1) return false
                when {
                    a.length > b.length -> i++
                    a.length < b.length -> j++
                    else -> { i++; j++ }
                }
            }
            return diff + (a.length - i) + (b.length - j) <= 1
        }

        private val numberAfterStreetRegex = Regex("""(?:,\s*|\s+n[ºo°]?\s*|\s+)(\d{1,5})""")
        private val exactTagRegex = Regex("""\[\s*(=|exact|igual)\s*\]""", RegexOption.IGNORE_CASE)
        private val ruleRegex = Regex("""^(.*?)(?:\s*&\s*([^\[]+?))?(?:\s*\[\s*([<>]|<=|>=)\s*(\d+)\s*\])?(?:\s*\[.*\])*$""", RegexOption.IGNORE_CASE)

        fun parse(entry: String): AddressRule {
            val trimmed = entry.trim()
            val isExact = exactTagRegex.containsMatchIn(trimmed)
            val m = ruleRegex.find(trimmed) ?: return AddressRule(trimmed, matchType = if (isExact) "exact" else "contains")
            val street = m.groupValues[1].trim()
            val city = m.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            val op = m.groupValues.getOrNull(3)?.trim()?.ifEmpty { null }
            val num = m.groupValues.getOrNull(4)?.toIntOrNull()

            return AddressRule(
                street = street,
                city = city,
                operator = if (op != null && num != null) op else null,
                number = num,
                matchType = if (isExact) "exact" else "contains",
            )
        }
    }
}
