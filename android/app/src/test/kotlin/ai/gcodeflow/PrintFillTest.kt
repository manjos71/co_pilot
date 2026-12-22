package ai.gcodeflow

import ai.gcodeflow.TripDetailsParser.Line
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** "Usar este print" no pop-up "Preencher card" (22/12): o print escolhido vira os dados do card vazio. */
class PrintFillTest {
    /** Linhas uma embaixo da outra, embaralhadas como o OCR devolve. */
    private fun lines(vararg t: String, h: Int = 40): List<Line> =
        t.mapIndexed { i, s -> Line(s, 60, 100 + i * 60, 60 + s.length * 12, 100 + i * 60 + h) }.shuffled(java.util.Random(3))

    @Test fun printDaOferta_valorTrechosSomadosEEnderecos() {
        val r = PrintFill.read(lines(
            "Pato. no app", "R$11,50", "R$2,37/km", "R$2,26 Tarifa base dinâ", "* 4,88- +999 corridas", "Perfil Premium",
            "3 min (814 m)", "17 min (4 km)", "incl.", "Rua Cândido Figueiredo, 140, Vila", "Rua Conselheiro", "Saraiva, 207 - Santana",
        ), 1200, "99")
        assertNotNull(r)
        assertEquals("oferta", r!!.what)
        assertEquals(11.5, r.price!!, 0.001)
        // Do aceite ao fim: embarque + viagem
        assertEquals(4.814, r.km!!, 0.01)
        assertEquals(20, r.min)
    }

    @Test fun printDosDetalhesDaViagem() {
        fun l(t: String, top: Int, left: Int = 60, h: Int = 40) = Line(t, left, top, left + 400, top + h)
        val r = PrintFill.read(listOf(
            l("11:30", 10, 40, 30), l("Detalhes da viagem", 120, 150, 60), l("Uber X • 16 de nov. de 2026 • 6:51", 260),
            l("R$ 27,15", 330, 60, 80), l("Preço antecipado: R$ 27,09", 440), l("Você ganhou mais que a estimativa nesta viagem", 560, 160),
            l("Duração", 1560, 50, 36), l("Distância", 1560, 480, 36), l("29 min 57", 1620, 50), l("9.08 km", 1620, 480), l("segundos", 1670, 50),
        ), 2340, "Uber")
        assertNotNull(r)
        assertEquals("detalhes", r!!.what)
        assertEquals(27.15, r.price!!, 0.001)
        assertEquals(9.08, r.km!!, 0.001)
        assertEquals(30, r.min)
    }

    @Test fun telaFinalDa99_soOValor() {
        val r = PrintFill.read(lines("Corrida finalizada", "Valor da corrida", "+R$8,40", "Isenção da Taxa99", "+R$1,20"), 1200, "99")
        assertNotNull(r)
        assertEquals("tela final", r!!.what)
        assertEquals(8.4, r.price!!, 0.001)
        assertNull(r.km)
    }

    @Test fun printSemNadaUtil() {
        assertNull(PrintFill.read(lines("Página inicial", "Você está online", "Procurando viagens"), 1200, "Uber"))
        assertNull(PrintFill.read(emptyList(), 0, "Uber"))
    }

    @Test fun avisoDoQueFoiPreenchido() {
        assertEquals("valor, distância e tempo", PrintFill.summary(PrintFill.Result(10.0, 4.0, 12, null, null, "oferta")))
        assertEquals("valor", PrintFill.summary(PrintFill.Result(10.0, null, null, null, null, "tela final")))
        assertEquals("valor e endereços", PrintFill.summary(PrintFill.Result(10.0, null, null, "Rua A, 1", null, "detalhes")))
    }

    @Test fun enderecoDoPrint_soNoCampoVazio_eNuncaNoDigitadoOuNoGps() {
        val c = JSONObject().put("source", "Uber").put("pickupAddress", JSONObject.NULL)
            .put("dropoffAddress", "Rua Digitada, 10").put("dropoffAddressVia", CardAddress.VIA_MANUAL)
        PrintFill.applyAddresses(c, "Rua Cândido Figueiredo, 140, Vila Isolina, São Paulo - SP", "Rua Outra, 5")
        assertEquals(CardAddress.VIA_PRINT, c.optString("pickupAddressVia"))
        assertTrue(c.getString("pickupAddress").startsWith("Rua Cândido Figueiredo, 140"))
        assertEquals("Rua Digitada, 10", c.getString("dropoffAddress"))
        // Card que já tem endereço lido: fica como está
        val d = JSONObject().put("source", "99").put("pickupAddress", "Rua Lida, 3")
        PrintFill.applyAddresses(d, "Rua Outra, 9", null)
        assertEquals("Rua Lida, 3", d.getString("pickupAddress"))
        assertFalse(d.has("pickupAddressVia"))
    }

    @Test fun popUpAbreNoPrintDoToqueEmAceitar() {
        val acc = 1_797_877_653_000L
        fun item(at: Long, kind: String) = RecentPrints.Item(File("x"), at, "Uber", kind)
        val list = listOf(item(acc + 60_000, "aceite"), item(acc + 1_000, "tela"), item(acc - 2_000, "toque"), item(acc - 30_000, "oferta"))
        assertEquals(2, FillCardActivity.startIndex(list, acc))
        // Sem o do toque: a oferta lida perto do aceite
        assertEquals(2, FillCardActivity.startIndex(list.filter { it.kind != "toque" }, acc))
        // Nada perto do aceite: o mais novo
        assertEquals(0, FillCardActivity.startIndex(listOf(item(acc - 600_000, "toque"), item(acc - 700_000, "oferta")).reversed(), acc))
        assertEquals("toque em Aceitar", item(acc, "toque").kindLabel)
    }
}
