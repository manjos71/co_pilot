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

    // 10/11/26 14:39 — card da 99 lido por OCR: endereços quebrados em várias linhas
    @Test
    fun noventaENoveMontaEnderecosPelaEstruturaDoCard() {
        val texts = listOf(
            "Pgto. no app", "R$10,92 *1,1x", "R$2,23/km", "R$1,53 Tarifa base dinâmica incl.",
            "* 4,91 539 corridas", "Perfil Premiumn", "5 min (948 m)", "X", "2",
            "Padariae Restaurante Donna", "Adriana, Avenida Brigadeiro Faria..", "11 min (3,9 km)",
            "Hospital Bom Clima - Ginecologia,", "Avenida Mariana Ubaldina do Esp...",
        )
        val (pickup, dropoff) = OfferParser.extractAddresses(texts, "99")
        assertEquals("Padariae Restaurante Donna, Adriana, Avenida Brigadeiro Faria..", pickup)
        assertEquals("Hospital Bom Clima - Ginecologia, Avenida Mariana Ubaldina do Esp...", dropoff)
        assertFalse(OfferParser.isLikelyAddress("* 4,91 539 corridas"))
    }

    @Test
    fun uberMontaEnderecosPelaEstruturaDoCard() {
        val texts = listOf(
            "Barra de legendas do app Uber Driver.", "UberX", "Exclusivo", "R$ 10,76", "Est. de R$2,76/km",
            "4,81 (282)", "Verificado", "+R$ 1,75 incluído", "1 min (0.1 km)", "Rua Ângela Papotto, Morros, Guarulhos",
            "12 minutos (3.8 km)", "Rua Joaquina de Jesus, 789, Taboão, Guarulhos", "Aceitar",
        )
        val (pickup, dropoff) = OfferParser.extractAddresses(texts, "Uber")
        assertEquals("Rua Ângela Papotto, Morros, Guarulhos", pickup)
        assertEquals("Rua Joaquina de Jesus, 789, Taboão, Guarulhos", dropoff)
    }

    @Test
    fun uberAvisosDoCardNaoEntramNoDestino() {
        // 06/12 11:04 fila do aeroporto: o destino virou "…, Guarulhos, Ganhe acesso prioritário à fila"
        val fila = listOf(
            "UberX", "R$ 26,08", "Est. de R$1,64/km", "4,85 (438)", "8 min (1.8 km)", "Terminal 2, Setor D1, Cumbica",
            "22 minutos (14.1 km)", "R. Terceiro-Sargento Francisco Luís Ribeiro Boennin, 80, Bosque Maia, Guarulhos",
            "Ganhe acesso prioritário à fila", "Tenho interesse",
        )
        val (pickup, dropoff) = OfferParser.extractAddresses(fila, "Uber")
        assertEquals("Terminal 2, Setor D1, Cumbica", pickup)
        assertEquals("R. Terceiro-Sargento Francisco Luís Ribeiro Boennin, 80, Bosque Maia, Guarulhos", dropoff)
        // 04/12 Radar de Viagens: "Viagem longa (mais de 45 min)" depois do destino
        val longa = listOf(
            "Novas solicitações", "UberX", "R$ 54,68", "1 h e 14 min • 27.6 km • Est. de R$1,98/km", "4,92 (783)",
            "+R$ 2,00 incluído", "6 min (1.7 km)", "Rua Vicenta Robles, Morros, Guarulhos",
            "1 h e 8 min (25.9 km)", "R. Santo Amaro, 503, Bela Vista, São Paulo", "Viagem longa (mais de 45 min)",
            "Tenho interesse",
        )
        assertEquals("R. Santo Amaro, 503, Bela Vista, São Paulo", OfferParser.parse(longa, "Uber")!!.dropoffAddress)
        // O aviso grudado no mesmo texto do endereço também sai
        assertEquals("Rua Oscar Barbosa, 187, Cabuçú, Guarulhos",
            OfferParser.cleanAddress("Rua Oscar Barbosa, 187, Cabuçú, Guarulhos, Ganhe acesso prioritário à fila"))
    }
}
