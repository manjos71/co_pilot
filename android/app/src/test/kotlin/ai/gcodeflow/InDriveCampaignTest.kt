package ai.gcodeflow

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class InDriveCampaignTest {
    private fun at(day: Int, h: Int) = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, day, h, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    private val cfg = InDriveCampaign.Config("2026-12-10", "2026-12-11", rides = 9, bonus = 36.0, updatedAt = 1L)

    private fun ride(t: Long, source: String = "inDrive", canceled: Boolean = false) = JSONObject()
        .put("time", t).put("source", source).put("accepted", true).put("tripStartedAt", t + 60_000)
        .put("tripEndedAt", t + 600_000).put("canceledAt", if (canceled) t + 700_000 else JSONObject.NULL)

    @Test
    fun soNoPeriodo() {
        assertFalse(InDriveCampaign.active(cfg, at(9, 23)))
        assertTrue(InDriveCampaign.active(cfg, at(10, 6)))
        assertTrue(InDriveCampaign.active(cfg, at(11, 23)))
        assertFalse(InDriveCampaign.active(cfg, at(12, 8)))
    }

    @Test
    fun contaSoConcluidasDoInDriveNoPeriodoEmOrdem() {
        val arr = JSONArray()
            .put(ride(at(11, 9))).put(ride(at(10, 15))).put(ride(at(10, 8)))
            .put(ride(at(10, 10), source = "99")).put(ride(at(10, 11), canceled = true)).put(ride(at(9, 10)))
        assertEquals(listOf(at(10, 8), at(10, 15), at(11, 9)), InDriveCampaign.concludedTimes(cfg, arr))
    }

    @Test
    fun bonusNoDiaSeguinteSoComAMeta() {
        val arr = JSONArray()
        for (i in 0 until 9) arr.put(ride(at(10 + i % 2, 8 + i)))
        assertFalse(InDriveCampaign.dueCredit(cfg, arr, at(11, 23)))
        assertTrue(InDriveCampaign.dueCredit(cfg, arr, at(12, 0) + 1))
        assertEquals(at(12, 0), InDriveCampaign.creditAt(cfg))
        val eight = JSONArray().apply { for (i in 0 until 8) put(ride(at(10, 8 + i))) }
        assertFalse(InDriveCampaign.dueCredit(cfg, eight, at(12, 9)))
    }

    @Test
    fun corridasQueOAmigaoNaoViuSomamEContamParaOBonus() {
        val arr = JSONArray().apply { for (h in 8..14) put(ride(at(10, h))) } // 7 vistas
        assertEquals(7, InDriveCampaign.done(cfg, arr))
        assertFalse(InDriveCampaign.dueCredit(cfg, arr, at(12, 8)))
        val adj = cfg.copy(adjust = 2)
        assertEquals(9, InDriveCampaign.done(adj, arr))
        assertTrue(InDriveCampaign.dueCredit(adj, arr, at(12, 8)))
        assertEquals(0, InDriveCampaign.done(cfg.copy(adjust = -20), arr))
        assertEquals(2, InDriveCampaign.parse(InDriveCampaign.toJson(adj).toString())?.adjust)
    }

    @Test
    fun idDoCreditoEhOInicioDoDiaEmPontoQueRecargaDigitadaNuncaTem() {
        assertTrue(InDriveCampaign.isDayStart(InDriveCampaign.creditAt(cfg)))
        assertTrue(InDriveCampaign.isDayStart(at(14, 0)))
        assertFalse(InDriveCampaign.isDayStart(at(14, 0) + 1))
        assertFalse(InDriveCampaign.isDayStart(at(13, 15) + 47_636))
        assertFalse(InDriveCampaign.isDayStart(0L))
    }
}
