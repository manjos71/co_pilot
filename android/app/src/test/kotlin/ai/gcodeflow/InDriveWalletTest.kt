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
}
