package ai.gcodeflow

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Reprocessa as leituras reais do diário (files/diag.log) com o parser ATUAL e compara com a decisão da versão
 * que gravou o diário. Rode com: DIAG_FILE=/caminho/diag.log ./gradlew :app:testDebugUnitTest --tests '*DiagReplayTest*' -i
 */
class DiagReplayTest {
    private val ownOverlay = Regex("""\d\s*min\s*•\s*R|oferta\s*m[ií]n|valor\s*ideal|/h\s*R\$|embarque\s*\d+\s*min\s*•""", RegexOption.IGNORE_CASE)
    private val lineRe = Regex("""^(\S+ \S+) (?:\[v[\d.+]+\] )?\[99-OCR\] (OFERTA|DESCARTADA)(.*?)\| \[(.*)]\s*$""")

    @Test
    fun replay() {
        val path = System.getenv("DIAG_FILE")
        assumeTrue("DIAG_FILE não definido", !path.isNullOrBlank() && File(path).exists())
        var total = 0; var oldOffers = 0; var newOffers = 0
        var oldImplausible = 0; var newImplausible = 0
        val gained = mutableListOf<String>(); val lost = mutableListOf<String>()
        File(path!!).forEachLine { l ->
            val m = lineRe.find(l) ?: return@forEachLine
            total++
            // Mesmo filtro do serviço: linhas da própria tarja do Amigão não entram no OCR
            val texts = m.groupValues[4].split(", ").filterNot { ownOverlay.containsMatchIn(it) }
            val old = m.groupValues[2] == "OFERTA"
            if (old) {
                oldOffers++
                Regex("""R\$ ([\d.]+) ([\d.]+)km/(\d+)min \+ ([\d.]+)km/(\d+)min""").find(m.groupValues[3])?.let { r ->
                    val price = r.groupValues[1].toDouble(); val min = r.groupValues[3].toInt() + r.groupValues[5].toInt()
                    if (min > 0 && r.groupValues[5].toInt() > 0 && price / (min / 60.0) > 150) oldImplausible++
                }
            }
            val o = OfferParser.parse(texts, "99")
            if (o != null) {
                newOffers++
                val min = o.pickupMin + o.tripMin
                if (!o.tripMinUnknown && min > 0 && o.price / (min / 60.0) > 150) newImplausible++
            }
            if (old && o == null) lost += "${m.groupValues[1]} ${m.groupValues[3].trim().take(60)} → ${OfferParser.lastRejectReason}"
            if (!old && o != null) gained += "${m.groupValues[1]} R$ ${o.price} ${o.pickupKm}/${o.pickupMin} + ${o.tripKm}/${o.tripMin}"
        }
        println("REPLAY leituras=$total | antes: ofertas=$oldOffers irreais(>150/h)=$oldImplausible | agora: ofertas=$newOffers irreais=$newImplausible")
        println("REPLAY deixaram de ser oferta (${lost.size}):"); lost.take(40).forEach { println("REPLAY  - $it") }
        println("REPLAY passaram a ser oferta (${gained.size}):"); gained.take(40).forEach { println("REPLAY  + $it") }
    }
}
