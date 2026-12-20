package ai.gcodeflow

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Hora de chegada da navegação, lida da notificação do Waze (e do Google Maps, quando é ele o GPS), para a corrida em
 * andamento do Início (pedido de 18/12): atrasado → o R$/h cai; adiantado → sobe. Vale neste aparelho e vai ao outro
 * (o Waze roda no celular; o Início pode estar no tablet). Fica só na memória: nada vai para o histórico.
 *
 * O formato do texto da notificação muda com a versão do app: [parse] aceita hora de chegada ("Chegada 15:42"),
 * minutos restantes ("25 min", "1 h 5 min") e o cronômetro regressivo; o texto cru do Waze vai ao diagnóstico ("NAV"),
 * no máximo 1 vez por minuto, para conferir com as corridas reais.
 */
object NavEta {
    const val WAZE = "com.waze"
    const val MAPS = "com.google.android.apps.maps"
    val PACKAGES = setOf(WAZE, MAPS)

    /** Lida há mais que isso: a navegação parou de atualizar (ou acabou sem avisar). */
    const val FRESH_MS = 3 * 60_000L

    /** Hora de chegada prevista ([etaAt]) lida em [at]; [how]: de onde saiu. [peer] = veio do outro aparelho. */
    data class Eta(
        val etaAt: Long,
        val at: Long,
        val pkg: String,
        val how: String,
        val remainingKm: Double? = null,
        val peer: Boolean = false,
    ) {
        val appName: String get() = if (pkg == MAPS) "Google Maps" else "Waze"

        fun toJson(): JSONObject = JSONObject().put("etaAt", etaAt).put("at", at).put("pkg", pkg).put("how", how)
            .apply { remainingKm?.let { put("km", it) } }

        fun toMap(): Map<String, Any?> = mapOf(
            "etaAt" to etaAt, "at" to at, "app" to appName, "how" to how, "km" to remainingKm, "peer" to peer,
        )
    }

    @Volatile private var local: Eta? = null
    @Volatile private var localKey: String? = null
    @Volatile private var peerEta: Eta? = null

    private val relay = Executors.newSingleThreadExecutor()
    @Volatile private var lastSentMinute = Long.MIN_VALUE
    @Volatile private var lastSentAt = 0L
    @Volatile private var sending = false
    private val lastLogAt = ConcurrentHashMap<String, Long>()

    // ------------------------------------------------------------------ leitura do texto

    private val ARRIVED = Regex("""(?i)voc[eê] chegou|chegou ao (seu )?destino|you(?:'ve| have) arrived""")
    private val CLOCK_LABEL = Regex(
        """(?i)\b(?:chegada|chegar[aá]?|previs[aã]o|eta|arrival|arrive)\D{0,15}?\b(\d{1,2})\s*(?::|h)\s*(\d{2})\s*(am|pm|a\.m\.|p\.m\.)?""")
    private val DUR_HM = Regex("""(?i)\b(\d{1,2})\s*h(?:ora)?s?\s*(?:e\s*)?(\d{1,2})\s*min""")
    private val DUR_H = Regex("""(?i)\b(\d{1,2})\s*h(?:ora)?s?\b(?!\s*\d)""")
    private val DUR_MIN = Regex("""(?i)\b(\d{1,3})\s*min""")
    private val KM = Regex("""(?i)\b(\d{1,4}(?:[.,]\d{1,2})?)\s*km\b""")
    private val CLOCK = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")

    /** "15:42" de hoje (ou de amanhã, perto da meia-noite) em ms. */
    fun clockMs(hour: Int, minute: Int, now: Long): Long? {
        if (hour !in 0..23 || minute !in 0..59) return null
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        var t = c.timeInMillis
        if (t < now - 10 * 60_000L) t += 24 * 3600_000L
        return t
    }

    /**
     * Hora de chegada no texto de uma notificação de navegação. Ordem: "Você chegou" → hora com rótulo ("Chegada
     * 15:42") → cronômetro regressivo ([whenMs]) → minutos restantes → hora solta (só em notificação fixa). Só vale
     * entre 2 min atrás e 4 h à frente. Pura.
     */
    fun parse(texts: List<String>, whenMs: Long, countDown: Boolean, ongoing: Boolean, now: Long, pkg: String = WAZE): Eta? {
        val joined = texts.map { it.replace(' ', ' ').replace(' ', ' ').trim() }
            .filter { it.isNotEmpty() }.joinToString(" · ")
        if (joined.isEmpty()) return null
        val km = KM.find(joined)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        fun ok(t: Long) = t >= now - 2 * 60_000L && t <= now + 4 * 3600_000L
        if (ARRIVED.containsMatchIn(joined)) return Eta(now, now, pkg, "chegou", 0.0)
        CLOCK_LABEL.find(joined)?.let { m ->
            var h = m.groupValues[1].toInt()
            val ap = m.groupValues[3].lowercase()
            if (ap.startsWith("p") && h in 1..11) h += 12
            if (ap.startsWith("a") && h == 12) h = 0
            clockMs(h, m.groupValues[2].toInt(), now)?.takeIf(::ok)?.let { return Eta(it, now, pkg, "hora", km) }
        }
        if (countDown && whenMs > now && ok(whenMs)) return Eta(whenMs, now, pkg, "cronômetro", km)
        val min = DUR_HM.find(joined)?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
            ?: DUR_H.find(joined)?.let { it.groupValues[1].toInt() * 60 }
            ?: DUR_MIN.find(joined)?.let { it.groupValues[1].toInt() }
        if (min != null && min in 0..600) return Eta(now + min * 60_000L, now, pkg, "minutos", km)
        if (ongoing) {
            CLOCK.findAll(joined).mapNotNull { clockMs(it.groupValues[1].toInt(), it.groupValues[2].toInt(), now) }
                .firstOrNull { it >= now && ok(it) }?.let { return Eta(it, now, pkg, "hora solta", km) }
        }
        return null
    }

    // ------------------------------------------------------------------ notificações ([NavEtaListener])

    /**
     * Notificação do Waze/Maps postada ou atualizada (a da navegação muda a cada segundo). Só a notificação fixa
     * (navegação) conta: alertas ("Alerta de Polícia na sua área") não têm hora de chegada.
     */
    fun onPosted(context: Context, pkg: String, key: String, texts: List<String>, whenMs: Long, countDown: Boolean, ongoing: Boolean) {
        val now = System.currentTimeMillis()
        val eta = if (ongoing) parse(texts, whenMs, countDown, true, now, pkg) else null
        logRaw(pkg, key, texts, ongoing, eta, now)
        if (eta == null) return
        local = eta
        localKey = key
        maybeRelay(context, eta, now)
    }

    /** A notificação da navegação sumiu: a navegação acabou. */
    fun onRemoved(context: Context, pkg: String, key: String) {
        if (key != localKey) return
        local = null
        localKey = null
        DiagLog.log("NAV", "${appOf(pkg)}: navegação encerrada")
        lastSentMinute = Long.MIN_VALUE
        val app = context.applicationContext
        relay.execute { if (linked(app)) LinkManager.pushNavEta(app, JSONObject().put("ended", true)) }
    }

    /** Vindo do outro aparelho ("nav_eta"): a hora de chegada dele, ou o fim da navegação lá. */
    fun applyPeer(json: JSONObject?) {
        if (json == null) return
        if (json.optBoolean("ended", false)) {
            if (peerEta != null) DiagLog.log("NAV", "navegação do outro aparelho encerrada")
            peerEta = null
            return
        }
        val etaAt = json.optLong("etaAt", 0L).takeIf { it > 0L } ?: return
        val first = peerEta == null
        // Frescor pelo relógio daqui (o envio é na hora); a chegada é absoluta
        peerEta = Eta(etaAt, System.currentTimeMillis(), json.optString("pkg", WAZE), json.optString("how", ""),
            json.optDouble("km", Double.NaN).takeIf { !it.isNaN() }, peer = true)
        if (first) DiagLog.log("NAV", "chegada recebida do outro aparelho: ${Store.formatDateTime(etaAt)} (${json.optString("how")})")
    }

    /** A hora de chegada mais recente e ainda atualizada (deste aparelho ou do outro); null sem navegação. */
    fun current(now: Long = System.currentTimeMillis()): Eta? =
        listOfNotNull(local, peerEta).filter { now - it.at <= FRESH_MS }.maxByOrNull { it.at }

    // ------------------------------------------------------------------ acesso às notificações

    fun component(context: Context) = ComponentName(context, NavEtaListener::class.java)

    /** "Acesso a notificações" liberado para o Amigão (Configurações do Android). */
    fun accessGranted(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = component(context)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** Abre a tela do Android que libera o acesso (direto no Amigão, no Android 11+). */
    fun openAccess(context: Context): Boolean {
        val detail = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component(context).flattenToString())
        } else null
        for (i in listOfNotNull(detail, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: Exception) {}
        }
        return false
    }

    // ------------------------------------------------------------------ envio ao outro aparelho e diagnóstico

    private fun appOf(pkg: String) = if (pkg == MAPS) "Google Maps" else "Waze"

    private fun linked(context: Context): Boolean =
        try { Store(context).settings().workMode != DeviceRole.SOLO } catch (_: Exception) { false }

    /** Ao outro aparelho só quando o minuto da chegada muda ou a cada 1 min (a notificação muda a cada segundo). */
    private fun maybeRelay(context: Context, eta: Eta, now: Long) {
        val minute = eta.etaAt / 60_000L
        if (sending || (minute == lastSentMinute && now - lastSentAt < 60_000L)) return
        lastSentMinute = minute
        lastSentAt = now
        sending = true
        val app = context.applicationContext
        relay.execute {
            try {
                if (linked(app)) LinkManager.pushNavEta(app, eta.toJson())
            } finally {
                sending = false
            }
        }
    }

    /** Texto cru da notificação no diagnóstico: 1 vez por minuto por notificação. */
    private fun logRaw(pkg: String, key: String, texts: List<String>, ongoing: Boolean, eta: Eta?, now: Long) {
        val last = lastLogAt[key] ?: 0L
        if (now - last < 60_000L) return
        lastLogAt[key] = now
        val raw = texts.filter { it.isNotBlank() }.joinToString(" | ") { "\"${it.replace('\n', ' ').take(120)}\"" }
        DiagLog.log("NAV", "${appOf(pkg)}${if (ongoing) "" else " (alerta)"}: $raw → " +
            (eta?.let { "chegada ${Store.formatDateTime(it.etaAt)} (${it.how})" } ?: "sem hora de chegada"))
    }
}
