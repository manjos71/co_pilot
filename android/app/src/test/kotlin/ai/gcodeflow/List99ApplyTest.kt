package ai.gcodeflow

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** O que o motorista aceitou na conferência com a lista da 99 vai ao card; o que ele não aceitou fica como estava. */
class List99ApplyTest {
    private val now = 1_797_900_000_000L

    private fun card(block: JSONObject.() -> Unit = {}): JSONObject = JSONObject()
        .put("time", 1000L).put("source", "99").put("entryType", "offer").put("accepted", true).put("acceptedAt", 2000L).put("price", 9.6)
        .put("tripStartedAt", 300_000L).put("tripEndedAt", 900_000L).put("pickupMin", 5).put("tripMin", 15).put("pickupKm", 1.0).put("tripKm", 5.0)
        .put("pickupAddress", "Rua Granito, 337, Vila União").put("dropoffAddress", JSONObject.NULL).put("updatedAt", 10L).apply(block)

    @Test fun soOQueFoiAceitoMuda() {
        val o = card()
        assertTrue(RideList99.applyTo(o, mapOf("price" to 12.0), now))
        assertEquals(12.0, o.getDouble("price"), 0.001)
        assertEquals(9.6, o.getDouble("listedPrice"), 0.001)
        assertEquals("Rua Granito, 337, Vila União", o.getString("pickupAddress"))
        assertTrue(o.isNull("dropoffAddress"))
        assertFalse(RideList99.applyTo(card(), emptyMap<String, Any>(), now))
        // De novo o mesmo valor: nada muda
        val again = JSONObject(o.toString())
        assertFalse(RideList99.applyTo(again, mapOf("price" to 12.0), now))
    }

    @Test fun ajusteSobreAjuste_mantemOInicialRiscado_eValorInicialDesfaz() {
        val o = card { put("listedPrice", 9.6).put("price", 12.0) }
        RideList99.applyTo(o, mapOf("price" to 12.4), now)
        assertEquals(9.6, o.getDouble("listedPrice"), 0.001)
        assertEquals(12.4, o.getDouble("price"), 0.001)
        RideList99.applyTo(o, mapOf("price" to 9.6), now)
        assertEquals(9.6, o.getDouble("price"), 0.001)
        assertFalse(o.has("listedPrice"))
        val none = card { put("price", 0.0) }
        RideList99.applyTo(none, mapOf("price" to 9.5), now)
        assertEquals(9.5, none.getDouble("price"), 0.001)
        assertFalse(none.has("listedPrice"))
    }

    @Test fun endereco_passaPelaRegra_eRespeitaOExato() {
        val o = card { put("dropoffAddressRaw", "R. Adolfo 3 100").put("dropoffBairroCorreios", "Centro").put("pickupBairroCorreios", "Vila União") }
        RideList99.applyTo(o, mapOf("pickupAddress" to "Rua Granito, 337, Vila União, Guarulhos - SP", "dropoffAddress" to "Rua sem número, Centro"), now)
        assertEquals("lista", o.getString("pickupAddressVia"))
        assertEquals("Rua Granito, 337, Vila União, Guarulhos - SP", o.getString("pickupAddress"))
        assertEquals("Vila União", o.getString("pickupBairroCorreios")) // mesma rua: o bairro dos Correios continua valendo
        // Com o número informado pelo motorista: é dele, e a leitura recusada sai
        val typed = card { put("dropoffAddressRaw", "R. Adolfo 3 100").put("dropoffBairroCorreios", "Centro") }
        RideList99.applyTo(typed, mapOf("dropoffAddress" to "Avenida Silvestre Pires de Freitas, 40, Jardim Paraiso", "dropoffAddressTyped" to true), now)
        assertEquals("manual", typed.getString("dropoffAddressVia"))
        assertFalse(typed.has("dropoffAddressRaw"))
        assertFalse(typed.has("dropoffBairroCorreios"))
        for (via in listOf("gps", "manual")) {
            val exact = card { put("pickupAddressVia", via) }
            assertFalse(RideList99.applyTo(exact, mapOf("pickupAddress" to "Rua Outra, 1, Centro"), now))
        }
    }

    @Test fun distanciaETempoAceitos_eCorridaFeita() {
        val o = card { put("pickupMin", 0).put("tripMin", 0).put("tripKm", 0.0) }
        RideList99.applyTo(o, mapOf("minutes" to listOf(7, 12), "tripKm" to 4.1), now)
        assertEquals(7, o.getInt("pickupMin")); assertEquals(12, o.getInt("tripMin"))
        assertEquals(4.1, o.getDouble("tripKm"), 0.001)
        assertEquals("horários", o.getString("minutesVia"))
        // Oferta que a lista prova que foi feita: aceita na hora da leitura, com o fim, e concluída sem o início visto
        val offer = card { put("accepted", false).put("acceptedAt", JSONObject.NULL).put("tripStartedAt", JSONObject.NULL).put("tripEndedAt", JSONObject.NULL) }
        RideList99.applyTo(offer, mapOf("done" to 1_201_000L), now)
        assertTrue(offer.getBoolean("accepted"))
        assertEquals(1000L, offer.getLong("acceptedAt"))
        assertEquals("print", offer.getString("acceptedVia"))
        assertEquals(1_201_000L, offer.getLong("tripEndedAt"))
        // Card que já tinha início e fim: os horários dele ficam
        val done = card()
        assertFalse(RideList99.applyTo(done, mapOf("done" to 1L), now))
        assertEquals(900_000L, done.getLong("tripEndedAt"))
    }

    @Test fun desfazer_naoVoltaPelaSincronizacao() {
        val back = card { put("price", 0.0).put("pickupAddress", JSONObject.NULL).put("accepted", false).put("tripEndedAt", JSONObject.NULL) }
        val applied = JSONObject(back.toString())
        RideList99.applyTo(applied, mapOf("price" to 9.5, "pickupAddress" to "Rua Granito, 337, Vila União", "done" to 900_000L), now)
        applied.put("updatedAt", now)
        val undone = JSONObject(back.toString())
        RideList99.markCleared(undone, applied, now + 1)
        undone.put("updatedAt", now + 1)
        // O outro aparelho ainda tem a versão aceita: recebe a desfeita, mais nova, e não a completa com a dele
        val there = Store.mergeCard(JSONObject(applied.toString()), JSONObject(undone.toString()))
        assertNull(CardAddress.str(there, "pickupAddress"))
        assertEquals(0.0, there.optDouble("price"), 0.001)
        assertFalse(there.getBoolean("accepted"))
        assertTrue(there.isNull("tripEndedAt"))
        // E aqui a cópia antiga dele também não devolve nada
        val here = Store.mergeCard(JSONObject(undone.toString()), JSONObject(applied.toString()))
        assertNull(CardAddress.str(here, "pickupAddress"))
        assertEquals(0.0, here.optDouble("price"), 0.001)
        // Sem o desfazer, o campo vazio continua sendo completado pelo outro aparelho
        val normal = Store.mergeCard(JSONObject(back.toString()).put("updatedAt", now + 1), JSONObject(applied.toString()))
        assertEquals("Rua Granito, 337, Vila União", normal.getString("pickupAddress"))
        assertEquals(9.5, normal.getDouble("price"), 0.001)
    }
}
