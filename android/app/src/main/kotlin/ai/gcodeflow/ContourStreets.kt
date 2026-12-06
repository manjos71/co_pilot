package ai.gcodeflow

import android.content.Context
import android.location.Geocoder
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Ruas dentro de um contorno pelo localizador de endereços do próprio Android (dados do Google, sem chave): consulta
 * uma grade de pontos dentro do contorno e fica com as ruas cujo endereço cai dentro dele. Os servidores públicos do
 * OpenStreetMap não respondiam e o Gemini, só com coordenadas, inventava ruas (01/12).
 */
object ContourStreets {
    data class Pt(val lat: Double, val lng: Double)

    fun inside(p: Pt, poly: List<Pt>): Boolean {
        if (poly.size < 3) return false
        var c = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[j]
            if ((a.lng > p.lng) != (b.lng > p.lng) &&
                p.lat < (b.lat - a.lat) * (p.lng - a.lng) / (b.lng - a.lng) + a.lat) c = !c
            j = i
        }
        return c
    }

    /** Pontos de uma grade (a cada [spacingM] metros, aumentando até caber em [max]) que caem dentro do contorno. */
    fun grid(poly: List<Pt>, spacingM: Double = 30.0, max: Int = 150): List<Pt> {
        if (poly.size < 3) return emptyList()
        val minLat = poly.minOf { it.lat }; val maxLat = poly.maxOf { it.lat }
        val minLng = poly.minOf { it.lng }; val maxLng = poly.maxOf { it.lng }
        val mLat = 111_320.0
        val mLng = 111_320.0 * cos(Math.toRadians((minLat + maxLat) / 2))
        var step = spacingM
        while (true) {
            val out = ArrayList<Pt>()
            var lat = minLat + step / mLat / 2
            while (lat < maxLat) {
                var lng = minLng + step / mLng / 2
                while (lng < maxLng) {
                    Pt(lat, lng).let { if (inside(it, poly)) out.add(it) }
                    lng += step / mLng
                }
                lat += step / mLat
            }
            if (out.size <= max) return out.ifEmpty { listOf(Pt(poly.sumOf { it.lat } / poly.size, poly.sumOf { it.lng } / poly.size)) }
            step *= sqrt(out.size.toDouble() / max) * 1.05
        }
    }

    fun key(street: String): String =
        Normalizer.normalize(street.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace(Regex("\\s+"), " ")

    fun validStreet(s: String?): Boolean =
        !s.isNullOrBlank() && s.trim().length >= 3 && !s.contains("unnamed", ignoreCase = true) && !s.contains("sem nome", ignoreCase = true)

    /** Lista de {street, city}; vazia se o aparelho não tem localizador ou nada respondeu. Bloqueante: chamar fora da UI. */
    fun find(context: Context, poly: List<Pt>): List<Map<String, String>> {
        if (!Geocoder.isPresent() || poly.size < 3) return emptyList()
        val pts = grid(poly)
        val geocoder = Geocoder(context, Locale("pt", "BR"))
        val found = ConcurrentHashMap<String, Pair<String, String?>>() // chave → (nome, cidade)
        val hoods = ConcurrentHashMap<String, String>() // rua → bairro (subLocality)
        val ok = AtomicInteger(); val fail = AtomicInteger()
        val pool = Executors.newFixedThreadPool(6)
        for (p in pts) pool.execute {
            try {
                @Suppress("DEPRECATION")
                val list = geocoder.getFromLocation(p.lat, p.lng, 3) ?: emptyList()
                ok.incrementAndGet()
                for (a in list) {
                    val street = a.thoroughfare?.trim()
                    if (!validStreet(street)) continue
                    if (a.hasLatitude() && a.hasLongitude() && !inside(Pt(a.latitude, a.longitude), poly)) continue
                    val city = a.subAdminArea?.takeIf { it.isNotBlank() } ?: a.locality?.takeIf { it.isNotBlank() }
                    found.putIfAbsent(key(street!!), street to city)
                    a.subLocality?.trim()?.takeIf { it.length >= 3 }?.let { hoods.putIfAbsent(key(street), it) }
                }
            } catch (_: Exception) {
                fail.incrementAndGet()
            }
        }
        pool.shutdown()
        try { pool.awaitTermination(45, TimeUnit.SECONDS) } catch (_: InterruptedException) {}
        pool.shutdownNow()
        val city = found.values.mapNotNull { it.second }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "Guarulhos"
        val out = found.map { (k, v) -> mapOf("street" to v.first, "city" to (v.second ?: city), "neighborhood" to (hoods[k] ?: "")) }
            .sortedBy { key(it["street"]!!) }
        DiagLog.log("MAPAS", "ruas do contorno pelo localizador do Android: ${pts.size} ponto(s), ${ok.get()} resposta(s), " +
            "${fail.get()} falha(s) → ${out.size} rua(s): ${out.joinToString(", ") { it["street"]!! }}; bairros: " +
            hoods.values.toSortedSet().joinToString(", "))
        return out
    }
}
