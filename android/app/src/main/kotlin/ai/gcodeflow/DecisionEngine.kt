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
                    if (rulesArr != null) {
                        for (j in 0 until rulesArr.length()) {
                            val rObj = rulesArr.optJSONObject(j) ?: continue
                            val street = rObj.optString("street", "").trim()
                            if (street.isNotEmpty()) {
                                activeRules.add(AddressRule(
                                    street = street,
                                    city = rObj.optString("city", "").ifEmpty { null },
                                    operator = rObj.optString("operator", "").ifEmpty { null },
                                    number = if (rObj.has("number") && !rObj.isNull("number")) rObj.optInt("number") else null,
                                    matchType = rObj.optString("matchType", "contains"),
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

    fun evaluate(offer: Offer, settings: Settings, feePctOverride: Double? = null): Evaluation {
        val cfg = settings.getThresholdsFor(offer.source)

        val totalKm = (offer.pickupKm + offer.tripKm).coerceAtLeast(0.1)
        val totalMin = (offer.pickupMin + offer.tripMin).coerceAtLeast(1)

        // inDrive: o semáforo avalia o que fica com o motorista (tarifa − taxa de serviço)
        val keep = 1.0 - serviceFeePct(offer, settings, feePctOverride) / 100.0
        val netPrice = offer.price * keep
        val perKm = netPrice / totalKm
        // Minutos da viagem desconhecidos (card compacto da 99): R$/hora não é calculado (0 = desconhecido)
        val perHour = if (offer.tripMinUnknown) 0.0 else netPrice / (totalMin / 60.0)

        // 1. Verificação do Banco de Dados de Endereços Indesejados e Mapas Delimitados
        var matchedBlacklist: String? = null
        val activeRules = rulesFor(settings)

        if (activeRules.isNotEmpty() && offer.rawTexts.isNotEmpty()) {
            // Normaliza os textos UMA vez (antes era refeito para cada regra x texto)
            val normTexts = offer.rawTexts.map { normalizeForSearch(it) }
            for (rule in activeRules) {
                if (normTexts.any { rule.matchesNormalized(it) }) {
                    matchedBlacklist = rule.displayDescription()
                    break
                }
            }
        }

        // 2. Semáforo $/Km
        val kmStatus = when {
            perKm < cfg.kmRuim -> SemaforoStatus.BAD
            perKm >= cfg.kmBom -> SemaforoStatus.GOOD
            else -> SemaforoStatus.REGULAR
        }

        // 3. Semáforo $/Hora
        val hourStatus = when {
            offer.tripMinUnknown -> SemaforoStatus.REGULAR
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
        val redByKm = settings.redTriggers.contains("km") && kmStatus == SemaforoStatus.BAD
        val redByHour = !offer.tripMinUnknown && settings.redTriggers.contains("hour") && hourStatus == SemaforoStatus.BAD
        val redByRating = settings.redTriggers.contains("rating") && ratingStatus == SemaforoStatus.BAD
        val isRed = redByKm || redByHour || redByRating

        // Critérios para Fundo Verde (GOOD)
        val greenByKm = !settings.greenTriggers.contains("km") || kmStatus == SemaforoStatus.GOOD
        val greenByHour = offer.tripMinUnknown || !settings.greenTriggers.contains("hour") || hourStatus == SemaforoStatus.GOOD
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
            reasons.add("Local Indesejado ($matchedBlacklist)")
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

    fun matchesNormalized(normRaw: String): Boolean {
        if (normStreet.length < 2) {
            return false
        }
        // Pré-filtro barato antes da regex
        if (!normRaw.contains(normStreet, ignoreCase = true)) {
            return false
        }
        if (!streetPattern.containsMatchIn(normRaw)) {
            return false
        }

        // Se tiver município definido (&), a oferta bruta deve conter também o município
        if (!city.isNullOrBlank()) {
            val normCity = this.normCity ?: ""
            if (normCity.length >= 3 && !normRaw.contains(normCity)) {
                return false
            }
        }

        // Se não tiver operador numérico, bloqueia todos os números do logradouro
        if (operator.isNullOrBlank() || number == null) {
            return true
        }

        val extractedNum = extractStreetNumber(normRaw, normStreet) ?: return true

        return when (operator) {
            "<" -> extractedNum < number
            "<=" -> extractedNum <= number
            ">" -> extractedNum > number
            ">=" -> extractedNum >= number
            else -> true
        }
    }

    private fun extractStreetNumber(rawText: String, @Suppress("UNUSED_PARAMETER") streetNorm: String): Int? {
        val match = wordPattern.find(rawText) ?: return null
        val afterStreet = rawText.substring(match.range.last + 1)
        // Busca padrão de número logo após a rua (ex: ", 2392" ou " 113" ou " nº 450")
        val numMatch = numberAfterStreetRegex.find(afterStreet)
        return numMatch?.groupValues?.get(1)?.toIntOrNull()
    }

    companion object {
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
