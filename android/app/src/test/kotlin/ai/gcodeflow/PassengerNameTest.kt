package ai.gcodeflow

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v1.5.68: nome do passageiro no Histórico, antes da nota. */
class PassengerNameTest {

    /** Tela da corrida da inDrive (09/12 12:42, registro do tablet). */
    @Test fun nomeDaTelaDaCorridaInDrive() {
        val texts = listOf("Barra de legendas do app inDrive.", "Cancelar viagem", "Mapa do Google",
            "sinet.startup.inDriver:id/MARKER_ID_POINT_A_PointA", "3:47", "Navegar", "Safety Icon", "Karen", "4.96", "(112)",
            "Rua Rui Barbosa 98 (Vila Augusta)", "Rua José Maurício, 241 (Centro, Guarulhos - SP)")
        assertEquals("Karen", OfferParser.inDriveRidePassenger(texts))
        val camili = listOf("Cancelar viagem", "7:54", "Navegar", "Safety Icon", "camili", "4.84", "(49)", "Avenida São Paulo 379 (Vila Itapegica)")
        assertEquals("camili", OfferParser.inDriveRidePassenger(camili))
    }

    @Test fun semOPadraoNotaEAvaliacoesNaoInventaNome() {
        assertNull(OfferParser.inDriveRidePassenger(listOf("Cancelar viagem", "Navegar", "Safety Icon", "4.96")))
        assertNull(OfferParser.inDriveRidePassenger(listOf("Safety Icon", "4.96", "(112)")))
        assertNull(OfferParser.inDriveRidePassenger(listOf("3:47", "4.96", "(112)")))
    }

    @Test fun nomeDoCardParaATela() {
        assertEquals("Maria da Silva", Store.passengerNameOf(JSONObject().put("passengerName", "  Maria   da Silva ")))
        assertNull(Store.passengerNameOf(JSONObject().put("passengerName", JSONObject.NULL)))
        assertNull(Store.passengerNameOf(JSONObject().put("passengerName", "  ")))
        assertNull(Store.passengerNameOf(JSONObject()))
    }
}
