package ai.gcodeflow

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Aparelhos pareados (modo de trabalho, ver [DeviceRole]): quem envia é o aparelho com [DeviceRole.Role.sendsRides].
 *
 * TABLET: ao aceitar uma corrida, envia ao celular a plataforma, o valor e os endereços (embarque, paradas,
 * destino) e mostra "Endereços enviados". Se a corrida for cancelada, manda apagar.
 *
 * CELULAR: guarda as corridas numa fila ([RideBuffer]) e abre o [RidePopupActivity], com um botão por endereço
 * para mandar ao GPS (aparece na multimídia pelo Android Auto).
 */
object RideRelay {
    private const val TAG = "RideRelay"
    private val main = Handler(Looper.getMainLooper())

    private val cepRe = Regex("""\b\d{5}-?\d{3}\b""")
    private val houseNumberRe = Regex("""(?:^|[\s,])(?:n[º°o]?\.?\s*)?\d{1,5}[A-Za-z]?(?=$|[\s,()\-–])""", RegexOption.IGNORE_CASE)

    /** O endereço já tem número de casa/prédio? (CEP não conta) */
    fun hasNumber(address: String): Boolean = houseNumberRe.containsMatchIn(cepRe.replace(address, " "))

    /**
     * Endereço + número/complemento digitado no popup: entra logo depois do nome da rua (1º trecho).
     * "Rua Laranjal, Bela Vista, Guarulhos" + "45" → "Rua Laranjal, 45, Bela Vista, Guarulhos".
     */
    fun withNumber(address: String, extra: String?): String {
        val e = extra?.trim().orEmpty()
        if (e.isEmpty()) return address
        val cut = address.indexOfFirst { it == ',' || it == '(' }.let { i ->
            val dash = address.indexOf(" - ")
            listOf(i, dash).filter { it > 0 }.minOrNull() ?: -1
        }
        return if (cut < 0) "$address, $e" else "${address.substring(0, cut).trimEnd()}, $e${if (address[cut] == ',') "" else " "}${address.substring(cut).let { if (it.startsWith(",")) it else it }}"
            .replace(Regex(""",\s*,"""), ",")
    }

    /** Monta a lista de endereços na ordem: embarque, paradas…, destino. */
    fun addressesOf(item: Map<String, Any?>): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        (item["pickupAddress"] as? String)?.takeIf { it.isNotBlank() }?.let { out.add("EMBARQUE" to it) }
        @Suppress("UNCHECKED_CAST")
        val stops = (item["stopAddresses"] as? List<Any?>)?.map { (it as? String) ?: "" }?.toMutableList() ?: mutableListOf()
        // Uber/99: o card só diz quantas paradas há — reserva as vagas; o endereço chega durante a corrida
        val count = (item["stopCount"] as? Number)?.toInt() ?: 0
        while (stops.size < count) stops.add("")
        stops.forEach { out.add("PARADA" to it.trim()) }
        (item["dropoffAddress"] as? String)?.takeIf { it.isNotBlank() }?.let { out.add("DESTINO" to it) }
        return out
    }

    // ------------------------------------------------------------------ tablet

    /** Envia a corrida aceita ao celular (fora da main thread). [item] = card do histórico. */
    fun sendRide(context: Context, item: Map<String, Any?>) {
        val app = context.applicationContext
        val id = (item["time"] as? Long) ?: return
        val source = item["source"] as? String ?: "?"
        val addrs = addressesOf(item)
        if (addrs.none { it.second.isNotBlank() }) {
            DiagLog.log("CORRIDA-LINK", "$source aceita sem endereços: nada enviado ao celular")
            toast(app, "Corrida $source aceita, mas sem endereços para enviar")
            return
        }
        val req = JSONObject()
            .put("cmd", "ride")
            .put("id", id)
            .put("source", source)
            .put("price", (item["price"] as? Number)?.toDouble() ?: 0.0)
            .put("addresses", JSONArray().apply {
                addrs.forEach { (label, text) -> put(JSONObject().put("label", label).put("text", text)) }
            })
        sender.execute {
            val r = requestWithRetry(app, req)
            DiagLog.log("CORRIDA-LINK", "$source R$ ${item["price"]}: ${addrs.size} endereço(s) → ${r.message}")
            toast(app, if (r.success) "📲 Endereços enviados ao ${r.device ?: "celular"} ($source)" else "Endereços NÃO enviados: ${r.message}")
        }
    }

    /**
     * Envios ao celular em FILA (um por vez) e com 1 nova tentativa: a ligação atende um pedido por vez — em 22/11,
     * 19 de 70 envios falharam quando saíram vários em sequência (ex.: 12:38, 6 de uma vez).
     */
    private val sender = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun requestWithRetry(app: Context, req: JSONObject): LinkManager.Result {
        val r = LinkManager.request(app, req)
        if (r.success) return r
        try { Thread.sleep(3_000L) } catch (_: InterruptedException) {}
        return LinkManager.request(app, req)
    }

    /** Botão flutuante do tablet: um endereço lido na janela da plataforma vai ao popup do GPS do celular. */
    fun sendAddress(context: Context, source: String, label: String, text: String, onDone: (Boolean, String) -> Unit = { _, _ -> }) {
        val app = context.applicationContext
        val req = JSONObject()
            .put("cmd", "ride").put("id", System.currentTimeMillis()).put("source", source).put("price", 0.0)
            .put("addresses", JSONArray().put(JSONObject().put("label", label).put("text", text)))
            // Botão GPS: completa o endereço da corrida que já está no popup (não cria corrida de R$ 0,00 na fila)
            .put("fill", true)
        sender.execute {
            val r = requestWithRetry(app, req)
            DiagLog.log("BOTAO-GPS", "$source $label \"$text\" → ${r.message}")
            onDone(r.success, r.message)
        }
    }

    /** Corrida cancelada: o celular apaga os endereços dela. */
    fun cancelRide(context: Context, id: Long, source: String?) {
        val app = context.applicationContext
        sender.execute {
            val r = requestWithRetry(app, JSONObject().put("cmd", "ride_cancel").put("id", id))
            DiagLog.log("CORRIDA-LINK", "cancelada ${source ?: ""} ($id) → ${r.message}")
        }
    }

    private fun toast(context: Context, msg: String) {
        main.post { Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
    }

    // ------------------------------------------------------------------ celular

    /** Pedido recebido do tablet. Retorna true se tratou. */
    fun handlePeerCommand(context: Context, req: JSONObject): Boolean {
        val app = context.applicationContext
        return when (req.optString("cmd")) {
            "ride" -> {
                val added = RideBuffer.add(app, req)
                if (req.optBoolean("fill", false)) {
                    DiagLog.log("CORRIDA-LINK", "botão GPS: ${req.optJSONArray("addresses")?.optJSONObject(0)?.optString("label")} " +
                        "da ${req.optString("source")} completado na corrida do popup (${if (added) "na tela" else "na fila"})")
                } else DiagLog.log("CORRIDA-LINK", "recebida ${req.optString("source")} R$ ${req.optDouble("price")} " +
                    "(${req.optJSONArray("addresses")?.length() ?: 0} endereços) ${if (added) "na tela" else "na fila"}")
                showPopup(app)
                true
            }
            "ride_cancel" -> {
                val removed = RideBuffer.remove(app, req.optLong("id"))
                DiagLog.log("CORRIDA-LINK", "cancelamento recebido: ${if (removed) "endereços apagados" else "corrida não estava na fila"}")
                if (RideBuffer.isEmpty(app)) cancelNotification(app)
                RideBubble.refresh(app, popupVisible = false)
                true
            }
            else -> false
        }
    }

    private const val CHANNEL = "copilot_ride_addresses"
    private const val NOTIF_ID = 4711

    /** Abre o popup e deixa uma notificação para reabrir (caso o Android bloqueie a abertura em 2º plano). */
    private fun showPopup(context: Context) {
        val intent = Intent(context, RidePopupActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Popup de endereços não abriu: ${e.message}")
        }
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Endereços da corrida (tablet)", NotificationManager.IMPORTANCE_HIGH))
            }
            val cur = RideBuffer.current(context)
            val pi = PendingIntent.getActivity(context, NOTIF_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val n = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_map)
                .setContentTitle("Endereços da corrida ${cur?.optString("source") ?: ""}")
                .setContentText("Toque para enviar ao GPS · ${RideBuffer.size(context)} corrida(s)")
                .setContentIntent(pi)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(NOTIF_ID, n)
        } catch (e: Exception) {
            Log.w(TAG, "Notificação de endereços falhou: ${e.message}")
        }
    }

    fun cancelNotification(context: Context) {
        try {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
        } catch (_: Exception) {}
    }
}

/**
 * Fila de corridas no celular (guardada em disco). Cada corrida: id, source, price, addresses[{label,text}],
 * sent[bool]. "current" é a corrida exibida no popup: a próxima da fila só entra depois que todos os
 * endereços da atual foram enviados ao GPS (o motorista pode enviá-los em qualquer ordem).
 */
object RideBuffer {
    private const val PREF = "ride_buffer"
    private const val MAX_RIDES = 8
    private const val MAX_AGE_MS = 8 * 3600_000L

    @Volatile var listener: (() -> Unit)? = null

    private fun prefs(c: Context) = c.getSharedPreferences("copilot", Context.MODE_PRIVATE)

    private fun load(c: Context): JSONObject = try {
        JSONObject(prefs(c).getString(PREF, null) ?: "{}")
    } catch (_: Exception) { JSONObject() }

    private fun save(c: Context, o: JSONObject) {
        prefs(c).edit().putString(PREF, o.toString()).apply()
        listener?.let { l -> Handler(Looper.getMainLooper()).post { l() } }
    }

    private fun rides(o: JSONObject): JSONArray = o.optJSONArray("rides") ?: JSONArray().also { o.put("rides", it) }

    private fun allSent(r: JSONObject): Boolean {
        val s = r.optJSONArray("sent") ?: return false
        val n = r.optJSONArray("addresses")?.length() ?: 0
        return n > 0 && (0 until n).all { s.optBoolean(it, false) }
    }

    private fun prune(o: JSONObject) {
        val arr = rides(o)
        val now = System.currentTimeMillis()
        val keep = JSONArray()
        var cur = o.optInt("current", 0)
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            if (now - r.optLong("receivedAt", now) > MAX_AGE_MS) { if (i < cur) cur--; continue }
            keep.put(r)
        }
        while (keep.length() > MAX_RIDES) { keep.remove(0); cur-- }
        o.put("rides", keep).put("current", cur.coerceIn(0, maxOf(0, keep.length() - 1)))
    }

    /**
     * Botão GPS do tablet ("fill"): o endereço lido entra na corrida da mesma plataforma que está no popup (ou na mais
     * recente dela na fila) — substitui o endereço de mesmo rótulo (DESTINO) ou é acrescentado, e volta a "não enviado".
     * Antes cada toque virava uma corrida de R$ 0,00 na fila ("Corrida 1 de 3"). Retorna null se não há corrida da
     * plataforma (aí entra como item novo).
     */
    internal fun fillExisting(o: JSONObject, req: JSONObject): Boolean? {
        val arr = rides(o)
        if (arr.length() == 0) return null
        val src = req.optString("source")
        val cur = o.optInt("current", 0).coerceIn(0, arr.length() - 1)
        val idx = if (arr.getJSONObject(cur).optString("source").equals(src, true)) cur
        else (arr.length() - 1 downTo 0).firstOrNull { arr.getJSONObject(it).optString("source").equals(src, true) } ?: return null
        val r = arr.getJSONObject(idx)
        val incoming = req.optJSONArray("addresses")?.optJSONObject(0) ?: return null
        val label = incoming.optString("label")
        val addrs = r.optJSONArray("addresses") ?: JSONArray().also { r.put("addresses", it) }
        val sent = r.optJSONArray("sent") ?: JSONArray().also { r.put("sent", it) }
        val at = (addrs.length() - 1 downTo 0).firstOrNull { addrs.getJSONObject(it).optString("label").equals(label, true) }
        if (at != null) {
            addrs.put(at, JSONObject().put("label", label).put("text", incoming.optString("text")))
            sent.put(at, false)
        } else {
            addrs.put(JSONObject().put("label", label).put("text", incoming.optString("text")))
            sent.put(addrs.length() - 1, false)
        }
        return idx == o.optInt("current")
    }

    /** Adiciona (ou atualiza) a corrida. Retorna true se ela já aparece no popup; false se ficou na fila. */
    @Synchronized
    fun add(c: Context, req: JSONObject): Boolean {
        val o = load(c)
        prune(o)
        if (req.optBoolean("fill", false)) {
            fillExisting(o, req)?.let { shown -> save(c, o); return shown }
        }
        val arr = rides(o)
        val id = req.optLong("id")
        var addresses = req.optJSONArray("addresses") ?: JSONArray()
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val r = arr.getJSONObject(i)
            // Mesma corrida vinda 2x (o tablet registrou o aceite em 2 cards: mesma plataforma e valor, poucos
            // minutos): não duplica na fila — fica a versão com mais endereços
            val sameRide = r.optLong("id") == id || (
                r.optString("source").equals(req.optString("source"), ignoreCase = true) &&
                    kotlin.math.abs(r.optDouble("price", -1.0) - req.optDouble("price", -2.0)) < 0.5 &&
                    now - r.optLong("receivedAt", 0L) < 15 * 60_000L)
            if (!sameRide) continue
            val oldAddrCount = r.optJSONArray("addresses")?.length() ?: 0
            if (r.optLong("id") != id && addresses.length() < oldAddrCount) addresses = r.optJSONArray("addresses")!!
            r.put("id", id)
            // Mesma corrida reenviada (endereços atualizados): mantém o que já foi enviado ao GPS
            val oldSent = r.optJSONArray("sent")
            val oldAddr = r.optJSONArray("addresses")
            val sent = JSONArray()
            for (k in 0 until addresses.length()) {
                val t = addresses.getJSONObject(k).optString("text")
                val wasSent = (0 until (oldAddr?.length() ?: 0)).any { j ->
                    oldAddr!!.getJSONObject(j).optString("text") == t && oldSent?.optBoolean(j, false) == true
                }
                sent.put(wasSent)
            }
            r.put("addresses", addresses).put("sent", sent).put("price", req.optDouble("price"))
            save(c, o)
            return i == o.optInt("current")
        }
        val curIdx = o.optInt("current", 0)
        val wasEmpty = arr.length() == 0
        val curDone = !wasEmpty && allSent(arr.getJSONObject(curIdx.coerceIn(0, arr.length() - 1)))
        arr.put(JSONObject()
            .put("id", id)
            .put("source", req.optString("source"))
            .put("price", req.optDouble("price"))
            .put("addresses", addresses)
            .put("sent", JSONArray().apply { repeat(addresses.length()) { put(false) } })
            .put("receivedAt", System.currentTimeMillis()))
        val shown = wasEmpty || curDone
        if (shown) o.put("current", arr.length() - 1)
        prune(o)
        save(c, o)
        return shown
    }

    /** Corrida cancelada: apaga. */
    @Synchronized
    fun remove(c: Context, id: Long): Boolean {
        val o = load(c)
        val arr = rides(o)
        var cur = o.optInt("current", 0)
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).optLong("id") != id) continue
            arr.remove(i)
            if (i < cur || cur >= arr.length()) cur--
            o.put("current", cur.coerceIn(0, maxOf(0, arr.length() - 1)))
            save(c, o)
            return true
        }
        return false
    }

    /** Número/complemento digitado no popup para um endereço sem número (gravado sem redesenhar a tela). */
    @Synchronized
    fun setExtra(c: Context, rideIdx: Int, addrIdx: Int, text: String) {
        val o = load(c)
        val arr = rides(o)
        if (rideIdx !in 0 until arr.length()) return
        val addrs = arr.getJSONObject(rideIdx).optJSONArray("addresses") ?: return
        if (addrIdx !in 0 until addrs.length()) return
        addrs.getJSONObject(addrIdx).put("extra", text)
        prefs(c).edit().putString(PREF, o.toString()).apply() // sem avisar o listener: não perde o foco ao digitar
    }

    /** Endereço enviado ao GPS. Com todos os da corrida atual enviados, a próxima da fila passa a ser exibida. */
    @Synchronized
    fun markSent(c: Context, rideIdx: Int, addrIdx: Int) {
        val o = load(c)
        val arr = rides(o)
        if (rideIdx !in 0 until arr.length()) return
        val r = arr.getJSONObject(rideIdx)
        val sent = r.optJSONArray("sent") ?: JSONArray().also { r.put("sent", it) }
        sent.put(addrIdx, true)
        if (rideIdx == o.optInt("current") && allSent(r) && rideIdx + 1 < arr.length()) o.put("current", rideIdx + 1)
        save(c, o)
    }

    /** Navegação manual: -1 = corrida anterior, +1 = próxima. */
    @Synchronized
    fun move(c: Context, delta: Int) {
        val o = load(c)
        val n = rides(o).length()
        if (n == 0) return
        o.put("current", (o.optInt("current", 0) + delta).coerceIn(0, n - 1))
        save(c, o)
    }

    @Synchronized
    fun clear(c: Context) = save(c, JSONObject())

    /** (corridas, índice atual). */
    @Synchronized
    fun snapshot(c: Context): Pair<JSONArray, Int> {
        val o = load(c)
        prune(o)
        return rides(o) to o.optInt("current", 0)
    }

    fun current(c: Context): JSONObject? {
        val (arr, cur) = snapshot(c)
        return if (arr.length() == 0) null else arr.getJSONObject(cur.coerceIn(0, arr.length() - 1))
    }

    fun size(c: Context) = snapshot(c).first.length()
    fun isEmpty(c: Context) = size(c) == 0
}
