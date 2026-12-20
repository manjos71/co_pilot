package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Hora de chegada na notificação de navegação (18/12): corrida em andamento no Início. */
class NavEtaTest {
    private fun at(h: Int, m: Int, dayOffset: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 18 + dayOffset, h, m, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun parse(vararg texts: String, now: Long = at(15, 10), ongoing: Boolean = true, whenMs: Long = 0L, countDown: Boolean = false) =
        NavEta.parse(texts.toList(), whenMs, countDown, ongoing, now)

    @Test
    fun horaDeChegadaComRotulo() {
        val e = parse("Vire à direita na Rua X", "Chegada 15:42 · 25 min · 12,4 km")!!
        assertEquals(at(15, 42), e.etaAt)
        assertEquals("hora", e.how)
        assertEquals(12.4, e.remainingKm!!, 0.001)
        assertEquals(at(15, 42), parse("Chegada às 15h42")!!.etaAt)
        assertEquals(at(15, 42), parse("ETA 3:42 PM")!!.etaAt)
        assertEquals(at(15, 42), parse("Previsão de chegada: 15:42")!!.etaAt)
    }

    @Test
    fun minutosRestantes() {
        val now = at(15, 10)
        assertEquals(now + 25 * 60_000L, parse("25 min · 12 km", now = now)!!.etaAt)
        assertEquals(now + 65 * 60_000L, parse("1 h 5 min", now = now)!!.etaAt)
        assertEquals(now + 65 * 60_000L, parse("1h 05min restantes", now = now)!!.etaAt)
        assertEquals(now + 120 * 60_000L, parse("2 h · 140 km", now = now)!!.etaAt)
        assertEquals("minutos", parse("25 min", now = now)!!.how)
    }

    @Test
    fun cronometroRegressivoEChegou() {
        val now = at(15, 10)
        val e = parse("Rua X", now = now, whenMs = at(15, 40), countDown = true)!!
        assertEquals(at(15, 40), e.etaAt)
        assertEquals("cronômetro", e.how)
        assertEquals(now, parse("Você chegou ao destino", now = now)!!.etaAt)
    }

    @Test
    fun horaSoltaSoNaNotificacaoDaNavegacao() {
        assertEquals(at(15, 42), parse("Rua X", "15:42", ongoing = true)!!.etaAt)
        assertNull(parse("Rua X", "15:42", ongoing = false))
        // Alerta do Waze (18/12 no celular): sem hora de chegada
        assertNull(parse("Alerta de Polícia na sua área", "Veja o melhor caminho no Waze→", ongoing = false))
    }

    @Test
    fun foraDaJanelaNaoVale() {
        // 14:00 já passou: seria amanhã, longe demais
        assertNull(parse("Chegada 14:00", now = at(15, 10)))
        // Virada do dia: 23:50 → chegada 00:20 de amanhã
        assertEquals(at(0, 20, dayOffset = 1), parse("Chegada 00:20", now = at(23, 50))!!.etaAt)
        // "Posto 24h" não é duração; "Planeta" não é "ETA"
        assertNull(parse("Siga para o Posto 24h"))
        assertNull(parse("Rua Planeta 12h30"))
        assertNotNull(parse("Rua Planeta · 12 min"))
    }
}
