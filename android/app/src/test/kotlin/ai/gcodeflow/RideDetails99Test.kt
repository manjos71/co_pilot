package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tela de detalhes da corrida da 99, com as linhas que o OCR leu nas corridas de 20 e 21/12. */
class RideDetails99Test {
    private val before = listOf("07:50", "<", "Pop", "Independêr", "Mais", "Caroline>", "4,97 * 135 corridas", "9 SO.!100",
        "O Avenida Benjamin Harris Hunicutt", "1750, Jardim Adriana, Guarulhos - SP,", "07124-000, Brasil",
        "O Rua Pais de Linhares, 135, Jardim", "Maringa, São Paulo - SP, 03524-010,", "Brasil",
        "Cancelar Corrida", "Central de Ajuda", "Recusar novas Corridas")

    @Test fun doisEnderecosCompletos() {
        assertEquals(listOf("Avenida Benjamin Harris Hunicutt, 1750, Jardim Adriana, Guarulhos - SP",
            "Rua Pais de Linhares, 135, Jardim Maringa, São Paulo - SP"), RideDetails99.parse(before))
    }

    @Test fun nomeDeLugarCepComLetraEBrasilCortado() {
        val l = listOf("14:41 ( Glad You C", "<", "Pop", "Mais", "Gabriela leite", "4,89 * 76 corridas", "ORua Dourado, 236 Rua Dourado, 236,",
            "Vila operária, Guarulhos SP,", "07087-020, Brasil", "9 !100", "O EE Pedro Roberto Vaghi, Rua Falcão", "Dourado, 77 - Parque Continental IV,",
            "Guarulhos - SP, O7124-635, B", "Pagamento no app", "Central de Ajuda", "Recusar novas Corridas")
        val r = RideDetails99.parse(l)!!
        assertEquals(2, r.size)
        assertTrue(r[0], r[0].startsWith("Rua Dourado, 236"))
        assertTrue(r[0], r[0].contains("Vila operária"))
        assertEquals("EE Pedro Roberto Vaghi, Rua Falcão Dourado, 77 - Parque Continental IV, Guarulhos - SP", r[1])
    }

    @Test fun lugarSemNumero() {
        val l = listOf("11:39", "<", "Pop", "Hear Me Nc", "Mais", "roniel>", "4,85* 23 corridas", "O Rua Granito, 337, Vila União, Guaro", "- SP, 07145-250, Brasil",
            "UPA paraiso Guarulhos, Avenida", "Silvestre Pires de Freitas - Jardim", "Paraiso, Guarulhos - SP, Brasil", "Cancelar Corrida", ".! (100",
            "Central de Ajuda", "Recusar novas corridas")
        val r = RideDetails99.parse(l)!!
        assertTrue(r[0], r[0].startsWith("Rua Granito, 337, Vila União"))
        assertEquals("UPA paraiso Guarulhos, Avenida Silvestre Pires de Freitas - Jardim Paraiso, Guarulhos - SP", r[1])
    }

    @Test fun outrasTelasNao() {
        assertNull(RideDetails99.parse(listOf("Buscando", "4,97 * 135 corridas", "Rua X, 10", "Rua Y, 20")))
        assertNull(RideDetails99.parse(before.take(11) + before.takeLast(3))) // só um endereço: não decide
    }

    private val t0 = 1_797_850_000_000L
    private fun card(time: Long, pick: String?, drop: String?, start: Long? = null, end: Long? = null) = JSONObject().put("time", time).put("source", "99")
        .put("accepted", true).put("entryType", "offer").put("acceptedAt", time).put("tripStartedAt", start ?: JSONObject.NULL)
        .put("tripEndedAt", end ?: JSONObject.NULL).put("canceledAt", JSONObject.NULL)
        .put("pickupAddress", pick ?: JSONObject.NULL).put("dropoffAddress", drop ?: JSONObject.NULL)

    @Test fun vaiAoCardDaCorridaPelosEnderecos() {
        val now = t0 + 20 * 60_000L
        // Encadeadas: a tela aberta é da primeira, que já está em viagem
        val first = card(t0, "Rua Granito, 337, Vila União", "R. Adolfo Noromai 3 100", start = t0 + 60_000L).put("dropoffAddressConfirmed", "navegação")
        val next = card(t0 + 10 * 60_000L, "Rua Dourado, 236", "Rua Falcão Dourado, 77")
        val arr = JSONArray().put(next).put(first)
        val (o, legs) = RideDetails99.apply(arr, listOf("Rua Granito, 337, Vila União, Guarulhos - SP", "UPA Paraiso, Avenida Silvestre Pires de Freitas"), now)!!
        assertEquals(t0, o.getLong("time"))
        assertEquals(listOf("pickupAddress", "dropoffAddress"), legs)
        assertEquals("UPA Paraiso, Avenida Silvestre Pires de Freitas", first.getString("dropoffAddress"))
        assertEquals("detalhes", first.getString("dropoffAddressVia"))
        assertTrue(!first.has("dropoffAddressConfirmed"))
        assertEquals("Rua Dourado, 236", next.getString("pickupAddress"))
        // Mesma tela de novo: nada a mudar
        assertNull(RideDetails99.apply(arr, listOf("Rua Granito, 337, Vila União, Guarulhos - SP", "UPA Paraiso, Avenida Silvestre Pires de Freitas"), now))
    }

    @Test fun naoTrocaOQueOMotoristaEscreveuNemODoGps() {
        val o = card(t0, "Casa da Dona Rita", "Rua Boa Vista, 130").put("pickupAddressVia", "manual").put("dropoffAddressVia", "gps")
        assertNull(RideDetails99.apply(JSONArray().put(o), listOf("Rua A da Silva, 10", "Rua Boa Vista, 128, Centro, São Paulo - SP"), t0 + 60_000L))
        assertEquals("Casa da Dona Rita", o.getString("pickupAddress"))
    }

    @Test fun semNadaParecidoSoACorridaUnicaSemEnderecos() {
        val a = listOf("Rua A da Silva, 10, Centro", "Rua B de Souza, 20, Centro")
        assertNull(RideDetails99.apply(JSONArray().put(card(t0, "Rua Outra Coisa, 5", "Rua Mais Longe, 7")), a, t0 + 60_000L))
        val blank = card(t0, null, null)
        assertEquals(2, RideDetails99.apply(JSONArray().put(blank), a, t0 + 60_000L)!!.second.size)
        assertEquals(a[1], blank.getString("dropoffAddress"))
    }
}
