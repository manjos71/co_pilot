package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject

/**
 * Missão da Uber: entre [Config.start] e [Config.end] (data e hora, ex.: sáb 04:00 → dom 04:00), N viagens
 * concluídas rendem um bônus assim que a meta é batida (sem esperar o dia seguinte). Batida a fase, a Uber pode
 * oferecer outra ("mais 4 viagens → +R$ 11"): cada fase tem [Phase.rides] viagens A MAIS que a anterior.
 * Conta a viagem que começou dentro do período (é o que a Uber exige). Funções puras, para teste.
 */
object UberMission {
    data class Phase(val rides: Int, val bonus: Double)
    /** [adjust]: viagens que o Amigão não viu (ou contou a mais), somadas à contagem — como na campanha da 99. */
    data class Config(val id: Long, val start: Long, val end: Long, val phases: List<Phase>, val adjust: Int = 0)

    /** Onde está a missão: fase atual (0 = primeira), viagens nela, meta dela e o bônus já ganho. */
    data class Progress(val done: Int, val phase: Int, val inPhase: Int, val phaseTarget: Int, val earned: Double, val complete: Boolean)

    /** Lista guardada: {"missions":[...], "updatedAt"} — a atual e as próximas já escolhidas. */
    fun parseList(raw: String?): List<Config> = try {
        val a = JSONObject(raw ?: "{}").optJSONArray("missions") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::parse) }.sortedBy { it.start }
    } catch (_: Exception) { emptyList() }

    fun parse(o: JSONObject): Config? {
        return try {
            val ps = o.optJSONArray("phases") ?: JSONArray()
            val phases = (0 until ps.length()).mapNotNull { i ->
                ps.optJSONObject(i)?.let { Phase(it.optInt("rides", 0), it.optDouble("bonus", 0.0)) }?.takeIf { it.rides > 0 }
            }
            val start = o.optLong("start", 0L)
            val c = Config(o.optLong("id", start), start, o.optLong("end", 0L), phases, o.optInt("adjust", 0))
            if (c.start <= 0L || c.end <= c.start || c.phases.isEmpty()) null else c
        } catch (_: Exception) { null }
    }

    fun toJson(c: Config): JSONObject = JSONObject().put("id", c.id).put("start", c.start).put("end", c.end)
        .put("phases", JSONArray().apply { c.phases.forEach { put(JSONObject().put("rides", it.rides).put("bonus", it.bonus)) } })
        .put("adjust", c.adjust)

    fun active(c: Config?, now: Long): Boolean = c != null && now >= c.start && now < c.end

    /** Missão em andamento agora (se duas se sobrepõem, a que começou por último). */
    fun current(list: List<Config>, now: Long): Config? = list.filter { active(it, now) }.maxByOrNull { it.start }

    /** O que ainda importa: missões que não acabaram (as encerradas há mais de um dia saem da lista ao salvar). */
    fun pending(list: List<Config>, now: Long): List<Config> = list.filter { it.end > now }.sortedBy { it.start }

    fun keep(list: List<Config>, now: Long): List<Config> = list.filter { it.end > now - 24 * 3600_000L }

    private fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L

    /** Viagens da Uber concluídas que começaram no período, na ordem em que terminaram ("time" de cada card). */
    fun concludedTimes(c: Config, arr: JSONArray): List<Long> {
        val out = ArrayList<Pair<Long, Long>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optString("source", "").equals("Uber", ignoreCase = true) || !o.optBoolean("accepted", false)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val start = t(o, "tripStartedAt")
            val end = t(o, "tripEndedAt")
            if (end <= 0L || start <= 0L || t(o, "canceledAt") > 0L) continue
            if (start < c.start || start >= c.end) continue
            out.add(end to o.optLong("time"))
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    /** Viagens que contam: as vistas pelo Amigão mais o ajuste manual (nunca abaixo de zero). */
    fun done(c: Config, arr: JSONArray): Int = (concludedTimes(c, arr).size + c.adjust).coerceAtLeast(0)

    fun progress(c: Config, done: Int): Progress {
        var before = 0
        var earned = 0.0
        c.phases.forEachIndexed { i, p ->
            val target = before + p.rides
            if (done < target) return Progress(done, i, done - before, p.rides, earned, false)
            earned += p.bonus
            before = target
        }
        val last = c.phases.last()
        return Progress(done, c.phases.size - 1, last.rides, last.rides, earned, true)
    }
}
