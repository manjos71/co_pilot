package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Calendar

/** Prints reais de detalhes de corrida (16/11/26) reconstruídos como linhas do OCR com a posição. */
class TripDetailsParserTest {
    private fun l(t: String, top: Int, left: Int = 60, h: Int = 40) = TripDetailsParser.Line(t, left, top, left + 400, top + h)
    private fun cal(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        Calendar.getInstance().apply { set(y, mo - 1, d, h, mi, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    @Test
    fun inDrive() {
        val lines = listOf(
            l("11:12", 10, 40, 30),
            l("seg., 16 nov. 2026", 110, 300), l("06:10", 160, 450, 30),
            l("Corrida urbana", 1080, 50, 60), l("Viagem · Concluído", 1150),
            l("Vila Bremen", 1230, 100), l("05:56", 1230, 880),
            l("Av. Três", 1320, 100), l("06:10", 1320, 880), l("Corações", 1370, 100),
            l("Duração", 1480, 100, 30), l("Distância", 1480, 600, 30),
            l("14 min", 1520, 100), l("4,3 km", 1520, 600),
            l("Rafaella", 1700, 250), l("Você avaliou:", 1820, 250),
        )
        val r = TripDetailsParser.parse(lines, 2340)
        assertEquals("inDrive", r.source)
        assertEquals(cal(2026, 11, 16, 5, 56), r.startMs)
        assertEquals(cal(2026, 11, 16, 6, 10), r.endMs)
        assertEquals(14, r.durationMin)
        assertEquals(4.3, r.distanceKm!!, 0.001)
        assertEquals("Vila Bremen", r.pickup)
        assertEquals("Av. Três Corações", r.dropoff)
        assertNull(r.price)
    }

    @Test
    fun uberDoisPrints() {
        val a = TripDetailsParser.parse(listOf(
            l("11:30", 10, 40, 30),
            l("Detalhes da viagem", 120, 150, 60),
            l("Uber X • 16 de nov. de 2026 • 6:51", 260),
            l("R$ 27,15", 330, 60, 80), l("Preço antecipado: R$ 27,09", 440),
            l("Você ganhou mais que a estimativa nesta viagem", 560, 160),
            l("Duração", 1560, 50, 36), l("Distância", 1560, 480, 36),
            l("29 min 57", 1620, 50), l("9.08 km", 1620, 480), l("segundos", 1670, 50),
        ), 2340)
        val b = TripDetailsParser.parse(listOf(
            l("Detalhes da viagem", 30, 160, 60),
            l("Av. Natalia Zarif, Jardim São", 260, 170), l("Geraldo - Guarulhos - SP, 07140-", 325, 170), l("040, Brasil", 390, 170),
            l("Terminal 3, Aeroporto", 510, 170), l("Internacional de São Paulo (GRU),", 575, 170), l("Guarulhos - SP, 07190-100, Brasil", 640, 170),
        ), 735)
        val r = TripDetailsParser.merge(a, b)
        assertEquals("Uber", r.source)
        assertEquals(27.15, r.price!!, 0.001)
        assertEquals(cal(2026, 11, 16, 6, 51), r.startMs)
        assertEquals(30, r.durationMin)
        assertEquals(cal(2026, 11, 16, 7, 21), r.endMs)
        assertEquals(9.08, r.distanceKm!!, 0.001)
        assertEquals("Av. Natalia Zarif, Jardim São Geraldo - Guarulhos - SP, 07140-040, Brasil", r.pickup)
        assertEquals("Terminal 3, Aeroporto Internacional de São Paulo (GRU), Guarulhos - SP, 07190-100, Brasil", r.dropoff)
    }

    @Test
    fun noventaENove() {
        val r = TripDetailsParser.parse(listOf(
            l("12/11 Valor da corrida Pagamento", 20, 40),
            l("12/11/2026 17:02", 100),
            l("Ganhos pagos no app", 160, 80),
            l("Pop Expresso", 220, 80, 50), l("R$16,98", 220, 780, 50),
            l("Rua Dr. João Ribeiro, Penha de França, São Paulo - SP", 290, 60),
            l("103 , Vila Granada, São Paulo - SP", 340, 60),
        ), 740)
        assertEquals("99", r.source)
        assertEquals(16.98, r.price!!, 0.001)
        assertEquals(cal(2026, 11, 12, 17, 2), r.startMs)
        assertEquals("Rua Dr. João Ribeiro, Penha de França, São Paulo - SP", r.pickup)
        assertEquals("103 , Vila Granada, São Paulo - SP", r.dropoff)
    }

    @Test
    fun paradasDoCardEEnderecoDaParada() {
        assertEquals(1, OfferParser.countStops("UberX | R$ 18,40 | Inclui parada | 5 min (1,2 km)"))
        assertEquals(2, OfferParser.countStops("R$ 30 | 2 paradas | 12 min"))
        assertEquals(0, OfferParser.countStops("R$ 30 | Parada obrigatória? não | 12 min".replace("Parada obrigatória? não", "")))
        assertEquals(1 to "Rua Augusta, 1500", OfferParser.extractStopAddress("Parada 1 · Rua Augusta, 1500"))
        assertEquals(null to "Avenida Paulista, 900", OfferParser.extractStopAddress("Próxima parada: Avenida Paulista, 900"))
        assertNull(OfferParser.extractStopAddress("Adicionar parada"))
    }

    @Test
    fun enderecoDoTopoDaNavegacao() {
        // Uber (print 27/10): instrução + endereço em 2 linhas + cidade/CEP
        assertEquals("Rua Manoel Herculino Cunha, 210, Guarulhos - SP, 07131-270",
            OfferParser.extractNavHeaderAddress(listOf("70 m", "Avenida Antônio Carlos", "Rua Manoel Herculino Cunha, 210", "Guarulhos - SP, 07131-270", "Navegar", "3 min", "1,2 km", "Encontro com Carlos rafael")))
        // 99: linha com o ponto, sozinha no início…
        assertEquals("Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana",
            OfferParser.extractNavHeaderAddress(listOf("• Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana", "Ir")))
        // …e depois abaixo da instrução
        assertEquals("Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana",
            OfferParser.extractNavHeaderAddress(listOf("46 m", "R. Imbituba", "Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana", "Ir", "3 min · 1 km", "Chegue antes de 19:26")))
        assertNull(OfferParser.extractNavHeaderAddress(listOf("46 m", "R. Imbituba", "Ir", "3 min · 1 km")))
    }

    @Test
    fun mesmoEnderecoAbreviadoOuCompleto() {
        assertTrue(OfferParser.sameAddress("v. Brigadeiro Faria Lima, Cocaia, Guarulhos", "Comercial Esperança, Avenida Brigadeiro Faria Lima, 3250 - Jardim Adriana"))
        assertTrue(OfferParser.sameAddress("Rua Conceição dos Ouros, 143, Morros, Guarulhos", "Rua Conceição dos Ouros, 143, Guarulhos - SP, 07135-000"))
        assertFalse(OfferParser.sameAddress("Rua Manoel Herculino Cunha, 210, Guarulhos - SP", "Rua Conceição dos Ouros, 143, Morros, Guarulhos"))
    }

    @Test
    fun soEnderecoDeVerdadeCorrigeOCard() {
        // 18/11: viraram "embarque" e foram ao popup do GPS
        assertFalse(OfferParser.isStrongAddress("qua., 18 de nov. 06:22"))
        assertFalse(OfferParser.isStrongAddress("Rede ocupada, 1"))
        assertFalse(OfferParser.isStrongAddress("+R$ 1,50"))
        assertTrue(OfferParser.isStrongAddress("R. Arminda de Lima, 57 - Centro, Guarulhos - SP, 07095-010"))
        assertTrue(OfferParser.isStrongAddress("Avenida Esperança, 400 - Centro, Guarulhos - SP, 07095-005"))
        assertTrue(OfferParser.isStrongAddress("Residencial Fascino, Av. Condessa Elizabeth de Robiano, 2118 - Penha de França"))
    }
}
