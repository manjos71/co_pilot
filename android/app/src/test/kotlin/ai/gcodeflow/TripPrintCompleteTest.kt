package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/** Prints de DETALHES de 24/11 (99 Rogerio, Uber R$ 23,39, inDrive 06:49–07:06) para completar cards. */
class TripPrintCompleteTest {
    private val now: Calendar = Calendar.getInstance().apply { set(2026, 10, 24, 12, 0, 0) }

    /** Linhas na ordem da tela; cada item = (texto, altura da linha). */
    private fun lines(vararg l: Pair<String, Int>): List<Line> {
        var y = 80
        return l.map { (t, h) -> Line(t, 30, y, 600, y + h).also { y += h + 20 } }
    }

    private fun hm(ms: Long?): String = Calendar.getInstance().apply { timeInMillis = ms!! }
        .let { "%02d:%02d".format(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE)) }

    @Test fun `99 - dois prints (valor e duracao 8m26s, depois nome, data e enderecos com mapa)`() {
        val a = TripDetailsParser.parse(lines(
            "Detalhes da corrida" to 40, "Você ganhou" to 40, "R$9,10" to 90, "Duração" to 40, "Distância" to 40,
            "8m26s" to 60, "3,2 km" to 60, "Tipo de corrida" to 40, "Pop" to 40, "Método de" to 40, "Online" to 40,
            "pagamento" to 40, "Seus ganhos" to 45, "Valor da corrida" to 40, "R$5,90" to 40, "Preço dinâmico" to 40,
            "R$2,20" to 40, "Tarifa base" to 40, "R$1,00" to 40,
        ), 1060, now)
        assertEquals("99", a.source)
        assertEquals(9.10, a.price!!, 0.001)
        assertEquals(8, a.durationMin)
        assertEquals(3.2, a.distanceKm!!, 0.001)
        assertNull(a.pickup) // "Detalhes da corrida", "Você ganhou"… não são endereço

        val b = TripDetailsParser.parse(lines(
            "Detalhes da corrida" to 40, "Detalhes da corrida" to 50, "Rogerio" to 50, "24/11/2026 08:33:50" to 45,
            "• Rua Curuçá, Vila Maria, São" to 40, "Paulo - SP" to 40,
            "• Rua Sd. Antônio Romano de" to 40, "Oliveira, Parque Novo Mundo," to 40, "São Paulo - SP," to 40,
            "JARDIM BRASIL" to 20, "Aeroporto" to 20, "Hospital Nipo-Brasileiro" to 20, "VILA" to 20, "GUILHERME" to 20,
            "Parque Linear Tiquatira -" to 20, "SP-070" to 20, "TATUAPÉ" to 20, "Google" to 20,
            "Dados cartográficos ©2026 Google Termos" to 20,
        ), 1060, now)
        assertEquals("08:33", hm(b.startMs))
        assertEquals("Rua Curuçá, Vila Maria, São Paulo - SP", b.pickup)
        assertEquals("Rua Sd. Antônio Romano de Oliveira, Parque Novo Mundo, São Paulo - SP", b.dropoff)

        val m = TripDetailsParser.merge(a, b)
        assertEquals(9.10, m.price!!, 0.001)
        assertEquals("08:33", hm(m.startMs))
        assertEquals("08:41", hm(m.endMs))
    }

    @Test fun `Uber - dois prints sem tomar o mapa (Guarulhos, Sao Paulo) por endereco`() {
        val a = TripDetailsParser.parse(lines(
            "Detalhes da viagem" to 50, "Uber X • 24 de nov. de 2026 •" to 40, "9:14" to 40, "R$ 23,39" to 80,
            "Preço antecipado: R$ 23,39" to 40, "Guarulhos" to 25, "070" to 20, "066" to 20, "São Paulo" to 25,
            "Duração" to 40, "Distância" to 40, "26 min 24" to 45, "13.02 km" to 45, "segundos" to 45,
            "Rua Tuiuti, Tatuapé - São" to 40, "Paulo - SP, 03081-012." to 40,
        ), 1050, now)
        assertEquals("Uber", a.source)
        assertEquals(23.39, a.price!!, 0.001)
        assertEquals("09:14", hm(a.startMs))
        assertEquals(26, a.durationMin)
        assertEquals(13.02, a.distanceKm!!, 0.001)
        assertNull(a.pickup)

        val b = TripDetailsParser.parse(lines(
            "Detalhes da viagem" to 50, "Rua Tuiuti, Tatuapé - São" to 40, "Paulo - SP, 03081-012," to 40, "Brasil" to 40,
            "R. Nossa Sra. Mãe dos" to 40, "Homens, Vila Progresso -" to 40, "Guarulhos - SP, 07091-" to 40, "000, Brasil" to 40,
            "Pontos ganhos: 2 pontos" to 40, "Seus ganhos" to 50, "Preço R$ 23,39" to 40, "Seus ganhos R$ 23,39" to 40,
            "Reembolsos R$ 2,69" to 40,
        ), 1050, now)
        assertEquals("Rua Tuiuti, Tatuapé - São Paulo - SP, 03081-012, Brasil", b.pickup)
        assertEquals("R. Nossa Sra. Mãe dos Homens, Vila Progresso - Guarulhos - SP, 07091-000, Brasil", b.dropoff)
        val m = TripDetailsParser.merge(a, b)
        assertEquals("09:40", hm(m.endMs))
    }

    @Test fun `inDrive - horarios ao lado dos enderecos`() {
        val r = TripDetailsParser.parse(lines(
            "ter., 24 nov. 2026" to 40, "07:06" to 30, "TANA" to 20, "Restaurante - Guar" to 20, "Expo Center Norte" to 20,
            "Google" to 20, "Atacadão - Vila Maria" to 20, "Corrida urbana" to 50, "Viagem · Concluído" to 35,
            "Rua General 06:49" to 40, "João Carlos" to 40, "Lobo Botelho" to 40, "13" to 40,
            "Rua José 07:06" to 40, "Pereira Jorge," to 40, "305" to 40,
            "Duração" to 35, "Distância" to 35, "17 min" to 45, "5,3 km" to 45, "Susan colque" to 40,
        ), 1050, now)
        assertEquals("inDrive", r.source)
        assertEquals("06:49", hm(r.startMs))
        assertEquals("07:06", hm(r.endMs))
        assertEquals(17, r.durationMin)
        assertEquals(5.3, r.distanceKm!!, 0.001)
        assertNull(r.price)
        assertEquals("Rua General João Carlos Lobo Botelho 13", r.pickup)
        assertEquals("Rua José Pereira Jorge, 305", r.dropoff)
    }
}

class InDriveFeeTest {
    @Test fun `taxa da oferta do inDrive`() {
        assertEquals(1.0, Store.offerFeePct("inDrive", listOf("R$ 10", "Pagamento do serviço 1%", "Una sacola pequeña"))!!, 0.001)
        assertEquals(9.5, Store.offerFeePct("inDrive", listOf("Taxa de serviço 9,5%"))!!, 0.001)
        assertNull(Store.offerFeePct("inDrive", listOf("R$ 21 o Preço justo", "Aceitar por R$ 21")))
        assertNull(Store.offerFeePct("Uber", listOf("Pagamento do serviço 1%")))
    }
}

/** Tarja do inDrive com a taxa: mínimo R$ 60/h e ideal R$ 70/h garantidos DEPOIS da taxa, em reais inteiros. */
class InDriveFeeOverlayTest {
    private val s = Settings(global = SemaforoThresholds(horaRuim = 60.0, horaBom = 70.0), inDriveFeePct = 12.81)
    private fun offer(price: Double, raw: List<String> = emptyList()) =
        Offer(source = "inDrive", price = price, pickupKm = 2.0, pickupMin = 6, tripKm = 8.0, tripMin = 24, rating = 4.9, rawTexts = raw)

    @Test fun `oferta minima e ideal garantem 60 e 70 por hora depois da taxa`() {
        val e = DecisionEngine.evaluate(offer(30.0), s) // 30 min = 0,5 h → precisa sobrar R$ 30 e R$ 35
        val min = kotlin.math.ceil(e.inDriveMinOffer!!).toInt()
        val ideal = kotlin.math.ceil(e.inDriveIdealOffer!!).toInt()
        assertEquals(35, min)   // 35 × 0,8719 = 30,52 ≥ 30
        assertEquals(41, ideal) // 41 × 0,8719 = 35,75 ≥ 35
        assert(min * (1 - 0.1281) >= 30.0 && (min - 1) * (1 - 0.1281) < 30.0)
        assert(ideal * (1 - 0.1281) >= 35.0 && (ideal - 1) * (1 - 0.1281) < 35.0)
        // R$/h da tarja = o que fica com o motorista
        assertEquals(30.0 * (1 - 0.1281) / 0.5, e.perHour, 0.01)
    }

    @Test fun `oferta com taxa propria de 1 por cento`() {
        val e = DecisionEngine.evaluate(offer(30.0, listOf("Pagamento do serviço 1%")), s)
        assertEquals(31, kotlin.math.ceil(e.inDriveMinOffer!!).toInt()) // 30 / 0,99 = 30,30 → 31
        assertEquals(30.0 * 0.99 / 0.5, e.perHour, 0.01)
    }

    @Test fun `Uber nao tem taxa`() {
        val e = DecisionEngine.evaluate(Offer("Uber", 30.0, 2.0, 6, 8.0, 24, 4.9), s)
        assertEquals(60.0, e.perHour, 0.01)
    }
}
