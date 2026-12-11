package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Prints recentes do pop-up "Preencher card". */
class RecentPrintsTest {
    @Test
    fun nomeDoArquivoViraPrint() {
        val it = RecentPrints.parse(File("/x/1796989464000_99_aceite.jpg"))!!
        assertEquals(1796989464000L, it.at)
        assertEquals("99", it.source)
        assertEquals("tela no aceite", it.kindLabel)
        assertEquals("inDrive", RecentPrints.parse(File("/x/1_inDrive_oferta.jpg"))!!.source)
        assertNull(RecentPrints.parse(File("/x/lixo.png")))
        assertNull(RecentPrints.parse(File("/x/abc_99_tela.jpg")))
    }

    @Test
    fun soOsDaPlataformaDoCardSeHouver() {
        val a = RecentPrints.Item(File("a"), 3, "99", "tela")
        val b = RecentPrints.Item(File("b"), 2, "Uber", "oferta")
        assertEquals(listOf(a), RecentPrints.forSource(listOf(a, b), "99"))
        // Sem print do inDrive: mostra todos
        assertEquals(listOf(a, b), RecentPrints.forSource(listOf(a, b), "inDrive"))
    }

    @Test
    fun telaComValorEmReais() {
        assertEquals("R$7,50", RecentPrints.moneySig(listOf("Cobrar pagamento", "R$ 7,50")))
        assertEquals("RS12,90|R$3,00", RecentPrints.moneySig(listOf("Valor da corrida RS 12,90", "Isenção R$3,00")))
        // Navegação: distância, hora e velocidade não são valor
        assertNull(RecentPrints.moneySig(listOf("08:44", "2,7 km", "31 km/h", "11 min")))
    }
}
