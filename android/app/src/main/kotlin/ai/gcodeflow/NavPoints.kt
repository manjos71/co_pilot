package ai.gcodeflow

import android.content.Context
import android.location.Geocoder
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Coordenadas que o app da corrida manda ao GPS (Waze ou Google Maps), guardadas no card: embarque antes do início, destino
 * depois. São exatas; quando a leitura da tela falhou, viram o endereço do card (pedido de 21/12), marcado com
 * "…AddressVia" = "gps" — e aí nem a lista da 99 nem uma leitura posterior o sobrescrevem.
 *
 * O trecho é decidido pelos horários da corrida, e refeito a cada mudança deles ([assign]): um início lido com atraso não
 * troca o embarque pelo destino.
 */
object NavPoints {
    /** Destino aberto em [at]; [text]: endereço que o app mandou junto da coordenada, quando manda. */
    data class Point(val source: String, val lat: Double, val lng: Double, val at: Long, val text: String? = null) {
        fun toJson(): JSONObject = JSONObject().put("s", source).put("lat", lat).put("lng", lng).put("at", at).apply { text?.let { put("t", it) } }
    }

    fun fromJson(o: JSONObject): Point? {
        val lat = o.optDouble("lat", Double.NaN); val lng = o.optDouble("lng", Double.NaN)
        if (lat.isNaN() || lng.isNaN()) return null
        return Point(o.optString("s"), lat, lng, o.optLong("at"), o.optString("t", "").ifBlank { null })
    }

    /** Tempo em que uma coordenada ainda pode achar a corrida dela. */
    const val KEEP_MS = 48 * 3600_000L
    private const val MAX_POINTS = 200

    /** Trechos do card: ida ao embarque e viagem. */
    val LEGS = listOf("pickup", "dropoff")

    /** Mesmo lugar (o app reabre o GPS para o mesmo destino, com uns metros de diferença). */
    const val SAME_M = 150.0

    fun meters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1); val dLng = Math.toRadians(lng2 - lng1)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
        return 2 * 6_371_000.0 * asin(sqrt(h))
    }

    private fun far(a: Point, b: Point) = meters(a.lat, a.lng, b.lat, b.lng) > SAME_M

    /** [points] com [p], sem repetição imediata nem os vencidos. Pura. */
    fun add(points: List<Point>, p: Point): List<Point> = (points.filter { p.at - it.at <= KEEP_MS } + p)
        .distinctBy { "${it.source}|${it.lat}|${it.lng}|${it.at / 5_000L}" }.sortedBy { it.at }.takeLast(MAX_POINTS)

    private fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L

    private data class Ride(val card: JSONObject, val from: Long, val start: Long, val end: Long, val canceled: Long) {
        val pickups = ArrayList<Point>()
        val trips = ArrayList<Point>()
    }

    /**
     * Leva cada coordenada à corrida e ao trecho dela, pelos horários. Entre o início e o fim é o destino; entre o aceite
     * (ou até 5 min antes, quando ele foi visto com atraso) e o início, o embarque. Retorna os cards que mudaram. Pura.
     */
    fun assign(arr: JSONArray, points: List<Point>): List<JSONObject> {
        if (points.isEmpty()) return emptyList()
        val oldest = points.minOf { it.at } - 4 * 3600_000L
        val rides = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.filter {
            it.optBoolean("accepted", false) && it.optString("entryType", "offer") != "bonus" && it.optLong("time") >= oldest
        }.map { Ride(it, t(it, "acceptedAt").takeIf { v -> v > 0L } ?: it.optLong("time"), t(it, "tripStartedAt"), t(it, "tripEndedAt"), t(it, "canceledAt")) }

        for (p in points.sortedBy { it.at }) {
            val mine = rides.filter { it.card.optString("source").equals(p.source, ignoreCase = true) }
            val waiting = mine.filter { r ->
                (r.start == 0L || p.at < r.start) && (r.end == 0L || p.at < r.end) && (r.canceled == 0L || p.at < r.canceled) &&
                    p.at >= r.from - 5 * 60_000L && (r.start > 0L || p.at - r.from < 60 * 60_000L)
            }.sortedWith(compareBy<Ride> { if (p.at >= it.from) 0 else 1 }.thenBy { if (it.start > 0L) it.start else Long.MAX_VALUE }.thenBy { it.from })
            val trip = mine.filter { r -> r.start in 1..p.at && (if (r.end > 0L) p.at <= r.end else p.at - r.start < 3 * 3600_000L) }.maxByOrNull { it.start }
            if (trip == null) { waiting.firstOrNull()?.pickups?.add(p); continue }
            // Encadeada: o fim é lido uns instantes depois de acontecer — outro lugar aberto nesse meio-tempo já é o embarque da próxima
            val next = waiting.firstOrNull { p.at >= it.from }
            val last = trip.trips.lastOrNull()
            if (next != null && trip.end > 0L && trip.end - p.at <= 120_000L && last != null && far(last, p)) next.pickups += p
            else trip.trips += p
        }

        val changed = ArrayList<JSONObject>()
        for (r in rides) {
            // Início lido com atraso: o último lugar aberto até 90 s antes dele, longe do embarque, já era o destino
            val pick = r.pickups.lastOrNull()
            if (r.start > 0L && pick != null && r.pickups.size > 1 && r.start - pick.at <= 90_000L && far(r.pickups[r.pickups.size - 2], pick)) {
                r.pickups.removeAt(r.pickups.size - 1)
                r.trips.add(0, pick)
            }
            var dirty = r.pickups.lastOrNull()?.let { put(r.card, "pickup", it) } ?: false
            if (r.trips.isNotEmpty()) {
                val places = ArrayList<Point>()
                for (p in r.trips) if (places.none { !far(it, p) }) places += p
                // Com paradas, só se sabe qual é o destino depois de todas elas terem sido abertas
                val stops = r.card.optInt("stopCount", 0)
                val drop = if (stops == 0) r.trips.last() else places.lastOrNull()?.takeIf { places.size > stops }
                if (drop != null && put(r.card, "dropoff", drop)) dirty = true
            }
            if (dirty) changed += r.card
        }
        return changed
    }

    /** Grava a coordenada do trecho; false = já era ela. A troca de lugar (passageiro mudou o destino) refaz o endereço do GPS. */
    private fun put(o: JSONObject, leg: String, p: Point): Boolean {
        val lat = o.optDouble(leg + "Lat", Double.NaN); val lng = o.optDouble(leg + "Lng", Double.NaN)
        val had = !lat.isNaN() && !lng.isNaN()
        if (had && lat == p.lat && lng == p.lng) return false
        val moved = had && meters(lat, lng, p.lat, p.lng) > SAME_M
        if (had && !moved) return false
        o.put(leg + "Lat", p.lat).put(leg + "Lng", p.lng)
        if (p.text != null) o.put(leg + "GpsText", p.text) else o.remove(leg + "GpsText")
        o.remove(leg + "GpsTries")
        if (moved && o.optString(leg + "AddressVia") == "gps") o.put(leg + "AddressVia", "gps-antigo")
        return true
    }

    /** A coordenada do trecho [leg] do card é a de [p]? */
    fun isAt(o: JSONObject, leg: String, p: Point): Boolean = o.has(leg + "Lat") && o.has(leg + "Lng") &&
        meters(o.optDouble(leg + "Lat"), o.optDouble(leg + "Lng"), p.lat, p.lng) <= SAME_M

    // ------------------------------------------------------------------ do ponto ao endereço

    data class Want(val time: Long, val leg: String, val lat: Double, val lng: Double, val text: String?)

    private fun str(o: JSONObject, k: String) = if (!o.has(k) || o.isNull(k)) null else o.optString(k, "").takeIf { it.isNotBlank() && it != "null" }

    /**
     * O endereço do trecho precisa da coordenada? Só quando a leitura falhou: vazio, recusado pela regra, sem número, com o bairro
     * cortado ou trocado pela navegação lida na tela. O que o motorista escreveu e o que já veio do GPS ficam. Pura.
     */
    fun wants(o: JSONObject, leg: String): Boolean {
        val key = leg + "Address"
        if (!o.has(leg + "Lat") || o.isNull(leg + "Lat")) return false
        when (o.optString(key + "Via")) { "manual", "gps" -> return false; "gps-antigo" -> return true }
        val kind = CardAddress.classify(o.optString("source"), str(o, key))
        return kind == CardAddress.Kind.INVALID || kind == CardAddress.Kind.STREET_ONLY || o.optString(key + "Confirmed") == "navegação" ||
            CardAddress.isCut(o.optString("source"), str(o, key))
    }

    /** Trechos dos últimos 2 dias que esperam o endereço da coordenada ([wants]); no máximo 6 tentativas cada. Pura. */
    fun pending(arr: JSONArray, now: Long): List<Want> {
        val out = ArrayList<Want>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (now - o.optLong("time") > KEEP_MS) break
            for (leg in LEGS) {
                if (!wants(o, leg) || o.optInt(leg + "GpsTries", 0) >= 6) continue
                out += Want(o.optLong("time"), leg, o.optDouble(leg + "Lat"), o.optDouble(leg + "Lng"), str(o, leg + "GpsText"))
            }
        }
        return out
    }

    /**
     * Aplica o endereço [address] da coordenada ao trecho [leg]. Leitura que falhou: entra inteiro. Rua sem número da própria
     * plataforma: só ganha o número (e o que faltar), se for a mesma rua — senão fica o texto dela. Mesma rua e já com número: fica
     * o número da plataforma, e a coordenada completa o bairro e a cidade cortados. Endereço trocado pela navegação da tela por
     * outra rua: vale o do GPS. Retorna true se mudou o card. Pura.
     */
    fun apply(o: JSONObject, leg: String, address: String): Boolean {
        val key = leg + "Address"
        val source = o.optString("source")
        val cur = str(o, key)
        val old = CardAddress.street(source, cur)
        val new = CardAddress.street(null, address) ?: return false
        val kind = CardAddress.classify(source, cur)
        val moved = o.optString(key + "Via") == "gps-antigo"
        val text: String = when {
            moved || kind == CardAddress.Kind.INVALID -> address
            kind == CardAddress.Kind.STREET_ONLY -> {
                if (old == null || new.number == null || !CardAddress.sameStreet(old, new)) return mark(o, leg)
                CardAddress.compose(old.place, old.type, old.name, new.number, old.rest.takeIf { r -> r.count { it.isLetter() } >= 5 } ?: new.rest)
            }
            old?.number != null && CardAddress.sameStreet(old, new) -> {
                val complete = new.rest.isNotBlank() && (CardAddress.isCut(source, cur) || o.optString(key + "Confirmed") == "navegação")
                if (!complete) return mark(o, leg)
                CardAddress.compose(old.place, old.type, old.name, old.number, new.rest)
            }
            // Bairro cortado, mas a rua da coordenada é outra (esquina, portaria): o que a oferta mostrou fica
            o.optString(key + "Confirmed") != "navegação" -> return mark(o, leg)
            else -> address
        }
        o.put(key, text).put(key + "Via", "gps")
        o.remove(key + "Raw"); o.remove(key + "Confirmed"); o.remove(leg + "GpsTries")
        return true
    }

    /** A coordenada confirma o que o card já diz (ou não serve para completá-lo): não pergunta de novo. */
    private fun mark(o: JSONObject, leg: String): Boolean {
        o.put(leg + "GpsTries", 6)
        return true
    }

    /** Endereço da coordenada pelo Google (o mesmo serviço das rotas): rua, número, bairro e cidade. Bloqueia; null = não achou. */
    @Suppress("DEPRECATION")
    fun addressAt(context: Context, lat: Double, lng: Double): String? {
        if (!Geocoder.isPresent()) return null
        val list = Geocoder(context.applicationContext, Locale("pt", "BR")).getFromLocation(lat, lng, 5) ?: return null
        for (a in list) {
            CardAddress.fromGeocoder(a.thoroughfare, a.subThoroughfare, a.subLocality, a.locality ?: a.subAdminArea, a.adminArea,
                a.getAddressLine(0))?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------ na hora

    private val worker = Executors.newSingleThreadScheduledExecutor()

    /** O app da corrida ([source]) mandou [t] ao GPS: guarda no card e, se a leitura do endereço falhou, preenche. */
    fun capture(context: Context, store: Store, source: String, t: NavRelay.Target) {
        val lat = t.lat ?: return
        val lng = t.lng ?: return
        val app = context.applicationContext
        val p = Point(source, lat, lng, System.currentTimeMillis(), t.text)
        worker.execute {
            try {
                val hit = store.addNavPoint(p)
                DiagLog.log("NAV-GPS", "$source mandou ao GPS $lat,$lng" + (t.text?.let { " (\"$it\")" } ?: "") + " → " +
                    (hit ?: "nenhuma corrida aceita ainda: aguarda"))
                fill(app, store)
            } catch (e: Exception) { DiagLog.log("NAV-GPS", "falhou: ${e.message}") }
        }
        // Aceite, início ou fim lidos depois; e o Google sem resposta (sem internet) tenta de novo
        for (s in listOf(20L, 90L, 300L)) worker.schedule({
            try { store.assignNavPoints(); fill(app, store) } catch (_: Exception) {}
        }, s, TimeUnit.SECONDS)
    }

    /** Preenche pela coordenada os endereços que faltam nos cards. */
    fun fillSoon(context: Context, store: Store, delayS: Long = 2L) {
        val app = context.applicationContext
        worker.schedule({ try { fill(app, store) } catch (_: Exception) {} }, delayS, TimeUnit.SECONDS)
    }

    private fun fill(app: Context, store: Store) {
        for (w in store.gpsPending()) {
            // O texto que o app mandou junto da coordenada, se estiver completo, é o endereço dele
            val sent = CardAddress.navHeader(w.text)
            val address = sent ?: try { addressAt(app, w.lat, w.lng) } catch (_: Exception) { null }
            if (address == null) { store.gpsFailed(w.time, w.leg); continue }
            store.applyGpsAddress(w.time, w.leg, address)
        }
    }
}
