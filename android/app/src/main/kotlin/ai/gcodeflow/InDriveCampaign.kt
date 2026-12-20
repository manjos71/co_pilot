package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Campanha do inDrive por período: N corridas concluídas entre o dia [Config.start] e o dia [Config.end] rendem um
 * bônus fixo, creditado na carteira no dia seguinte ao fim (ex.: 9 corridas em 10 e 11/12 → R$ 36 em 12/12). Fora do
 * período nada aparece (como se não existisse); no dia seguinte, se a meta foi batida, o bônus entra na carteira.
 * Funções puras, para teste.
 */
object InDriveCampaign {
    /** [adjust]: corridas que o Amigão não viu (ou contou a mais), somadas à contagem — como na campanha da 99. */
    data class Config(val start: String, val end: String, val rides: Int, val bonus: Double, val updatedAt: Long, val adjust: Int = 0)

    private fun fmt() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun dayOf(ms: Long): String = fmt().format(java.util.Date(ms))

    fun parse(raw: String?): Config? {
        if (raw.isNullOrBlank()) return null
        return try {
            val o = JSONObject(raw)
            val c = Config(o.optString("start", ""), o.optString("end", ""), o.optInt("rides", 0),
                o.optDouble("bonus", 0.0), o.optLong("updatedAt", 0L), o.optInt("adjust", 0))
            if (c.start.isBlank() || c.end.isBlank() || c.rides <= 0) null else c
        } catch (_: Exception) { null }
    }

    fun toJson(c: Config): JSONObject = JSONObject().put("start", c.start).put("end", c.end)
        .put("rides", c.rides).put("bonus", c.bonus).put("updatedAt", c.updatedAt).put("adjust", c.adjust)

    /** Dentro do período (inclusive). */
    fun active(c: Config?, now: Long): Boolean = c != null && dayOf(now) in c.start..c.end

    /** Início do dia seguinte ao fim: quando o bônus entra na carteira (e id da "recarga" do bônus). */
    fun creditAt(c: Config): Long {
        val d = fmt().parse(c.end) ?: return Long.MAX_VALUE
        return Calendar.getInstance().apply { time = d; add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
    }

    /** [ms] é o início de um dia em ponto (00:00:00,000 local): o id do crédito do bônus ([creditAt]). */
    fun isDayStart(ms: Long): Boolean {
        if (ms <= 0L) return false
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0 && c.get(Calendar.SECOND) == 0 &&
            c.get(Calendar.MILLISECOND) == 0
    }

    private fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L

    /** Corridas do inDrive concluídas no período, na ordem em que terminaram ("time" de cada card). */
    fun concludedTimes(c: Config, arr: JSONArray): List<Long> {
        val out = ArrayList<Pair<Long, Long>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optString("source", "").equals("inDrive", ignoreCase = true) || !o.optBoolean("accepted", false)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val end = t(o, "tripEndedAt")
            if (end <= 0L || t(o, "tripStartedAt") <= 0L || t(o, "canceledAt") > 0L) continue
            if (dayOf(end) !in c.start..c.end) continue
            out.add(end to o.optLong("time"))
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    /** Corridas que contam: as vistas pelo Amigão mais o ajuste manual (nunca abaixo de zero). */
    fun done(c: Config, arr: JSONArray): Int = (concludedTimes(c, arr).size + c.adjust).coerceAtLeast(0)

    /** Meta batida e o dia seguinte já chegou: o bônus deve estar na carteira. */
    fun dueCredit(c: Config?, arr: JSONArray, now: Long): Boolean =
        c != null && c.bonus > 0.0 && now >= creditAt(c) && done(c, arr) >= c.rides
}
