package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAlertsTest {
    @Test
    fun textosNoSingularENoPlural() {
        assertEquals("Atenção: corrida com 1 parada", VoiceAlerts.offerText(1))
        assertEquals("Atenção: corrida com 2 paradas", VoiceAlerts.offerText(2))
        assertEquals("Lembrete: esta corrida tem parada. Pergunte ao passageiro o endereço da parada.", VoiceAlerts.startText(1))
        assertEquals("Lembrete: esta corrida tem 2 paradas. Pergunte ao passageiro o endereço das paradas.", VoiceAlerts.startText(2))
    }

    @Test
    fun mesmoAvisoFalaUmaVezSoEm10Min() {
        val t = 1_000_000_000L
        assertTrue(VoiceAlerts.firstTime("teste|oferta-A", t))
        assertFalse(VoiceAlerts.firstTime("teste|oferta-A", t + 5_000)) // tela relida: não repete
        assertTrue(VoiceAlerts.firstTime("teste|oferta-B", t + 6_000)) // outra oferta fala
        assertTrue(VoiceAlerts.firstTime("teste|oferta-A", t + 11 * 60_000L)) // passou o prazo: pode falar de novo
    }
}
