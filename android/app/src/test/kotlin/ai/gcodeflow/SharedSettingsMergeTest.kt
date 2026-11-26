package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 26/11: celular com custos vazios e 60 locais indesejados; tablet com custos do C3 e 55 locais. */
class SharedSettingsMergeTest {
    private val custos = """{"vehicle":"Citroën C3","fuelPrice":5.79,"kmPerLiter":7.2}"""

    @Test fun formularioZeradoContaComoVazio() {
        val zerado = """{"vehicle":"","fuelPrice":0.0,"kmPerLiter":0.0,"showOnOverlay":true,"ownership":"quitado"}"""
        val tablet = JSONObject().put("costConfigJson", custos)
        Store.mergeSharedSettings(tablet, JSONObject().put("costConfigJson", zerado), incomingNewer = true)
        assertEquals(custos, tablet.getString("costConfigJson"))
        val celular = JSONObject().put("costConfigJson", zerado)
        assertTrue(Store.mergeSharedSettings(celular, JSONObject().put("costConfigJson", custos), incomingNewer = false))
        assertEquals(custos, celular.getString("costConfigJson"))
    }

    @Test fun vazioNaoApagaPreenchidoMesmoSendoMaisRecente() {
        val tablet = JSONObject().put("costConfigJson", custos).put("geminiModel", "gemini-flash-lite-latest")
        val celular = JSONObject().put("costConfigJson", JSONObject.NULL).put("geminiModel", "gemini-3.5-flash-lite")
        Store.mergeSharedSettings(tablet, celular, incomingNewer = true)
        assertEquals(custos, tablet.getString("costConfigJson")) // custos do tablet ficam
        assertEquals("gemini-3.5-flash-lite", tablet.getString("geminiModel")) // valor preenchido mais recente vale
    }

    @Test fun preenchidoChegaOndeEstaVazio() {
        val celular = JSONObject().put("costConfigJson", JSONObject.NULL)
        assertTrue(Store.mergeSharedSettings(celular, JSONObject().put("costConfigJson", custos), incomingNewer = false))
        assertEquals(custos, celular.getString("costConfigJson"))
    }

    @Test fun locaisIndesejadosEMapasSaoSomados() {
        val a = JSONObject().put("blacklistedAddresses", JSONArray(listOf("Rua A", "Rua B")))
            .put("zoneMapsJson", JSONArray().put(JSONObject().put("id", "1").put("name", "Zona 1")).toString())
        val b = JSONObject().put("blacklistedAddresses", JSONArray(listOf("rua b", "Rua C")))
            .put("zoneMapsJson", JSONArray().put(JSONObject().put("id", "1").put("name", "Zona 1"))
                .put(JSONObject().put("id", "2").put("name", "Zona 2")).toString())
        Store.mergeSharedSettings(a, b, incomingNewer = false)
        assertEquals(3, a.getJSONArray("blacklistedAddresses").length())
        assertEquals(2, JSONArray(a.getString("zoneMapsJson")).length())
    }

    @Test fun ajustesDoAparelhoNaoViajam() {
        val tablet = JSONObject().put("tabletSplitMode", true).put("autoGpsBridge", true)
        Store.mergeSharedSettings(tablet, JSONObject().put("tabletSplitMode", false).put("autoGpsBridge", false), incomingNewer = true)
        assertTrue(tablet.getBoolean("tabletSplitMode") && tablet.getBoolean("autoGpsBridge"))
    }
}
