package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Uber no Modo Destino (tablet, 03/12 11:47–12:07): a navegação até o destino do motorista virava oferta. */
class UberDestinationModeTest {
    private val destinationHome = ("Barra de legendas do app Uber Driver. | Página inicial | R$ 42,45 | Pesquisar locais | Rua Mar Vermelho | " +
        "140 m | R. Ângela Papotto, 226 | - Jardim Adriana, Guarulhos - SP | 30 | LIMITE | Recursos de segurança | Radar de Viagens | 3 | " +
        "Reporte um problema no mapa | Uber Pro Azul | Preferências | 15 min | 4,5 km | No Modo Destino até 12:25 | Recomendado para você | " +
        "Conteúdo | O Modo de destino está ativado | R. Ângela Papotto, 226 | Hoje, mais tarde | Confira as tendências de ganhos | " +
        "Veja as próximas promoções | Ver tempo ao volante | Registro de viagens | +R$ 1 | 1-3 min").split(" | ")

    @Test
    fun navegacaoDoModoDestinoNaoEhOferta() {
        assertNull(OfferParser.parse(destinationHome, "Uber"))
        assertEquals("Uber: Modo Destino (navegação até o destino do motorista, sem oferta)", OfferParser.lastRejectReason)
    }

    @Test
    fun ofertaDeVerdadeNoModoDestinoContinuaValendo() {
        val offer = listOf(
            "Barra de legendas do app Uber Driver.", "UberX", "Exclusivo", "R$ 10,76", "Est. de R$2,76/km",
            "4,81 (282)", "Verificado", "1 min (0.1 km)", "Rua Ângela Papotto, Morros, Guarulhos",
            "12 minutos (3.8 km)", "Rua Joaquina de Jesus, 789, Taboão, Guarulhos", "Aceitar", "No Modo Destino até 12:25",
        )
        val o = OfferParser.parse(offer, "Uber")
        assertNotNull("Oferta deveria ser lida: ${OfferParser.lastRejectReason}", o)
        assertEquals(10.76, o!!.price, 0.01)
    }
}
