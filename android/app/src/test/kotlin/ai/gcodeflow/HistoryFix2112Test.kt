package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Correção autorizada de 21/12 ([HistoryFix2112]) e bônus creditado no dia seguinte ([Campaign99.creditLate]), com os valores reais. */
class HistoryFix2112Test {
    private fun card(time: Long, pick: String?, drop: String?, price: Double, pKm: Double = 1.0, tKm: Double = 2.0, conf: String? = "navegação") = JSONObject()
        .put("time", time).put("source", "99").put("entryType", "offer").put("accepted", true).put("manual", false).put("price", price)
        .put("pickupKm", pKm).put("tripKm", tKm).put("pickupAddress", pick ?: JSONObject.NULL).put("dropoffAddress", drop ?: JSONObject.NULL)
        .apply { conf?.let { put("dropoffAddressConfirmed", it) } }

    private val completa = 1797788858872L
    private val rewards = 1797865200000L
    private fun bonusCard(t: Long, v: Double, note: String) = Store.bonusCardJson(t, "99", v, note)
    private fun completaCard() = bonusCard(completa, 51.22,
        "Campanha 99 · Completa: 9 corridas, garantido R$ 161,00, ganho R$ 109,78 (estimado; confira o valor na 99)")
        .put("campaign99Completa", 1).put("campaign99Auto", 51.22)
    private fun rewardsCard(v: Double = 51.42) = bonusCard(rewards, v, "Recompensas do dia (central de ganhos da 99)").put("autoRewards", true)

    private fun history() = JSONArray()
        .put(rewardsCard())
        .put(card(1797863727344L, "Rua Granito, 337., Vila União", "R. Adolfo Noromai 3 100", 13.9, 0.0, 31.0).put("edited", true))
        .put(card(1797857736897L, "Rua Júlio Pariaot, 823, Vila Antonieta", "Rua Júlio Parigot, 823, Vila, Antonieta", 12.0, 1.4, 2.1).put("edited", true)
            .put("stopAddresses", JSONArray().put("T0:04 Never Gonr AV.")).put("stopCount", 1))
        .put(card(1797849328027L, "Rua Teresa Caseiro, 126, Jardim, Ema", "R. Lud9 9", 9.5))
        .put(completaCard())
        .put(card(1797782811749L, "Rua Samuel Ferreira de Freitas, 69, Jardim Vera", "Av. Ma 4", 11.2))

    private fun apply(arr: JSONArray, gone: Set<Long> = emptySet()) = HistoryFix2112.apply(arr, gone) { t, v, n -> bonusCard(t, v, n) }
    private fun find(arr: JSONArray, t: Long) = (0 until arr.length()).map { arr.getJSONObject(it) }.first { it.getLong("time") == t }

    @Test fun enderecosDistanciasEValorRiscado() {
        val arr = history()
        val r = apply(arr)
        val a = find(arr, 1797863727344L)
        assertEquals("Rua Granito, 337, Vila União, Guarulhos - SP", a.getString("pickupAddress"))
        assertTrue(a.getString("dropoffAddress").startsWith("UPA Paraiso Guarulhos, Avenida Silvestre Pires de Freitas"))
        assertFalse(a.has("dropoffAddressConfirmed"))
        assertEquals(0.87, a.getDouble("pickupKm"), 1e-9); assertEquals(4.1, a.getDouble("tripKm"), 1e-9)
        val b = find(arr, 1797857736897L)
        assertEquals(12.0, b.getDouble("price"), 1e-9); assertEquals("valor inicial riscado", 9.6, b.getDouble("listedPrice"), 1e-9)
        assertTrue(b.isNull("stopAddresses")); assertEquals(1, b.getInt("stopCount"))
        assertEquals("Rua Júlio Parigot, 823, Vila Antonieta, São Paulo - SP", b.getString("dropoffAddress"))
        // Sem prova do endereço certo: "não lido", com a leitura guardada à parte
        val c = find(arr, 1797782811749L)
        assertTrue(c.isNull("dropoffAddress")); assertEquals("Av. Ma 4", c.getString("dropoffAddressRaw"))
        assertEquals("Rua Samuel Ferreira de Freitas, 69, Jardim Vera", c.getString("pickupAddress"))
        assertTrue(r.recalc.map { it.getLong("time") }.containsAll(listOf(1797863727344L, 1797857736897L)))
        // Os cards de antes vão inteiros para a cópia
        val copy = (0 until r.before.length()).map { r.before.getJSONObject(it) }.first { it.getLong("time") == 1797863727344L }
        assertEquals("R. Adolfo Noromai 3 100", copy.getString("dropoffAddress")); assertEquals(31.0, copy.getDouble("tripKm"), 1e-9)
        // De novo, nada muda
        assertTrue(apply(Store.withoutTimes(arr, r.deleted).first).isEmpty)
    }

    @Test fun bonusSoNoDiaEmQueFoiConquistado() {
        val arr = history()
        val r = apply(arr)
        val c = find(arr, completa)
        assertEquals(51.42, c.getDouble("price"), 1e-9)
        assertTrue(c.getString("note"), c.getString("note").endsWith("(pago pela 99 em 21/12)"))
        assertEquals(listOf(rewards), r.deleted)
        // A central de ganhos lida de novo no dia 21 não recria a recompensa
        val left = Store.withoutTimes(arr, r.deleted).first
        val (late, changed) = Campaign99.creditLate(left, Campaign99.startOfDay(rewards), 51.42, 0.0, 0.0)
        assertEquals(51.42, late, 1e-9); assertTrue(changed.isEmpty())
        assertEquals(0.0, Store.missingRewards(161.12 - late, 51.42 - late, 109.7), 0.001)
    }

    @Test fun cardDaCompletaExcluidoVoltaComOValorPago() {
        val arr = Store.withoutTimes(history(), listOf(completa)).first
        apply(arr)
        val c = find(arr, completa + 1)
        assertEquals(51.42, c.getDouble("price"), 1e-9)
        // Na posição cronológica
        val times = (0 until arr.length()).map { arr.getJSONObject(it).getLong("time") }
        assertEquals(times.sortedDescending(), times)
    }

    @Test fun recompensaQueOMotoristaJaExcluiu_soAcertaOBonusDe2012() {
        val arr = Store.withoutTimes(history(), listOf(rewards)).first
        val r = apply(arr, gone = setOf(rewards))
        assertTrue(r.deleted.isEmpty())
        val c = find(arr, completa)
        assertEquals(51.42, c.getDouble("price"), 1e-9); assertEquals(Campaign99.startOfDay(rewards), c.getLong("campaign99PaidDay"))
        // Central de ganhos aberta de novo no mesmo dia: não volta como ganho de hoje
        val (late, changed) = Campaign99.creditLate(arr, Campaign99.startOfDay(rewards), 51.42, 0.0, 0.0)
        assertEquals(51.42, late, 1e-9); assertTrue(changed.isEmpty())
        // Sem a exclusão, a falta do card não prova nada; e os dois excluídos ficam excluídos
        val none = Store.withoutTimes(history(), listOf(rewards)).first
        apply(none)
        assertEquals(51.22, find(none, completa).getDouble("price"), 1e-9)
        val both = Store.withoutTimes(history(), listOf(rewards, completa)).first
        apply(both, gone = setOf(rewards, completa))
        assertTrue((0 until both.length()).none { both.getJSONObject(it).optString("entryType") == "bonus" })
    }

    @Test fun recompensaRecriadaEmOutroHorarioTambemSai() {
        val again = rewards + 2 * 3600_000L + 611_000L // a versão antiga recriou às 14:10
        val arr = Store.withoutTimes(history(), listOf(rewards)).first.let { a -> JSONArray().put(rewardsCard().put("time", again)).apply { for (i in 0 until a.length()) put(a.get(i)) } }
        val r = apply(arr, gone = setOf(rewards))
        assertEquals(listOf(again), r.deleted)
        assertEquals(51.42, find(arr, completa).getDouble("price"), 1e-9)
        // Editada pelo motorista: fica
        val mine = history()
        find(mine, rewards).put("edited", true)
        assertTrue(apply(mine).deleted.isEmpty())
        assertEquals(51.22, find(mine, completa).getDouble("price"), 1e-9)
    }

    @Test fun recompensaDeHojeAlemDaCompletaFica() {
        val arr = Store.withoutTimes(history(), listOf(rewards)).first.let { a -> JSONArray().put(rewardsCard(71.42)).apply { for (i in 0 until a.length()) put(a.get(i)) } }
        val r = apply(arr)
        assertTrue(r.deleted.isEmpty())
        assertEquals(20.0, find(arr, rewards).getDouble("price"), 1e-9)
    }

    @Test fun oQueOMotoristaJaAcertouFica() {
        val arr = history()
        find(arr, 1797849328027L).put("dropoffAddress", "Rua Certa da Silva, 10, Centro").put("edited", true)
        find(arr, 1797863727344L).put("tripKm", 4.0)
        find(arr, completa).put("price", 50.0)
        apply(arr)
        assertEquals("Rua Certa da Silva, 10, Centro", find(arr, 1797849328027L).getString("dropoffAddress"))
        assertEquals(4.0, find(arr, 1797863727344L).getDouble("tripKm"), 1e-9)
        assertEquals("valor escrito à mão fica", 50.0, find(arr, completa).getDouble("price"), 1e-9)
    }

    @Test fun leituraRecusadaNaoVoltaDaCopiaAntigaDoOutroAparelho() {
        // Rótulos do mapa que parecem rua sem número: "R. Carlos 9", "R. Benjamin José 1"…
        for (bad in listOf("R. Carlởs 9", "AV. Dr. 4", "Av. Ma 4", "R. Porto Amazonas o 50,1! 100", "Rua Conselheiro Moreir... 9", "R. Bele s.! 67")) {
            val old = card(1797730369038L, "Rua Boa, 10, Centro", bad, 11.0)
            val here = JSONObject(old.toString())
            apply(JSONArray().put(here))
            assertTrue(bad, here.isNull("dropoffAddress"))
            Store.completeCard(here, old)
            assertTrue("$bad voltou", here.isNull("dropoffAddress")); assertEquals(bad, CardAddress.str(here, "dropoffAddressRaw"), here.getString("dropoffAddressRaw"))
            // Card daqui sem nada no destino: o rótulo do outro aparelho entra só como leitura recusada
            val blank = card(1797730369038L, "Rua Boa, 10, Centro", null, 11.0)
            Store.completeCard(blank, old)
            assertTrue(blank.isNull("dropoffAddress")); assertFalse(blank.isNull("dropoffAddressRaw"))
        }
        // O endereço certo do outro aparelho continua completando
        val blank = card(1797730369038L, "Rua Boa, 10, Centro", null, 11.0)
        Store.completeCard(blank, card(1797730369038L, "Rua Boa, 10, Centro", "Rua Falcão Dourado, 77, Parque Continental", 11.0))
        assertEquals("Rua Falcão Dourado, 77, Parque Continental", blank.getString("dropoffAddress"))
    }

    @Test fun outrosCardsLidosPeloApp() {
        val t = 1797800000000L
        val junk = card(t, "30 o Preço justo", "Rua Açucena 951 (Jardim das Flores)", 20.0, conf = null).put("source", "inDrive")
        val commas = card(t - 1, "Avenida Benjamin Harris, Hunicutt, 1750, Jardim Adriana", "Rua Boa, 10, Vila, Augusta", 20.0, conf = null)
        val label = card(t - 2, "Rua Boa, 10", "R. Chuva e S 60100", 20.0)
        val typed = card(t - 3, "Casa da Dona Rita", "Av., Brasil", 20.0, conf = null).put("edited", true)
        val place = card(t - 4, "Rua Boa, 10", "Condomínio Maria Eugênia, Rua José 3", 20.0)
        val arr = JSONArray().put(junk).put(commas).put(label).put(typed).put(place)
        apply(arr)
        assertTrue(junk.isNull("pickupAddress")); assertEquals("30 o Preço justo", junk.getString("pickupAddressRaw"))
        assertEquals("Rua Açucena 951 (Jardim das Flores)", junk.getString("dropoffAddress"))
        assertEquals("Avenida Benjamin Harris Hunicutt, 1750, Jardim Adriana", commas.getString("pickupAddress"))
        assertEquals("Rua Boa, 10, Vila Augusta", commas.getString("dropoffAddress"))
        assertTrue("rótulo do mapa que ficou no lugar do destino", label.isNull("dropoffAddress"))
        assertEquals("Casa da Dona Rita", typed.getString("pickupAddress")); assertEquals("Av., Brasil", typed.getString("dropoffAddress"))
        assertEquals("Condomínio Maria Eugênia, Rua José 3", place.getString("dropoffAddress"))
    }

    // ------------------------------------------------------------------ bônus creditado no dia seguinte

    private val day = Campaign99.startOfDay(rewards)

    @Test fun creditaNoCardDoDiaAnterior() {
        val c = completaCard()
        val (late, changed) = Campaign99.creditLate(JSONArray().put(c), day, 51.42, 0.0, 0.0)
        assertEquals(51.42, late, 1e-9); assertEquals(1, changed.size)
        assertEquals(51.42, c.getDouble("price"), 1e-9); assertEquals(day, c.getLong("campaign99PaidDay"))
        // No outro dia não desconta de novo
        assertEquals(0.0, Campaign99.creditLate(JSONArray().put(c), day + 24 * 3600_000L, 51.42, 0.0, 0.0).first, 1e-9)
    }

    @Test fun recompensaDeOutraCoisaNaoVaiParaACompleta() {
        val c = completaCard()
        assertEquals(0.0, Campaign99.creditLate(JSONArray().put(c), day, 10.0, 0.0, 0.0).first, 1e-9)
        assertEquals(51.22, c.getDouble("price"), 1e-9)
        // R$ 10 de hoje já registrados e depois a Completa creditada: só o que entrou é dela
        val (late, _) = Campaign99.creditLate(JSONArray().put(c), day, 61.42, 0.0, 10.0)
        assertEquals(51.42, late, 1e-9)
    }

    @Test fun semCampanhaOntemNadaMuda() {
        val c = bonusCard(completa, 30.0, "Indicação de amigo")
        assertEquals(0.0, Campaign99.creditLate(JSONArray().put(c), day, 28.0, 0.0, 0.0).first, 1e-9)
        assertFalse(c.has("campaign99Paid"))
    }

    @Test fun fasesDaMultiplicaCreditadasJuntas() {
        val f1 = bonusCard(completa - 3600_000L, 12.0, "Campanha 99 · fase 1 cumprida").put("campaign99Phase", 0).put("campaign99Auto", 12.0)
        val f2 = bonusCard(completa, 20.0, "Campanha 99 · fase 2 cumprida").put("campaign99Phase", 1).put("campaign99Auto", 20.0)
        val (late, changed) = Campaign99.creditLate(JSONArray().put(f2).put(f1), day, 32.3, 0.0, 0.0)
        assertEquals(32.3, late, 1e-9); assertEquals(2, changed.size)
        assertEquals(32.3, f1.getDouble("price") + f2.getDouble("price"), 1e-9)
    }

    @Test fun lancadoAMaoFicaComOValorDoMotorista() {
        val c = bonusCard(completa, 51.0, "Completa de domingo")
        val (late, _) = Campaign99.creditLate(JSONArray().put(c), day, 51.42, 0.0, 0.0)
        assertEquals("o crédito de hoje é o dela", 51.42, late, 1e-9)
        assertEquals(51.0, c.getDouble("price"), 1e-9)
    }

    // ------------------------------------------------------------------ tempo desde o início do deslocamento

    @Test fun encadeadaContaDesdeQueOAnteriorDesceu() {
        val min = 60_000L
        val t = 1797850000000L
        fun ride(at: Long, s: Long, e: Long) = card(at, null, null, 10.0).put("acceptedAt", at).put("tripStartedAt", s).put("tripEndedAt", e)
        val first = ride(t, t + 5 * min, t + 20 * min)
        val next = ride(t + 15 * min, t + 27 * min, t + 40 * min)
        val arr = JSONArray().put(next).put(first)
        assertEquals(t + 20 * min, Store.previousEndIn(arr, next))
        assertEquals(7 to 13, Store.minutesFromStamps(next, Store.previousEndIn(arr, next)))
        assertEquals(0L, Store.previousEndIn(arr, first))
        assertEquals(5 to 15, Store.minutesFromStamps(first, 0L))
    }
}
