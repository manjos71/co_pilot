package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Releitura da área de risco da corrida aceita em andamento (20/12). A tarja avalia a oferta no instante em que ela é
 * lida; quando o aceite vem antes da leitura (corrida aceita sem oferta lida, endereços só pela navegação) ou o endereço
 * é corrigido depois (topo da navegação, tela de aceite, edição à mão), o card ficava sem o roxo e o motorista sem
 * aviso. A cada gravação do histórico, a corrida aceita em andamento com endereço novo é conferida de novo, trecho por
 * trecho: achou área de risco → card roxo e aviso falado, uma vez por trecho. Funções puras, para teste.
 */
object RiskRecheck {
    /** Trecho em área de risco: "embarque", "parada", "destino" (ou "geral": roxo da oferta, sem trecho pelo endereço). */
    data class Leg(val leg: String, val description: String, val street: String)

    /** Card conferido com os trechos a avisar agora; [newlyPurple] = a releitura que deixou o card roxo. */
    data class Hit(val card: JSONObject, val legs: List<Leg>, val newlyPurple: Boolean)

    /** Roxo que veio de um endereço (releitura ou edição à mão): sai quando o endereço deixa a área. */
    private val ADDRESS_VIAS = setOf("releitura", "edição")

    /** Só a corrida aceita nesse intervalo (ou iniciada, na reserva) conta como em andamento. */
    const val LIVE_MS = 3 * 3600_000L

    private fun str(o: JSONObject, k: String): String? =
        if (!o.has(k) || o.isNull(k)) null else o.optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }

    private fun set(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L

    private fun stops(o: JSONObject): List<String> =
        o.optJSONArray("stopAddresses")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).trim().takeIf { s -> s.isNotEmpty() && s != "null" } } }
            .orEmpty()

    /** Endereços do card como uma chave: muda quando um deles muda. */
    fun key(o: JSONObject): String = (listOf(str(o, "pickupAddress").orEmpty()) + stops(o) + str(o, "dropoffAddress").orEmpty()).joinToString("|")

    fun isPurple(o: JSONObject): Boolean =
        o.optString("overallStatus", "") == "PURPLE" || !str(o, "matchedBlacklist").isNullOrEmpty()

    /** Corrida aceita, sem fim nem cancelamento, aceita (ou iniciada) há menos de [LIVE_MS]. */
    fun live(o: JSONObject, now: Long): Boolean {
        if (!Store.liveAccepted(o) || o.optString("entryType", "offer") == "bonus") return false
        if (set(o, "tripEndedAt") || set(o, "canceledAt")) return false
        val ref = listOf("tripStartedAt", "arrivedAt", "acceptedAt").filter { set(o, it) }.maxOfOrNull { o.optLong(it) }
            ?: o.optLong("time", 0L)
        return now - ref in 0 until LIVE_MS
    }

    /**
     * Trechos do card que caem numa área de risco: [match] recebe um endereço e devolve (descrição da regra, rua da
     * regra) ou null. Um aviso por tipo de trecho (várias paradas na área = "parada" uma vez).
     */
    fun legs(o: JSONObject, match: (String) -> Pair<String, String>?): List<Leg> {
        val out = ArrayList<Leg>()
        str(o, "pickupAddress")?.let { a -> match(a)?.let { out += Leg("embarque", it.first, it.second) } }
        for (a in stops(o)) {
            if (out.any { it.leg == "parada" }) break
            match(a)?.let { out += Leg("parada", it.first, it.second) }
        }
        str(o, "dropoffAddress")?.let { a -> match(a)?.let { out += Leg("destino", it.first, it.second) } }
        return out
    }

    /**
     * Confere de novo as corridas aceitas em andamento de [arr] (do mais novo ao mais antigo) que mudaram de endereço
     * desde a última conferência ("riskCheckKey"). Só as que este aparelho leu ([me]): o outro aparelho confere as dele.
     * - Trecho em área de risco e card não roxo → roxo, com a regra ("riskVia" = releitura; a cor de antes fica guardada).
     * - Nenhum trecho, e o roxo veio de um endereço (releitura ou edição; corrigido para fora da área) → volta a cor de antes.
     * Retorna os trechos ainda não avisados ("riskSaid"): o card roxo pela oferta, sem trecho achado pelo endereço, avisa
     * uma vez como "geral".
     */
    fun apply(arr: JSONArray, now: Long, me: String, match: (String) -> Pair<String, String>?): List<Hit> {
        val out = ArrayList<Hit>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (now - o.optLong("time", 0L) > LIVE_MS + 3600_000L) break
            if (!live(o, now)) continue
            val origin = o.optString("origin", "")
            if (origin.isNotBlank() && origin != me) continue
            val k = key(o)
            if (o.has("riskCheckKey") && o.optString("riskCheckKey") == k) continue
            o.put("riskCheckKey", k)
            val legs = legs(o, match)
            val purpleBefore = isPurple(o)
            var newly = false
            if (legs.isNotEmpty() && !purpleBefore) {
                o.put("riskBaseStatus", o.optString("overallStatus", "REGULAR"))
                    .put("matchedBlacklist", legs.first().description).put("overallStatus", "PURPLE").put("riskVia", "releitura")
                newly = true
            } else if (legs.isEmpty() && purpleBefore && o.optString("riskVia") in ADDRESS_VIAS) {
                o.put("matchedBlacklist", JSONObject.NULL).put("overallStatus", o.optString("riskBaseStatus", "REGULAR"))
                o.remove("riskVia")
                o.remove("riskBaseStatus")
                continue
            }
            val said = o.optString("riskSaid", "").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            val toSay = when {
                legs.isNotEmpty() -> legs.filter { it.leg !in said }
                purpleBefore && said.isEmpty() -> listOf(Leg("geral", str(o, "matchedBlacklist").orEmpty(), ""))
                else -> emptyList()
            }
            if (toSay.isEmpty()) continue
            o.put("riskSaid", (said + toSay.map { it.leg }).joinToString(","))
            out += Hit(o, toSay, newly)
        }
        return out
    }

    /** Nome da rua para falar: a descrição sem município, condição de número, "[Exato]" e "aguardando aprovação". */
    fun spokenStreet(leg: Leg): String {
        val s = leg.street.ifBlank { leg.description }
        return s.substringBefore(" & ").substringBefore(" · ").substringBefore(" (").substringBefore(" [").trim()
    }

    /**
     * "Atenção: a corrida atual tem destino em área de risco: Rua Quarenta e Três." / "… tem embarque e destino em área
     * de risco: Rua A e Rua B." / "Atenção: a corrida atual está em área de risco: Rua X."
     */
    fun spokenText(legs: List<Leg>): String {
        val streets = legs.map { spokenStreet(it) }.filter { it.isNotEmpty() }.distinct()
        val tail = if (streets.isEmpty()) "." else ": " + streets.joinToString(" e ") + "."
        val names = legs.map { it.leg }.filter { it != "geral" }.distinct()
        if (names.isEmpty()) return "Atenção: a corrida atual está em área de risco$tail"
        val what = if (names.size == 1) names[0] else names.dropLast(1).joinToString(", ") + " e " + names.last()
        return "Atenção: a corrida atual tem $what em área de risco$tail"
    }
}
