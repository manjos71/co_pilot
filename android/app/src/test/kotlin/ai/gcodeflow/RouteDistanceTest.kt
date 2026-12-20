package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Distância pela rota entre os endereços do card (18/12): as partes sem rede. */
class RouteDistanceTest {
    @Test
    fun enderecoDoCardViraBuscaDoGeocoder() {
        assertEquals("Rua Projetada 206, Morros", RouteDistance.clean("Rua Projetada 206 (Morros)"))
        assertEquals(
            "Rua Quatorze, 230, Jardim Santo Afonso, Guarulhos - SP",
            RouteDistance.clean("Rua Quatorze, 230 (Jardim Santo Afonso, Guarulhos - SP)"),
        )
        assertEquals("Rua Araritaguaba", RouteDistance.clean("  Rua Araritaguaba ,"))
    }

    @Test
    fun oEnderecoCompletoEAchadoPrimeiro() {
        // Caso de 18/12: o destino veio da navegação (com bairro, cidade e CEP); o embarque foi digitado só com a rua
        val destino = "Estrada do Elenco, 801 - Taboão, Guarulhos - SP, 07145-020"
        assertTrue(RouteDistance.specificity(destino) > RouteDistance.specificity("Rua Araritaguaba"))
        assertTrue(RouteDistance.specificity("Rua X, 10, Centro, Guarulhos") > RouteDistance.specificity("Rua X 10"))
    }

    @Test
    fun urlSempreComPontoDecimal() {
        val antes = Locale.getDefault()
        try {
            Locale.setDefault(Locale("pt", "BR")) // vírgula decimal no aparelho não pode ir para a URL
            val a = RouteDistance.Point(-23.5503, -46.6339, "Sé")
            val b = RouteDistance.Point(-23.5614, -46.6559, "MASP")
            assertEquals(
                "https://x/route/v1/driving/-46.633900,-23.550300;-46.655900,-23.561400?overview=false&alternatives=false&steps=false",
                RouteDistance.url("https://x/route/v1/driving/", a, b),
            )
        } finally {
            Locale.setDefault(antes)
        }
    }

    @Test
    fun respostaDoOsrm() {
        val ok = """{"code":"Ok","routes":[{"legs":[],"duration":350.1,"distance":3441.9}],"waypoints":[]}"""
        assertEquals(3441.9 to 350.1, RouteDistance.parseRoute(ok))
        assertNull(RouteDistance.parseRoute("""{"code":"NoRoute","routes":[]}"""))
        assertNull(RouteDistance.parseRoute("""{"code":"Ok","routes":[{"distance":0}]}"""))
        assertNull(RouteDistance.parseRoute("<html>Too Many Requests</html>"))
        assertEquals(3.4, RouteDistance.roundKm(3441.9), 0.0001)
        assertEquals(19.2, RouteDistance.roundKm(19_249.0), 0.0001)
    }

    @Test
    fun linhaRetaSeparaCidadeErrada() {
        val se = RouteDistance.Point(-23.5503, -46.6339, "Sé")
        val masp = RouteDistance.Point(-23.5614, -46.6559, "MASP")
        assertEquals(2.6, RouteDistance.straightKm(se, masp), 0.2)
        val recife = RouteDistance.Point(-8.0476, -34.8770, "Recife")
        assertTrue(RouteDistance.straightKm(se, recife) > RouteDistance.MAX_STRAIGHT_KM)
    }
}
