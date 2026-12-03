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
     * pareado: apertou no tablet, abre no celular; apertou no celular, abre no tablet.
     */
    data class Role(val sendsRides: Boolean, val pointer: Boolean, val mapsToPeer: Boolean)

    fun of(mode: String, tablet: Boolean): Role = when (mode) {
        PHONE_TO_TABLET -> if (tablet) Role(false, false, true) else Role(true, true, true)
        TABLET_TO_PHONE -> if (tablet) Role(true, true, true) else Role(false, false, true)
        BOTH_MULTIMEDIA -> if (tablet) Role(true, true, true) else Role(false, false, true)
        else -> Role(false, false, false)
    }

    fun of(context: Context): Role = of(Store(context).settings().workMode, LinkManager.isTablet(context))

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
