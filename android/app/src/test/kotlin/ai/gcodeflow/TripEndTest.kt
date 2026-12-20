package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Qual corrida uma tela de fim encerra. Caso real: inDrive 16/11 (R$ 100 virou "realizada" por engano). */
class TripEndTest {
    private val base = 1_794_800_000_000L
    private fun min(m: Int) = base + m * 60_000L
    private fun ride(time: Long, price: Double, accepted: Long? = null, started: Long? = null, ended: Long? = null, canceled: Long? = null) =
        JSONObject().put("time", time).put("source", "inDrive").put("price", price).put("entryType", "offer")
            .put("accepted", accepted != null)
            .put("acceptedAt", accepted ?: JSONObject.NULL).put("tripStartedAt", started ?: JSONObject.NULL)
            .put("tripEndedAt", ended ?: JSONObject.NULL).put("canceledAt", canceled ?: JSONObject.NULL)

    @Test
    fun telaDeFimNaoEncerraAceiteAntigoNuncaIniciado() {
        // Lista da mais recente para a mais antiga, como no histórico
        val arr = JSONArray()
            .put(ride(min(70), 17.0, accepted = min(77), started = min(80), canceled = min(91)))   // R$ 17: cancelada 10:00:10
            .put(ride(min(0), 100.0, accepted = min(1)))                                           // R$ 100: aceite falso 08:30, nunca iniciada
        assertNull(Store.pickTripToEnd(arr, "inDrive", min(91)))
    }

    @Test
    fun encerraAMaisRecenteEmAndamento() {
        val arr = JSONArray()
            .put(ride(min(60), 50.0, accepted = min(61), started = min(80)))
            .put(ride(min(0), 58.0, accepted = min(1), started = min(5), ended = min(40)))
        assertEquals(50.0, Store.pickTripToEnd(arr, "inDrive", min(120))!!.getDouble("price"), 0.0)
    }

    @Test
    fun semInicioDetectadoSoSeOAceiteForRecente() {
        val recente = JSONArray().put(ride(min(0), 20.0, accepted = min(1)))
        assertEquals(20.0, Store.pickTripToEnd(recente, "inDrive", min(40))!!.getDouble("price"), 0.0)
        assertNull(Store.pickTripToEnd(recente, "inDrive", min(200)))
    }

    @Test
    fun corridaEncadeadaUberAvaliacaoVaiParaAQueEstaRodando() {
        // 16/11: R$ 11,05 iniciada 15:26; R$ 6,03 aceita 15:36 durante ela; avaliação 15:42 é da R$ 11,05
        val arr = JSONArray()
            .put(ride(min(78), 6.03, accepted = min(78)))
            .put(ride(min(0), 11.05, accepted = min(1), started = min(68)))
        assertEquals(11.05, Store.pickTripToEnd(arr, "inDrive", min(84))!!.getDouble("price"), 0.0)
        // Depois, encerrada a R$ 11,05 e iniciada a R$ 6,03, a próxima avaliação é da R$ 6,03
        arr.getJSONObject(1).put("tripEndedAt", min(84))
        arr.getJSONObject(0).put("tripStartedAt", min(85))
        assertEquals(6.03, Store.pickTripToEnd(arr, "inDrive", min(89))!!.getDouble("price"), 0.0)
    }

    @Test
    fun toqueEmEncerrarSoValeParaCorridaIniciada() {
        // R$ 6,03: aceita e iniciada 15:42; "Encerrar UberX" 15:47 → encerra ela
        val iniciada = JSONArray().put(ride(min(0), 6.03, accepted = min(1), started = min(5)))
        assertEquals(6.03, Store.pickTripToEnd(iniciada, "inDrive", min(10), onlyStarted = true)!!.getDouble("price"), 0.0)
        // Aceita e ainda não iniciada: o toque não a encerra
        val naoIniciada = JSONArray().put(ride(min(0), 6.03, accepted = min(1)))
        assertNull(Store.pickTripToEnd(naoIniciada, "inDrive", min(10), onlyStarted = true))
    }

    @Test
    fun avaliacaoDesfazCancelamentoRecenteDeCorridaIniciada() {
        // 17/11 99: iniciada 07:18, "cancelada" 07:57:35 (aviso da oferta encadeada), avaliação 07:57:44
        val arr = JSONArray().put(ride(min(0), 30.0, accepted = min(1), started = min(9), canceled = min(48)))
        assertNull(Store.pickTripToEnd(arr, "inDrive", min(48)))
        assertEquals(30.0, Store.pickRecentlyCanceledStarted(arr, "inDrive", min(48))!!.getDouble("price"), 0.0)
        // Cancelada há mais de 15 min, ou nunca iniciada: não
        assertNull(Store.pickRecentlyCanceledStarted(arr, "inDrive", min(70)))
        val naoIniciada = JSONArray().put(ride(min(0), 17.0, accepted = min(1), canceled = min(10)))
        assertNull(Store.pickRecentlyCanceledStarted(naoIniciada, "inDrive", min(11)))
    }

    /** 20/12 99: R$ 16,20 encerrada 13:52:56; "Avaliar como anônimo" 13:55:57 concluía a R$ 16,10 aceita 13:48, sem embarque. */
    @Test
    fun avaliacaoLogoDepoisDoFimNaoConcluiAEncadeadaQueNaoComecou() {
        fun r(t: Long, p: Double, a: Long, s: Long? = null, e: Long? = null) = ride(t, p, accepted = a, started = s, ended = e).put("source", "99")
        val arr = JSONArray()
            .put(r(min(19), 16.1, a = min(19)))                                  // encadeada: aceita 13:48, sem embarque
            .put(r(min(0), 16.2, a = min(0), s = min(11), e = min(23)))           // 13:29 → fim 13:52
        assertNull(Store.pickTripToEnd(arr, "99", min(26)))                       // 3 min depois do fim: tela da anterior
        assertNull(Store.pickTripToEnd(arr, "99", min(28)))
        // Passado o tempo das telas da anterior, o fim sem embarque visto volta a valer para a encadeada
        assertEquals(16.1, Store.pickTripToEnd(arr, "99", min(29))!!.getDouble("price"), 0.0)
        // Com o embarque visto, a encadeada em andamento encerra normalmente
        arr.getJSONObject(0).put("tripStartedAt", min(25))
        assertEquals(16.1, Store.pickTripToEnd(arr, "99", min(26))!!.getDouble("price"), 0.0)
    }
}
