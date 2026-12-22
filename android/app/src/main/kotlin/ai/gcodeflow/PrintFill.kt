package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line

/**
 * "Usar este print" no pop-up "Preencher card" (22/12): o print escolhido pelo motorista (o do toque em Aceitar, a oferta, a
 * tela final ou os detalhes da viagem) vira valor, distância, tempo e endereços do card vazio. Ele confere e salva; nada é
 * gravado sem o "Salvar". Pura, para teste: o OCR fica em [FillCardActivity].
 */
object PrintFill {
    /** [km] e [min]: do aceite ao fim (embarque + viagem), como o pop-up pede. [what]: de que tela os dados saíram. */
    data class Result(val price: Double?, val km: Double?, val min: Int?, val pickup: String?, val dropoff: String?, val what: String) {
        val isEmpty get() = price == null && km == null && min == null && pickup == null && dropoff == null
    }

    /** Linhas na ordem de leitura: de cima para baixo e, na mesma altura, da esquerda para a direita. */
    fun texts(lines: List<Line>): List<String> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { it.top + it.bottom }
        val out = ArrayList<MutableList<Line>>()
        for (l in sorted) {
            val last = out.lastOrNull()
            val h = (l.bottom - l.top).coerceAtLeast(1)
            if (last != null && kotlin.math.abs((l.top + l.bottom) / 2.0 - last.map { (it.top + it.bottom) / 2.0 }.average()) < 0.5 * h) last += l
            else out += mutableListOf(l)
        }
        return out.flatMap { row -> row.sortedBy { it.left }.map { it.text.trim() } }
    }

    private val finalRe = Regex("""valor da corrida\s*(?:\|\s*)?\+?\s*R\$\s*(\d+[.,]\d{2})|seus ganhos.{0,80}?R\$\s*(\d+[.,]\d{2})""", RegexOption.IGNORE_CASE)

    /** O que o print mostra; null = nada que sirva ao card. [source]: a plataforma do card. */
    fun read(lines: List<Line>, imageHeight: Int, source: String): Result? {
        val t = texts(lines)
        if (t.isEmpty()) return null
        // 1. Oferta (o print do toque em Aceitar ou o da oferta lida): valor, os dois trechos e os endereços
        OfferParser.parse(t, source)?.let { o ->
            val km = (o.pickupKm + o.tripKm).takeIf { it > 0.0 }
            val min = if (o.tripMinUnknown) null else (o.pickupMin + o.tripMin).takeIf { it > 0 }
            return Result(o.price.takeIf { it > 0.0 }, km, min, o.pickupAddress, o.dropoffAddress, "oferta")
        }
        // 2. Tela final da 99, antes dos detalhes (que pegariam outro valor dela): só o valor ("Valor da corrida +R$ 8,40", ou "Seus ganhos" na corrida em dinheiro)
        finalRe.find(t.joinToString(" | "))?.let { m ->
            val v = (m.groupValues[1].ifEmpty { m.groupValues[2] }).replace(',', '.').toDoubleOrNull()
            if (v != null && v > 0.0) return Result(v, null, null, null, null, "tela final")
        }
        // 3. Detalhes da viagem (Uber, inDrive, 99): valor, distância e duração da viagem, endereços
        val d = try { TripDetailsParser.parse(lines, imageHeight) } catch (_: Exception) { null }
        if (d != null && (d.price != null || d.distanceKm != null || d.durationMin != null)) {
            return Result(d.price?.takeIf { it > 0.0 }, d.distanceKm?.takeIf { it > 0.0 }, d.durationMin?.takeIf { it > 0 }, d.pickup, d.dropoff, "detalhes")
        }
        return null
    }

    /** Endereços do print no card: só no campo vazio, pela regra do endereço; o digitado e o do GPS ficam. */
    fun applyAddresses(c: org.json.JSONObject, pickup: String?, dropoff: String?) {
        for ((k, v) in listOf("pickupAddress" to pickup, "dropoffAddress" to dropoff)) {
            if (v == null || CardAddress.str(c, k) != null || CardAddress.isProtected(c, k)) continue
            CardAddress.put(c, k, c.optString("source"), v, CardAddress.VIA_PRINT)
        }
    }

    /** O que foi preenchido, para o aviso no pop-up. */
    fun summary(r: Result): String = listOfNotNull(
        r.price?.let { "valor" }, r.km?.let { "distância" }, r.min?.let { "tempo" },
        if (r.pickup != null || r.dropoff != null) "endereços" else null,
    ).let { parts ->
        when (parts.size) {
            0 -> ""
            1 -> parts[0]
            else -> parts.dropLast(1).joinToString(", ") + " e " + parts.last()
        }
    }
}
