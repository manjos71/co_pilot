package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 07/12: nº de corridas do passageiro, lido como aparece nas telas reais (OCR do 99 e do inDrive). */
class PassengerTripsTest {
    private fun t(text: String) = OfferParser.passengerTrips(text)

    @Test fun noventaENove() {
        assertEquals(OfferParser.PassengerTrips(221, false), t("R$ 11,30, 4,86* 221 corridas, 9 min (1,7 km)"))
        assertEquals(OfferParser.PassengerTrips(999, true), t("Clarice, 4,97 * +999 corridas"))
        assertEquals(OfferParser.PassengerTrips(613, false), t("4,94*613 corridas"))
        assertEquals(OfferParser.PassengerTrips(37, false), t("5,00 * 37 corridas"))
    }

    @Test fun passageiroNovo() {
        assertEquals(OfferParser.PassengerTrips(0, false), t("1,3x, R$2,68/km, CABUÇU DE CIM, * Passageiro noVo, 9 min (1,7 km)"))
    }

    @Test fun inDriveEUber() {
        assertEquals(OfferParser.PassengerTrips(589, false), t("São Paulo- SP), Adilson t4.94 (589), R$20 R$ 2,1/km"))
        assertEquals(OfferParser.PassengerTrips(36, false), t("Quivens *4.71(36), R$34 R$1,3/km"))
        assertEquals(OfferParser.PassengerTrips(1, false), t("Pamela *5.0 (1), R$18"))
        assertEquals(OfferParser.PassengerTrips(438, false), t("4,85 (438)"))
    }

    @Test fun naoConfundeComDistanciaOuPreco() {
        assertNull(t("9 min (1,7 km), R$ 14,85 (3 paradas)"))
        assertNull(t("R$ 34,50, 3,5 km (12 min)"))
        assertNull(t("Viagem de 25 min"))
    }
}
