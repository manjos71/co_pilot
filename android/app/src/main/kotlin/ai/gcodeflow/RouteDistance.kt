package ai.gcodeflow

import android.content.Context
import android.location.Geocoder
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Distância de carro entre o embarque e o destino de um card (pedido de 18/12: o card recuperado só tem os endereços;
 * o motorista punha os dois no Waze para saber os km). O Geocoder do Android acha as coordenadas e a rota vem do
 * roteador do OpenStreetMap (OSRM), o mesmo projeto do mapa e das ruas que o app já usa. Só as duas coordenadas saem
 * do aparelho. Rede: chamar fora da thread principal.
 */
object RouteDistance {
    data class Point(val lat: Double, val lng: Double, val label: String)
    data class Result(val km: Double, val min: Int, val from: Point, val to: Point)

    /** Falha com o motivo ([code]) e a frase para o motorista. */
    class Failure(val code: String, message: String) : Exception(message)

    private val SERVERS = listOf(
        "https://routing.openstreetmap.de/routed-car/route/v1/driving/",
        "https://router.project-osrm.org/route/v1/driving/",
    )

    /** Mais longe que isso em linha reta: o Geocoder achou o endereço em outra cidade. */
    const val MAX_STRAIGHT_KM = 150.0

    /** Caixa de busca em volta do endereço já achado (~50 km): "Rua X" sem cidade fica na região do outro. */
    private const val BOX_DEG = 0.45

    /** Endereço do card para o Geocoder: "Rua Projetada 206 (Morros)" → "Rua Projetada 206, Morros". */
    fun clean(address: String): String = address
        .replace("(", ", ").replace(")", " ")
        .replace(Regex("""\s+"""), " ")
        .replace(Regex("""\s*,\s*(,\s*)*"""), ", ")
        .trim().trim(',').trim()

    /** Quanto o endereço diz (bairro, cidade, CEP): o mais completo é achado primeiro e vira a referência do outro. */
    fun specificity(address: String): Int {
        val a = clean(address)
        var s = a.count { it == ',' } * 10 + a.length / 10
        if (Regex("""\b\d{5}-?\d{3}\b""").containsMatchIn(a)) s += 30
        if (Regex("""\s-\s?[A-Z]{2}\b""").containsMatchIn(a)) s += 20
        return s
    }

    /** Endereço de rota da URL do OSRM (lng,lat;lng,lat), sempre com ponto decimal. */
    fun url(server: String, a: Point, b: Point): String =
        server + String.format(Locale.US, "%.6f,%.6f;%.6f,%.6f", a.lng, a.lat, b.lng, b.lat) +
            "?overview=false&alternatives=false&steps=false"

    /** Resposta do OSRM → (metros, segundos); null sem rota. */
    fun parseRoute(json: String): Pair<Double, Double>? = try {
        val o = JSONObject(json)
        val r = if (o.optString("code") == "Ok") o.optJSONArray("routes")?.optJSONObject(0) else null
        val m = r?.optDouble("distance", Double.NaN) ?: Double.NaN
        val s = r?.optDouble("duration", 0.0) ?: 0.0
        if (m.isNaN() || m <= 0.0) null else m to s
    } catch (_: Exception) { null }

    /** Distância em linha reta (km). */
    fun straightKm(a: Point, b: Point): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    /** km com 1 casa. */
    fun roundKm(meters: Double): Double = Math.round(meters / 100.0) / 10.0

    /**
     * Rota de carro de [from] até [to]. Com a coordenada que o app da corrida mandou ao GPS ([fromAt], [toAt]), ela vale no lugar do
     * endereço procurado. Lança [Failure] com o motivo.
     */
    fun compute(context: Context, from: String, to: String, fromAt: Point? = null, toAt: Point? = null): Result {
        if ((from.isBlank() && fromAt == null) || (to.isBlank() && toAt == null)) throw Failure("args", "Preencha o embarque e o destino.")
        val (a, b) = if (fromAt != null && toAt != null) fromAt to toAt else ends(context, from, to, fromAt, toAt)
        if (straightKm(a, b) > MAX_STRAIGHT_KM) {
            throw Failure("too_far", "Os endereços ficaram longe demais: inclua o bairro ou a cidade nos dois.")
        }
        var offline = true
        for (server in SERVERS) {
            val body = get(url(server, a, b)) ?: continue
            offline = false
            val (m, s) = parseRoute(body) ?: continue
            return Result(roundKm(m), Math.round(s / 60.0).toInt(), a, b)
        }
        throw if (offline) Failure("offline", "Não consegui falar com o serviço de rotas. Confira a internet e tente de novo.")
        else Failure("no_route", "Não achei rota de carro entre os dois endereços.")
    }

    private fun ends(context: Context, from: String, to: String, fromAt: Point?, toAt: Point?): Pair<Point, Point> {
        if (!Geocoder.isPresent()) throw Failure("no_geocoder", "Este aparelho não acha endereços (sem o serviço do Google).")
        val g = Geocoder(context.applicationContext, Locale("pt", "BR"))
        if (fromAt != null) return fromAt to (geocode(g, to, fromAt) ?: throw notFound(false))
        if (toAt != null) return (geocode(g, from, toAt) ?: throw notFound(true)) to toAt
        // O mais completo primeiro; o outro é procurado em volta dele
        val fromFirst = specificity(from) >= specificity(to)
        val first = if (fromFirst) from else to
        val second = if (fromFirst) to else from
        val p1 = geocode(g, first, null) ?: throw notFound(fromFirst)
        val p2 = geocode(g, second, p1) ?: throw notFound(!fromFirst)
        return if (fromFirst) p1 to p2 else p2 to p1
    }

    private fun notFound(isFrom: Boolean) = Failure(
        if (isFrom) "from_not_found" else "to_not_found",
        "Não achei o endereço ${if (isFrom) "de embarque" else "de destino"}. Inclua o número, o bairro ou a cidade.",
    )

    @Suppress("DEPRECATION")
    private fun geocode(g: Geocoder, address: String, near: Point?): Point? {
        val q = clean(address)
        val list = try {
            if (near != null) {
                g.getFromLocationName(q, 1, near.lat - BOX_DEG, near.lng - BOX_DEG, near.lat + BOX_DEG, near.lng + BOX_DEG)
                    ?.takeIf { it.isNotEmpty() } ?: g.getFromLocationName(q, 1)
            } else g.getFromLocationName(q, 1)
        } catch (e: Exception) {
            // Sem rede o Geocoder também falha: o motivo certo é a internet, não o endereço
            throw Failure("offline", "Sem internet para achar os endereços agora.")
        }
        val r = list?.firstOrNull() ?: return null
        val label = r.getAddressLine(0)?.takeIf { it.isNotBlank() } ?: q
        return Point(r.latitude, r.longitude, label)
    }

    private fun get(url: String): String? {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000; readTimeout = 8000
            setRequestProperty("User-Agent", "Amigao-Android")
        }
        return try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) { null } finally { c.disconnect() }
    }
}
