package ai.gcodeflow

import java.text.Normalizer

enum class Verdict { ACCEPT, MAYBE, REJECT }

enum class SemaforoStatus {
    BAD,      // Ruim -> Vermelho
    REGULAR,  // Regular / Atenção -> Amarelo
    GOOD,     // Bom -> Verde
    PURPLE,   // Endereço Indesejado -> Roxo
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
)

object DecisionEngine {
    private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    /** Normaliza texto removendo acentos e convertendo para minúsculas para busca robusta */
    fun normalizeForSearch(input: String): String {
        val nfd = Normalizer.normalize(input, Normalizer.Form.NFD)
        return diacriticsRegex.replace(nfd, "").lowercase().trim()
    }

    fun evaluate(offer: Offer, settings: Settings): Evaluation {
        val cfg = settings.getThresholdsFor(offer.source)

        val totalKm = (offer.pickupKm + offer.tripKm).coerceAtLeast(0.1)
        val totalMin = (offer.pickupMin + offer.tripMin).coerceAtLeast(1)

        val perKm = offer.price / totalKm
        val perHour = offer.price / (totalMin / 60.0)

        // 1. Verificação do Banco de Dados de Endereços Indesejados com suporte a Exceções de Número
        var matchedBlacklist: String? = null
        if (settings.blacklistedAddresses.isNotEmpty() && offer.rawTexts.isNotEmpty()) {
            val rules = settings.blacklistedAddresses.map { AddressRule.parse(it) }
            for (rule in rules) {
                if (offer.rawTexts.any { rule.matches(it) }) {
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

        // 5. Motivo detalhado da corrida ser ruim
        val kmIsBad = kmStatus == SemaforoStatus.BAD
        val hourIsBad = hourStatus == SemaforoStatus.BAD

        val badReason: String? = when {
            matchedBlacklist != null -> "Local Indesejado ($matchedBlacklist)"
            kmIsBad && hourIsBad -> "R$/Hora e R$/Km"
            hourIsBad -> "R$/Hora"
            kmIsBad -> "R$/Km"
            else -> null
        }

        // 6. Status Geral da Tarja (Semáforo Principal)
        // Regras:
        // - Se bater com endereço indesejado: ROXO (PURPLE)
        // - Se Valor/Km OU Valor/Hora estiverem abaixo do mínimo: VERMELHO (BAD)
        // - Se ambos forem Bom: VERDE (GOOD)
        // - Caso contrário: AMARELO (REGULAR)
        val overallStatus = when {
            matchedBlacklist != null -> SemaforoStatus.PURPLE
            kmIsBad || hourIsBad -> SemaforoStatus.BAD
            kmStatus == SemaforoStatus.GOOD && hourStatus == SemaforoStatus.GOOD -> SemaforoStatus.GOOD
            else -> SemaforoStatus.REGULAR
        }

        val verdict = when (overallStatus) {
            SemaforoStatus.GOOD -> Verdict.ACCEPT
            SemaforoStatus.REGULAR -> Verdict.MAYBE
            SemaforoStatus.BAD, SemaforoStatus.PURPLE -> Verdict.REJECT
        }

        val sKm = (perKm / cfg.kmBom * 60.0).coerceIn(0.0, 100.0)
        val sHour = (perHour / cfg.horaBom * 60.0).coerceIn(0.0, 100.0)
        val score = (0.5 * sKm + 0.5 * sHour).toInt().coerceIn(0, 100)

        val isInDrive = offer.source.equals("inDrive", ignoreCase = true)
        val totalHours = totalMin / 60.0
        val inDriveMinOffer = if (isInDrive) (cfg.horaRuim * totalHours) else null
        val inDriveIdealOffer = if (isInDrive) (cfg.horaBom * totalHours) else null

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
        )
    }
}

/**
 * Regra de endereço indesejado baseada em:
 * - Nome do Logradouro
 * - & Município (opcional, exigência conjunta)
 * - Condição de número delimitando trecho do logradouro: < ou > que número (ex: "< 500", "> 1000") ou todos os números.
 */
data class AddressRule(
    val street: String,
    val city: String? = null,
    val operator: String? = null, // "<", "<=", ">", ">=" ou null (todos)
    val number: Int? = null,
) {
    fun displayDescription(): String {
        val sb = StringBuilder(street.trim())
        if (!city.isNullOrBlank()) {
            sb.append(" & ").append(city.trim())
        }
        if (!operator.isNullOrBlank() && number != null) {
            sb.append(" (nº $operator $number)")
        }
        return sb.toString()
    }

    fun matches(rawText: String): Boolean {
        val normRaw = DecisionEngine.normalizeForSearch(rawText)
        val normStreet = DecisionEngine.normalizeForSearch(street)
        if (normStreet.length < 3 || !normRaw.contains(normStreet)) {
            return false
        }

        // Se tiver município definido (&), a oferta bruta deve conter também o município
        if (!city.isNullOrBlank()) {
            val normCity = DecisionEngine.normalizeForSearch(city)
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

    private fun extractStreetNumber(rawText: String, streetNorm: String): Int? {
        val idx = rawText.indexOf(streetNorm)
        if (idx == -1) return null
        val afterStreet = rawText.substring(idx + streetNorm.length)
        // Busca padrão de número logo após a rua (ex: ", 2392" ou " 113" ou " nº 450")
        val numMatch = Regex("""(?:,\s*|\s+n[ºo°]?\s*|\s+)(\d{1,5})""").find(afterStreet)
        return numMatch?.groupValues?.get(1)?.toIntOrNull()
    }

    companion object {
        private val ruleRegex = Regex("""^(.*?)(?:\s*&\s*([^\[]+?))?(?:\s*\[\s*([<>]|<=|>=)\s*(\d+)\s*\])?(?:\s*\[.*\])?$""", RegexOption.IGNORE_CASE)

        fun parse(entry: String): AddressRule {
            val trimmed = entry.trim()
            val m = ruleRegex.find(trimmed) ?: return AddressRule(trimmed)
            val street = m.groupValues[1].trim()
            val city = m.groupValues.getOrNull(2)?.trim()?.ifEmpty { null }
            val op = m.groupValues.getOrNull(3)?.trim()?.ifEmpty { null }
            val num = m.groupValues.getOrNull(4)?.toIntOrNull()

            return AddressRule(
                street = street,
                city = city,
                operator = if (op != null && num != null) op else null,
                number = num,
            )
        }
    }
}
