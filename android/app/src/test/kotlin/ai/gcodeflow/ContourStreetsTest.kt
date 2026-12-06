package ai.gcodeflow

import ai.gcodeflow.ContourStreets.Pt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContourStreetsTest {
    /** Contorno do mapa "Crepúsculo" (Vila Rio, Guarulhos), do tablet em 01/12. */
    private val crepusculo = listOf(
        Pt(-23.43953669348741, -46.54022060581462), Pt(-23.439178037155163, -46.53828014146683),
        Pt(-23.44183146685313, -46.53750072869517), Pt(-23.44150335613945, -46.539992788053006),
    )

    @Test fun gradeCobreOContornoSoPorDentro() {
        val g = ContourStreets.grid(crepusculo)
        assertTrue("pontos: ${g.size}", g.size in 40..150)
        assertTrue(g.all { ContourStreets.inside(it, crepusculo) })
    }

    @Test fun contornoGrandeNaoPassaDoLimite() {
        val grande = listOf(Pt(-23.42, -46.56), Pt(-23.42, -46.52), Pt(-23.46, -46.52), Pt(-23.46, -46.56))
        val g = ContourStreets.grid(grande)
        assertTrue("pontos: ${g.size}", g.size in 100..150)
    }

    @Test fun contornoMinusculoUsaOCentro() {
        val mini = listOf(Pt(-23.44, -46.54), Pt(-23.44, -46.5401), Pt(-23.4401, -46.5401))
        assertEquals(1, ContourStreets.grid(mini).size)
    }

    @Test fun ruaSemNomeNaoEntra() {
        assertFalse(ContourStreets.validStreet("Unnamed Road"))
        assertFalse(ContourStreets.validStreet("Rua Sem Nome"))
        assertFalse(ContourStreets.validStreet(" "))
        assertTrue(ContourStreets.validStreet("Rua do Povo"))
        assertEquals(ContourStreets.key("Rua Luíza  Rosa"), ContourStreets.key("rua luiza rosa"))
    }
}
