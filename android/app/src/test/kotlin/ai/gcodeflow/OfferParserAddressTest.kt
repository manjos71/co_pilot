package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferParserAddressTest {
    @Test
    fun rotuloDeAcessibilidadeNaoEEndereco() {
        assertFalse(OfferParser.isLikelyAddress("Barra de legendas do app Uber Driver."))
        assertFalse(OfferParser.isLikelyAddress("Mapa do Google"))
        assertFalse(OfferParser.isLikelyAddress("Driver."))
    }

    @Test
    fun enderecosReaisContinuamValidos() {
        assertTrue(OfferParser.isLikelyAddress("R. Júlio Xavier Júnior, 430 - Jaçanã, São Paulo - SP, 02258-280, Brasil"))
        assertTrue(OfferParser.isLikelyAddress("Rua Haroldo Lôbo, 125"))
        assertTrue(OfferParser.isLikelyAddress("Av. Silvestre Pires de Freitas, Taboão, Guarulhos"))
        assertTrue(OfferParser.isLikelyAddress("Main Terminal, Aeroporto Deputado Freitas Nobre (CGH) - Vila Congonhas"))
        assertTrue(OfferParser.isLikelyAddress("Alameda dos Lírios 300"))
    }

    // 05:21:32 — embarque saiu como "arra de legendas do app Uber Driver."
    @Test
    fun uberIgnoraRotuloENaoCortaEmbarque() {
        val texts = listOf(
            "Barra de legendas do app Uber Driver.",
            "R. Júlio Xavier Júnior, 430 - Jaçanã, São Paulo - SP, 02258-280, Brasil",
            "Main Terminal, Aeroporto Deputado Freitas Nobre (CGH) - Vila Congonhas, São Paulo - SP, 04626-911, Brasil",
        )
        val (pickup, dropoff) = OfferParser.extractAddresses(texts, "Uber")
        assertEquals("R. Júlio Xavier Júnior, 430 - Jaçanã, São Paulo - SP, 02258-280, Brasil", pickup)
        assertTrue(dropoff!!.startsWith("Main Terminal"))
    }
}
