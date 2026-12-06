package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Test

/** Fundo roxo (área de risco): a tarja fica roxa, mas o contorno mostra se a corrida é ruim, de atenção ou boa. */
class PurpleBgStatusTest {
    private val settings = Settings(blacklistedAddresses = listOf("Rua Proibida"), unwantedLocationEffect = "purple_bg")

    private fun offer(price: Double, texts: List<String> = listOf("R$ ${"%.2f".format(price)}", "Rua Proibida, 100")) =
        Offer(source = "Uber", price = price, pickupKm = 1.0, pickupMin = 5, tripKm = 9.0, tripMin = 25, rating = 4.9, rawTexts = texts)

    @Test
    fun fundoRoxoGuardaOStatusDaCorrida() {
        val ruim = DecisionEngine.evaluate(offer(8.0), settings)
        assertEquals(SemaforoStatus.PURPLE, ruim.overallStatus)
        assertEquals(SemaforoStatus.BAD, ruim.baseStatus)

        val boa = DecisionEngine.evaluate(offer(60.0), settings)
        assertEquals(SemaforoStatus.PURPLE, boa.overallStatus)
        assertEquals(SemaforoStatus.GOOD, boa.baseStatus)
    }

    @Test
    fun semLocalIndesejadoOStatusBaseEhOProprio() {
        val e = DecisionEngine.evaluate(offer(8.0, listOf("R$ 8,00", "Rua Livre, 1")), settings)
        assertEquals(e.overallStatus, e.baseStatus)
    }
}
