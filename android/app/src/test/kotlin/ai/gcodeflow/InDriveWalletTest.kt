package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Carteira do inDrive: a taxa de cada corrida concluída sai do saldo; recargas somam; aviso antes de ficar negativo. */
class InDriveWalletTest {
    private val pct = 12.81
    private val t0 = 1_000_000L

    private fun ride(
        price: Double, end: Long? = null, start: Long? = t0 + 1, source: String = "inDrive",
        feePct: Double? = null, canceled: Long? = null, accepted: Boolean = true,
    ) = JSONObject().put("time", t0).put("source", source).put("price", price).put("accepted", accepted)
        .apply {
            if (start != null) put("tripStartedAt", start)
            if (end != null) put("tripEndedAt", end)
            if (feePct != null) put("feePct", feePct)
            if (canceled != null) put("canceledAt", canceled)
        }

    @Test
    fun exemploDoMotorista_saldoDe5ComCorridaDe100FicaNegativo() {
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0)
        val hist = JSONArray()
        // Oferta de R$ 100 na tela: depois dela o saldo fica 5 − 12,81 = −7,81
        assertEquals(-7.81, InDriveWallet.projected(w, hist, pct, t0 + 10, extraFee = 100.0 * pct / 100), 0.001)
        // Corrida feita e concluída: o saldo agora é −7,81
        val done = JSONArray().put(ride(100.0, end = t0 + 50))
        assertEquals(-7.81, InDriveWallet.balance(w, done, pct), 0.001)
    }

    @Test
    fun taxaDoCardValeNoLugarDaPadrao() {
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 10.0, t0)
        val hist = JSONArray().put(ride(100.0, end = t0 + 50, feePct = 1.0)) // "taxa de serviço 1%"
        assertEquals(9.0, InDriveWallet.balance(w, hist, pct), 0.001)
    }

    @Test
    fun soCorridasDoInDriveConcluidasDepoisDoSaldoInformado() {
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 50.0, t0)
        val hist = JSONArray()
            .put(ride(100.0, end = t0 - 10)) // antes do saldo informado: já está dentro dele
            .put(ride(100.0, end = t0 + 10, source = "Uber")) // Uber não usa a carteira
            .put(ride(100.0, start = null, end = null)) // aceita e não executada
            .put(ride(100.0, end = t0 + 20, canceled = t0 + 15)) // cancelada
            .put(ride(20.0, end = t0 + 30)) // conta: 2,562
        assertEquals(47.44, InDriveWallet.balance(w, hist, pct), 0.001)
    }

    @Test
    fun recargaSomaEDepoisDaCorrecaoNaoContaDeNovo() {
        var w = InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0)
        w = InDriveWallet.withRecharge(w, 20.0, t0 + 100)
        assertEquals(25.0, InDriveWallet.balance(w, JSONArray(), pct), 0.001)
        // Motorista corrige o saldo depois: a recarga anterior já está dentro do saldo informado
        w = InDriveWallet.withBase(w, 30.0, t0 + 200)
        assertEquals(30.0, InDriveWallet.balance(w, JSONArray(), pct), 0.001)
    }

    private fun accepted(price: Double, at: Long, vararg extra: Pair<String, Long>) =
        JSONObject().put("time", at).put("source", "inDrive").put("price", price).put("accepted", true).put("acceptedAt", at)
            .apply { extra.forEach { (k, v) -> put(k, v) } }

    @Test
    fun exemploDoMotorista_taxaSaiNoAceiteEVoltaNoCancelamento() {
        // R$ 20 na carteira, aceita corrida de R$ 100: já mostra 20 − 12,81 = 7,19
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 20.0, t0)
        val ride = accepted(100.0, t0 + 1_000)
        val hist = JSONArray().put(ride)
        assertEquals(7.19, InDriveWallet.balance(w, hist, pct, now = t0 + 2_000), 0.001)
        assertEquals(12.81, InDriveWallet.reservedFees(hist, pct, t0 + 2_000), 0.001)
        // Embarque e fim: continua 7,19 (não desconta duas vezes)
        ride.put("tripStartedAt", t0 + 60_000)
        assertEquals(7.19, InDriveWallet.balance(w, hist, pct, now = t0 + 70_000), 0.001)
        ride.put("tripEndedAt", t0 + 600_000)
        assertEquals(7.19, InDriveWallet.balance(w, hist, pct, now = t0 + 700_000), 0.001)
        // Cancelada (sem fim): a taxa volta
        val c = accepted(100.0, t0 + 1_000, "canceledAt" to t0 + 5_000)
        assertEquals(20.0, InDriveWallet.balance(w, JSONArray().put(c), pct, now = t0 + 6_000), 0.001)
    }

    @Test
    fun corridaAceitaAntesDoSaldoInformadoTambemDesconta() {
        // Motorista informou o saldo do app do inDrive (que só desconta no fim) com a corrida já aceita
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 20.0, t0 + 5_000)
        val hist = JSONArray().put(accepted(100.0, t0 + 1_000))
        assertEquals(7.19, InDriveWallet.balance(w, hist, pct, now = t0 + 6_000), 0.001)
    }

    @Test
    fun contrapropostasPendentes_soAUltimaDescontaENaoVeioNaoConta() {
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 20.0, t0)
        val a = accepted(100.0, t0 + 1_000)
        val b = accepted(50.0, t0 + 2_000)
        val hist = JSONArray().put(a).put(b)
        assertEquals(20.0 - 6.405, InDriveWallet.balance(w, hist, pct, now = t0 + 3_000), 0.01)
        // A de R$ 100 é a que veio (chegada); a de R$ 50 fica marcada como não veio
        a.put("arrivedAt", t0 + 120_000)
        b.put("bidNotTakenAt", t0 + 120_000)
        assertEquals(7.19, InDriveWallet.balance(w, hist, pct, now = t0 + 130_000), 0.001)
    }

    @Test
    fun corridaEsquecidaSemFimNaoPesaParaSempre() {
        val w = InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0)
        val hist = JSONArray().put(accepted(100.0, t0 + 5, "tripStartedAt" to t0 + 10))
        assertEquals(-7.81, InDriveWallet.projected(w, hist, pct, now = t0 + 60_000), 0.001)
        assertEquals(5.0, InDriveWallet.projected(w, hist, pct, now = t0 + 4 * 3600_000L), 0.001)
    }

    @Test
    fun juncaoEntreAparelhos_recargasSomamSemRepetirEBaseMaisRecenteVence() {
        val a = InDriveWallet.withRecharge(InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0), 20.0, t0 + 10)
        val b = InDriveWallet.withRecharge(InDriveWallet.withBase(InDriveWallet.empty(), 8.0, t0 + 5), 15.0, t0 + 20)
        val ab = InDriveWallet.merge(a, b)
        val ba = InDriveWallet.merge(b, a)
        assertEquals(8.0, ab.getDouble("base"), 0.0)
        assertEquals(43.0, InDriveWallet.balance(ab, JSONArray(), pct), 0.001) // 8 + 20 + 15
        assertEquals(InDriveWallet.balance(ab, JSONArray(), pct), InDriveWallet.balance(ba, JSONArray(), pct), 0.0)
        // Junção repetida não duplica recarga
        assertEquals(43.0, InDriveWallet.balance(InDriveWallet.merge(ab, b), JSONArray(), pct), 0.001)
    }

    @Test
    fun semSaldoInformadoNaoHaCarteira() {
        assertFalse(InDriveWallet.configured(InDriveWallet.empty()))
        assertTrue(InDriveWallet.configured(InDriveWallet.withBase(InDriveWallet.empty(), 0.0, t0)))
    }

    @Test
    fun valorDigitado() {
        assertEquals(20.0, InDriveWallet.parseAmount("20")!!, 0.0)
        assertEquals(7.81, InDriveWallet.parseAmount("7,81")!!, 0.0)
        assertEquals(1250.0, InDriveWallet.parseAmount("1.250,00")!!, 0.0)
        assertEquals(7.81, InDriveWallet.parseAmount("R$ 7,81")!!, 0.0)
        assertNull(InDriveWallet.parseAmount("0"))
        assertNull(InDriveWallet.parseAmount("abc"))
        assertNull(InDriveWallet.parseAmount(""))
    }

    @Test
    fun brl() {
        assertEquals("−R$ 7,81", InDriveWallet.brl(-7.81))
        assertEquals("R$ 5,00", InDriveWallet.brl(5.0))
    }

    // ------------------------------------------------- bônus (separado da carteira, paga as taxas primeiro)

    private fun done(time: Long, price: Double, end: Long) = JSONObject().put("time", time).put("source", "inDrive")
        .put("price", price).put("accepted", true).put("acceptedAt", time).put("tripStartedAt", time + 60_000)
        .put("tripEndedAt", end)

    @Test
    fun exemploDoMotorista_bonusDaCampanhaPagaATaxaEACarteiraFicaIntacta() {
        // 13/12: saldo informado R$ 2,37, recarga de R$ 19,10 e corridas com R$ 13,84 de taxa → carteira R$ 7,63.
        // 14/12 00:00: bônus da campanha (R$ 41) lançado como RECARGA (até a v1.5.118). Corrida de R$ 49 hoje.
        val midnight = t0 + 10 * 3600_000L
        var w = InDriveWallet.withBase(InDriveWallet.empty(), 2.37, t0)
        w = InDriveWallet.withRecharge(w, 19.1, t0 + 69_000)
        w = InDriveWallet.withRecharge(w, 41.0, midnight)
        val r49 = midnight + 3 * 3600_000L
        val hist = JSONArray()
            .put(done(t0 + 3600_000L, 108.04, t0 + 2 * 3600_000L)) // taxa 13,84
            .put(done(r49, 49.0, r49 + 30 * 60_000L)) // taxa 6,28
        // Antes: o bônus somava à carteira e a taxa saía dela (o erro que o motorista apontou)
        assertEquals(7.63 + 41.0 - 6.28, InDriveWallet.balance(w, hist, pct, now = r49 + 3600_000L), 0.01)

        // Agora: a recarga do crédito da campanha (id no início do dia em ponto) passa a ser bônus
        w = InDriveWallet.markCampaignCredits(w) { it == midnight }!!
        assertNull(InDriveWallet.markCampaignCredits(w) { it == midnight }) // já migrada
        val l = InDriveWallet.ledger(w, hist, pct, now = r49 + 3600_000L)
        assertEquals(7.63, l.balance, 0.001) // carteira como estava ontem
        assertEquals(34.72, l.bonus, 0.001) // 41 − 6,28
        assertEquals(6.28, l.paidByBonus[r49]!!, 0.001) // o motorista fica com os R$ 49 inteiros
        assertNull(l.paidByBonus[t0 + 3600_000L]) // corrida de ontem, antes do bônus: taxa saiu da carteira
    }

    @Test
    fun bonusMenorQueATaxa_pagaOQueTemEORestoSaiDaCarteira() {
        var w = InDriveWallet.withBase(InDriveWallet.empty(), 10.0, t0)
        w = InDriveWallet.withRecharge(w, 2.0, t0 + 10, bonus = true)
        val hist = JSONArray().put(done(t0 + 100, 100.0, t0 + 1_000)) // taxa 12,81
        val l = InDriveWallet.ledger(w, hist, pct, now = t0 + 2_000)
        assertEquals(0.0, l.bonus, 0.001)
        assertEquals(10.0 - 10.81, l.balance, 0.001)
        assertEquals(2.0, l.paidByBonus[t0 + 100]!!, 0.001)
    }

    @Test
    fun correcaoDoBonus_valeDaliEmDianteECorridaAntesContinuaPagaPeloBonus() {
        var w = InDriveWallet.withBase(InDriveWallet.empty(), 7.63, t0)
        w = InDriveWallet.withRecharge(w, 41.0, t0 + 10, bonus = true)
        val a = done(t0 + 100, 49.0, t0 + 1_000) // pago pelo bônus de 41
        // Motorista confere no inDrive e informa o bônus depois da corrida: R$ 30
        w = InDriveWallet.withBonus(w, 30.0, t0 + 2_000)
        val b = done(t0 + 3_000, 20.0, t0 + 4_000) // taxa 2,562, sai dos R$ 30 informados
        val l = InDriveWallet.ledger(w, JSONArray().put(a).put(b), pct, now = t0 + 5_000)
        assertEquals(7.63, l.balance, 0.001)
        assertEquals(27.44, l.bonus, 0.001)
        assertEquals(6.28, l.paidByBonus[t0 + 100]!!, 0.001)
        assertEquals(2.56, l.paidByBonus[t0 + 3_000]!!, 0.001)
        // Bônus zerado (acabou): a próxima taxa sai da carteira
        val zero = InDriveWallet.withBonus(w, 0.0, t0 + 6_000)
        val c = done(t0 + 7_000, 20.0, t0 + 8_000)
        val l2 = InDriveWallet.ledger(zero, JSONArray().put(a).put(b).put(c), pct, now = t0 + 9_000)
        assertEquals(0.0, l2.bonus, 0.001)
        assertEquals(7.63 - 2.562, l2.balance, 0.01)
        assertNull(l2.paidByBonus[t0 + 7_000])
    }

    @Test
    fun taxaReservadaNoAceiteEOfertaNaTelaSaemDoBonusPrimeiro() {
        var w = InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0)
        w = InDriveWallet.withRecharge(w, 20.0, t0 + 10, bonus = true)
        val hist = JSONArray().put(accepted(100.0, t0 + 1_000)) // aceita, taxa 12,81 reservada
        val l = InDriveWallet.ledger(w, hist, pct, now = t0 + 2_000)
        assertEquals(5.0, l.balance, 0.001) // carteira intacta
        assertEquals(7.19, l.bonus, 0.001)
        assertEquals(12.81, l.reservedFromBonus, 0.001)
        // Oferta de R$ 100 na tela: o bônus que resta (7,19) paga parte; a carteira fica 5 − 5,62
        assertEquals(-0.62, InDriveWallet.projected(w, hist, pct, t0 + 2_000, extraFee = 12.81), 0.001)
        // Oferta de R$ 20 (taxa 2,56): o bônus cobre, a carteira não muda
        assertEquals(5.0, InDriveWallet.projected(w, hist, pct, t0 + 2_000, extraFee = 2.562), 0.001)
    }

    @Test
    fun juncaoEntreAparelhos_bonusEMarcaDeBonusChegamAoOutro() {
        val midnight = t0 + 500
        // Aparelho A já migrou o crédito da campanha e informou o bônus; B ainda tem a recarga antiga
        val old = InDriveWallet.withRecharge(InDriveWallet.withBase(InDriveWallet.empty(), 7.63, t0), 41.0, midnight)
        val a = InDriveWallet.withBonus(InDriveWallet.markCampaignCredits(old) { it == midnight }!!, 34.72, t0 + 900)
        val ab = InDriveWallet.merge(old, a) // B recebe de A
        val ba = InDriveWallet.merge(a, old) // A recebe de B (versão antiga): não volta a ser recarga
        for (m in listOf(ab, ba)) {
            val l = InDriveWallet.ledger(m, JSONArray(), pct, now = t0 + 1_000)
            assertEquals(7.63, l.balance, 0.001)
            assertEquals(34.72, l.bonus, 0.001)
        }
        // Bônus informado mais recente vence
        val newer = InDriveWallet.withBonus(a, 20.0, t0 + 950)
        assertEquals(20.0, InDriveWallet.ledger(InDriveWallet.merge(a, newer), JSONArray(), pct, t0 + 1_000).bonus, 0.001)
        assertEquals(20.0, InDriveWallet.ledger(InDriveWallet.merge(newer, a), JSONArray(), pct, t0 + 1_000).bonus, 0.001)
    }

    @Test
    fun recargaDigitadaNaoViraBonus() {
        val w = InDriveWallet.withRecharge(InDriveWallet.withBase(InDriveWallet.empty(), 5.0, t0), 20.0, t0 + 1_234)
        assertNull(InDriveWallet.markCampaignCredits(w) { false })
        assertEquals(25.0, InDriveWallet.balance(w, JSONArray(), pct), 0.001)
    }
}
