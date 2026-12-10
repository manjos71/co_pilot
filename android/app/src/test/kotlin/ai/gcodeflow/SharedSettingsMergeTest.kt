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

    private fun maps(vararg m: JSONObject) = JSONObject().put("zoneMapsJson", JSONArray().apply { m.forEach { put(it) } }.toString())
    private fun zona(id: String, name: String, pts: Int, updatedAt: Long = 0L) = JSONObject().put("id", id).put("name", name)
        .put("polygonPoints", JSONArray().apply { repeat(pts) { put(JSONObject().put("lat", -23.44).put("lng", -46.54)) } })
        .apply { if (updatedAt > 0L) put("updatedAt", updatedAt) }
    private fun mapa(s: JSONObject, i: Int) = JSONArray(s.getString("zoneMapsJson")).getJSONObject(i)

    /** 01/12: o "Crepúsculo" editado no tablet continuava "Mapa 5" sem contorno no celular depois de sincronizar. */
    @Test fun mapaEditadoChegaAoOutroAparelho() {
        val celular = maps(zona("m5", "Mapa 5", 0), zona("m1", "Morros", 5))
        val tablet = maps(zona("m5", "Crepúsculo", 4), zona("m1", "Morros", 5))
        assertTrue(Store.mergeSharedSettings(celular, tablet, incomingNewer = true))
        assertEquals("Crepúsculo", mapa(celular, 0).getString("name"))
        assertEquals(4, mapa(celular, 0).getJSONArray("polygonPoints").length())
        assertEquals("Morros", mapa(celular, 1).getString("name"))
    }

    @Test fun semDataDeEdicaoValeAConfiguracaoMaisRecente() {
        val tablet = maps(zona("m5", "Crepúsculo", 4))
        Store.mergeSharedSettings(tablet, maps(zona("m5", "Mapa 5", 0)), incomingNewer = false)
        assertEquals("Crepúsculo", mapa(tablet, 0).getString("name"))
    }

    @Test fun mesmoMapaValeAEdicaoMaisRecente() {
        val celular = maps(zona("m5", "Celular", 3, updatedAt = 2_000L), zona("m6", "Outro", 3, updatedAt = 1_000L))
        val tablet = maps(zona("m5", "Tablet", 4, updatedAt = 1_000L), zona("m6", "Outro editado", 4, updatedAt = 3_000L),
            zona("m7", "Novo", 3))
        Store.mergeSharedSettings(celular, tablet, incomingNewer = true)
        assertEquals("Celular", mapa(celular, 0).getString("name")) // editado por último no celular: fica
        assertEquals("Outro editado", mapa(celular, 1).getString("name"))
        assertEquals("Novo", mapa(celular, 2).getString("name"))
        // Editado com a versão nova vence o antigo sem data, mesmo com configurações mais antigas
        val antigo = maps(zona("m5", "Antigo", 0))
        Store.mergeSharedSettings(antigo, maps(zona("m5", "Editado", 4, updatedAt = 5_000L)), incomingNewer = false)
        assertEquals("Editado", mapa(antigo, 0).getString("name"))
    }

    @Test fun ajustesDoAparelhoNaoViajam() {
        val tablet = JSONObject().put("tabletSplitMode", true).put("gpsWindow", "popup").put("workMode", "solo")
        Store.mergeSharedSettings(tablet, JSONObject().put("tabletSplitMode", false).put("gpsWindow", "full")
            .put("workMode", "both_multimedia"), incomingNewer = true)
        assertTrue(tablet.getBoolean("tabletSplitMode"))
        assertEquals("popup", tablet.getString("gpsWindow"))
        assertEquals("both_multimedia", tablet.getString("workMode")) // o modo de trabalho viaja
    }

    /** 07/12: a câmera grava só no aparelho onde foi ligada; o nº de corridas do passageiro vale para os dois. */
    @Test fun cameraFicaNoAparelhoNumeroDeCorridasViaja() {
        val celular = JSONObject().put("securityCamera", true).put("showPassengerTrips", true)
        Store.mergeSharedSettings(celular, JSONObject().put("securityCamera", false).put("showPassengerTrips", false),
            incomingNewer = true)
        assertTrue(celular.getBoolean("securityCamera"))
        assertEquals(false, celular.getBoolean("showPassengerTrips"))
    }
}
