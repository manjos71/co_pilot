package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayFieldsTest {
    @Test
    fun padraoEValidacao() {
        assertEquals(OverlayFields.DEFAULT.split(','), OverlayFields.parse(null))
        assertEquals(OverlayFields.DEFAULT.split(','), OverlayFields.parse("xyz,,"))
        assertEquals(listOf("km", "valor"), OverlayFields.parse(" KM ,valor,km,foo"))
        assertEquals("classica", OverlayFields.style(null))
        assertEquals("personalizada", OverlayFields.style("personalizada"))
    }

    @Test
    fun linhasDaTarja() {
        // Como na imagem: nota no cabeçalho, [hora, km] e [distância, tempo, valor]
        assertEquals(listOf(listOf("hora", "km"), listOf("distancia", "tempo", "valor")),
            OverlayFields.rows(OverlayFields.parse(OverlayFields.DEFAULT)))
        assertEquals(listOf(listOf("valor")), OverlayFields.rows(listOf("nota", "valor")))
        assertEquals(emptyList<List<String>>(), OverlayFields.rows(listOf("nota")))
    }

    @Test
    fun configuracaoSalvaEVolta() {
        val s = Settings(overlayStyle = "personalizada", overlayFields = "valor,hora")
        val back = Settings.fromJson(s.toJson())
        assertEquals("personalizada", back.overlayStyle)
        assertEquals("valor,hora", back.overlayFields)
        assertEquals("classica", Settings.fromMap(emptyMap<String, Any?>()).overlayStyle)
    }

    @Test
    fun tamanhoDasLetrasDaTarja() {
        val back = Settings.fromJson(Settings(overlayKmScale = 1.4, overlayDetailScale = 1.2).toJson())
        assertEquals(1.4, back.overlayKmScale, 0.001)
        assertEquals(1.2, back.overlayDetailScale, 0.001)
        assertEquals(1.0, Settings.fromMap(emptyMap<String, Any?>()).overlayKmScale, 0.001)
        assertEquals(1.8, Settings.fromMap(mapOf("overlayKmScale" to 5.0)).overlayKmScale, 0.001)
        // Cada aparelho tem o seu tamanho: não viaja na sincronização
        org.junit.Assert.assertTrue("overlayKmScale" in Store.DEVICE_SETTING_KEYS && "overlayDetailScale" in Store.DEVICE_SETTING_KEYS)
    }
}
