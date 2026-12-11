package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 11/12: a 99 R$ 11,90 das 08:30 foi cancelada por um aviso "ok, corrida cancelada" de outro pedido, e o cancelamento
 * desfeito à mão voltava pela sincronização.
 */
class CancelSyncTest {
    private val min = 60_000L

    private fun accepted(time: Long, updatedAt: Long) = JSONObject().put("time", time).put("source", "99")
        .put("accepted", true).put("acceptedAt", time + 5_000L).put("price", 11.9).put("updatedAt", updatedAt)

    private fun canceled(o: JSONObject, at: Long, editedAt: Long?) = o.put("canceledAt", at)
        .put("canceledAtText", "08:43").put("canceledBy", "desconhecido").apply { if (editedAt != null) put("cancelEditedAt", editedAt) }

    private fun isCanceled(o: JSONObject) = !o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L

    @Test
    fun cancelamentoDesfeitoAquiNaoVoltaDoOutroAparelho() {
        // Tablet ainda com o cancelamento falso; celular desfez à mão depois
        val tablet = canceled(accepted(1_000L, 1_500L), 1_500L, 1_500L)
        val phone = accepted(1_000L, 2_000L).put("cancelEditedAt", 2_000L)
        // No tablet (recebe do celular) e no celular (recebe do tablet): fica sem cancelamento
        assertFalse(isCanceled(Store.mergeCard(JSONObject(tablet.toString()), JSONObject(phone.toString()))))
        assertFalse(isCanceled(Store.mergeCard(JSONObject(phone.toString()), JSONObject(tablet.toString()))))
    }

    @Test
    fun cancelamentoDesfeitoVenceEdicaoMaisNovaDeOutroCampo() {
        // O tablet editou o valor (mais recente) sem saber que o celular desfez o cancelamento antes
        val tablet = canceled(accepted(1_000L, 3_000L), 1_500L, 1_500L).put("price", 12.5)
        val phone = accepted(1_000L, 2_000L).put("cancelEditedAt", 2_000L)
        val merged = Store.mergeCard(JSONObject(phone.toString()), JSONObject(tablet.toString()))
        assertEquals(12.5, merged.getDouble("price"), 0.001)
        assertFalse(isCanceled(merged))
        assertEquals(2_000L, merged.getLong("cancelEditedAt"))
    }

    @Test
    fun cancelamentoNovoNoOutroAparelhoChega() {
        val phone = accepted(1_000L, 1_000L)
        val tablet = canceled(accepted(1_000L, 2_000L), 2_000L, 2_000L).put("canceledBy", "passageiro")
        val merged = Store.mergeCard(JSONObject(phone.toString()), JSONObject(tablet.toString()))
        assertTrue(isCanceled(merged))
        assertEquals("passageiro", merged.getString("canceledBy"))
    }

    @Test
    fun aparelhoAntigoSemCarimboAindaCompleta() {
        // Cards de antes do carimbo: o cancelamento lido só no outro aparelho continua chegando
        val phone = accepted(1_000L, 2_000L)
        val tablet = canceled(accepted(1_000L, 1_000L), 1_500L, null)
        assertTrue(isCanceled(Store.mergeCard(JSONObject(phone.toString()), JSONObject(tablet.toString()))))
    }

    @Test
    fun carimboSoQuandoOCancelamentoMuda() {
        val before = canceled(accepted(1_000L, 1_000L), 1_500L, null)
        val after = JSONObject(before.toString()).put("canceledAt", JSONObject.NULL)
        Store.stampUpdated(JSONArray().put(before), JSONArray().put(after), 9_000L)
        assertEquals(9_000L, after.getLong("cancelEditedAt"))

        val priceOnly = JSONObject(before.toString()).put("price", 13.0)
        Store.stampUpdated(JSONArray().put(before), JSONArray().put(priceOnly), 9_000L)
        assertFalse(priceOnly.has("cancelEditedAt"))

        val nowCanceled = accepted(2_000L, 2_000L)
        val prev = JSONObject(nowCanceled.toString())
        canceled(nowCanceled, 3_000L, null)
        Store.stampUpdated(JSONArray().put(prev), JSONArray().put(nowCanceled), 9_500L)
        assertEquals(9_500L, nowCanceled.getLong("cancelEditedAt"))
    }

    @Test
    fun avisoSemAutorSoValeLogoAposOAceite() {
        val t = 1_796_988_645_799L // 99 R$ 11,90, aceita às 08:30:50
        val arr = JSONArray().put(accepted(t, t))
        // 08:43:20: aceita há 12 min, sem início detectado → o aviso não é dela
        val age = Store.genericCancelTargetAge(arr, "99", t + 12 * min + 35_000L)!!
        assertTrue(age > Store.GENERIC_CANCEL_MAX_MS)
        // Passageiro desistiu 1 min depois do aceite: vale
        assertTrue(Store.genericCancelTargetAge(arr, "99", t + min)!! <= Store.GENERIC_CANCEL_MAX_MS)
        // Corrida iniciada ou já encerrada: nada a cancelar
        assertNull(Store.genericCancelTargetAge(JSONArray().put(accepted(t, t).put("tripStartedAt", t + 4 * min)), "99", t + 5 * min))
        assertNull(Store.genericCancelTargetAge(JSONArray().put(accepted(t, t).put("tripEndedAt", t + 9 * min)), "99", t + 10 * min))
        // Outra plataforma
        assertNull(Store.genericCancelTargetAge(arr, "Uber", t + min))
    }

    /**
     * 11/12 12:24: "Iniciar corrida" visto até 12:24:53 e a passageira cancelou. Se a próxima corrida for aceita antes de
     * a navegação confirmar o sumiço, o botão era da cancelada — não é o início da nova.
     */
    @Test
    fun botaoDaCorridaCanceladaNaoIniciaANova() {
        val seen = 1_797_002_693_858L // 12:24:53
        val cancelada = accepted(seen - 6 * min - 5_000L, seen).put("canceledAt", seen + 2_000L)
        val nova = accepted(seen + min, seen + min) // aceita às 12:25:5x
        assertTrue(Store.acceptedAfterIn(JSONArray().put(nova).put(cancelada), "99", seen))
        // Sem aceite depois do botão: o início vale
        assertFalse(Store.acceptedAfterIn(JSONArray().put(cancelada), "99", seen))
        assertFalse(Store.acceptedAfterIn(JSONArray().put(nova), "Uber", seen))
    }
}
