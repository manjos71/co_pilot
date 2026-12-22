package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.min

/**
 * Campanha da 99 por fases, em dois formatos ([Config.kind]):
 * - "Multiplica 99": cada fase pede N corridas concluídas e paga +P% do valor ORIGINAL (sem a dinâmica) de cada corrida
 *   da fase, até um teto por fase.
 * - "Completa 99" (20/12/2026): valor garantido por faixa. Concluindo 6, 9 ou 11 corridas no horário, a 99 garante
 *   R$ 101, 161 ou 216: se o ganho dessas corridas ficar abaixo, ela paga a diferença no dia seguinte. A taxa de
 *   finalização é a do dia inteiro (00:00–23:59).
 * Elegibilidade: taxa de finalização (concluídas ÷ aceitas) acima da mínima. Vale só no DIA configurado: fora dele nada
 * aparece nem muda (como se não existisse). Funções puras, para teste.
 */
object Campaign99 {
    /**
     * Fase: [rides] corridas a mais que a anterior. Na Multiplica, [pct] de acréscimo; na Completa, [guarantee] é o
     * valor garantido (R$) ao chegar ao total de corridas até ela.
     */
    data class Phase(val rides: Int, val pct: Double, val guarantee: Double = 0.0)

    data class Config(
        val day: String,          // "yyyy-MM-dd" do dia da campanha
        val phases: List<Phase>,
        val cap: Double,          // teto do bônus por fase (R$), 0 = sem teto
        val tfMin: Double,        // taxa de finalização mínima (%)
        val adjust: Int,          // corridas concluídas que o Amigão não viu (correção à mão)
        val updatedAt: Long,
        val startMin: Int = 0,         // horário da campanha no dia: minutos desde 00:00 (início)
        val endMin: Int = 23 * 60 + 59, // e fim (inclusive o minuto)
        val kind: String = MULTIPLICA,
    ) {
        val totalRides: Int get() = phases.sumOf { it.rides }
        val completa: Boolean get() = kind == COMPLETA
    }

    const val MULTIPLICA = "multiplica"
    const val COMPLETA = "completa"

    /** Modelo "Multiplica 99" de 11/12/2026: 8 → +7%, mais 3 → +20%, mais 2 → +52%, até R$ 300 por fase, TF 80%. */
    val TEMPLATE = listOf(Phase(8, 7.0), Phase(3, 20.0), Phase(2, 52.0))

    /** Modelo "Completa 99" de 20/12/2026, 11:00–13:59: 6 corridas → R$ 101, 9 → R$ 161, 11 → R$ 216 (3 e 2 a mais). */
    val TEMPLATE_COMPLETA = listOf(Phase(6, 0.0, 101.0), Phase(3, 0.0, 161.0), Phase(2, 0.0, 216.0))

    fun dayOf(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun parse(raw: String?): Config? {
        if (raw.isNullOrBlank()) return null
        return try {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("phases") ?: JSONArray()
            val phases = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .map { Phase(it.optInt("rides", 0), it.optDouble("pct", 0.0), it.optDouble("guarantee", 0.0)) }
            val kind = if (o.optString("kind", "") == COMPLETA) COMPLETA else MULTIPLICA
            val valid = phases.filter { it.rides > 0 && (if (kind == COMPLETA) it.guarantee > 0.0 else it.pct > 0.0) }
            val day = o.optString("day", "")
            if (day.isBlank()) null
            else Config(day, valid, o.optDouble("cap", 0.0), o.optDouble("tfMin", 0.0), o.optInt("adjust", 0), o.optLong("updatedAt", 0L),
                hm(o.optString("start", "")) ?: 0, hm(o.optString("end", "")) ?: (23 * 60 + 59), kind)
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
        .put("day", c.day).put("kind", c.kind).put("start", hmText(c.startMin)).put("end", hmText(c.endMin))
        .put("phases", JSONArray().apply {
            c.phases.forEach { put(JSONObject().put("rides", it.rides).put("pct", it.pct).put("guarantee", it.guarantee)) }
        })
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
        val bonus: Double,          // bônus estimado do dia (R$): só das fases CUMPRIDAS
        val phaseBonus: List<Double>,
        val pendingBonus: Double,   // da fase atual, ainda não cumprida: só é pago se ela for cumprida
        val concluded: Int,         // concluídas vistas pelo Amigão
        val notFinished: Int,       // aceitas e não concluídas (canceladas ou abandonadas)
        val open: Int,              // aceitas em andamento
        val tf: Double?,            // taxa de finalização (%) ou null sem aceite
        val eligible: Boolean,
        val cancelsLeft: Int,       // cancelamentos que ainda cabem antes de ficar abaixo da mínima
        val nextPct: Double?,       // % da próxima corrida (null se acabou)
        // Completa: ganho das corridas concluídas no horário, valor garantido da faixa alcançada (0 sem faixa) e o da
        // próxima (null se acabou). Na Completa [bonus] é a diferença que a 99 paga e [pendingBonus] a da próxima faixa
        val earned: Double = 0.0,
        val guarantee: Double = 0.0,
        val nextGuarantee: Double? = null,
    )

    private fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L

    /** Corridas da campanha: concluídas (pela hora do fim), não concluídas e em andamento. */
    private data class Rides(val concluded: List<JSONObject>, val notFinished: Int, val open: Int)

    /** [wholeDay]: o dia todo, sem o horário (a taxa de finalização da Completa é do dia inteiro). */
    private fun rides(c: Config, arr: JSONArray, now: Long, wholeDay: Boolean = false): Rides {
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
            if (!(if (wholeDay) ref > 0L && dayOf(ref) == c.day else inWindow(c, ref))) continue
            when {
                done(o, "canceledAt") -> notFinished++
                isDone -> concluded.add(o)
                now - o.optLong("acceptedAt", o.optLong("time", 0L)) < 3 * 3600_000L -> open++
                else -> notFinished++
            }
        }
        concluded.sortBy { it.optLong("tripEndedAt") }
        return Rides(concluded, notFinished, open)
    }

    /** Total de corridas até a fase [i] (inclusive). */
    fun cumRides(c: Config, i: Int): Int = c.phases.take(i + 1).sumOf { it.rides }

    /** Fases cumpridas com [n] corridas concluídas. */
    private fun reached(c: Config, n: Int): Int {
        var acc = 0
        c.phases.forEachIndexed { i, p -> acc += p.rides; if (n < acc) return i }
        return c.phases.size
    }

    private fun tfOf(concluded: Int, notFinished: Int, tfMin: Double): Triple<Double?, Boolean, Int> {
        val total = concluded + notFinished
        val tf = if (total == 0) null else concluded * 100.0 / total
        val cancelsLeft = if (tfMin <= 0) Int.MAX_VALUE
            else floor(concluded * 100.0 / tfMin - concluded - notFinished + 1e-9).toInt().coerceAtLeast(0)
        return Triple(tf, tf == null || tf + 1e-9 >= tfMin, cancelsLeft)
    }

    /** Completa: a 99 cobre a diferença até o valor garantido da faixa alcançada. */
    private fun completaProgress(c: Config, arr: JSONArray, now: Long): Progress {
        val win = rides(c, arr, now)
        val day = rides(c, arr, now, wholeDay = true)
        val earned = win.concluded.sumOf { it.optDouble("price", 0.0) }
        val doneN = (c.adjust + win.concluded.size).coerceAtLeast(0)
        val ph = reached(c, doneN)
        val g = if (ph > 0) c.phases[ph - 1].guarantee else 0.0
        val gap = { v: Double -> Math.round((v - earned).coerceAtLeast(0.0) * 100) / 100.0 }
        val (tf, eligible, cancelsLeft) = tfOf(day.concluded.size, day.notFinished, c.tfMin)
        return Progress(
            done = doneN, phaseIdx = ph,
            inPhase = if (ph < c.phases.size) doneN - cumRides(c, ph - 1) else 0,
            phaseRides = if (ph < c.phases.size) c.phases[ph].rides else 0,
            bonus = if (ph > 0) gap(g) else 0.0,
            phaseBonus = c.phases.map { gap(it.guarantee) },
            pendingBonus = if (ph < c.phases.size) gap(c.phases[ph].guarantee) else 0.0,
            concluded = win.concluded.size, notFinished = win.notFinished, open = win.open, tf = tf,
            eligible = eligible, cancelsLeft = cancelsLeft, nextPct = null,
            earned = Math.round(earned * 100) / 100.0, guarantee = g, nextGuarantee = c.phases.getOrNull(ph)?.guarantee,
        )
    }

    fun progress(c: Config, arr: JSONArray, now: Long): Progress {
        if (c.completa) return completaProgress(c, arr, now)
        val (concluded, notFinished, open) = rides(c, arr, now)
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
            // O acréscimo da fase só é pago quando ela é cumprida: 15/12 a fase 3 teve 2 de 4 corridas e não rendeu nada,
            // mas o bônus mostrava o +73% delas
            bonus = bonusBy.take(ph).sum(), phaseBonus = bonusBy,
            pendingBonus = bonusBy.getOrElse(ph) { 0.0 },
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
        if (c.completa) return null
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

    /** Fase cumprida: índice, bônus estimado e a corrida que a fechou (null se a fase foi fechada só pela correção à mão). */
    data class Completion(val idx: Int, val bonus: Double, val last: JSONObject?)

    /** Fases já cumpridas no histórico (na ordem). */
    fun completions(c: Config, arr: JSONArray, now: Long): List<Completion> {
        if (c.completa) return emptyList()
        val concluded = rides(c, arr, now).concluded
        val p = progress(c, arr, now)
        val out = ArrayList<Completion>()
        var acc = 0
        for ((i, ph) in c.phases.withIndex()) {
            acc += ph.rides
            if (c.adjust + concluded.size < acc) break
            out += Completion(i, Math.round(p.phaseBonus.getOrElse(i) { 0.0 } * 100) / 100.0, concluded.getOrNull(acc - 1 - c.adjust))
        }
        return out
    }

    private fun sameDay99Bonus(o: JSONObject, c: Config) = o.optString("entryType") == "bonus" &&
        o.optString("source", "").equals("99", ignoreCase = true) && dayOf(o.optLong("time", 0L)) == c.day

    /**
     * Card de bônus de cada fase cumprida (15/12: as fases 1 e 2 foram cumpridas e nenhum card foi criado; o motorista
     * lançou à mão). Cria no histórico [arr] (do mais novo para o mais antigo) o card da fase cumprida, na hora do fim da
     * corrida que a fechou, com o bônus estimado. Só o aparelho que leu essa corrida cria (o outro recebe pela
     * sincronização), só com a finalização acima da mínima, e nunca se já há card dessa fase — automático ou lançado à
     * mão com "fase N" na nota. O card automático acompanha o valor estimado enquanto o motorista não o edita.
     * Retorna os cards criados ou alterados. Pura, para teste.
     */
    fun applyPhaseCards(c: Config?, arr: JSONArray, now: Long, me: String, newCard: (Long, Double, String) -> JSONObject): List<JSONObject> {
        if (c == null || !active(c, now)) return emptyList()
        if (c.completa) return applyCompletaCard(c, arr, now, me, newCard)
        val done = completions(c, arr, now).filter { it.bonus > 0.0 }
        if (done.isEmpty()) return emptyList()
        val p = progress(c, arr, now)
        val cards = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { sameDay99Bonus(it, c) }
        val out = ArrayList<JSONObject>()
        for (d in done) {
            val n = d.idx + 1
            val auto = cards.firstOrNull { it.optInt("campaign99Phase", -1) == d.idx }
            if (auto != null) {
                val was = auto.optDouble("campaign99Auto", Double.NaN)
                if (!was.isNaN() && kotlin.math.abs(auto.optDouble("price", 0.0) - was) < 0.005 && kotlin.math.abs(d.bonus - was) >= 0.01) {
                    auto.put("price", d.bonus).put("campaign99Auto", d.bonus)
                    out += auto
                }
                continue
            }
            val byHand = Regex("""fase\s*0*$n(?!\d)""", RegexOption.IGNORE_CASE)
            if (cards.any { !it.has("campaign99Phase") && byHand.containsMatchIn(it.optString("note", "")) }) continue
            val last = d.last ?: continue
            val origin = last.optString("origin", "")
            if (origin.isNotBlank() && origin != me) continue
            if (!p.eligible) continue
            val ph = c.phases[d.idx]
            val time = last.optLong("tripEndedAt") + 1000L + d.idx
            val card = newCard(time, d.bonus, "Campanha 99 · fase $n cumprida: +${pctText(ph.pct)}% em ${ph.rides} corridas " +
                "(estimado; confira o valor na 99)")
            card.put("campaign99Phase", d.idx).put("campaign99Auto", d.bonus).put("origin", me)
            var at = arr.length()
            for (i in 0 until arr.length()) if ((arr.optJSONObject(i)?.optLong("time") ?: 0L) < time) { at = i; break }
            for (i in arr.length() downTo at + 1) arr.put(i, arr.get(i - 1))
            arr.put(at, card)
            out += card
        }
        return out
    }

    /** Fim do horário da Completa hoje: o valor garantido só fica certo quando ele acaba. */
    fun windowOver(c: Config, now: Long): Boolean = dayOf(now) == c.day && minuteOfDay(now) > c.endMin

    /**
     * Texto da tarja para a oferta da 99 na Completa, contando as em andamento como já concluídas (a oferta seria a
     * seguinte a elas): "fecha a faixa de 6 corridas: garante R$ 101" ou "faltam 3 para R$ 101". [openEarned] é o
     * valor das corridas em andamento. Null fora da campanha ou com todas as faixas cumpridas.
     */
    fun completaTag(c: Config, p: Progress, price: Double, openEarned: Double): String? {
        if (!c.completa) return null
        val k = p.done + p.open
        val ph = reached(c, k)
        if (ph >= c.phases.size) return null
        val target = cumRides(c, ph)
        val g = c.phases[ph].guarantee
        if (k + 1 < target) return "Completa 99 · ${k}/$target · faltam ${target - k} para ${InDriveWallet.brl(g)}"
        // Esta oferta fecha a faixa: quanto a 99 completaria (estimado com o ganho até aqui e esta corrida)
        val topUp = (g - (p.earned + openEarned + price)).coerceAtLeast(0.0)
        return "Completa 99 · fecha $target corridas · garante ${InDriveWallet.brl(g)}" +
            if (topUp >= 0.01) " (+${InDriveWallet.brl(topUp)})" else ""
    }

    /**
     * Completa: um card de bônus com a diferença até o valor garantido, criado quando o horário acaba (antes disso o
     * ganho ainda muda). Na hora do fim da última corrida do horário; só o aparelho que a leu cria, só com finalização
     * acima da mínima e nunca se já há card da Completa no dia (automático ou lançado à mão com "completa" na nota). O
     * automático acompanha o valor estimado enquanto o motorista não o edita.
     */
    private fun completaNote(c: Config, p: Progress): String =
        "$COMPLETA_NOTE ${cumRides(c, p.phaseIdx - 1)} corridas, garantido ${InDriveWallet.brl(p.guarantee)}, " +
            "ganho ${InDriveWallet.brl(p.earned)} $COMPLETA_NOTE_END"

    private const val COMPLETA_NOTE = "Campanha 99 · Completa:"
    private const val COMPLETA_NOTE_END = "(estimado; confira o valor na 99)"

    // ------------------------------------------------------------------ bônus creditado no dia seguinte

    fun startOfDay(ms: Long): Long = java.util.Calendar.getInstance().apply {
        timeInMillis = ms
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val campaignNoteRe = Regex("""completa|multiplica|campanha|fase\s*\d""", RegexOption.IGNORE_CASE)

    /** Bônus de campanha da 99 (card automático da campanha ou lançado à mão com "completa", "fase N"… na nota). */
    private fun isCampaignBonus(o: JSONObject) = o.optString("entryType") == "bonus" && o.optString("source", "").equals("99", ignoreCase = true) &&
        !o.optBoolean("autoRewards", false) && (o.has("campaign99Completa") || o.has("campaign99Phase") || campaignNoteRe.containsMatchIn(o.optString("note", "")))

    /** O motorista mudou o valor do card (ou o lançou à mão): o valor dele fica. */
    private fun priceByHand(o: JSONObject): Boolean {
        val auto = o.optDouble("campaign99Auto", Double.NaN)
        return auto.isNaN() || kotlin.math.abs(o.optDouble("price", 0.0) - auto) >= 0.005
    }

    /** A 99 pagou [value] deste bônus no dia [paidDay]: o card, que é do dia da conquista, fica com o valor pago, e não é mais estimado. */
    fun markPaid(o: JSONObject, value: Double, paidDay: Long) {
        val byHand = priceByHand(o)
        o.put("campaign99Paid", value).put("campaign99PaidDay", paidDay)
        if (byHand) return
        o.put("price", value).put("campaign99Auto", value)
        val when_ = SimpleDateFormat("dd/MM", Locale.US).format(Date(paidDay))
        val note = o.optString("note", "")
        if (note.endsWith(COMPLETA_NOTE_END)) o.put("note", note.removeSuffix(COMPLETA_NOTE_END) + "(pago pela 99 em $when_)")
    }

    /**
     * Bônus de campanha conquistado em dia anterior que a 99 credita no dia [dayStart] ("Quanto aos bônus que foram conquistados
     * ontem, eles entram nos ganhos de ontem", 21/12): as recompensas do dia ([rewards], central de ganhos) trazem o valor, e ele
     * é do card do dia da conquista. Retorna quanto das recompensas de hoje é de dias anteriores e os cards que mudaram.
     * [today]: bônus já lançados no próprio dia; [auto]: card automático de recompensas do dia, se já existe.
     */
    fun creditLate(arr: JSONArray, dayStart: Long, rewards: Double, today: Double, auto: Double): Pair<Double, List<JSONObject>> {
        val mine = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { isCampaignBonus(it) && it.optLong("time") < dayStart }
        var late = mine.filter { it.optLong("campaign99PaidDay", 0L) == dayStart }.sumOf { it.optDouble("campaign99Paid", 0.0) }
        val changed = ArrayList<JSONObject>()
        for (back in 1..3) {
            val from = startOfDay(dayStart - back * 24 * 3600_000L + 12 * 3600_000L)
            val group = mine.filter { startOfDay(it.optLong("time")) == from && it.optLong("campaign99PaidDay", 0L) == 0L }
            if (group.isEmpty()) continue
            val estimate = group.sumOf { it.optDouble("price", 0.0) }
            val rest = rewards - late - today
            val value = listOf(rest, rest - auto).filter { it > 0.005 }.minByOrNull { kotlin.math.abs(it - estimate) } ?: continue
            if (kotlin.math.abs(value - estimate) > maxOf(15.0, 0.35 * estimate)) continue
            val paid = Math.round(value * 100) / 100.0
            // Vários cards (as fases da Multiplica): a diferença para a estimativa fica no último
            val others = group.dropLast(1)
            others.forEach { markPaid(it, it.optDouble("price", 0.0), dayStart) }
            markPaid(group.last(), Math.round((paid - others.sumOf { it.optDouble("price", 0.0) }) * 100) / 100.0, dayStart)
            changed += group
            late += paid
        }
        return Math.round(late * 100) / 100.0 to changed
    }

    /** Card de campanha de dia anterior, ainda não marcado como pago, cujo valor estimado combina com o que a 99 pagou ([value]). */
    fun lateBonus(cards: List<JSONObject>, value: Double): JSONObject? =
        cards.filter { isCampaignBonus(it) && it.optLong("campaign99PaidDay", 0L) == 0L && !priceByHand(it) }
            .filter { kotlin.math.abs(it.optDouble("price", 0.0) - value) <= maxOf(15.0, 0.35 * it.optDouble("price", 0.0)) }
            .minByOrNull { kotlin.math.abs(it.optDouble("price", 0.0) - value) }

    private fun applyCompletaCard(c: Config, arr: JSONArray, now: Long, me: String, newCard: (Long, Double, String) -> JSONObject): List<JSONObject> {
        if (!windowOver(c, now)) return emptyList()
        val p = completaProgress(c, arr, now)
        val cards = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter { sameDay99Bonus(it, c) }
        val auto = cards.firstOrNull { it.has("campaign99Completa") }
        if (auto != null && auto.has("campaign99Paid")) return emptyList()
        if (auto != null) {
            val was = auto.optDouble("campaign99Auto", Double.NaN)
            // Só o card que o motorista não editou; valor, faixa e nota acompanham a estimativa (20/12: o valor foi
            // recalculado e a nota continuou dizendo "11 corridas, ganho R$ 170,38")
            if (!was.isNaN() && kotlin.math.abs(auto.optDouble("price", 0.0) - was) < 0.005 && p.phaseIdx > 0 && p.bonus > 0.0) {
                var changed = false
                if (kotlin.math.abs(p.bonus - was) >= 0.01) {
                    auto.put("price", p.bonus).put("campaign99Auto", p.bonus)
                    changed = true
                }
                val note = completaNote(c, p)
                val current = auto.optString("note", "")
                if (current != note && current.startsWith(COMPLETA_NOTE) && current.endsWith(COMPLETA_NOTE_END)) {
                    auto.put("note", note).put("campaign99Completa", p.phaseIdx - 1)
                    changed = true
                }
                if (changed) return listOf(auto)
            }
            return emptyList()
        }
        if (p.phaseIdx == 0 || p.bonus <= 0.0 || !p.eligible) return emptyList()
        if (cards.any { Regex("""completa""", RegexOption.IGNORE_CASE).containsMatchIn(it.optString("note", "")) }) return emptyList()
        val last = rides(c, arr, now).concluded.lastOrNull() ?: return emptyList()
        val origin = last.optString("origin", "")
        if (origin.isNotBlank() && origin != me) return emptyList()
        val time = last.optLong("tripEndedAt") + 1000L
        val card = newCard(time, p.bonus, completaNote(c, p))
        card.put("campaign99Completa", p.phaseIdx - 1).put("campaign99Auto", p.bonus).put("origin", me)
        var at = arr.length()
        for (i in 0 until arr.length()) if ((arr.optJSONObject(i)?.optLong("time") ?: 0L) < time) { at = i; break }
        for (i in arr.length() downTo at + 1) arr.put(i, arr.get(i - 1))
        arr.put(at, card)
        return listOf(card)
    }

    private fun pctText(v: Double): String = if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(v).replace('.', ',')
}
