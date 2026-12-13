package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class UberMissionTest {
    private fun at(day: Int, h: Int, m: Int = 0) = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, day, h, m, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    // Print do usuário: sáb 12/12 04:00 → dom 13/12 04:00, 32 viagens R$ 61, depois +4 viagens +R$ 11
    private val sab = UberMission.Config(1L, at(12, 4), at(13, 4),
        listOf(UberMission.Phase(32, 61.0), UberMission.Phase(4, 11.0)))
    private val dom = UberMission.Config(2L, at(13, 4), at(14, 4),
        listOf(UberMission.Phase(26, 60.0), UberMission.Phase(5, 16.0)))

    private fun ride(start: Long, source: String = "Uber", canceled: Boolean = false, ended: Boolean = true) = JSONObject()
        .put("time", start - 120_000).put("source", source).put("accepted", true).put("tripStartedAt", start)
        .put("tripEndedAt", if (ended) start + 900_000 else JSONObject.NULL)
        .put("canceledAt", if (canceled) start + 300_000 else JSONObject.NULL)

    @Test
    fun periodoComHora() {
        assertFalse(UberMission.active(sab, at(12, 3, 59)))
        assertTrue(UberMission.active(sab, at(12, 4)))
        assertTrue(UberMission.active(sab, at(13, 3, 59)))
        assertFalse(UberMission.active(sab, at(13, 4)))
        assertEquals(1L, UberMission.current(listOf(sab, dom), at(12, 20))?.id)
        assertEquals(2L, UberMission.current(listOf(sab, dom), at(13, 5))?.id)
        assertNull(UberMission.current(listOf(sab, dom), at(14, 5)))
    }

    @Test
    fun contaViagensDaUberQueComecaramNoPeriodo() {
        val arr = JSONArray()
            .put(ride(at(12, 3, 50)))              // começou antes das 04:00: não conta
            .put(ride(at(12, 9)))
            .put(ride(at(12, 10), source = "99"))  // outro app
            .put(ride(at(12, 11), canceled = true))
            .put(ride(at(12, 12), ended = false))  // em andamento
            .put(ride(at(13, 3, 55)))              // começou 03:55 de domingo, termina depois das 04:00: conta
            .put(JSONObject(ride(at(12, 14)).toString()).put("entryType", "bonus"))
        val times = UberMission.concludedTimes(sab, arr)
        assertEquals(listOf(at(12, 9) - 120_000, at(13, 3, 55) - 120_000), times)
        assertEquals(0, UberMission.concludedTimes(dom, arr).size)
        // Viagens que o Amigão não viu somam; o ajuste negativo nunca deixa abaixo de zero
        assertEquals(5, UberMission.done(sab.copy(adjust = 3), arr))
        assertEquals(0, UberMission.done(sab.copy(adjust = -9), arr))
        assertEquals(3, UberMission.parse(UberMission.toJson(sab.copy(adjust = 3)))?.adjust)
    }

    @Test
    fun fasesSomamViagensEBonus() {
        UberMission.progress(sab, 1).let {
            assertEquals(0, it.phase); assertEquals(1, it.inPhase); assertEquals(32, it.phaseTarget)
            assertEquals(0.0, it.earned, 0.001); assertFalse(it.complete)
        }
        UberMission.progress(sab, 32).let {
            assertEquals(1, it.phase); assertEquals(0, it.inPhase); assertEquals(4, it.phaseTarget)
            assertEquals(61.0, it.earned, 0.001)
        }
        UberMission.progress(sab, 34).let { assertEquals(2, it.inPhase); assertEquals(61.0, it.earned, 0.001) }
        UberMission.progress(sab, 40).let { assertTrue(it.complete); assertEquals(72.0, it.earned, 0.001) }
    }

    @Test
    fun listaSalvaEDescartaAntigas() {
        val raw = JSONObject().put("missions", JSONArray().put(UberMission.toJson(dom)).put(UberMission.toJson(sab)))
        val list = UberMission.parseList(raw.toString())
        assertEquals(listOf(1L, 2L), list.map { it.id })
        assertEquals(sab, list[0])
        assertEquals(listOf(2L), UberMission.pending(list, at(13, 10)).map { it.id })
        assertEquals(listOf(1L, 2L), UberMission.keep(list, at(13, 10)).map { it.id })
        assertEquals(listOf(2L), UberMission.keep(list, at(14, 5)).map { it.id })
        assertNull(UberMission.parse(JSONObject().put("start", at(12, 4)).put("end", at(12, 4)).put("phases", JSONArray())))
    }
}
