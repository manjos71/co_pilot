package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.min

/**
 * Campanha da 99 por fases (ex.: "Multiplica 99"): cada fase pede N corridas concluídas e paga +P% do valor ORIGINAL
 * (sem a dinâmica) de cada corrida da fase, até um teto por fase. Elegibilidade: taxa de finalização (concluídas ÷
 * aceitas no dia) acima da mínima. Vale só no DIA configurado: fora dele nada aparece nem muda (como se não existisse).
 * Funções puras, para teste.
 */
object Campaign99 {
    data class Phase(val rides: Int, val pct: Double)

    data class Config(
        val day: String,          // "yyyy-MM-dd" do dia da campanha
        val phases: List<Phase>,
        val cap: Double,          // teto do bônus por fase (R$), 0 = sem teto
        val tfMin: Double,        // taxa de finalização mínima (%)
        val adjust: Int,          // corridas concluídas que o Amigão não viu (correção à mão)
        val updatedAt: Long,
        val startMin: Int = 0,         // horário da campanha no dia: minutos desde 00:00 (início)
        val endMin: Int = 23 * 60 + 59, // e fim (inclusive o minuto)
    ) {
        val totalRides: Int get() = phases.sumOf { it.rides }
    }

    /** Modelo "Multiplica 99" de 11/12/2026: 8 → +7%, mais 3 → +20%, mais 2 → +52%, até R$ 300 por fase, TF 80%. */
    val TEMPLATE = listOf(Phase(8, 7.0), Phase(3, 20.0), Phase(2, 52.0))

    fun dayOf(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun parse(raw: String?): Config? {
        if (raw.isNullOrBlank()) return null
        return try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("phases") ?: JSONArray()
            val phases = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .map { Phase(it.optInt("rides", 0), it.optDouble("pct", 0.0)) }
                .filter { it.rides > 0 && it.pct > 0.0 }
            val day = o.optString("day", "")
            if (day.isBlank()) null
            else Config(day, phases, o.optDouble("cap", 0.0), o.optDouble("tfMin", 0.0), o.optInt("adjust", 0), o.optLong("updatedAt", 0L),
                hm(o.optString("start", "")) ?: 0, hm(o.optString("end", "")) ?: (23 * 60 + 59))
        } catch (_: Exception) { null }
    }

    /** "16:30" → 990; inválido → null. */
    fun hm(t: String): Int? {
        val p = t.trim().split(':')
        val h = p.getOrNull(0)?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        return if (h in 0..23 && m in 0..59) h * 60 + m else null
    }

    fun hmText(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

    private fun minuteOfDay(ms: Long): Int = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        .let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }

    /** O instante [ms] está no dia e no horário da campanha. */
    fun inWindow(c: Config, ms: Long): Boolean = ms > 0L && dayOf(ms) == c.day && minuteOfDay(ms) in c.startMin..c.endMin

    /** Campanha em andamento agora (dia e horário): tarja e semáforo só nela. */
    fun running(c: Config?, now: Long): Boolean = active(c, now) && inWindow(c!!, now)

    fun toJson(c: Config): JSONObject = JSONObject()
        .put("day", c.day).put("start", hmText(c.startMin)).put("end", hmText(c.endMin))
        .put("phases", JSONArray().apply { c.phases.forEach { put(JSONObject().put("rides", it.rides).put("pct", it.pct)) } })
        .put("cap", c.cap).put("tfMin", c.tfMin).put("adjust", c.adjust).put("updatedAt", c.updatedAt)

    /** Campanha de HOJE (com ao menos uma fase): o Início mostra o dia todo; a tarja, só no horário ([running]). */
    fun active(c: Config?, now: Long): Boolean = c != null && c.phases.isNotEmpty() && c.day == dayOf(now)

    /** Junção entre aparelhos: vale a alteração mais recente. */
    fun merge(local: Config?, incoming: Config?): Config? = when {
        incoming == null -> local
        local == null -> incoming
        incoming.updatedAt > local.updatedAt -> incoming
        else -> local
    }

    // Multiplicador da dinâmica no card da 99: "R$12,70 *1,5x", "R$14,90 *2.1x", "R$13,00 2,1x", "R$15,20 Ox2,1".
    // Só em textos com o preço (as faixas do mapa "1,8X-2,2X" não entram)
    private val dynAfterRe = Regex("""(?<![\d,.])([1-4][,.]\d{1,2})\s*[xX×](?![\d-])""")
    private val dynBeforeRe = Regex("""[xX×]\s*([1-4][,.]\d{1,2})(?![\d,.]|\s*[xX-])""")

    /** Dinâmica da oferta (1,0 sem dinâmica). */
    fun dyn(rawTexts: List<String>): Double {
        for (t in rawTexts) {
            if (!t.contains("R$") && !t.contains("RS")) continue
            val m = dynAfterRe.find(t) ?: dynBeforeRe.find(t) ?: continue
            val v = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: continue
            if (v in 1.0..4.0) return v
        }
        return 1.0
    }

    /** Valor original (sem dinâmica): o bônus da campanha é sobre ele. */
    fun original(price: Double, dyn: Double): Double = if (dyn > 1.0) price / dyn else price

    data class Progress(
        val done: Int,              // concluídas que contam (com a correção à mão)
        val phaseIdx: Int,          // fase atual (0..); == phases.size quando todas foram cumpridas
        val inPhase: Int,           // concluídas na fase atual
        val phaseRides: Int,        // corridas da fase atual (0 se acabou)
        val bonus: Double,          // bônus estimado do dia (R$)
        val phaseBonus: List<Double>,
        val concluded: Int,         // concluídas vistas pelo Amigão
        val notFinished: Int,       // aceitas e não concluídas (canceladas ou abandonadas)
        val open: Int,              // aceitas em andamento
        val tf: Double?,            // taxa de finalização (%) ou null sem aceite
        val eligible: Boolean,
        val cancelsLeft: Int,       // cancelamentos que ainda cabem antes de ficar abaixo da mínima
        val nextPct: Double?,       // % da próxima corrida (null se acabou)
    )

    private fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L

    fun progress(c: Config, arr: JSONArray, now: Long): Progress {
        val concluded = ArrayList<JSONObject>()
        var notFinished = 0
        var open = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optString("source", "").equals("99", ignoreCase = true) || !o.optBoolean("accepted", false)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            if (dayOf(o.optLong("time", 0L)) != c.day) continue
            // No horário da campanha: a concluída pela hora do fim; as outras pela hora do aceite
            val isDone = done(o, "tripStartedAt") && done(o, "tripEndedAt") && !done(o, "canceledAt")
            val ref = if (isDone) o.optLong("tripEndedAt") else o.optLong("acceptedAt", o.optLong("time", 0L))
            if (!inWindow(c, ref)) continue
            when {
                done(o, "canceledAt") -> notFinished++
                isDone -> concluded.add(o)
                now - o.optLong("acceptedAt", o.optLong("time", 0L)) < 3 * 3600_000L -> open++
                else -> notFinished++
            }
        }
        concluded.sortBy { it.optLong("tripEndedAt") }
        val bonusBy = MutableList(c.phases.size) { 0.0 }
        // Fase de cada corrida pela posição global (a correção à mão ocupa as primeiras vagas, sem bônus conhecido)
        fun phaseAt(k: Int): Int {
            var acc = 0
            c.phases.forEachIndexed { i, p -> acc += p.rides; if (k < acc) return i }
            return c.phases.size
        }
        concluded.forEachIndexed { i, o ->
            val ph = phaseAt(c.adjust.coerceAtLeast(0) + i)
            if (ph >= c.phases.size) return@forEachIndexed
            val b = original(o.optDouble("price", 0.0), o.optDouble("dyn", 1.0)) * c.phases[ph].pct / 100.0
            bonusBy[ph] = if (c.cap > 0) min(c.cap, bonusBy[ph] + b) else bonusBy[ph] + b
        }
        val doneN = (c.adjust + concluded.size).coerceAtLeast(0)
        val ph = phaseAt(doneN)
        val before = c.phases.take(ph).sumOf { it.rides }
        val total = concluded.size + notFinished
        val tf = if (total == 0) null else concluded.size * 100.0 / total
        val cancelsLeft = if (c.tfMin <= 0) Int.MAX_VALUE
            else floor(concluded.size * 100.0 / c.tfMin - concluded.size - notFinished + 1e-9).toInt().coerceAtLeast(0)
        return Progress(
            done = doneN, phaseIdx = ph,
            inPhase = if (ph < c.phases.size) doneN - before else 0,
            phaseRides = if (ph < c.phases.size) c.phases[ph].rides else 0,
            bonus = bonusBy.sum(), phaseBonus = bonusBy,
            concluded = concluded.size, notFinished = notFinished, open = open, tf = tf,
            eligible = tf == null || tf + 1e-9 >= c.tfMin, cancelsLeft = cancelsLeft,
            nextPct = if (ph < c.phases.size) c.phases[ph].pct else null,
        )
    }

    /**
     * Bônus que a próxima corrida concluída rende (R$), contando as em andamento como já concluídas: a oferta lida
     * agora seria a seguinte a elas. Null sem fase a cumprir.
     */
    fun nextBonus(c: Config, p: Progress, price: Double, dyn: Double): Pair<Double, Double>? {
        val k = p.done + p.open
        var acc = 0
        for ((i, ph) in c.phases.withIndex()) {
            acc += ph.rides
            if (k < acc) {
                val raw = original(price, dyn) * ph.pct / 100.0
                val room = if (c.cap > 0) (c.cap - p.phaseBonus.getOrElse(i) { 0.0 }).coerceAtLeast(0.0) else raw
                return ph.pct to min(raw, room)
            }
        }
        return null
    }
}
