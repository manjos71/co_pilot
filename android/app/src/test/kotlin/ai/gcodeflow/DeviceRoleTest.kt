package ai.gcodeflow

import ai.gcodeflow.DeviceRole.Role
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceRoleTest {
    @Test fun papelDeCadaAparelhoEmCadaModo() {
        // Role(envia endereços ao popup do outro, ponteiro 📍, mapa abre no outro)
        assertEquals(Role(false, false, false), DeviceRole.of("solo", tablet = true))
        assertEquals(Role(false, false, false), DeviceRole.of("solo", tablet = false))
        // Ex 2: celular → tablet, sem multimídia
        assertEquals(Role(true, true, true), DeviceRole.of("phone_to_tablet", tablet = false))
        assertEquals(Role(false, false, true), DeviceRole.of("phone_to_tablet", tablet = true))
        // Ex 3 e 4: tablet → celular (padrão)
        assertEquals(Role(true, true, true), DeviceRole.of("tablet_to_phone", tablet = true))
        assertEquals(Role(false, false, true), DeviceRole.of("tablet_to_phone", tablet = false))
        // Ex 5: tablet + celular + multimídia
        assertEquals(Role(true, true, true), DeviceRole.of("both_multimedia", tablet = true))
        assertEquals(Role(false, false, true), DeviceRole.of("both_multimedia", tablet = false))
    }

    @Test fun tabletQueLeANavegacaoDosAppsDispensaPopupEPonteiro() {
        val relay = Role(false, false, true, navRelay = true)
        assertEquals(relay, DeviceRole.of("tablet_to_phone", tablet = true, navReady = true))
        assertEquals(relay, DeviceRole.of("both_multimedia", tablet = true, navReady = true))
        // Celular (Android 16 esconde a navegação no log) e "Só este aparelho": nada muda
        assertEquals(Role(true, true, true), DeviceRole.of("phone_to_tablet", tablet = false, navReady = true))
        assertEquals(Role(false, false, true), DeviceRole.of("phone_to_tablet", tablet = true, navReady = true))
        assertEquals(Role(false, false, false), DeviceRole.of("solo", tablet = true, navReady = true))
    }

    @Test fun mestreDeCadaModo() {
        assertNull(DeviceRole.master("solo"))
        assertEquals("phone", DeviceRole.master("phone_to_tablet"))
        assertEquals("tablet", DeviceRole.master("tablet_to_phone"))
        assertEquals("phone", DeviceRole.master("both_multimedia"))
    }

    @Test fun configuracoesAntigasViramModo() {
        assertEquals("phone_to_tablet", Settings.fromJson(JSONObject().put("phoneReadsMode", true).put("autoGpsBridge", true).toString()).workMode)
        assertEquals("tablet_to_phone", Settings.fromJson(JSONObject().put("autoGpsBridge", true).put("notifMapsTarget", "peer").toString()).workMode)
        assertEquals("tablet_to_phone", Settings.fromJson("{}").workMode)
        assertEquals("both_multimedia", Settings.fromJson(JSONObject().put("workMode", "both_multimedia").put("phoneReadsMode", true).toString()).workMode)
        assertEquals("route", Settings.fromJson(JSONObject().put("mapMode", "map").toString()).mapMode)
        assertEquals("streetview", Settings.fromJson("{}").mapMode)
    }
}
