package ai.gcodeflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NavRelayTest {
    @Test fun linhaDoLogComNavegacaoDoApp() {
        val line = "I/ActivityTaskManager( 1556): START u0 {act=android.intent.action.VIEW dat=google.navigation:q=-23.4512345,-46.5334567&mode=d " +
            "flg=0x10000000 pkg=com.google.android.apps.maps cmp=com.google.android.apps.maps/com.google.android.maps.MapsActivity} from uid 10234"
        val (dat, uid) = NavRelay.parseStart(line)!!
        assertEquals(10234, uid)
        val t = NavRelay.targetOf(dat)!!
        assertEquals(-23.4512345, t.lat!!, 1e-9)
        assertEquals(-46.5334567, t.lng!!, 1e-9)
    }

    @Test fun navegacaoRealDaUberNoTablet() {
        // 03/12 06:49:24, corrida da Uber (uid 10240 = com.ubercab.driver)
        val line = "I/ActivityTaskManager( 1556): START u0 {act=android.intent.action.VIEW dat=google.navigation:?ll=-23.472097,-46.532265&mode=c " +
            "flg=0x14000000 cmp=com.google.android.apps.maps/com.google.android.maps.MapsActivity} from uid 10240"
        val (dat, uid) = NavRelay.parseStart(line)!!
        assertEquals(10240, uid)
        val t = NavRelay.targetOf(dat)!!
        assertEquals(-23.472097, t.lat!!, 1e-9)
        assertEquals(-46.532265, t.lng!!, 1e-9)
    }

    @Test fun outrosFormatosDeNavegacao() {
        assertEquals(-23.45, NavRelay.targetOf("google.navigation:ll=-23.45,-46.53")!!.lat!!, 1e-9)
        assertEquals(-46.53, NavRelay.targetOf("waze://?ll=-23.45,-46.53&navigate=yes")!!.lng!!, 1e-9)
        assertEquals(-23.45, NavRelay.targetOf("https://www.google.com/maps/dir/?api=1&destination=-23.45%2C-46.53")!!.lat!!, 1e-9)
        // Endereço em texto: vai como texto
        val t = NavRelay.targetOf("google.navigation:q=Rua+Laranjal%2C+45%2C+Guarulhos")!!
        assertNull(t.lat)
        assertEquals("Rua Laranjal, 45, Guarulhos", t.query)
    }

    @Test fun ignoraAberturasQueNaoSaoNavegacao() {
        assertNull(NavRelay.parseStart("I/ActivityTaskManager( 1556): START u0 {act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] cmp=com.ubercab.driver/.Main} from uid 10200"))
        assertNull(NavRelay.parseStart("I/ActivityTaskManager( 1556): START u0 {act=android.intent.action.VIEW dat=https://m.uber.com/x cmp=com.android.chrome/.Main} from uid 10200"))
        assertNull(NavRelay.targetOf("google.navigation:q="))
    }

    @Test fun plataformaPeloPacote() {
        assertEquals("Uber", NavRelay.sourceOf("com.ubercab.driver"))
        assertEquals("99", NavRelay.sourceOf("com.app99.driver"))
        assertEquals("inDrive", NavRelay.sourceOf("sinet.startup.inDriver"))
        assertNull(NavRelay.sourceOf("ai.gcodeflow"))
        assertNull(NavRelay.sourceOf("com.google.android.apps.maps"))
    }

    @Test fun soAteOAndroid12LMostraACoordenadaNoLog() {
        // A11 (Android 16) em 04/12: "START u0 {act=android.intent.action.VIEW dat=google.navigation: ...} from uid 10272"
        assertEquals(true, NavRelay.logShowsCoords(31))
        assertEquals(true, NavRelay.logShowsCoords(32))
        assertEquals(false, NavRelay.logShowsCoords(33))
        assertEquals(false, NavRelay.logShowsCoords(36))
        val line = "I/ActivityTaskManager(19984): START u0 {act=android.intent.action.VIEW dat=google.navigation: flg=0x14000000 xflg=0x4 " +
            "cmp=com.google.android.apps.maps/com.google.android.maps.MapsActivity} with LAUNCH_SINGLE_TASK from uid 10272 (com.ubercab.driver)"
        assertNull(NavRelay.parseStart(line)?.let { (dat, _) -> NavRelay.targetOf(dat) })
    }

    /** `dumpsys activity starter` no A11 (Android 16), 04/12 13:47: a coordenada vem inteira no registro. */
    private val starterDump = """
ActivityStarter:
  Intent { act=android.intent.action.MAIN cat=[android.intent.category.HOME] flg=0x10000100 cmp=com.sec.android.app.launcher/.activities.LauncherActivity (has extras) }
mLastStarter:
  mCurrentUser=0
  mLastStartReason=startActivityAsUser
  mLastStartActivityTimeMs=4 de dez. de 2026 13:47:32
  mLastStartActivityResult=3
  mStartActivity:
    packageName=com.google.android.apps.maps processName=com.google.android.apps.maps
    launchedFromUid=10272 launchedFromPackage=com.ubercab.driver launchedFromFeature=null userId=0
    app=null
    Intent { act=android.intent.action.VIEW dat=google.navigation:q=-23.4401234,-46.5101234 flg=0x10400000 xflg=0x4 cmp=com.google.android.apps.maps/com.google.android.maps.MapsActivity }
    rootOfTask=false task=null
  mIntent=Intent { act=android.intent.action.VIEW dat=google.navigation: flg=0x10400000 xflg=0x4 cmp=com.google.android.apps.maps/com.google.android.maps.MapsActivity }
""".trimIndent()

    @Test fun registroDoSistemaTrazACoordenadaEQuemAbriu() {
        val ls = NavRelay.parseLastStarter(starterDump)!!
        assertEquals("com.ubercab.driver", ls.fromPackage)
        assertEquals("Uber", NavRelay.sourceOf(ls.fromPackage))
        assertEquals("4 de dez. de 2026 13:47:32", ls.time)
        val t = NavRelay.targetOf(ls.dat)!!
        assertEquals(-23.4401234, t.lat!!, 1e-9)
        assertEquals(-46.5101234, t.lng!!, 1e-9)
    }

    @Test fun ultimaAberturaSemDadoNaoEhNavegacao() {
        val dump = starterDump.replace(
            "Intent { act=android.intent.action.VIEW dat=google.navigation:q=-23.4401234,-46.5101234 flg",
            "Intent { act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] flg",
        )
        assertEquals("", NavRelay.parseLastStarter(dump)!!.dat)
    }
}
