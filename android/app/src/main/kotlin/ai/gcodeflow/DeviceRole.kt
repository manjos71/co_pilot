package ai.gcodeflow

import android.content.Context

/**
 * Modo de trabalho (Configurações, igual nos dois aparelhos) → o que ESTE aparelho faz:
 *  - "solo": só este aparelho — GPS e Street View/Rota abrem aqui.
 *  - "phone_to_tablet": celular → tablet, sem multimídia. O celular manda os endereços ao tablet. Mestre: celular.
 *  - "tablet_to_phone" (padrão): os apps de corrida ficam no tablet; endereços e GPS no celular (com ou sem
 *    multimídia — quem leva o GPS do celular à multimídia é o Android Auto). Mestre: tablet.
 *  - "both_multimedia": tablet + celular + multimídia. Corrida do tablet: ponteiro no tablet e popup no celular;
 *    corrida do celular: o app da corrida manda direto à multimídia. Mestre: celular.
 * Em todo modo pareado, o botão de mapa apertado num aparelho abre o Street View/Rota no outro.
 */
object DeviceRole {
    const val SOLO = "solo"
    const val PHONE_TO_TABLET = "phone_to_tablet"
    const val TABLET_TO_PHONE = "tablet_to_phone"
    const val BOTH_MULTIMEDIA = "both_multimedia"
    val MODES = setOf(SOLO, PHONE_TO_TABLET, TABLET_TO_PHONE, BOTH_MULTIMEDIA)

    /**
     * [sendsRides]: a corrida aceita aqui vai ao popup de endereços do outro aparelho; [pointer]: botão 📍 GPS para
     * recapturar um endereço; [mapsToPeer]: botões de mapa abrem o Street View/Rota no outro aparelho — em todo modo
     * pareado: apertou no tablet, abre no celular; apertou no celular, abre no tablet; [navRelay]: a navegação que o
     * app da corrida abre aqui vai, com a coordenada exata, ao GPS do outro aparelho ([NavRelay]).
     */
    data class Role(val sendsRides: Boolean, val pointer: Boolean, val mapsToPeer: Boolean, val navRelay: Boolean = false)

    /**
     * [navReady]: este aparelho consegue ler a navegação dos apps (tablet com READ_LOGS liberado). Aí a coordenada
     * exata substitui o popup de endereços e o ponteiro 📍; sem ela, o tablet segue com os dois.
     */
    fun of(mode: String, tablet: Boolean, navReady: Boolean = false): Role {
        val ridesHere = when (mode) {
            PHONE_TO_TABLET -> !tablet
            TABLET_TO_PHONE, BOTH_MULTIMEDIA -> tablet
            else -> return Role(false, false, false)
        }
        return when {
            !ridesHere -> Role(false, false, true)
            tablet && navReady -> Role(false, false, true, navRelay = true)
            else -> Role(true, true, true)
        }
    }

    fun of(context: Context): Role {
        val tablet = LinkManager.isTablet(context)
        return of(Store(context).settings().workMode, tablet, tablet && NavRelay.ready(context))
    }

    /** Aparelho que define o modo ("tablet" | "phone"); no outro as opções ficam acinzentadas. null = os dois. */
    fun master(mode: String): String? = when (mode) {
        TABLET_TO_PHONE -> "tablet"
        PHONE_TO_TABLET, BOTH_MULTIMEDIA -> "phone"
        else -> null
    }

    /** Configurações antigas (antes do modo de trabalho): "Celular lê → tablet navega" ou o padrão Tablet → Celular. */
    fun fromLegacy(phoneReadsMode: Boolean): String = if (phoneReadsMode) PHONE_TO_TABLET else TABLET_TO_PHONE

    fun normalizeMapMode(m: String?): String = if (m == "map" || m == "route") "route" else "streetview"
}
