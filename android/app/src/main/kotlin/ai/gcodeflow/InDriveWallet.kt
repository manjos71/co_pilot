package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.round

/**
 * Carteira do inDrive (saldo pré-pago): a cada corrida concluída a plataforma desconta a taxa de serviço da carteira;
 * com saldo negativo, o inDrive não deixa pegar outra corrida até a recarga.
 *
 * Guardada como JSON `{"base": 5.0, "baseAt": ms, "recharges": [{"id": ms, "amount": 20.0}]}`:
 * - `base`/`baseAt`: o saldo que o motorista informou e quando (a correção mais recente vale);
 * - `recharges`: recargas lançadas depois. Antes de `baseAt` já estão dentro do saldo informado e não contam de novo.
 *
 * Saldo = base + recargas depois de baseAt − taxas das corridas do inDrive concluídas depois de baseAt − taxas das
 * corridas aceitas e ainda abertas (a taxa sai no aceite, para o motorista já ver como fica; cancelou, ela volta).
 * A junção entre os aparelhos não depende de relógio: recargas somam por id e o saldo-base mais recente vence.
 */
object InDriveWallet {
    private const val IN_PROGRESS_MAX_MS = 3 * 3600_000L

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

    fun withRecharge(w: JSONObject, amount: Double, at: Long): JSONObject {
        val out = JSONObject(w.toString())
        val arr = out.optJSONArray("recharges") ?: JSONArray().also { out.put("recharges", it) }
        arr.put(JSONObject().put("id", at).put("amount", amount))
        return out
    }

    /** Junta a carteira de outro aparelho: saldo-base mais recente vence; recargas somam por id (sem repetir). */
    fun merge(local: JSONObject, incoming: JSONObject): JSONObject {
        val out = JSONObject(local.toString())
        if (incoming.optLong("baseAt", 0L) > local.optLong("baseAt", 0L)) {
            out.put("base", incoming.optDouble("base", 0.0)).put("baseAt", incoming.optLong("baseAt", 0L))
        }
        val arr = out.optJSONArray("recharges") ?: JSONArray().also { out.put("recharges", it) }
        val have = (0 until arr.length()).map { arr.getJSONObject(it).optLong("id") }.toMutableSet()
        val inc = incoming.optJSONArray("recharges") ?: JSONArray()
        for (i in 0 until inc.length()) {
            val r = inc.optJSONObject(i) ?: continue
            if (have.add(r.optLong("id"))) arr.put(r)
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
     * Taxas reservadas no aceite: corridas do inDrive abertas. Das que ainda não tiveram chegada nem embarque, só a
     * aceita por último conta (contrapropostas enviadas uma atrás da outra não descontam todas juntas).
     */
    fun reservedFees(history: JSONArray, defaultPct: Double, now: Long): Double {
        var f = 0.0
        var pending: JSONObject? = null
        for (i in 0 until history.length()) {
            val o = history.optJSONObject(i) ?: continue
            if (!isInDrive(o) || !open(o, now)) continue
            if (confirmed(o)) f += fee(o, defaultPct)
            else if (pending == null || acceptedAt(o) > acceptedAt(pending)) pending = o
        }
        pending?.let { f += fee(it, defaultPct) }
        return round2(f)
    }

    /**
     * Saldo agora: base + recargas − taxas das corridas do inDrive concluídas depois do saldo informado − taxas das
     * corridas aceitas e abertas ([reservedFees], valem mesmo se aceitas antes do saldo informado: o inDrive só desconta
     * no fim).
     */
    fun balance(w: JSONObject, history: JSONArray, defaultPct: Double, now: Long = System.currentTimeMillis()): Double {
        val baseAt = w.optLong("baseAt", 0L)
        var b = w.optDouble("base", 0.0)
        val rs = w.optJSONArray("recharges") ?: JSONArray()
        for (i in 0 until rs.length()) {
            val r = rs.optJSONObject(i) ?: continue
            if (r.optLong("id") > baseAt) b += r.optDouble("amount", 0.0)
        }
        for (i in 0 until history.length()) {
            val o = history.optJSONObject(i) ?: continue
            if (isInDrive(o) && completed(o) && t(o, "tripEndedAt") > baseAt) b -= fee(o, defaultPct)
        }
        return round2(b - reservedFees(history, defaultPct, now))
    }

    /** Saldo agora e mais uma corrida de taxa [extraFee] (a oferta na tela). */
    fun projected(w: JSONObject, history: JSONArray, defaultPct: Double, now: Long, extraFee: Double = 0.0): Double =
        round2(balance(w, history, defaultPct, now) - extraFee)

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
