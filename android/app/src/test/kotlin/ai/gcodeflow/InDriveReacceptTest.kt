package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A tela de corrida aceita do inDrive reaparece até o embarque (19/11, R$ 114: 4 cards para uma corrida). */
class InDriveReacceptTest {
    private val base = 1_795_094_000_000L
    private fun min(m: Int) = base + m * 60_000L
    private val pickup = "Rua Vergueiro, 3185 (Vila Mariana, São Paulo - SP)"
    private val dropoff = "Avenida Paulista, 1578 (Bela Vista, São Paulo - SP)"
    private fun ride(time: Long, price: Double, accepted: Long?, started: Long? = null, ended: Long? = null,
                     canceled: Long? = null, pu: String = pickup, dr: String = dropoff) =
        JSONObject().put("time", time).put("source", "inDrive").put("price", price)
            .put("accepted", accepted != null).put("acceptedAt", accepted ?: JSONObject.NULL)
            .put("tripStartedAt", started ?: JSONObject.NULL).put("tripEndedAt", ended ?: JSONObject.NULL)
            .put("canceledAt", canceled ?: JSONObject.NULL)
            .put("pickupAddress", pu).put("dropoffAddress", dr)

    @Test
    fun reaparicaoAntesDoInicioEhAMesmaCorrida() {
        val arr = JSONArray().put(ride(min(0), 114.0, accepted = min(1)))
        assertEquals(min(0), Store.findActiveAcceptedIn(arr, "inDrive", pickup, dropoff, 114.0, min(5)))
        assertEquals(min(0), Store.findActiveAcceptedIn(arr, "inDrive", pickup, dropoff, 114.0, min(11)))
    }

    @Test
    fun semEnderecoNaTelaCasaPeloValor() {
        val arr = JSONArray().put(ride(min(0), 114.0, accepted = min(1)))
        assertEquals(min(0), Store.findActiveAcceptedIn(arr, "inDrive", null, null, 114.0, min(5)))
        assertNull(Store.findActiveAcceptedIn(arr, "inDrive", null, null, 30.0, min(5)))
    }

    @Test
    fun corridaJaIniciadaNaoAbsorveNovoAceite() {
        // Fim perdido da anterior: a corrida nova com o mesmo embarque continua sendo nova (como antes)
        val arr = JSONArray().put(ride(min(0), 114.0, accepted = min(1), started = min(20)))
        assertNull(Store.findActiveAcceptedIn(arr, "inDrive", pickup, dropoff, 114.0, min(60)))
    }

    @Test
    fun encerradaCanceladaOuAntigaNaoContam() {
        assertNull(Store.findActiveAcceptedIn(JSONArray().put(ride(min(0), 20.0, min(1), ended = min(30))), "inDrive", pickup, dropoff, 20.0, min(40)))
        assertNull(Store.findActiveAcceptedIn(JSONArray().put(ride(min(0), 20.0, min(1), canceled = min(3))), "inDrive", pickup, dropoff, 20.0, min(5)))
        assertNull(Store.findActiveAcceptedIn(JSONArray().put(ride(min(0), 20.0, min(1))), "inDrive", pickup, dropoff, 20.0, min(200)))
    }

    @Test
    fun outroEmbarqueOuDestinoEhOutraCorrida() {
        val arr = JSONArray().put(ride(min(0), 20.0, accepted = min(1)))
        assertNull(Store.findActiveAcceptedIn(arr, "inDrive", "Rua Xavier Curado, 419 (Ipiranga, São Paulo - SP)", dropoff, 20.0, min(5)))
        assertNull(Store.findActiveAcceptedIn(arr, "inDrive", pickup, "Rua Xavier Curado, 419 (Ipiranga, São Paulo - SP)", 20.0, min(5)))
    }

    @Test
    fun ofertaNaoAceitaOuOutraPlataformaNaoContam() {
        assertNull(Store.findActiveAcceptedIn(JSONArray().put(ride(min(0), 20.0, null)), "inDrive", pickup, dropoff, 20.0, min(5)))
        assertNull(Store.findActiveAcceptedIn(JSONArray().put(ride(min(0), 20.0, min(1))), "Uber", pickup, dropoff, 20.0, min(5)))
    }
}

/** Regra do Send_Adress: o quadradinho ▪ marca o destino fixo (linha com número) na navegação da Uber. */
class NavSquareMarkerTest {
    @Test
    fun quadradinhoMarcaODestinoFixo() {
        assertEquals("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270",
            OfferParser.extractNavHeaderAddress(listOf("70 m", "Avenida Antônio Carlos, 50", "▪", "Rua Manoel Herculino Cunha, 210", "Guarulhos - SP, 07131-270")))
        assertEquals("Rua Manoel Herculino Cunha, 210",
            OfferParser.extractNavHeaderAddress(listOf("70 m", "▪ Rua Manoel Herculino Cunha, 210", "Navegar")))
    }

    @Test
    fun semNumeroNoMarcadorSegueABuscaNormal() {
        assertEquals("Rua Manoel Herculino Cunha, 210",
            OfferParser.extractNavHeaderAddress(listOf("▪ Avenida Antônio Carlos", "Rua Manoel Herculino Cunha, 210", "Navegar")))
    }
}
