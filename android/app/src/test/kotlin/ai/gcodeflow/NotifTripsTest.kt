package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.71: nº de corridas do passageiro na caixa da nota da notificação, ligado por aparelho. */
class NotifTripsTest {

    @Test fun corridasCurtasParaACaixaDaNota() {
        assertEquals("438", OverlayFields.tripsShort(438, plus = false))
        assertEquals("+999", OverlayFields.tripsShort(999, plus = true))
        assertEquals("1", OverlayFields.tripsShort(1, plus = false))
        assertEquals("novo", OverlayFields.tripsShort(0, plus = false))
        assertNull(OverlayFields.tripsShort(null, plus = false))
    }

    @Test fun textoDaCaixaDaNota() {
        assertEquals("4,91 • 438", OfferNotificationController.ratingText(4.91, "438"))
        assertEquals("5,0 • +999", OfferNotificationController.ratingText(5.0, "+999"))
        assertEquals("4,91", OfferNotificationController.ratingText(4.91, null))
        assertEquals("-- • novo", OfferNotificationController.ratingText(null, "novo"))
        assertEquals("--", OfferNotificationController.ratingText(null, null))
    }

    @Test fun ligadoPorAparelho() {
        val s = Settings(notifTripsTablet = false, notifTripsPhone = true)
        assertFalse(OfferNotificationController.enabledFor(true, s.notifTripsTablet, s.notifTripsPhone))
        assertTrue(OfferNotificationController.enabledFor(false, s.notifTripsTablet, s.notifTripsPhone))
    }

    @Test fun ajusteIdaEVoltaEPadraoLigado() {
        val s = Settings(notifTripsTablet = false, notifTripsPhone = true, notifTripsBoth = false)
        val back = Settings.fromJson(s.toJson())
        assertFalse(back.notifTripsTablet)
        assertTrue(back.notifTripsPhone)
        assertFalse(back.notifTripsBoth)
        val fromMap = Settings.fromMap(s.toMap())
        assertFalse(fromMap.notifTripsTablet)
        assertFalse(fromMap.notifTripsBoth)
        val old = Settings.fromJson("{}")
        assertTrue(old.notifTripsTablet && old.notifTripsPhone && old.notifTripsBoth)
    }

    @Test fun ajusteViajaEntreOsAparelhos() {
        assertFalse("notifTripsTablet" in Store.DEVICE_SETTING_KEYS)
        assertFalse("notifTripsPhone" in Store.DEVICE_SETTING_KEYS)
        assertFalse("notifTripsBoth" in Store.DEVICE_SETTING_KEYS)
    }
}
