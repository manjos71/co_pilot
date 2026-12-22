package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Tela "detalhes da corrida" da 99, que o motorista abre no meio da corrida (nome do passageiro, "135 corridas", os dois
 * endereços completos, "Central de Ajuda", "Recusar novas corridas"). É a única tela da 99 com rua, número, bairro, cidade e
 * CEP dos dois trechos — e era descartada, por não ter preço (21/12). Tudo puro, para teste.
 */
object RideDetails99 {
    private val tripsRe = Regex("""\d\s*corridas?\b""", RegexOption.IGNORE_CASE)
    private val endRe = Regex("""^(?:cancelar corrida|pagamento\b|central de ajuda|recusar novas|compartilhar|ajuda\b)""", RegexOption.IGNORE_CASE)
    /** CEP do fim do endereço; o OCR às vezes lê o zero como "O" ("O7124-635"). */
    private val cepRe = Regex(""",?\s*\b[O\d]{5}\s?-\s?\d{3}\b""")
    private val iconRe = Regex("""^[Oo0©•●◦]\s+(?=[\p{Lu}\d])""")
    private val brasilRe = Regex(""",?\s*\bBrasil\b\.?""", RegexOption.IGNORE_CASE)

    fun isScreen(lines: List<String>): Boolean {
        val j = lines.joinToString(" | ").lowercase()
        return j.contains("central de ajuda") && j.contains("recusar novas") && lines.any { tripsRe.containsMatchIn(it) }
    }

    /**
     * Endereços da tela, na ordem (embarque, paradas, destino), de cima para baixo. Cada um acaba no CEP ou em "Brasil"; as
     * linhas em que ele se parte são juntadas e as vírgulas falsas saem na regra do endereço ([CardAddress.tidy]). null = não
     * é essa tela, ou não deu para separar ao menos dois endereços válidos.
     */
    fun parse(lines: List<String>): List<String>? {
        if (!isScreen(lines)) return null
        val from = lines.indexOfFirst { tripsRe.containsMatchIn(it) } + 1
        val out = ArrayList<String>()
        val cur = ArrayList<String>()
        fun close() {
            val joined = cur.joinToString(", ") { it.trim().trim(',').trim() }
            cur.clear()
            val text = joined.replace(cepRe, "").replace(brasilRe, "").replace(Regex(""",\s*[A-Z]\s*$"""), "")
            val r = CardAddress.forCard("99", text).text ?: return
            val kind = CardAddress.classify("99", r)
            if (kind == CardAddress.Kind.NUMBERED || kind == CardAddress.Kind.PLACE) out += r
        }
        for (raw in lines.drop(from)) {
            val t = raw.trim()
            if (endRe.containsMatchIn(t)) break
            val isCep = cepRe.containsMatchIn(t)
            // Ícones que o OCR lê como texto ("9 SO.!100", ".! (100") e o "B" que sobra de "Brasil"
            if (!isCep && !Regex("""\p{L}{3,}""").containsMatchIn(t) && !Regex("""^\d{1,5}\s*,""").containsMatchIn(t)) {
                if (Regex("""^B\p{L}{0,5}\.?$""").matches(t) && cur.isNotEmpty()) close()
                continue
            }
            // O ícone do endereço é lido como "O" ou "0" no começo da primeira linha dele
            cur += if (cur.isEmpty()) t.replace(iconRe, "") else t
            if (brasilRe.containsMatchIn(t)) close()
        }
        if (cur.any { cepRe.containsMatchIn(it) }) close()
        return out.takeIf { it.size >= 2 }
    }

    private fun set(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L

    /**
     * Leva os [addresses] da tela à corrida dela: a da 99 aceita, sem cancelamento e ainda aberta (ou terminada há menos de 5
     * min), que tem o mesmo embarque ou o mesmo destino; sem nenhuma parecida, só a única aberta cujos dois endereços a leitura
     * não deu. O que o motorista escreveu e o que veio da coordenada do GPS ficam. Retorna (card, trechos trocados) ou null.
     */
    fun apply(arr: JSONArray, addresses: List<String>, atMs: Long): Pair<JSONObject, List<String>>? {
        if (addresses.size < 2) return null
        val pickup = addresses.first(); val drop = addresses.last()
        val rides = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { o ->
            o.optString("source").equals("99", ignoreCase = true) && Store.liveAccepted(o) && o.optString("entryType", "offer") != "bonus" &&
                !set(o, "canceledAt") && atMs - o.optLong("acceptedAt", o.optLong("time")) in 0..3 * 3600_000L &&
                (!set(o, "tripEndedAt") || atMs - o.optLong("tripEndedAt") < 5 * 60_000L)
        }
        fun same(o: JSONObject, k: String, a: String): Boolean {
            val cur = CardAddress.str(o, k) ?: CardAddress.str(o, k + "Raw")
            return CardAddress.sameStreet("99", cur, a)
        }
        fun score(o: JSONObject) = (if (same(o, "pickupAddress", pickup)) 1 else 0) + (if (same(o, "dropoffAddress", drop)) 1 else 0)
        val best = rides.maxByOrNull { score(it) * 10 + (if (set(it, "tripEndedAt")) 0 else 1) } ?: return null
        if (score(best) == 0) {
            val open = rides.filter { !set(it, "tripEndedAt") }
            if (open.size != 1 || open[0] !== best || listOf("pickupAddress", "dropoffAddress").any { CardAddress.str(best, it) != null }) return null
        }
        val changed = ArrayList<String>()
        for ((k, a) in listOf("pickupAddress" to pickup, "dropoffAddress" to drop)) {
            if (CardAddress.isProtected(best, k)) continue
            val cur = CardAddress.str(best, k)
            if (cur == a || (CardAddress.sameAddress("99", cur, a) && !CardAddress.moreComplete("99", cur, a))) continue
            CardAddress.put(best, k, "99", a, via = CardAddress.VIA_DETAILS)
            best.remove(k + "Confirmed")
            changed += k
        }
        val stops = addresses.drop(1).dropLast(1)
        if (stops.isNotEmpty() && best.optInt("stopCount", 0) <= stops.size) {
            val before = best.optJSONArray("stopAddresses")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
            if (before != stops) {
                best.put("stopAddresses", JSONArray(stops)).put("stopCount", stops.size)
                changed += "stopAddresses"
            }
        }
        return if (changed.isEmpty()) null else best to changed
    }
}
