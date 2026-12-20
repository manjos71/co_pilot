package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class Campaign99Test {
    private val noon: Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 11, 12, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    private fun min(m: Int) = noon + m * 60_000L
    private val cfg = Campaign99.Config("2026-12-11", Campaign99.TEMPLATE, cap = 300.0, tfMin = 80.0, adjust = 0, updatedAt = 1L)

    private fun ride(t: Long, price: Double, dyn: Double = 1.0, ended: Boolean = true, canceled: Boolean = false) =
        JSONObject().put("time", t).put("source", "99").put("price", price).put("dyn", dyn).put("accepted", true)
            .put("acceptedAt", t).put("tripStartedAt", if (ended || !canceled) t + 60_000 else JSONObject.NULL)
            .put("tripEndedAt", if (ended) t + 600_000 else JSONObject.NULL)
            .put("canceledAt", if (canceled) t + 120_000 else JSONObject.NULL)

    @Test
    fun dinamicaDoCard() {
        assertEquals(1.5, Campaign99.dyn(listOf("Dinheiro", "R$12,70 *1,5x", "R$2,50/km")), 0.0)
        assertEquals(2.1, Campaign99.dyn(listOf("R$14,90 *2.1x")), 0.0)
        assertEquals(2.1, Campaign99.dyn(listOf("R$13,00 2,1x")), 0.0)
        assertEquals(2.1, Campaign99.dyn(listOf("R$15,20 Ox2,1 R")), 0.0)
        // Faixas do mapa não contam, e sem dinâmica é 1
        assertEquals(1.0, Campaign99.dyn(listOf("1,8X-2,2X", "R$9,10", "R$1,53/km")), 0.0)
    }

    @Test
    fun soNoDiaDaCampanha() {
        assertTrue(Campaign99.active(cfg, noon))
        assertFalse(Campaign99.active(cfg, noon + 24 * 3600_000L))
        assertFalse(Campaign99.active(null, noon))
    }

    @Test
    fun exemploDaCampanha() {
        // "R$ 10 com dinâmica 1,2 (R$ 12) e R$ 8 sem dinâmica, fase de 20%" → R$ 3,60
        val c = cfg.copy(phases = listOf(Campaign99.Phase(2, 20.0)))
        val arr = JSONArray().put(ride(min(30), 8.0)).put(ride(min(0), 12.0, dyn = 1.2))
        val p = Campaign99.progress(c, arr, min(60))
        assertEquals(3.6, p.bonus, 1e-9)
        assertEquals(2, p.done)
        assertEquals(1, p.phaseIdx) // fase única cumprida
        assertNull(p.nextPct)
    }

    @Test
    fun fasesEmSequencia() {
        val arr = JSONArray()
        for (i in 9 downTo 0) arr.put(ride(min(i * 20), 10.0))
        val p = Campaign99.progress(cfg, arr, min(300))
        assertEquals(10, p.done)
        assertEquals(1, p.phaseIdx)      // 8 na fase 1, 2 na fase 2
        assertEquals(2, p.inPhase)
        assertEquals(3, p.phaseRides)
        // Só a fase 1 foi cumprida: as 2 corridas da fase 2 ficam "a receber se cumprir", fora do bônus
        assertEquals(8 * 0.7, p.bonus, 1e-9)
        assertEquals(2 * 2.0, p.pendingBonus, 1e-9)
        assertEquals(20.0, p.nextPct!!, 0.0)
        // Próxima oferta R$ 15 (sem dinâmica) na fase 2: +R$ 3,00
        val (pct, b) = Campaign99.nextBonus(cfg, p, 15.0, 1.0)!!
        assertEquals(20.0, pct, 0.0); assertEquals(3.0, b, 1e-9)
    }

    @Test
    fun taxaDeFinalizacao() {
        val arr = JSONArray()
            .put(ride(min(60), 10.0, ended = false, canceled = true))
            .put(ride(min(40), 10.0)).put(ride(min(20), 10.0)).put(ride(min(0), 10.0))
        val p = Campaign99.progress(cfg, arr, min(90))
        assertEquals(75.0, p.tf!!, 1e-9)
        assertFalse(p.eligible)
        assertEquals(0, p.cancelsLeft)
        // 9 concluídas e 1 cancelada: 90%, ainda cabe 1 cancelamento (9/11 = 81,8%)
        val arr2 = JSONArray().put(ride(min(200), 10.0, ended = false, canceled = true))
        for (i in 8 downTo 0) arr2.put(ride(min(i * 20), 10.0))
        val p2 = Campaign99.progress(cfg, arr2, min(300))
        assertEquals(90.0, p2.tf!!, 1e-9)
        assertTrue(p2.eligible)
        assertEquals(1, p2.cancelsLeft)
    }

    @Test
    fun outroDiaEOutraPlataformaNaoContam() {
        val arr = JSONArray()
            .put(ride(min(0), 10.0).put("source", "Uber"))
            .put(ride(noon - 24 * 3600_000L, 10.0))
        val p = Campaign99.progress(cfg, arr, min(60))
        assertEquals(0, p.done)
        assertNull(p.tf)
    }

    @Test
    fun soNoHorarioDaCampanha() {
        // Campanha das 13:00 às 15:00: corrida que terminou 12:10 não conta; a das 13:30 conta
        val c = cfg.copy(startMin = 13 * 60, endMin = 15 * 60)
        val arr = JSONArray().put(ride(min(90), 10.0)).put(ride(min(0), 10.0))
        assertEquals(1, Campaign99.progress(c, arr, min(120)).done)
        assertFalse(Campaign99.running(c, min(0)))
        assertTrue(Campaign99.running(c, min(70)))
        assertFalse(Campaign99.running(c, min(181)))
        // Guarda e lê o horário
        val back = Campaign99.parse(Campaign99.toJson(c).toString())!!
        assertEquals(13 * 60, back.startMin); assertEquals(15 * 60, back.endMin)
        // Sem horário salvo (campanha antiga): o dia todo
        assertEquals(0, Campaign99.parse("{\"day\":\"2026-12-11\",\"phases\":[{\"rides\":2,\"pct\":5}]}")!!.startMin)
    }

    @Test
    fun faseNaoCumpridaNaoRendeBonus() {
        // 15/12 (Multiplica 99, fases 6/4/4 a 18/42/73%): 6 + 4 corridas cumpriram as fases 1 e 2; a fase 3 teve 2 de 4
        // e não pagou nada. O bônus é só das fases 1 e 2; o das 2 corridas da fase 3 fica "se cumprir".
        val c = cfg.copy(phases = listOf(Campaign99.Phase(6, 18.0), Campaign99.Phase(4, 42.0), Campaign99.Phase(4, 73.0)))
        val arr = JSONArray()
        for (i in 11 downTo 0) arr.put(ride(min(i * 15), 10.0))
        val p = Campaign99.progress(c, arr, min(200))
        assertEquals(12, p.done)
        assertEquals(2, p.phaseIdx)
        assertEquals(6 * 1.8 + 4 * 4.2, p.bonus, 1e-9)
        assertEquals(2 * 7.3, p.pendingBonus, 1e-9)
        // Cumprida a fase 3, ela entra no bônus
        arr.put(ride(min(-30), 10.0)).put(ride(min(-45), 10.0))
        val done = Campaign99.progress(c, arr, min(200))
        assertEquals(6 * 1.8 + 4 * 4.2 + 4 * 7.3, done.bonus, 1e-9)
        assertEquals(0.0, done.pendingBonus, 1e-9)
    }

    @Test
    fun tetoPorFase() {
        val c = cfg.copy(phases = listOf(Campaign99.Phase(3, 50.0)), cap = 10.0)
        val arr = JSONArray().put(ride(min(40), 10.0)).put(ride(min(20), 10.0)).put(ride(min(0), 10.0))
        assertEquals(10.0, Campaign99.progress(c, arr, min(90)).bonus, 1e-9)
    }
}
