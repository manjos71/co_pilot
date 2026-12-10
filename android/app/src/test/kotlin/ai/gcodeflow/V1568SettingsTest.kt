package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.5.68: corridas do passageiro na tarja, notificações com mapa por aparelho, backup só de mapas. */
class V1568SettingsTest {

    // ---------- tarja: nº de corridas ao lado da nota ----------

    @Test fun rotuloDasCorridasDoPassageiro() {
        assertEquals("438 corridas", OverlayFields.tripsLabel(438, plus = false))
        assertEquals("1 corrida", OverlayFields.tripsLabel(1, plus = false))
        assertEquals("+500 corridas", OverlayFields.tripsLabel(500, plus = true))
        assertEquals("passageiro novo", OverlayFields.tripsLabel(0, plus = false))
        assertNull(OverlayFields.tripsLabel(null, plus = false))
    }

    @Test fun tamanhoDaNotaEhDoAparelhoCorridasViajam() {
        val tablet = JSONObject().put("overlayRatingScale", 1.6).put("overlayShowTrips", true)
        Store.mergeSharedSettings(tablet, JSONObject().put("overlayRatingScale", 1.0).put("overlayShowTrips", false),
            incomingNewer = true)
        assertEquals(1.6, tablet.getDouble("overlayRatingScale"), 0.001)
        assertFalse(tablet.getBoolean("overlayShowTrips"))
    }

    // ---------- notificações com mapa ----------

    @Test fun notificacaoComMapaPorAparelho() {
        assertTrue(OfferNotificationController.enabledFor(isTablet = true, tablet = true, phone = false))
        assertFalse(OfferNotificationController.enabledFor(isTablet = false, tablet = true, phone = false))
        assertTrue(OfferNotificationController.enabledFor(isTablet = false, tablet = false, phone = true))
    }

    @Test fun ajusteDasNotificacoesViajaParaOOutroAparelho() {
        val celular = JSONObject().put("mapNotifTablet", true).put("mapNotifPhone", true).put("mapNotifBoth", true)
        assertTrue(Store.mergeSharedSettings(celular,
            JSONObject().put("mapNotifTablet", false).put("mapNotifPhone", true).put("mapNotifBoth", false), incomingNewer = true))
        assertFalse(celular.getBoolean("mapNotifTablet"))
        assertTrue(celular.getBoolean("mapNotifPhone"))
        assertFalse(celular.getBoolean("mapNotifBoth"))
    }

    @Test fun configuracoesNovasSalvamEVoltam() {
        val s = Settings(overlayRatingScale = 1.4, overlayShowTrips = false, mapNotifTablet = false, mapNotifPhone = true,
            mapNotifBoth = false)
        val back = Settings.fromJson(s.toJson())
        assertEquals(1.4, back.overlayRatingScale, 0.001)
        assertFalse(back.overlayShowTrips)
        assertFalse(back.mapNotifTablet)
        assertTrue(back.mapNotifPhone)
        assertFalse(back.mapNotifBoth)
        // Sem as chaves (versão antiga): tudo ligado, letra normal
        val old = Settings.fromJson("{}")
        assertEquals(1.0, old.overlayRatingScale, 0.001)
        assertTrue(old.overlayShowTrips && old.mapNotifTablet && old.mapNotifPhone && old.mapNotifBoth)
    }

    // ---------- backup só de mapas ----------

    private fun mapa(id: String, name: String, updatedAt: Long = 0L) =
        JSONObject().put("id", id).put("name", name).put("updatedAt", updatedAt)

    @Test fun restaurarMapasSomaNovosEAtualizaSoOsMaisRecentes() {
        val local = JSONArray().put(mapa("a", "Centro", 2_000L)).put(mapa("b", "Morros", 5_000L)).toString()
        val arquivo = JSONArray().put(mapa("a", "Centro editado", 3_000L)).put(mapa("b", "Morros velho", 1_000L))
            .put(mapa("c", "Aeroporto", 1_000L))
        val (merged, added, updated) = Store.mergeMapsBackup(local, arquivo)
        val names = JSONArray(merged).let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("name") } }
        assertEquals(listOf("Centro editado", "Morros", "Aeroporto"), names)
        assertEquals(1, added)
        assertEquals(1, updated)
    }

    @Test fun restaurarMapasSemMapasAquiTrazTodos() {
        val (merged, added, updated) = Store.mergeMapsBackup(null, JSONArray().put(mapa("a", "Centro")).put(mapa("b", "Morros")))
        assertEquals(2, JSONArray(merged).length())
        assertEquals(2, added)
        assertEquals(0, updated)
    }
}
