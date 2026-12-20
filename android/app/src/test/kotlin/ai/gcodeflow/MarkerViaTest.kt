package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Marcador e texto reconhecido gravados no card (aceite, embarque e fim), e recuperados do diagnóstico de 14/12. */
class MarkerViaTest {

    @Test fun textoDoMarcador() {
        assertEquals("marcador 1º: \"Cobrar pagamento\"", RideMarkers.via(0, "Cobrar pagamento"))
        assertEquals("marcador 2º: \"Avaliar como anônimo\"", RideMarkers.via(1, "  Avaliar   como anônimo "))
        assertEquals("marcador 1º", RideMarkers.via(0, ""))
        assertEquals("marcador 1º", RideMarkers.via(0, null))
        assertEquals(40 + "marcador 1º: \"\"".length, RideMarkers.via(0, "x".repeat(80)).length)
    }

    private val log = listOf(
        "14/12/26 07:43:20.798 [v1.5.118+245] [MARCADOR] 99 Aceite: 1º teste \"Corrida aceita ou Chegue antes de\" (qualquer lugar, aparece na tela) → \"Corrida aceita\" às 14/12/26 07:43:20",
        "14/12/26 07:54:05.095 [v1.5.118+245] [99-OCR] DESCARTADA (preço não encontrado) | [07:54 99 MO, Rua Angola, 283, Jardim Almeida, Prado, 'ncipt, Av. Martins Júnior, km/h, R. Palmirina, A Ir, Oleo, R. Angola, Restaurante, Family, 1 min 10 m, 1\$1 Corrida em dinheiro, Cobrar pagamento, l 64, A, B, R]",
        "14/12/26 07:54:38.221 [v1.5.118+245] [MARCADOR] 99 Fim: 1º teste \"Finalizar corrida ou Cobrar pagamento ou Finalizar Pop ou Finalizar Plus ou Finalizar Comfort ou Finalizar Black ou Finalizar Top ou Finalizar Electric ou Finalizar Elétrico ou Finalizar Moto ou Finalizar Entrega\" (parte inferior, some da tela) → \"sumiu (visto até 14/12/26 07:54:05)\" às 14/12/26 07:54:05",
        "14/12/26 07:54:40.279 [v1.5.118+245] [MARCADOR] 99 Aceite: 1º teste \"Corrida aceita ou Chegue antes de\" (qualquer lugar, aparece na tela) → \"Chegue antes de O8:00\" às 14/12/26 07:54:40",
        "14/12/26 08:03:46.713 [v1.5.118+245] [MARCADOR] 99 Fim: 2º teste \"Avaliar como anônimo ou Como foi sua corrida\" (qualquer lugar, aparece na tela) → \"Avaliar como anônimo\" às 14/12/26 08:03:46",
    )

    private fun cards() = JSONArray()
        // Elaine: aceite 07:43:20, fim 07:54:05 sem marcador gravado
        .put(JSONObject("""{"time":1797244990230,"source":"99","acceptedAt":1797245000794,"acceptedVia":"marcador 1º","tripStartedAt":1797245310618,"tripStartedVia":"marcador 1º","tripEndedAt":1797245645108}"""))
        // R$ 11,10: aceite 07:54:40, fim 08:03:46
        .put(JSONObject("""{"time":1797245680276,"source":"99","acceptedAt":1797245680276,"acceptedVia":"marcador 1º","tripStartedAt":1797245788044,"tripStartedVia":"marcador 1º","tripEndedAt":1797246226714,"tripEndedVia":null}"""))
        // R$ 21,36: fim editado — não muda
        .put(JSONObject("""{"time":1797251231026,"source":"99","tripEndedAt":1797245645108,"tripEndedVia":"editado"}"""))

    @Test fun recuperaDoDiagnostico() {
        val arr = cards()
        val changed = Store.applyMarkerViaFromLog(arr, log)
        assertEquals(2, changed.size)
        val elaine = arr.getJSONObject(0)
        assertEquals("marcador 1º: \"Corrida aceita\"", elaine.optString("acceptedVia"))
        assertEquals("marcador 1º: \"Cobrar pagamento\"", elaine.optString("tripEndedVia")) // botão visto antes de sumir
        assertEquals("marcador 1º", elaine.optString("tripStartedVia")) // embarque sem linha no trecho: fica
        val r1110 = arr.getJSONObject(1)
        assertEquals("marcador 1º: \"Chegue antes de O8:00\"", r1110.optString("acceptedVia"))
        assertEquals("marcador 2º: \"Avaliar como anônimo\"", r1110.optString("tripEndedVia"))
        assertEquals("editado", arr.getJSONObject(2).optString("tripEndedVia"))
        // Segunda vez: nada muda
        assertTrue(Store.applyMarkerViaFromLog(arr, log).isEmpty())
    }

    @Test fun origemDoFimViajaNaSincronizacao() {
        val local = JSONObject("""{"time":1,"tripEndedAt":5,"updatedAt":10}""")
        val remote = JSONObject("""{"time":1,"tripEndedAt":5,"tripEndedVia":"marcador 1º: \"Cobrar pagamento\"","updatedAt":9}""")
        assertEquals("marcador 1º: \"Cobrar pagamento\"", Store.mergeCard(local, remote).optString("tripEndedVia"))
    }
}
