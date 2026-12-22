package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Correção autorizada na noite de 21/12, conferida com os prints das listas da Uber e do inDrive:
 * - Uber 15:26 (R$ 6,06) ficou em dois cards: o das 15:27 com o embarque exato no lugar do destino e um início/fim de 9 s, e
 *   o das 15:30 (R$ 0,00, "início sem aceite visto") com o destino e os horários reais. Os dois viram um só.
 * - Uber 16:04 (R$ 17,05): não está na lista da Uber e "aconteceu" no meio da corrida das 15:47. Sai.
 * - inDrive 07:10 e 16:17: criados pela tela da corrida aceita, sem a taxa de 1% que ela mostra; o destino das 07:10 ficou
 *   cortado ("Rua Paua").
 * Cada campo só muda se ainda tiver o valor errado. Pura, para teste ([Store.fixHistory2112b] grava).
 */
object HistoryFix2112b {
    const val UBER_1527 = 1797877653571L
    const val UBER_1530 = 1797877836880L
    const val UBER_1604 = 1797879891165L
    const val INDRIVE_0710 = 1797847801534L
    const val INDRIVE_1617 = 1797880646125L

    class Result(val changed: List<JSONObject>, val deleted: List<Long>, val log: List<String>, val before: JSONArray) {
        val isEmpty get() = changed.isEmpty() && deleted.isEmpty()
    }

    private fun money(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optDouble(k, 0.0) else 0.0
    private fun at(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L

    fun apply(arr: JSONArray): Result {
        val cards = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.associateBy { it.optLong("time") }
        val changed = LinkedHashMap<Long, JSONObject>()
        val before = JSONArray()
        val log = ArrayList<String>()
        fun touch(o: JSONObject) {
            val t = o.optLong("time")
            if (t !in changed) { before.put(JSONObject(o.toString())); changed[t] = o }
        }
        fun address(o: JSONObject, key: String, from: String?, to: String, what: String) {
            if (CardAddress.str(o, key) != from) return
            touch(o)
            o.put(key, to).remove(key + "Raw"); o.remove(key + "Confirmed"); o.remove(key + "Via")
            log += "${Store.formatDateTime(o.optLong("time"))} $what: \"${from ?: "vazio"}\" → $to"
        }
        fun stamp(o: JSONObject, key: String, from: Long, to: Long, what: String) {
            if (at(o, key) != from) return
            touch(o)
            o.put(key, to).put(key + "Text", Store.formatDateTime(to))
            log += "${Store.formatDateTime(o.optLong("time"))} $what: ${Store.formatDateTime(from).takeLast(8)} → ${Store.formatDateTime(to).takeLast(8)}"
        }

        // Uber 15:26: o card das 15:27 recebe o destino e os horários do card das 15:30, que sai
        val second = cards[UBER_1530]?.takeIf { it.optString("source") == "Uber" && money(it, "price") <= 0.0 }
        cards[UBER_1527]?.takeIf { it.optString("source") == "Uber" && abs(money(it, "price") - 6.06) < 0.01 }?.let { o ->
            address(o, "pickupAddress", "R. Anhumas, Vila São João Batista, Guarulhos",
                "Condomínio Ilhas Gregas, R. Anhumas, 489, Vila São João Batista, Guarulhos - SP", "embarque")
            address(o, "dropoffAddress", "Condomínio Ilhas Gregas, R. Anhumas, 489 - Vila São João Batista, Guarulhos - SP, 07134-060",
                "Rua Pedro Fernandes Biscaino, 235, Morros, Guarulhos - SP", "destino")
            stamp(o, "tripStartedAt", 1797877689497L, 1797877836880L, "início")
            stamp(o, "tripEndedAt", 1797877698242L, 1797878166263L, "fim")
            // Distância e duração da lista da Uber: "5 min 29 segundos · 1.78 km"
            if (abs(money(o, "tripKm") - 1.9) < 0.01) { touch(o); o.put("tripKm", 1.78).put("kmVia", "lista"); log += "15:27 viagem: 1,9 → 1,78 km (lista da Uber)" }
            if (o.optInt("tripMin", 0) == 6) { touch(o); o.put("tripMin", 5).put("minutesVia", "lista"); log += "15:27 viagem: 6 → 5 min (lista da Uber)" }
        }
        val deleted = ArrayList<Long>()
        if (second != null) { deleted += UBER_1530; log += "Uber 15:30 (R$ 0,00) excluído: era o fim da corrida das 15:26 (R$ 6,06)" }
        cards[UBER_1604]?.takeIf { it.optString("source") == "Uber" && abs(money(it, "price") - 17.05) < 0.01 }?.let {
            deleted += UBER_1604; log += "Uber 16:04 (R$ 17,05) excluído: não está na lista da Uber"
        }

        // inDrive: a taxa de 1% que a tela da corrida aceita mostrou
        for (t in listOf(INDRIVE_0710, INDRIVE_1617)) cards[t]?.takeIf { it.optString("source") == "inDrive" && (!it.has("feePct") || it.isNull("feePct")) }?.let { o ->
            touch(o); o.put("feePct", Store.INDRIVE_INCENTIVE_FEE)
            log += "${Store.formatDateTime(t)} inDrive R$ ${money(o, "price").toInt()}: taxa de 1% (Pagamento do serviço)"
        }
        cards[INDRIVE_0710]?.takeIf { it.optString("source") == "inDrive" }?.let {
            address(it, "dropoffAddress", "Rua Paua", "Rua Pauapixuna (Picanço, Guarulhos - SP)", "destino")
        }
        return Result(changed.values.toList(), deleted, log, before)
    }
}
