package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Campanha da 99 de 15/12 (06:00–10:00; 6 → +18%, 4 → +42%, 4 → +73%, teto R$ 300, TF 80%): as fases 1 e 2 foram
 * cumpridas e nenhum card de bônus foi criado — o motorista lançou à mão. Corridas aceitas reais do celular.
 */
class Campaign99PhaseCardTest {

    private val real = """[
{"time":1797347126564,"source":"99","price":10.6,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797347126564,"tripStartedAt":1797347126564,"tripEndedAt":1797347126564,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":"Corrida sem oferta lida (\"Finalizar corrida\" visto) — confira o valor"},
{"time":1797346090822,"source":"99","price":10.6,"dyn":1.5,"entryType":"offer","accepted":true,"acceptedAt":1797346093825,"tripStartedAt":1797346741391,"tripEndedAt":1797347207742,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797345519889,"source":"99","price":10.62,"dyn":1.3,"entryType":"offer","accepted":true,"acceptedAt":1797345525685,"tripStartedAt":1797345752955,"tripEndedAt":1797346148076,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797344251427,"source":"99","price":29.2,"dyn":1.2,"entryType":"offer","accepted":true,"acceptedAt":1797344315983,"tripStartedAt":1797344681279,"tripEndedAt":1797345441066,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797343165218,"source":"99","price":10.8,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797343259636,"tripStartedAt":1797343649496,"tripEndedAt":1797343873143,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797342058189,"source":"99","price":11.1,"dyn":1.3,"entryType":"offer","accepted":true,"acceptedAt":1797342067085,"tripStartedAt":null,"tripEndedAt":null,"canceledAt":1797342084810,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797341860305,"source":"99","price":25.61,"entryType":"bonus","accepted":false,"acceptedAt":null,"tripStartedAt":null,"tripEndedAt":null,"origin":"14d46ada-b789-43ee-93c4-fbbcdb38b796","note":"multiplica fase 2 (43%)"},
{"time":1797341398757,"source":"99","price":14.8,"dyn":1.8,"entryType":"offer","accepted":true,"acceptedAt":1797341405890,"tripStartedAt":null,"tripEndedAt":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797341083674,"source":"99","price":10.9,"dyn":1.6,"entryType":"offer","accepted":true,"acceptedAt":1797341092353,"tripStartedAt":null,"tripEndedAt":null,"canceledAt":1797341673333,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797340321987,"source":"99","price":9.4,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797340321987,"tripStartedAt":1797340375100,"tripEndedAt":1797341175682,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":"Corrida aceita (1º teste \"Corrida aceita ou Chegue antes de\") sem oferta lida — confira o valor"},
{"time":1797339716396,"source":"99","price":7.4,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797339718940,"tripStartedAt":1797339954259,"tripEndedAt":1797340303868,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797338185952,"source":"99","price":10.2,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797338191761,"tripStartedAt":1797338671072,"tripEndedAt":1797339722909,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797337008622,"source":"99","price":9.77,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797337012719,"tripStartedAt":1797337479271,"tripEndedAt":1797338113646,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797335680714,"source":"99","price":12,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797335693889,"tripStartedAt":1797335969348,"tripEndedAt":1797336963390,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797333123758,"source":"99","price":21.6,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797333127462,"tripStartedAt":1797333586149,"tripEndedAt":1797334847345,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797332510205,"source":"99","price":9,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797332510205,"tripStartedAt":1797332985584,"tripEndedAt":1797333561789,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":"Corrida encadeada (1º teste \"Corrida aceita ou Chegue antes de\") sem oferta lida — informe valor, distância e tempo"},
{"time":1797330905124,"source":"99","price":18.4,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797330910957,"tripStartedAt":1797331190699,"tripEndedAt":1797332699053,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797330600000,"source":"99","price":10.29,"entryType":"bonus","accepted":false,"acceptedAt":null,"tripStartedAt":null,"tripEndedAt":null,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":"Multiplica 99 fase 1(18%)"},
{"time":1797330158237,"source":"99","price":9.3,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797330162902,"tripStartedAt":1797330514180,"tripEndedAt":1797331013879,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797328984310,"source":"99","price":14.43,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797328988260,"tripStartedAt":1797329369875,"tripEndedAt":1797330072205,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797328352108,"source":"99","price":11.5,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797328355014,"tripStartedAt":1797328562178,"tripEndedAt":1797329125321,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797327283656,"source":"99","price":11.4,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797327289961,"tripStartedAt":1797327505669,"tripEndedAt":1797328460168,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797326475885,"source":"99","price":9,"dyn":1,"entryType":"offer","accepted":true,"acceptedAt":1797326551030,"tripStartedAt":1797326921354,"tripEndedAt":1797327381045,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null},
{"time":1797325745493,"source":"99","price":7.5,"dyn":1.1,"entryType":"offer","accepted":true,"acceptedAt":1797325751282,"tripStartedAt":1797326041814,"tripEndedAt":1797326345159,"origin":"dd7c0193-f801-4f84-83d2-c6ebca1abf93","note":null}
]"""

    private val config = Campaign99.parse(
        """{"day":"2026-12-15","start":"06:00","end":"10:00","phases":[{"rides":6,"pct":18},{"rides":4,"pct":42},{"rides":4,"pct":73}],"cap":300,"tfMin":80,"adjust":0,"updatedAt":1}""")!!

    private val phone = "dd7c0193-f801-4f84-83d2-c6ebca1abf93"
    private val tablet = "14d46ada-b789-43ee-93c4-fbbcdb38b796"
    private val now = java.util.Calendar.getInstance().apply { set(2026, 11, 15, 13, 0, 0) }.timeInMillis

    private fun newCard(t: Long, v: Double, note: String) = Store.bonusCardJson(t, "99", v, note)

    /** Sem os dois cards lançados à mão. */
    private fun withoutManual(): JSONArray {
        val a = JSONArray(real)
        val out = JSONArray()
        for (i in 0 until a.length()) a.getJSONObject(i).takeIf { it.optString("entryType") != "bonus" }?.let { out.put(it) }
        return out
    }

    private fun bonuses(arr: JSONArray) = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("entryType") == "bonus" }

    @Test
    fun faseCumpridaCriaOCardDeBonus() {
        val arr = withoutManual()
        val made = Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard)
        assertEquals(2, made.size)
        val (f1, f2) = made
        assertEquals(0, f1.optInt("campaign99Phase"))
        assertEquals(11.24, f1.optDouble("price"), 0.001) // (7,50 ÷ 1,1 + 9 + 11,40 + 11,50 + 14,43 + 9,30) × 18%
        assertEquals("bonus", f1.optString("entryType"))
        assertEquals("99", f1.optString("source"))
        assertTrue(f1.optString("note").startsWith("Campanha 99 · fase 1 cumprida: +18% em 6 corridas"))
        assertEquals(1, f2.optInt("campaign99Phase"))
        assertEquals(25.62, f2.optDouble("price"), 0.001) // (18,40 + 9 + 21,60 + 12) × 42%
        // na hora do fim da corrida que fechou a fase, na ordem do histórico (do mais novo para o mais antigo)
        val times = (0 until arr.length()).map { arr.getJSONObject(it).optLong("time") }
        assertEquals(times.sortedDescending(), times)
        val endF1 = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { it.optString("entryType") != "bonus" }
            .map { it.optLong("tripEndedAt") }.filter { it > 0 }.sorted()[5]
        assertEquals(endF1 + 1000L, f1.optLong("time"))
        // fase 3: só 1 de 4 no horário (a das 10:02 já é fora) — sem card
        assertEquals(2, bonuses(arr).size)
        // 2ª vez: nada muda
        assertTrue(Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard).isEmpty())
    }

    @Test
    fun cardLancadoAMaoNaoDuplica() {
        val arr = JSONArray(real) // "Multiplica 99 fase 1(18%)" e "multiplica fase 2 (43%)"
        assertTrue(Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard).isEmpty())
        assertEquals(2, bonuses(arr).size)
    }

    @Test
    fun soOAparelhoQueLeuCria() {
        assertTrue(Campaign99.applyPhaseCards(config, withoutManual(), now, tablet, ::newCard).isEmpty())
    }

    @Test
    fun foraDoDiaNadaAcontece() {
        val amanha = now + 24 * 3600_000L
        assertTrue(Campaign99.applyPhaseCards(config, withoutManual(), amanha, phone, ::newCard).isEmpty())
    }

    @Test
    fun finalizacaoAbaixoDaMinimaNaoCria() {
        val arr = withoutManual()
        // 3 aceitas canceladas no horário: 11 concluídas em 14 = 79% (mínimo 80%)
        for (k in 0 until 3) arr.put(JSONObject().put("time", now - 3 * 3600_000L - k).put("source", "99").put("accepted", true)
            .put("acceptedAt", java.util.Calendar.getInstance().apply { set(2026, 11, 15, 9, 0, k) }.timeInMillis)
            .put("canceledAt", java.util.Calendar.getInstance().apply { set(2026, 11, 15, 9, 5, k) }.timeInMillis))
        assertTrue(Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard).isEmpty())
    }

    @Test
    fun cardAutomaticoAcompanhaOValorEnquantoNaoEditado() {
        val arr = withoutManual()
        val (f1, _) = Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard)
        // motorista corrige o valor de uma corrida da fase 1 (9,30 → 10,30): o card acompanha
        (0 until arr.length()).map { arr.getJSONObject(it) }.first { kotlin.math.abs(it.optDouble("price") - 9.3) < 0.001 }.put("price", 10.3)
        val upd = Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard)
        assertEquals(1, upd.size)
        assertEquals(11.42, f1.optDouble("price"), 0.001)
        // editado pelo motorista (valor pago pela 99): fica como ele deixou
        f1.put("price", 10.29)
        (0 until arr.length()).map { arr.getJSONObject(it) }.first { kotlin.math.abs(it.optDouble("price") - 10.3) < 0.001 }.put("price", 9.3)
        assertTrue(Campaign99.applyPhaseCards(config, arr, now, phone, ::newCard).isEmpty())
        assertEquals(10.29, f1.optDouble("price"), 0.001)
    }
}
