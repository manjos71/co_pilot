package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Completa 99 de 20/12/2026: 11:00–13:59, 6 → R$ 101, 9 → R$ 161, 11 → R$ 216, finalização do dia inteiro. */
class Campaign99CompletaTest {
    private fun at(h: Int, m: Int): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 20, h, m, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private val cfg = Campaign99.Config("2026-12-20", Campaign99.TEMPLATE_COMPLETA, cap = 0.0, tfMin = 80.0, adjust = 0,
        updatedAt = 1L, startMin = 11 * 60, endMin = 13 * 60 + 59, kind = Campaign99.COMPLETA)

    private fun ride(t: Long, price: Double, canceled: Boolean = false, origin: String = "eu") =
        JSONObject().put("time", t).put("source", "99").put("price", price).put("accepted", true).put("acceptedAt", t)
            .put("tripStartedAt", if (canceled) JSONObject.NULL else t + 60_000)
            .put("tripEndedAt", if (canceled) JSONObject.NULL else t + 600_000)
            .put("canceledAt", if (canceled) t + 120_000 else JSONObject.NULL).put("origin", origin)

    /** [n] corridas de [price] a cada 15 min a partir das 11:00, do mais novo ao mais antigo (como o histórico). */
    private fun history(n: Int, price: Double): JSONArray {
        val l = (0 until n).map { ride(at(11, 0) + it * 15 * 60_000L, price) }.reversed()
        return JSONArray().apply { l.forEach { put(it) } }
    }

    @Test
    fun configIdaEVolta() {
        val c = Campaign99.parse(Campaign99.toJson(cfg).toString())!!
        assertTrue(c.completa)
        assertEquals(listOf(6, 3, 2), c.phases.map { it.rides })
        assertEquals(listOf(101.0, 161.0, 216.0), c.phases.map { it.guarantee })
        // Sem "kind" (campanha gravada antes): é a Multiplica
        val old = JSONObject(Campaign99.toJson(cfg).toString()).apply { remove("kind") }
        assertFalse(Campaign99.parse(old.toString())!!.completa)
    }

    @Test
    fun abaixoDaPrimeiraFaixaNaoPagaNada() {
        val p = Campaign99.progress(cfg, history(5, 12.0), at(13, 0))
        assertEquals(5, p.done)
        assertEquals(0, p.phaseIdx)
        assertEquals(0.0, p.bonus, 0.0)
        assertEquals(60.0, p.earned, 0.001)
        assertEquals(101.0, p.nextGuarantee!!, 0.0)
        assertEquals(41.0, p.pendingBonus, 0.001) // se cumprir agora (o ganho da 6ª reduz)
    }

    @Test
    fun faixaAlcancadaPagaADiferenca() {
        // 9 corridas de R$ 15 = R$ 135; garantido R$ 161 → a 99 paga R$ 26
        val p = Campaign99.progress(cfg, history(9, 15.0), at(13, 50))
        assertEquals(2, p.phaseIdx)
        assertEquals(161.0, p.guarantee, 0.0)
        assertEquals(26.0, p.bonus, 0.001)
        assertEquals(216.0, p.nextGuarantee!!, 0.0)
        // Ganho acima do garantido: nada a pagar
        assertEquals(0.0, Campaign99.progress(cfg, history(6, 20.0), at(13, 50)).bonus, 0.0)
    }

    @Test
    fun finalizacaoEDoDiaInteiro() {
        // 6 concluídas no horário + 2 canceladas às 08:00 (fora do horário, mas no dia): 6/8 = 75% < 80%
        val arr = history(6, 12.0).apply { put(ride(at(8, 0), 10.0, canceled = true)); put(ride(at(8, 30), 10.0, canceled = true)) }
        val p = Campaign99.progress(cfg, arr, at(13, 50))
        assertEquals(75.0, p.tf!!, 0.001)
        assertFalse(p.eligible)
        assertEquals(6, p.done) // as canceladas não contam no andamento
    }

    @Test
    fun tarjaFaltamOuFechaAFaixa() {
        val p4 = Campaign99.progress(cfg, history(4, 12.0), at(12, 30))
        assertEquals("Completa 99 · 4/6 · faltam 2 para R$ 101,00", Campaign99.completaTag(cfg, p4, 12.0, 0.0))
        val p5 = Campaign99.progress(cfg, history(5, 12.0), at(12, 30))
        // 5 × 12 + 12 = 72 → a 99 completaria R$ 29
        assertEquals("Completa 99 · fecha 6 corridas · garante R$ 101,00 (+R$ 29,00)", Campaign99.completaTag(cfg, p5, 12.0, 0.0))
        assertNull(Campaign99.completaTag(cfg, Campaign99.progress(cfg, history(11, 12.0), at(13, 50)), 12.0, 0.0))
        // A Multiplica não usa este texto, e a Completa não usa o % da Multiplica
        assertNull(Campaign99.nextBonus(cfg, p5, 12.0, 1.0))
    }

    private fun card(t: Long, v: Double, note: String) = JSONObject().put("time", t).put("source", "99").put("price", v)
        .put("entryType", "bonus").put("note", note)

    @Test
    fun cardSoDepoisDoHorario() {
        val arr = history(9, 15.0)
        assertTrue(Campaign99.applyPhaseCards(cfg, arr, at(13, 30), "eu", ::card).isEmpty())
        val out = Campaign99.applyPhaseCards(cfg, arr, at(14, 5), "eu", ::card)
        assertEquals(1, out.size)
        assertEquals(26.0, out[0].optDouble("price"), 0.001)
        assertTrue(out[0].optString("note").contains("Completa"))
        assertEquals(10, arr.length())
        // Não repete
        assertTrue(Campaign99.applyPhaseCards(cfg, arr, at(14, 30), "eu", ::card).isEmpty())
        // O outro aparelho (não leu a última corrida) não cria
        assertTrue(Campaign99.applyPhaseCards(cfg, history(9, 15.0), at(14, 5), "outro", ::card).isEmpty())
    }

    @Test
    fun cardLancadoAMaoNaoDuplica() {
        val rides = history(9, 15.0)
        val arr = JSONArray().put(card(at(14, 1), 26.0, "completa 99")).apply { for (i in 0 until rides.length()) put(rides.get(i)) }
        assertTrue(Campaign99.applyPhaseCards(cfg, arr, at(14, 5), "eu", ::card).isEmpty())
    }

    /** 20/12: o valor do card automático foi recalculado e a nota continuou com "11 corridas, ganho R$ 170,38". */
    @Test
    fun cardAutomaticoAcompanhaValorENota() {
        val arr = history(11, 15.0)
        val c0 = Campaign99.applyPhaseCards(cfg, arr, at(14, 5), "eu", ::card).single()
        assertEquals(51.0, c0.optDouble("price"), 0.001) // 216 − 165
        assertTrue(c0.optString("note").contains("11 corridas"))
        // Duas corridas saem do horário (fim corrigido para 14:10): 9 corridas, R$ 161 − R$ 135
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("entryType") != "bonus" && o.optLong("time") >= at(13, 15)) o.put("tripEndedAt", at(14, 10))
        }
        val c1 = Campaign99.applyPhaseCards(cfg, arr, at(14, 30), "eu", ::card).single()
        assertEquals(26.0, c1.optDouble("price"), 0.001)
        assertEquals("Campanha 99 · Completa: 9 corridas, garantido R\$ 161,00, ganho R\$ 135,00 (estimado; confira o valor na 99)",
            c1.optString("note"))
        // Card que o motorista editou fica como ele deixou
        c1.put("price", 30.0)
        for (i in 0 until arr.length()) arr.getJSONObject(i).let { if (it.optString("entryType") != "bonus") it.put("tripEndedAt", it.optLong("time") + 600_000) }
        assertTrue(Campaign99.applyPhaseCards(cfg, arr, at(14, 40), "eu", ::card).isEmpty())
        assertEquals(30.0, c1.optDouble("price"), 0.0)
    }
}
