package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

/**
 * Carteira do inDrive (saldo pré-pago): a cada corrida concluída a plataforma desconta a taxa de serviço da carteira;
 * com saldo negativo, o inDrive não deixa pegar outra corrida até a recarga.
 *
 * Guardada como JSON `{"base": 5.0, "baseAt": ms, "recharges": [{"id": ms, "amount": 20.0}], "bonusBase": 0.0, "bonusAt": 0}`:
 * - `base`/`baseAt`: o saldo que o motorista informou e quando (a correção mais recente vale);
 * - `recharges`: recargas lançadas depois. Antes de `baseAt` já estão dentro do saldo informado e não contam de novo.
 *   Com `"bonus": true` é crédito de BÔNUS (ex.: o da campanha), que vai para o bônus e não para a carteira;
 * - `bonusBase`/`bonusAt`: o bônus que o motorista informou e quando (a correção mais recente vale).
 *
 * Bônus (14/12): é separado da carteira e só paga taxa. Enquanto há bônus, a taxa de cada corrida sai dele, a carteira
 * não muda e o motorista fica com o valor inteiro da corrida (ex.: corrida de R$ 49 com bônus de R$ 41: o bônus fica
 * R$ 34,72 e o ganho é R$ 49). Taxa maior que o bônus que resta: ele paga o que tem e o resto sai da carteira.
 *
 * Saldo = base + recargas depois de baseAt − a parte da taxa que o bônus não pagou, das corridas do inDrive concluídas
 * depois de baseAt e das aceitas e ainda abertas (a taxa sai no aceite, para o motorista já ver como fica; cancelou,
 * ela volta). As taxas são pagas na ordem em que as corridas terminam ([ledger]).
 * A junção entre os aparelhos não depende de relógio: recargas somam por id e o saldo-base mais recente vence.
 */
object InDriveWallet {
    private const val IN_PROGRESS_MAX_MS = 3 * 3600_000L
    private const val CENT = 0.005

    fun empty(): JSONObject = JSONObject().put("base", 0.0).put("baseAt", 0L).put("recharges", JSONArray())

    fun parse(raw: String?): JSONObject = try {
        if (raw.isNullOrBlank()) empty() else JSONObject(raw).also {
            if (!it.has("recharges")) it.put("recharges", JSONArray())
        }
    } catch (_: Exception) { empty() }

    /** Configurada = o motorista já informou o saldo uma vez. Sem isso, nada aparece (nem aviso, nem linha). */
    fun configured(w: JSONObject): Boolean = w.optLong("baseAt", 0L) > 0L

    fun withBase(w: JSONObject, amount: Double, at: Long): JSONObject =
        JSONObject(w.toString()).put("base", amount).put("baseAt", at)

    /** Recarga na carteira ou, com [bonus], crédito de bônus (ex.: o da campanha). */
    fun withRecharge(w: JSONObject, amount: Double, at: Long, bonus: Boolean = false): JSONObject {
        val out = JSONObject(w.toString())
        val arr = out.optJSONArray("recharges") ?: JSONArray().also { out.put("recharges", it) }
        arr.put(JSONObject().put("id", at).put("amount", amount).apply { if (bonus) put("bonus", true) })
        return out
    }

    /** O motorista informa o bônus que o inDrive mostra agora (correção; zero = acabou). */
    fun withBonus(w: JSONObject, amount: Double, at: Long): JSONObject =
        JSONObject(w.toString()).put("bonusBase", amount.coerceAtLeast(0.0)).put("bonusAt", at)

    private fun isBonus(r: JSONObject) = r.optBoolean("bonus", false)

    /**
     * Bônus de campanha que entrou como recarga (até a v1.5.118): o crédito da campanha tem id no início do dia em
     * ponto ([isCampaignId]), o que uma recarga digitada nunca tem. Marca essas recargas como bônus; null se não há o
     * que mudar.
     */
    fun markCampaignCredits(w: JSONObject, isCampaignId: (Long) -> Boolean): JSONObject? {
        val out = JSONObject(w.toString())
        val arr = out.optJSONArray("recharges") ?: return null
        var changed = false
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            if (!isBonus(r) && isCampaignId(r.optLong("id"))) { r.put("bonus", true); changed = true }
        }
        return if (changed) out else null
    }

    /**
     * Junta a carteira de outro aparelho: saldo-base e bônus informados mais recentes vencem; recargas somam por id
     * (sem repetir), e a que for bônus em um dos aparelhos fica bônus nos dois.
     */
    fun merge(local: JSONObject, incoming: JSONObject): JSONObject {
        val out = JSONObject(local.toString())
        if (incoming.optLong("baseAt", 0L) > local.optLong("baseAt", 0L)) {
            out.put("base", incoming.optDouble("base", 0.0)).put("baseAt", incoming.optLong("baseAt", 0L))
        }
        if (incoming.optLong("bonusAt", 0L) > local.optLong("bonusAt", 0L)) {
            out.put("bonusBase", incoming.optDouble("bonusBase", 0.0)).put("bonusAt", incoming.optLong("bonusAt", 0L))
        }
        val arr = out.optJSONArray("recharges") ?: JSONArray().also { out.put("recharges", it) }
        val have = HashMap<Long, JSONObject>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { have[it.optLong("id")] = it }
        val inc = incoming.optJSONArray("recharges") ?: JSONArray()
        for (i in 0 until inc.length()) {
            val r = inc.optJSONObject(i) ?: continue
            val mine = have[r.optLong("id")]
            if (mine == null) { arr.put(r); have[r.optLong("id")] = r }
            else if (isBonus(r) && !isBonus(mine)) mine.put("bonus", true)
        }
        return out
    }

    private fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L

    private fun isInDrive(o: JSONObject) =
        o.optString("source").equals("inDrive", true) && o.optString("entryType", "offer") != "bonus"

    /** Taxa de serviço da corrida em R$: a do card (ex.: 1%) ou a padrão das Configurações. */
    fun fee(o: JSONObject, defaultPct: Double): Double {
        val pct = if (o.has("feePct") && !o.isNull("feePct")) o.optDouble("feePct", defaultPct) else defaultPct
        return o.optDouble("price", 0.0) * pct.coerceIn(0.0, 50.0) / 100.0
    }

    /** Concluída = aceita, com fim e sem cancelamento (com início, ou lançada pelo motorista). */
    private fun completed(o: JSONObject) =
        o.optBoolean("accepted", false) && t(o, "tripEndedAt") > 0L && t(o, "canceledAt") == 0L &&
            (t(o, "tripStartedAt") > 0L || o.optBoolean("manual", false) || o.optString("acceptedVia") == "print")

    private fun acceptedAt(o: JSONObject) = t(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time", 0L)

    /**
     * Aberta = aceita (e não descartada como contraproposta que não veio), sem fim e sem cancelamento, aceita há até 3 h
     * (card esquecido sem fim não pesa para sempre).
     */
    private fun open(o: JSONObject, now: Long) =
        o.optBoolean("accepted", false) && t(o, "bidNotTakenAt") == 0L &&
            t(o, "tripEndedAt") == 0L && t(o, "canceledAt") == 0L &&
            acceptedAt(o).let { it > 0L && now - it in 0 until IN_PROGRESS_MAX_MS }

    private fun confirmed(o: JSONObject) = t(o, "arrivedAt") > 0L || t(o, "tripStartedAt") > 0L

    /**
     * Corridas com taxa reservada no aceite: as do inDrive abertas. Das que ainda não tiveram chegada nem embarque, só
     * a aceita por último conta (contrapropostas enviadas uma atrás da outra não descontam todas juntas).
     */
    private fun reservedRides(history: JSONArray, now: Long): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        var pending: JSONObject? = null
        for (i in 0 until history.length()) {
            val o = history.optJSONObject(i) ?: continue
            if (!isInDrive(o) || !open(o, now)) continue
            if (confirmed(o)) out.add(o)
            else if (pending == null || acceptedAt(o) > acceptedAt(pending)) pending = o
        }
        pending?.let { out.add(it) }
        return out.sortedBy { acceptedAt(it) }
    }

    /** Taxas reservadas no aceite (ver [reservedRides]), venham do bônus ou da carteira. */
    fun reservedFees(history: JSONArray, defaultPct: Double, now: Long): Double =
        round2(reservedRides(history, now).sumOf { fee(it, defaultPct) })

    /**
     * Situação da carteira: [balance] = saldo agora (já sem as taxas reservadas que o bônus não cobre); [bonus] = bônus
     * que resta (já sem as reservadas que ele cobre); [reserved] = taxas reservadas, das quais [reservedFromBonus] sai
     * do bônus; [paidByBonus] = quanto da taxa de cada corrida ("time" do card) o bônus pagou.
     */
    data class Ledger(
        val balance: Double,
        val bonus: Double,
        val reserved: Double,
        val reservedFromBonus: Double,
        val paidByBonus: Map<Long, Double>,
    )

    /**
     * Linha do tempo da carteira: créditos (recargas e bônus), correções informadas e taxas das corridas concluídas,
     * na ordem; cada taxa sai primeiro do bônus e o resto da carteira. No mesmo instante, a correção vem por último
     * (o valor informado já inclui o que aconteceu até ali). Depois, as taxas das corridas abertas ([reservedRides]).
     */
    fun ledger(w: JSONObject, history: JSONArray, defaultPct: Double, now: Long = System.currentTimeMillis()): Ledger {
        // tipo: 0 = recarga, 1 = bônus creditado, 2 = taxa, 3 = correção do bônus, 4 = correção do saldo
        data class Ev(val at: Long, val kind: Int, val amount: Double, val card: Long = 0L)
        val evs = ArrayList<Ev>()
        val rs = w.optJSONArray("recharges") ?: JSONArray()
        for (i in 0 until rs.length()) {
            val r = rs.optJSONObject(i) ?: continue
            evs.add(Ev(r.optLong("id"), if (isBonus(r)) 1 else 0, r.optDouble("amount", 0.0)))
        }
        for (i in 0 until history.length()) {
            val o = history.optJSONObject(i) ?: continue
            if (isInDrive(o) && completed(o)) evs.add(Ev(t(o, "tripEndedAt"), 2, fee(o, defaultPct), o.optLong("time")))
        }
        val bonusAt = w.optLong("bonusAt", 0L)
        if (bonusAt > 0L) evs.add(Ev(bonusAt, 3, w.optDouble("bonusBase", 0.0)))
        val baseAt = w.optLong("baseAt", 0L)
        if (baseAt > 0L) evs.add(Ev(baseAt, 4, w.optDouble("base", 0.0)))
        evs.sortWith(compareBy({ it.at }, { it.kind }))

        var wallet = if (baseAt > 0L) 0.0 else w.optDouble("base", 0.0)
        var bonus = 0.0
        val paid = HashMap<Long, Double>()
        fun pay(fee: Double, card: Long): Double {
            val fromBonus = if (bonus > CENT) minOf(bonus, fee) else 0.0
            bonus -= fromBonus
            wallet -= fee - fromBonus
            if (fromBonus > CENT) paid[card] = round2(fromBonus)
            return fromBonus
        }
        for (e in evs) when (e.kind) {
            0 -> wallet += e.amount
            1 -> bonus += e.amount
            2 -> pay(e.amount, e.card)
            3 -> bonus = e.amount.coerceAtLeast(0.0)
            4 -> wallet = e.amount
        }
        var reserved = 0.0
        var reservedFromBonus = 0.0
        for (o in reservedRides(history, now)) {
            val f = fee(o, defaultPct)
            reserved += f
            reservedFromBonus += pay(f, o.optLong("time"))
        }
        return Ledger(round2(wallet), round2(bonus.coerceAtLeast(0.0)), round2(reserved), round2(reservedFromBonus), paid)
    }

    /**
     * Saldo agora: base + recargas − a parte que o bônus não pagou das taxas das corridas do inDrive concluídas depois
     * do saldo informado e das aceitas e abertas (essas valem mesmo se aceitas antes do saldo informado: o inDrive só
     * desconta no fim). Ver [ledger].
     */
    fun balance(w: JSONObject, history: JSONArray, defaultPct: Double, now: Long = System.currentTimeMillis()): Double =
        ledger(w, history, defaultPct, now).balance

    /** Saldo depois de mais uma corrida de taxa [extraFee] (a oferta na tela): o bônus que resta paga primeiro. */
    fun projected(w: JSONObject, history: JSONArray, defaultPct: Double, now: Long, extraFee: Double = 0.0): Double {
        val l = ledger(w, history, defaultPct, now)
        return round2(l.balance - (extraFee - minOf(l.bonus, extraFee.coerceAtLeast(0.0))))
    }

    private fun round2(v: Double) = round(v * 100.0) / 100.0

    /** Valor digitado: "20", "7,81", "1.250,00" ou "7.81". Zero, negativo ou inválido = null. */
    fun parseAmount(raw: String?): Double? {
        val t = raw?.trim()?.removePrefix("R$")?.trim() ?: return null
        val n = if (t.contains(',')) t.replace(".", "").replace(',', '.') else t
        return n.toDoubleOrNull()?.takeIf { it > 0.0 }
    }

    fun brl(v: Double): String {
        val s = "%.2f".format(java.util.Locale("pt", "BR"), kotlin.math.abs(v))
        return (if (v < 0) "−R$ " else "R$ ") + s
    }
}
