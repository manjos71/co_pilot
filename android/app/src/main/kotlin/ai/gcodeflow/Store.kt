package ai.gcodeflow

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SemaforoThresholds(
    val kmRuim: Double = 1.90,
    val kmBom: Double = 2.00,
    val horaRuim: Double = 43.0,
    val horaBom: Double = 48.0,
    val notaRuim: Double = 4.80,
    val notaBom: Double = 4.90,
) {
    fun toMap(): Map<String, Any> = mapOf(
        "kmRuim" to kmRuim,
        "kmBom" to kmBom,
        "horaRuim" to horaRuim,
        "horaBom" to horaBom,
        "notaRuim" to notaRuim,
        "notaBom" to notaBom,
    )

    fun toJson(): JSONObject = JSONObject(toMap())

    companion object {

        fun fromMap(m: Map<*, *>?): SemaforoThresholds {
            if (m == null) return SemaforoThresholds()
            return SemaforoThresholds(
                kmRuim = (m["kmRuim"] as? Number)?.toDouble() ?: 1.90,
                kmBom = (m["kmBom"] as? Number)?.toDouble() ?: 2.00,
                horaRuim = (m["horaRuim"] as? Number)?.toDouble() ?: 43.0,
                horaBom = (m["horaBom"] as? Number)?.toDouble() ?: 48.0,
                notaRuim = (m["notaRuim"] as? Number)?.toDouble() ?: 4.80,
                notaBom = (m["notaBom"] as? Number)?.toDouble() ?: 4.90,
            )
        }

        fun fromJson(o: JSONObject?): SemaforoThresholds {
            if (o == null) return SemaforoThresholds()
            return SemaforoThresholds(
                kmRuim = o.optDouble("kmRuim", 1.90),
                kmBom = o.optDouble("kmBom", 2.00),
                horaRuim = o.optDouble("horaRuim", 43.0),
                horaBom = o.optDouble("horaBom", 48.0),
                notaRuim = o.optDouble("notaRuim", 4.80),
                notaBom = o.optDouble("notaBom", 4.90),
            )
        }
    }
}

data class Settings(
    val overlayEnabled: Boolean = true,
    val overlayDurationSeconds: Int = 5,
    /** Tarja clássica: escala da fonte do "R$ X/km" (1,0 = padrão). Só deste aparelho. */
    val overlayKmScale: Double = 1.0,
    /** Tarja clássica: escala da linha "km • tempo • valor". Só deste aparelho. */
    val overlayDetailScale: Double = 1.0,
    /** Tarja clássica: escala da nota e do nº de corridas do passageiro no cabeçalho. Só deste aparelho. */
    val overlayRatingScale: Double = 1.0,
    /** Tarja clássica: mostra o nº de corridas do passageiro ao lado da nota ("★ 4,91 • 438 corridas"). */
    val overlayShowTrips: Boolean = true,
    /** Notificações (oferta lida e corrida aceita) com os mapas do embarque e do destino, por aparelho. Compartilhadas. */
    val mapNotifTablet: Boolean = true,
    val mapNotifPhone: Boolean = true,
    /** Última escolha na tela: a mudança vale nos dois aparelhos (true) ou só neste. */
    val mapNotifBoth: Boolean = true,
    /** Notificações: nº de corridas do passageiro na caixa da nota ("4,91 • 438"), por aparelho. Compartilhadas. */
    val notifTripsTablet: Boolean = true,
    val notifTripsPhone: Boolean = true,
    /** Última escolha na tela: a mudança vale nos dois aparelhos (true) ou só neste. */
    val notifTripsBoth: Boolean = true,
    val hourDelta: Double = 0.0,
    val saveScreenshots: Boolean = true,
    val saveVideos: Boolean = true,
    /** Câmera de segurança do interior (gravação contínua em segundo plano, SecurityCameraService). Só deste aparelho. */
    val securityCamera: Boolean = false,
    /** Card do histórico: mostrar quantas corridas o passageiro já fez ("+999 corridas", "438"). */
    val showPassengerTrips: Boolean = true,
    /** Formato da tarja: "classica" (fundo colorido, padrão) ou "personalizada" (campos escolhidos, contornos coloridos). */
    val overlayStyle: String = OverlayFields.CLASSIC,
    /** Campos da tarja personalizada, na ordem de exibição (ver [OverlayFields]). */
    val overlayFields: String = OverlayFields.DEFAULT,
    /** Marcadores de aceite/início/fim por plataforma (JSON de [RideMarkers]); null = regras padrão. Viaja entre os aparelhos. */
    val rideMarkersJson: String? = null,
    val customStorageDirUri: String? = null,
    val customStorageDirPath: String? = null,
    val global: SemaforoThresholds = SemaforoThresholds(),
    val uber: SemaforoThresholds? = null,
    val app99: SemaforoThresholds? = null,
    val inDrive: SemaforoThresholds? = null,
    val uberEnabled: Boolean = true,
    val app99Enabled: Boolean = true,
    val inDriveEnabled: Boolean = true,
    val blacklistedAddresses: List<String> = emptyList(),
    val zoneMapsJson: String? = null,
    val geminiApiKey: String? = null,
    val geminiModel: String = "gemini-1.5-flash",
    val redTriggers: List<String> = listOf("km", "hour"),
    val yellowTriggers: List<String> = listOf("km", "hour", "rating"),
    val greenTriggers: List<String> = listOf("km", "hour"),
    val unwantedLocationEffect: String = "purple_bg",
    val inDriveMaxPickupMin: Int = 10,
    /** Taxa de serviço padrão do inDrive (% sobre a tarifa, com impostos) — varia por região. */
    val inDriveFeePct: Double = 12.81,
    /** Mostra a linha da carteira do inDrive no Início (padrão: mostrar). */
    val showInDriveWallet: Boolean = true,
    // Avisos por voz: oferta com parada e lembrete de perguntar o endereço da parada no início
    val voiceAlerts: Boolean = true,
    /** Relatório: tempo sem corrida, em minutos, a partir do qual (igual ou maior) conta como pausa. */
    val pauseMinutes: Int = 20,
    // Meta de ganho do turno: valor e período (início e prazo, em ms); 0 = sem meta
    val goalAmount: Double = 0.0,
    val goalStart: Long = 0L,
    val goalEnd: Long = 0L,
    val inDrivePickupExcessEffect: String = "brown_bg",
    val syncMethod: String = "bluetooth",
    val peerSyncIp: String? = null,
    // Modo Tablet / Tela Dividida: lê cards que ultrapassam a janela da plataforma
    // (ex: oferta encadeada durante corrida em andamento) varrendo todas as janelas do app.
    val tabletSplitMode: Boolean = false,
    /** GPS padrão para navegação enviada ao aparelho: "gmaps" (Google Maps) ou "waze". */
    val gpsApp: String = "gmaps",
    /** Caminho da ligação entre aparelhos: "auto" (Wi-Fi e Bluetooth), "wifi" ou "bluetooth". */
    val linkTransport: String = "auto",
    /** Modo de trabalho dos aparelhos (igual nos dois) — ver [DeviceRole]. */
    val workMode: String = DeviceRole.TABLET_TO_PHONE,
    /** Botões de mapa abrem o "streetview" (imagem da rua) ou a "route" (trajeto até o endereço, sem navegar). */
    val mapMode: String = "streetview",
    /** Custos do veículo (combustível, pneus, documentação, manutenção, depreciação) em JSON — ver [VehicleCost]. */
    val costConfigJson: String? = null,
    /** GPS/Street View abertos neste aparelho: "full" (tela cheia), "split" (tela dividida) ou "popup" (janela). */
    val gpsWindow: String = "full",
    /** Popup "sem corridas há X min" para enviar um destino de demanda ao GPS do outro aparelho. */
    val idlePopupEnabled: Boolean = false,
    val idlePopupMinutes: Int = 5,
    val idlePopupRepeat: Boolean = true,
    /** Configuração do motor de IA do Assistente (JSON gerido pelo Flutter). */
    val aiConfigJson: String? = null,
    /** Endereços salvos para envio ao GPS (JSON gerido pelo Flutter). */
    val gpsAddressesJson: String? = null,
) {
    fun getThresholdsFor(source: String): SemaforoThresholds {
        val base = when (source.lowercase().trim()) {
            "uber" -> if (uberEnabled) (uber ?: global) else global
            "99" -> if (app99Enabled) (app99 ?: global) else global
            "indrive" -> if (inDriveEnabled) (inDrive ?: global) else global
            else -> global
        }
        if (hourDelta == 0.0) return base
        return base.copy(
            horaRuim = (base.horaRuim + hourDelta).coerceAtLeast(5.0),
            horaBom = (base.horaBom + hourDelta).coerceAtLeast(10.0),
        )
    }

    fun toMap(): Map<String, Any?> = mapOf(
        "overlayEnabled" to overlayEnabled,
        "overlayDurationSeconds" to overlayDurationSeconds,
        "overlayKmScale" to overlayKmScale,
        "overlayDetailScale" to overlayDetailScale,
        "overlayRatingScale" to overlayRatingScale,
        "overlayShowTrips" to overlayShowTrips,
        "mapNotifTablet" to mapNotifTablet,
        "mapNotifPhone" to mapNotifPhone,
        "mapNotifBoth" to mapNotifBoth,
        "notifTripsTablet" to notifTripsTablet,
        "notifTripsPhone" to notifTripsPhone,
        "notifTripsBoth" to notifTripsBoth,
        "hourDelta" to hourDelta,
        "saveScreenshots" to saveScreenshots,
        "saveVideos" to saveVideos,
        "securityCamera" to securityCamera,
        "showPassengerTrips" to showPassengerTrips,
        "overlayStyle" to overlayStyle,
        "overlayFields" to overlayFields,
        "rideMarkersJson" to rideMarkersJson,
        "customStorageDirUri" to customStorageDirUri,
        "customStorageDirPath" to customStorageDirPath,
        "global" to global.toMap(),
        "uber" to uber?.toMap(),
        "app99" to app99?.toMap(),
        "inDrive" to inDrive?.toMap(),
        "uberEnabled" to uberEnabled,
        "app99Enabled" to app99Enabled,
        "inDriveEnabled" to inDriveEnabled,
        "blacklistedAddresses" to blacklistedAddresses,
        "zoneMapsJson" to zoneMapsJson,
        "geminiApiKey" to geminiApiKey,
        "geminiModel" to geminiModel,
        "redTriggers" to redTriggers,
        "yellowTriggers" to yellowTriggers,
        "greenTriggers" to greenTriggers,
        "unwantedLocationEffect" to unwantedLocationEffect,
        "inDriveMaxPickupMin" to inDriveMaxPickupMin,
        "inDriveFeePct" to inDriveFeePct,
        "showInDriveWallet" to showInDriveWallet,
        "voiceAlerts" to voiceAlerts,
        "pauseMinutes" to pauseMinutes,
        "goalAmount" to goalAmount,
        "goalStart" to goalStart,
        "goalEnd" to goalEnd,
        "inDrivePickupExcessEffect" to inDrivePickupExcessEffect,
        "syncMethod" to syncMethod,
        "peerSyncIp" to peerSyncIp,
        "tabletSplitMode" to tabletSplitMode,
        "gpsApp" to gpsApp,
        "linkTransport" to linkTransport,
        "workMode" to workMode,
        "mapMode" to mapMode,
        "costConfigJson" to costConfigJson,
        "gpsWindow" to gpsWindow,
        "idlePopupEnabled" to idlePopupEnabled,
        "idlePopupMinutes" to idlePopupMinutes,
        "idlePopupRepeat" to idlePopupRepeat,
        "aiConfigJson" to aiConfigJson,
        "gpsAddressesJson" to gpsAddressesJson,
        // Retrocompatibilidade
        "minPerKm" to global.kmBom,
        "minPerHour" to global.horaBom,
        "mode" to "semaforo",
    )

    fun toJson(): String {
        val blacklistedArr = JSONArray()
        for (addr in blacklistedAddresses) blacklistedArr.put(addr)

        val redArr = JSONArray()
        for (t in redTriggers) redArr.put(t)

        val yellowArr = JSONArray()
        for (t in yellowTriggers) yellowArr.put(t)

        val greenArr = JSONArray()
        for (t in greenTriggers) greenArr.put(t)

        val o = JSONObject()
            .put("overlayEnabled", overlayEnabled)
            .put("overlayDurationSeconds", overlayDurationSeconds)
            .put("overlayKmScale", overlayKmScale)
            .put("overlayDetailScale", overlayDetailScale)
            .put("overlayRatingScale", overlayRatingScale)
            .put("overlayShowTrips", overlayShowTrips)
            .put("mapNotifTablet", mapNotifTablet)
            .put("mapNotifPhone", mapNotifPhone)
            .put("mapNotifBoth", mapNotifBoth)
            .put("notifTripsTablet", notifTripsTablet)
            .put("notifTripsPhone", notifTripsPhone)
            .put("notifTripsBoth", notifTripsBoth)
            .put("hourDelta", hourDelta)
            .put("saveScreenshots", saveScreenshots)
            .put("saveVideos", saveVideos)
            .put("securityCamera", securityCamera)
            .put("showPassengerTrips", showPassengerTrips)
            .put("overlayStyle", overlayStyle)
            .put("overlayFields", overlayFields)
            .put("rideMarkersJson", rideMarkersJson ?: JSONObject.NULL)
            .put("customStorageDirUri", customStorageDirUri ?: JSONObject.NULL)
            .put("customStorageDirPath", customStorageDirPath ?: JSONObject.NULL)
            .put("global", global.toJson())
            .put("uber", uber?.toJson() ?: JSONObject.NULL)
            .put("app99", app99?.toJson() ?: JSONObject.NULL)
            .put("inDrive", inDrive?.toJson() ?: JSONObject.NULL)
            .put("uberEnabled", uberEnabled)
            .put("app99Enabled", app99Enabled)
            .put("inDriveEnabled", inDriveEnabled)
            .put("blacklistedAddresses", blacklistedArr)
            .put("zoneMapsJson", zoneMapsJson ?: JSONObject.NULL)
            .put("geminiApiKey", geminiApiKey ?: JSONObject.NULL)
            .put("geminiModel", geminiModel)
            .put("redTriggers", redArr)
            .put("yellowTriggers", yellowArr)
            .put("greenTriggers", greenArr)
            .put("unwantedLocationEffect", unwantedLocationEffect)
            .put("inDriveMaxPickupMin", inDriveMaxPickupMin)
            .put("inDriveFeePct", inDriveFeePct)
            .put("showInDriveWallet", showInDriveWallet)
            .put("voiceAlerts", voiceAlerts)
            .put("pauseMinutes", pauseMinutes)
            .put("goalAmount", goalAmount)
            .put("goalStart", goalStart)
            .put("goalEnd", goalEnd)
            .put("inDrivePickupExcessEffect", inDrivePickupExcessEffect)
            .put("syncMethod", syncMethod)
            .put("peerSyncIp", peerSyncIp)
            .put("tabletSplitMode", tabletSplitMode)
            .put("gpsApp", gpsApp)
            .put("linkTransport", linkTransport)
            .put("workMode", workMode)
            .put("mapMode", mapMode)
            .put("costConfigJson", costConfigJson ?: JSONObject.NULL)
            .put("gpsWindow", gpsWindow)
            .put("idlePopupEnabled", idlePopupEnabled)
            .put("idlePopupMinutes", idlePopupMinutes)
            .put("idlePopupRepeat", idlePopupRepeat)
            .put("aiConfigJson", aiConfigJson ?: JSONObject.NULL)
            .put("gpsAddressesJson", gpsAddressesJson ?: JSONObject.NULL)
        return o.toString()
    }

    companion object {
        fun fromMap(m: Map<*, *>?): Settings {
            if (m == null) return Settings()
            val rawBlacklist = (m["blacklistedAddresses"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            val zoneMapsRaw = m["zoneMapsJson"] as? String
            val mapNames = try {
                if (!zoneMapsRaw.isNullOrEmpty()) {
                    val arr = JSONArray(zoneMapsRaw)
                    (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("name")?.trim()?.lowercase() }.toSet()
                } else emptySet()
            } catch (_: Exception) { emptySet() }
            val cleanBlacklist = rawBlacklist.filter { item ->
                val norm = item.trim().lowercase()
                norm !in mapNames && norm != "morros"
            }

            return Settings(
                overlayEnabled = (m["overlayEnabled"] as? Boolean) ?: true,
                overlayDurationSeconds = ((m["overlayDurationSeconds"] as? Number)?.toInt() ?: 5).coerceIn(2, 8),
                overlayKmScale = ((m["overlayKmScale"] as? Number)?.toDouble() ?: 1.0).coerceIn(1.0, 1.8),
                overlayDetailScale = ((m["overlayDetailScale"] as? Number)?.toDouble() ?: 1.0).coerceIn(1.0, 1.8),
                overlayRatingScale = ((m["overlayRatingScale"] as? Number)?.toDouble() ?: 1.0).coerceIn(1.0, 1.8),
                overlayShowTrips = (m["overlayShowTrips"] as? Boolean) ?: true,
                mapNotifTablet = (m["mapNotifTablet"] as? Boolean) ?: true,
                mapNotifPhone = (m["mapNotifPhone"] as? Boolean) ?: true,
                mapNotifBoth = (m["mapNotifBoth"] as? Boolean) ?: true,
                notifTripsTablet = (m["notifTripsTablet"] as? Boolean) ?: true,
                notifTripsPhone = (m["notifTripsPhone"] as? Boolean) ?: true,
                notifTripsBoth = (m["notifTripsBoth"] as? Boolean) ?: true,
                hourDelta = ((m["hourDelta"] as? Number)?.toDouble() ?: 0.0).coerceIn(-15.0, 25.0),
                saveScreenshots = (m["saveScreenshots"] as? Boolean) ?: true,
                saveVideos = (m["saveVideos"] as? Boolean) ?: true,
                securityCamera = (m["securityCamera"] as? Boolean) ?: false,
                showPassengerTrips = (m["showPassengerTrips"] as? Boolean) ?: true,
                overlayStyle = OverlayFields.style(m["overlayStyle"] as? String),
                overlayFields = OverlayFields.normalize(m["overlayFields"] as? String),
                rideMarkersJson = (m["rideMarkersJson"] as? String)?.takeIf { it.isNotBlank() },
                customStorageDirUri = m["customStorageDirUri"] as? String,
                customStorageDirPath = m["customStorageDirPath"] as? String,
                global = SemaforoThresholds.fromMap(m["global"] as? Map<*, *>),
                uber = (m["uber"] as? Map<*, *>)?.let { SemaforoThresholds.fromMap(it) },
                app99 = (m["app99"] as? Map<*, *>)?.let { SemaforoThresholds.fromMap(it) },
                inDrive = (m["inDrive"] as? Map<*, *>)?.let { SemaforoThresholds.fromMap(it) },
                uberEnabled = (m["uberEnabled"] as? Boolean) ?: true,
                app99Enabled = (m["app99Enabled"] as? Boolean) ?: true,
                inDriveEnabled = (m["inDriveEnabled"] as? Boolean) ?: true,
                blacklistedAddresses = cleanBlacklist,
                zoneMapsJson = m["zoneMapsJson"] as? String,
                geminiApiKey = m["geminiApiKey"] as? String,
                geminiModel = (m["geminiModel"] as? String) ?: "gemini-1.5-flash",
                redTriggers = (m["redTriggers"] as? List<*>)?.mapNotNull { it?.toString() } ?: listOf("km", "hour"),
                yellowTriggers = (m["yellowTriggers"] as? List<*>)?.mapNotNull { it?.toString() } ?: listOf("km", "hour", "rating"),
                greenTriggers = (m["greenTriggers"] as? List<*>)?.mapNotNull { it?.toString() } ?: listOf("km", "hour"),
                unwantedLocationEffect = (m["unwantedLocationEffect"] as? String) ?: "purple_bg",
                inDriveMaxPickupMin = ((m["inDriveMaxPickupMin"] as? Number)?.toInt() ?: 10).coerceIn(1, 60),
                inDriveFeePct = ((m["inDriveFeePct"] as? Number)?.toDouble() ?: 12.81).coerceIn(0.0, 50.0),
                showInDriveWallet = (m["showInDriveWallet"] as? Boolean) ?: true,
                voiceAlerts = (m["voiceAlerts"] as? Boolean) ?: true,
                pauseMinutes = ((m["pauseMinutes"] as? Number)?.toInt() ?: 20).coerceIn(5, 120),
                goalAmount = (m["goalAmount"] as? Number)?.toDouble() ?: 0.0,
                goalStart = (m["goalStart"] as? Number)?.toLong() ?: 0L,
                goalEnd = (m["goalEnd"] as? Number)?.toLong() ?: 0L,
                inDrivePickupExcessEffect = (m["inDrivePickupExcessEffect"] as? String) ?: "brown_bg",
                syncMethod = (m["syncMethod"] as? String) ?: "bluetooth",
                peerSyncIp = (m["peerSyncIp"] as? String)?.takeIf { it.isNotBlank() },
                tabletSplitMode = (m["tabletSplitMode"] as? Boolean) ?: false,
                gpsApp = (m["gpsApp"] as? String)?.takeIf { it == "waze" || it == "gmaps" } ?: "gmaps",
                linkTransport = (m["linkTransport"] as? String)?.takeIf { it == "wifi" || it == "bluetooth" } ?: "auto",
                workMode = (m["workMode"] as? String)?.takeIf { it in DeviceRole.MODES }
                    ?: DeviceRole.fromLegacy((m["phoneReadsMode"] as? Boolean) ?: false),
                mapMode = DeviceRole.normalizeMapMode(m["mapMode"] as? String),
                costConfigJson = (m["costConfigJson"] as? String)?.takeIf { it.isNotBlank() },
                gpsWindow = (m["gpsWindow"] as? String)?.takeIf { it == "split" || it == "popup" } ?: "full",
                idlePopupEnabled = (m["idlePopupEnabled"] as? Boolean) ?: false,
                idlePopupMinutes = ((m["idlePopupMinutes"] as? Number)?.toInt() ?: 5).coerceIn(1, 120),
                idlePopupRepeat = (m["idlePopupRepeat"] as? Boolean) ?: true,
                aiConfigJson = m["aiConfigJson"] as? String,
                gpsAddressesJson = m["gpsAddressesJson"] as? String,
            )
        }

        fun fromJson(jsonStr: String?): Settings {
            if (jsonStr.isNullOrEmpty()) return Settings()
            return try {
                val o = JSONObject(jsonStr)
                val rawBlacklist = o.optJSONArray("blacklistedAddresses")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i) }
                } ?: emptyList()

                val zoneMapsRaw = if (o.isNull("zoneMapsJson")) null else o.optString("zoneMapsJson")
                val mapNames = try {
                    if (!zoneMapsRaw.isNullOrEmpty()) {
                        val arr = JSONArray(zoneMapsRaw)
                        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.optString("name")?.trim()?.lowercase() }.toSet()
                    } else emptySet()
                } catch (_: Exception) { emptySet() }

                // Remove da blacklist qualquer entrada que seja apenas o nome de uma aba de mapa (ex: "Morros")
                // ou o termo residual "morros" isolado
                val blacklistedList = rawBlacklist.filter { item ->
                    val norm = item.trim().lowercase()
                    norm !in mapNames && norm != "morros"
                }

                val redList = o.optJSONArray("redTriggers")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i) }
                } ?: listOf("km", "hour")

                val yellowList = o.optJSONArray("yellowTriggers")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i) }
                } ?: listOf("km", "hour", "rating")

                val greenList = o.optJSONArray("greenTriggers")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i -> arr.optString(i) }
                } ?: listOf("km", "hour")

                Settings(
                    overlayEnabled = o.optBoolean("overlayEnabled", true),
                    overlayDurationSeconds = o.optInt("overlayDurationSeconds", 5).coerceIn(2, 8),
                    overlayKmScale = o.optDouble("overlayKmScale", 1.0).coerceIn(1.0, 1.8),
                    overlayDetailScale = o.optDouble("overlayDetailScale", 1.0).coerceIn(1.0, 1.8),
                    overlayRatingScale = o.optDouble("overlayRatingScale", 1.0).coerceIn(1.0, 1.8),
                    overlayShowTrips = o.optBoolean("overlayShowTrips", true),
                    mapNotifTablet = o.optBoolean("mapNotifTablet", true),
                    mapNotifPhone = o.optBoolean("mapNotifPhone", true),
                    mapNotifBoth = o.optBoolean("mapNotifBoth", true),
                    notifTripsTablet = o.optBoolean("notifTripsTablet", true),
                    notifTripsPhone = o.optBoolean("notifTripsPhone", true),
                    notifTripsBoth = o.optBoolean("notifTripsBoth", true),
                    hourDelta = o.optDouble("hourDelta", 0.0).coerceIn(-15.0, 25.0),
                    saveScreenshots = o.optBoolean("saveScreenshots", true),
                    saveVideos = o.optBoolean("saveVideos", true),
                    securityCamera = o.optBoolean("securityCamera", false),
                    showPassengerTrips = o.optBoolean("showPassengerTrips", true),
                    overlayStyle = OverlayFields.style(o.optString("overlayStyle", OverlayFields.CLASSIC)),
                    overlayFields = OverlayFields.normalize(if (o.isNull("overlayFields")) null else o.optString("overlayFields")),
                    rideMarkersJson = if (o.isNull("rideMarkersJson")) null else o.optString("rideMarkersJson").takeIf { it.isNotBlank() },
                    customStorageDirUri = if (o.isNull("customStorageDirUri")) null else o.optString("customStorageDirUri"),
                    customStorageDirPath = if (o.isNull("customStorageDirPath")) null else o.optString("customStorageDirPath"),
                    global = SemaforoThresholds.fromJson(o.optJSONObject("global")),
                    uber = if (o.isNull("uber")) null else SemaforoThresholds.fromJson(o.optJSONObject("uber")),
                    app99 = if (o.isNull("app99")) null else SemaforoThresholds.fromJson(o.optJSONObject("app99")),
                    inDrive = if (o.isNull("inDrive")) null else SemaforoThresholds.fromJson(o.optJSONObject("inDrive")),
                    uberEnabled = o.optBoolean("uberEnabled", true),
                    app99Enabled = o.optBoolean("app99Enabled", true),
                    inDriveEnabled = o.optBoolean("inDriveEnabled", true),
                    blacklistedAddresses = blacklistedList,
                    zoneMapsJson = if (o.isNull("zoneMapsJson")) null else o.optString("zoneMapsJson"),
                    geminiApiKey = if (o.isNull("geminiApiKey")) null else o.optString("geminiApiKey"),
                    geminiModel = o.optString("geminiModel", "gemini-1.5-flash"),
                    redTriggers = redList,
                    yellowTriggers = yellowList,
                    greenTriggers = greenList,
                    unwantedLocationEffect = o.optString("unwantedLocationEffect", "purple_bg"),
                    inDriveMaxPickupMin = o.optInt("inDriveMaxPickupMin", 10).coerceIn(1, 60),
                    inDriveFeePct = o.optDouble("inDriveFeePct", 12.81).coerceIn(0.0, 50.0),
                    showInDriveWallet = o.optBoolean("showInDriveWallet", true),
                    voiceAlerts = o.optBoolean("voiceAlerts", true),
                    pauseMinutes = o.optInt("pauseMinutes", 20).coerceIn(5, 120),
                    goalAmount = o.optDouble("goalAmount", 0.0),
                    goalStart = o.optLong("goalStart", 0L),
                    goalEnd = o.optLong("goalEnd", 0L),
                    inDrivePickupExcessEffect = o.optString("inDrivePickupExcessEffect", "brown_bg"),
                    syncMethod = o.optString("syncMethod", "bluetooth"),
                    peerSyncIp = if (o.isNull("peerSyncIp")) null else o.optString("peerSyncIp").takeIf { it.isNotBlank() },
                    tabletSplitMode = o.optBoolean("tabletSplitMode", false),
                    gpsApp = o.optString("gpsApp", "gmaps").takeIf { it == "waze" || it == "gmaps" } ?: "gmaps",
                    linkTransport = o.optString("linkTransport", "auto").takeIf { it == "wifi" || it == "bluetooth" } ?: "auto",
                    workMode = o.optString("workMode", "").takeIf { it in DeviceRole.MODES }
                        ?: DeviceRole.fromLegacy(o.optBoolean("phoneReadsMode", false)),
                    mapMode = DeviceRole.normalizeMapMode(o.optString("mapMode", "streetview")),
                    costConfigJson = if (o.isNull("costConfigJson")) null else o.optString("costConfigJson").takeIf { it.isNotBlank() },
                    gpsWindow = o.optString("gpsWindow", "full").takeIf { it == "split" || it == "popup" } ?: "full",
                    idlePopupEnabled = o.optBoolean("idlePopupEnabled", false),
                    idlePopupMinutes = o.optInt("idlePopupMinutes", 5).coerceIn(1, 120),
                    idlePopupRepeat = o.optBoolean("idlePopupRepeat", true),
                    aiConfigJson = if (o.isNull("aiConfigJson")) null else o.optString("aiConfigJson"),
                    gpsAddressesJson = if (o.isNull("gpsAddressesJson")) null else o.optString("gpsAddressesJson"),
                )
            } catch (_: Exception) {
                Settings()
            }
        }
    }
}

/** Armazenamento local (SharedPreferences). Nada sai do aparelho. */
class Store(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs = context.applicationContext.getSharedPreferences("copilot", Context.MODE_PRIVATE)

    companion object {
        private val dateTimeFormat = java.lang.ThreadLocal.withInitial {
            java.text.SimpleDateFormat("dd/MM/yy HH:mm:ss", java.util.Locale("pt", "BR"))
        }
        /** Data e hora no formato dd/MM/yy HH:mm:ss (ex: 10/11/26 14:03:21). */
        fun formatDateTime(ms: Long): String = dateTimeFormat.get()!!.format(java.util.Date(ms))

        /** Corrida iniciada, sem fim, cancelada há até 15 min (depois do início). Pura, para teste. */
        fun pickRecentlyCanceledStarted(arr: JSONArray, source: String, atMs: Long): JSONObject? {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                val started = t(o, "tripStartedAt"); val canceled = t(o, "canceledAt")
                if (t(o, "tripEndedAt") > 0L || started == 0L || canceled == 0L) continue
                if (canceled >= started && atMs - canceled in 0..15 * 60_000L) return o
            }
            return null
        }

        /**
         * Corrida aceita ainda ATIVA (aceita há até 3 h, ainda não iniciada, sem fim nem cancelamento) que é a mesma da tela de corrida
         * aceita: mesmo embarque (e mesmo destino quando os dois são conhecidos); sem endereço na tela, o mesmo valor
         * combinado. A tela de corrida aceita do inDrive reaparece várias vezes até o embarque (19/11, R$ 114: 4 cards
         * para uma corrida) — cada reaparição NÃO é um novo aceite. Pura, para teste. Retorna o "time" ou null.
         */
        /**
         * Aceita e "viva": contraproposta da inDrive que o passageiro não pegou ([markBidsNotTakenIn]) continua aceita no
         * histórico, mas nunca recebe chegada, embarque, fim nem cancelamento de outra corrida.
         */
        /** Conteúdo do card sem "updatedAt", para comparar (tira e devolve o campo, sem copiar o card). */
        private fun contentOf(o: JSONObject): String {
            val u = o.opt("updatedAt") ?: return o.toString()
            o.remove("updatedAt")
            return o.toString().also { o.put("updatedAt", u) }
        }

        /** Marca "updatedAt" = [now] nos cards de [arr] novos ou diferentes de [prev] (ignorando o próprio updatedAt). Pura. */
        /** Cards com "updatedAt" a partir de [sinceMs] (os que mudaram desde o último envio). Pura, para teste. */
        fun changedSince(arr: JSONArray, sinceMs: Long): JSONArray {
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val at = o.optLong("updatedAt", 0L)
                if (at > 0L && at >= sinceMs) out.put(o) // sem carimbo: fica para a sincronização completa
            }
            return out
        }

        /** Exclusões ("time" → quando) feitas a partir de [sinceMs]. Pura, para teste. */
        fun deletedSince(deleted: JSONObject, sinceMs: Long): JSONObject {
            val out = JSONObject()
            deleted.keys().forEach { k -> if (deleted.optLong(k, 0L) >= sinceMs) out.put(k, deleted.opt(k)) }
            return out
        }

        /** Cards de [arr] cujo "time" está em [times]. Pura, para teste. */
        fun pickCards(arr: JSONArray, times: Set<Long>): JSONArray {
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optLong("time", 0L) in times) out.put(o)
            }
            return out
        }

        fun stampUpdated(prev: JSONArray, arr: JSONArray, now: Long) {
            val before = HashMap<Long, String>()
            val canceledBefore = HashMap<Long, Long>()
            for (i in 0 until prev.length()) prev.optJSONObject(i)?.let {
                before[it.optLong("time")] = contentOf(it)
                canceledBefore[it.optLong("time")] = canceledAtOf(it)
            }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val old = before[o.optLong("time")]
                if (old == null || old != contentOf(o)) o.put("updatedAt", now)
                // Cancelamento marcado ou desfeito AQUI (à mão, pela leitura ou pela avaliação): a sincronização respeita
                // a mudança mais recente. Sem isso, o cancelamento desfeito voltava do outro aparelho (11/12, 99 R$ 11,90)
                val wasCanceled = canceledBefore[o.optLong("time")]
                if (wasCanceled != null && wasCanceled != canceledAtOf(o)) o.put("cancelEditedAt", now)
            }
        }

        private fun canceledAtOf(o: JSONObject): Long = if (o.isNull("canceledAt")) 0L else o.optLong("canceledAt", 0L)

        /**
         * Sincronização (decisão do motorista, 08/12): vale a versão do card ALTERADA POR ÚLTIMO ("updatedAt"), em
         * qualquer aparelho; ela é completada com o que só a outra tem (ex.: o fim lido no outro aparelho), sem
         * sobrescrever. Empate ou cards antigos sem hora: fica o daqui, completado. Pura, para teste.
         */
        fun mergeCard(local: JSONObject, remote: JSONObject): JSONObject {
            if (remote.optLong("updatedAt", 0L) > local.optLong("updatedAt", 0L)) {
                val win = JSONObject(remote.toString())
                completeCard(win, local)
                return win
            }
            completeCard(local, remote)
            return local
        }

        /**
         * Sincronização do histórico: completa o card [local] com o que só o [remote] (mesmo card, outro aparelho) tem —
         * etapas, endereços, valores e dados do passageiro vazios aqui. Nunca sobrescreve o que já existe, e respeita o
         * aceite desmarcado aqui de propósito. Extra/gorjeta e pedágio: vale a edição mais recente. Pura, para teste.
         */
        fun completeCard(local: JSONObject, remote: JSONObject) {
            val o = remote
            // Campo que o motorista esvaziou aqui (apagou o endereço, desfez a conferência da 99): a cópia do outro não o devolve
            val cleared = local.optJSONObject("cleared")
            // Remoto aceito e local não: só copia se o motorista não desmarcou aqui de propósito
            if (!local.optBoolean("accepted", false) && o.optBoolean("accepted", false) &&
                local.optLong("acceptEditedAt", 0L) == 0L) {
                local.put("accepted", true)
            }
            // Cancelamento marcado ou desfeito em qualquer aparelho ("cancelEditedAt"): vale a mudança mais recente,
            // inclusive desfazer. Antes o cancelamento desfeito aqui voltava do outro aparelho, que ainda o tinha
            // (11/12, 99 R$ 11,90: o motorista tirou o cancelamento e ele "persistia em retornar")
            val remoteCancelAt = o.optLong("cancelEditedAt", 0L)
            if (remoteCancelAt > local.optLong("cancelEditedAt", 0L)) {
                for (k in listOf("canceledAt", "canceledAtText", "canceledBy")) {
                    if (o.has(k) && !o.isNull(k)) local.put(k, o.get(k)) else local.put(k, JSONObject.NULL)
                }
                local.put("cancelEditedAt", remoteCancelAt)
            }
            // Etapas da corrida (aceite, chegada, início, FIM, cancelamento) registradas só no outro
            // aparelho: completa o que falta aqui. Antes só o "aceita" era copiado, e a corrida
            // concluída no tablet ficava sem fim no celular (R$ 6,03, 16/11). Nunca sobrescreve
            // o que já existe, e respeita o aceite desmarcado de propósito.
            if (local.optLong("acceptEditedAt", 0L) == 0L && o.optBoolean("accepted", false)) {
                for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt")) {
                    // Cancelamento já decidido aqui (mais recente ou igual ao do outro): não "completa" de volta
                    if (k == "canceledAt" && local.optLong("cancelEditedAt", 0L) > 0L) continue
                    if (cleared?.has(k) == true) continue
                    val localSet = local.has(k) && !local.isNull(k) && local.optLong(k, 0L) > 0L
                    val remoteSet = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
                    if (!localSet && remoteSet) {
                        local.put(k, o.optLong(k))
                        for (extra in listOf(k + "Text", k.removeSuffix("At") + "Via", "canceledBy", "actualDurationMin", "durationDiffMin", "durationArrow")) {
                            if (extra == "canceledBy" && k != "canceledAt") continue
                            if ((extra == "actualDurationMin" || extra == "durationDiffMin" || extra == "durationArrow") && k != "tripEndedAt") continue
                            if (o.has(extra) && !o.isNull(extra)) local.put(extra, o.get(extra))
                        }
                    }
                }
            }
            // Contraproposta da inDrive marcada como "não veio" no outro aparelho
            if (local.optLong("bidNotTakenAt", 0L) <= 0L && o.optLong("bidNotTakenAt", 0L) > 0L) local.put("bidNotTakenAt", o.optLong("bidNotTakenAt"))
            // Endereços e paradas lidos só no outro aparelho. A leitura que a regra recusou aqui ("…Raw") não volta como endereço
            // de um aparelho ainda na versão antiga; coordenada, origem e leitura recusada acompanham o endereço
            for (k in listOf("pickupAddress", "dropoffAddress")) if (cleared?.has(k) != true) completeAddress(local, o, k)
            if ((!local.has("stopAddresses") || local.isNull("stopAddresses")) && o.has("stopAddresses") && !o.isNull("stopAddresses")) {
                local.put("stopAddresses", o.get("stopAddresses"))
            }
            // Bairro dos Correios gravado só no outro aparelho (a consulta ao CEP roda em quem leu a oferta)
            for (k in listOf("pickupBairroCorreios", "dropoffBairroCorreios")) {
                val localEmpty = !local.has(k) || local.isNull(k) || local.optString(k).isBlank()
                if (localEmpty && o.has(k) && !o.isNull(k) && o.optString(k).isNotBlank()) {
                    local.put(k, o.get(k))
                    val flag = k.removeSuffix("Correios") + "Differs"
                    if (o.has(flag)) local.put(flag, o.get(flag))
                }
            }
            if (local.optInt("stopCount", 0) == 0 && o.optInt("stopCount", 0) > 0) local.put("stopCount", o.optInt("stopCount"))
            if (local.optDouble("cancelFee", 0.0) <= 0.0 && o.optDouble("cancelFee", 0.0) > 0.0) local.put("cancelFee", o.optDouble("cancelFee"))
            // Extra/gorjeta lançado em qualquer aparelho: vale a edição mais recente (inclusive a remoção)
            val remoteTipAt = o.optLong("tipEditedAt", 0L)
            if (remoteTipAt > local.optLong("tipEditedAt", 0L)) {
                if (o.optDouble("tip", 0.0) > 0.0) local.put("tip", o.optDouble("tip")) else local.remove("tip")
                local.put("tipEditedAt", remoteTipAt)
            }
            // Pedágio: idem
            val remoteTollAt = o.optLong("tollEditedAt", 0L)
            if (remoteTollAt > local.optLong("tollEditedAt", 0L)) {
                if (o.optDouble("toll", 0.0) > 0.0) local.put("toll", o.optDouble("toll")) else local.remove("toll")
                local.put("tollEditedAt", remoteTollAt)
            }
            // Valores e dados do passageiro vazios aqui
            for (k in listOf("price", "offerPrice", "rating", "passengerTrips")) {
                if (cleared?.has(k) == true) continue
                val localEmpty = !local.has(k) || local.isNull(k) || local.optDouble(k, 0.0) <= 0.0
                if (localEmpty && o.has(k) && !o.isNull(k) && o.optDouble(k, 0.0) > 0.0) local.put(k, o.get(k))
            }
            for (k in listOf("passengerName", "note", "tripEndedVia")) {
                val localEmpty = !local.has(k) || local.isNull(k) || local.optString(k).isBlank()
                if (localEmpty && o.has(k) && !o.isNull(k) && o.optString(k).isNotBlank()) local.put(k, o.get(k))
            }
        }

        /**
         * Endereço [k] do card que só o outro aparelho ([o]) tem. O que a regra recusa ([CardAddress]) entra só como leitura
         * recusada, a não ser que o motorista o tenha escrito. Pura.
         */
        private fun completeAddress(local: JSONObject, o: JSONObject, k: String) {
            val leg = k.removeSuffix("Address")
            if (!local.has(leg + "Lat") && o.has(leg + "Lat") && o.has(leg + "Lng")) {
                for (f in listOf(leg + "Lat", leg + "Lng", leg + "GpsText")) if (o.has(f) && !o.isNull(f)) local.put(f, o.get(f))
            }
            if (CardAddress.str(local, k) != null) return
            val text = CardAddress.str(o, k)
            val raw = CardAddress.str(o, k + "Raw")
            if (text == null) {
                if (raw != null && CardAddress.str(local, k + "Raw") == null) local.put(k + "Raw", raw)
                return
            }
            val via = CardAddress.str(o, k + "Via")
            // A leitura que já foi recusada aqui, na cópia antiga do outro aparelho; ou nome de rua que o mapa escreve na tela
            if (via == null && (text == CardAddress.str(local, k + "Raw") || CardAddress.isMapLabel(o, k))) {
                if (CardAddress.str(local, k + "Raw") == null) local.put(k + "Raw", text)
                return
            }
            if (via == null) {
                val r = CardAddress.forCard(o.optString("source"), text)
                if (r.text == null) { if (!local.has(k + "Raw") && r.rejected != null) local.put(k + "Raw", r.rejected); return }
            }
            local.put(k, text)
            local.remove(k + "Raw")
            if (via != null) local.put(k + "Via", via) else local.remove(k + "Via")
            if (o.has(k + "Confirmed")) local.put(k + "Confirmed", o.get(k + "Confirmed"))
        }

        /** Card de bônus (recompensa, campanha) no formato do histórico. */
        fun bonusCardJson(time: Long, source: String, price: Double, note: String?): JSONObject =
            JSONObject()
                .put("time", time).put("source", source).put("price", price)
                .put("pickupKm", 0.0).put("pickupMin", 0).put("tripKm", 0.0).put("tripMin", 0)
                .put("totalKm", 0.0).put("totalMin", 0).put("rating", JSONObject.NULL)
                .put("perKm", 0.0).put("perHour", 0.0).put("score", 0)
                .put("verdict", "ACCEPT").put("overallStatus", "GOOD")
                .put("kmStatus", "GOOD").put("hourStatus", "GOOD").put("ratingStatus", "GOOD")
                .put("badReason", JSONObject.NULL).put("matchedBlacklist", JSONObject.NULL)
                .put("pickupAddress", JSONObject.NULL).put("dropoffAddress", JSONObject.NULL)
                .put("accepted", false).put("reservation", false)
                .put("acceptedAt", JSONObject.NULL).put("tripStartedAt", JSONObject.NULL).put("tripEndedAt", JSONObject.NULL)
                .put("actualDurationMin", JSONObject.NULL).put("durationDiffMin", JSONObject.NULL).put("durationArrow", JSONObject.NULL)
                .put("entryType", "bonus").put("manual", true).put("note", note ?: JSONObject.NULL)

        fun liveAccepted(o: JSONObject): Boolean =
            o.optBoolean("accepted", false) && (o.isNull("bidNotTakenAt") || o.optLong("bidNotTakenAt", 0L) <= 0L)

        /** Aplica em [arr] a correção autorizada de 14/12 ([fixHistory1412]); retorna o que mudou. Pura, para teste. */
        fun applyFix1412(arr: JSONArray, now: Long): List<String> {
            fun card(t: Long) = (0 until arr.length()).map { arr.getJSONObject(it) }
                .firstOrNull { it.optLong("time") == t && it.optString("source") == "99" }
            fun unset(o: JSONObject, k: String) = o.isNull(k) || o.optLong(k, 0L) <= 0L
            val done = ArrayList<String>()
            card(1797253561067L)?.takeIf { it.optBoolean("accepted") && it.optLong("acceptedAt") == 1797253565651L && unset(it, "tripStartedAt") }?.let { o ->
                o.put("accepted", false).put("acceptEditedAt", now)
                for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) o.put(k, JSONObject.NULL).put(k + "Text", JSONObject.NULL)
                for (k in listOf("acceptedVia", "arrivedVia", "tripStartedVia", "actualDurationMin", "durationDiffMin", "durationArrow")) {
                    o.put(k, JSONObject.NULL)
                }
                // A nota "Corrida encadeada: valor do card tocado…" era do aceite falso; vazia, voltaria do outro aparelho
                o.put("note", "Aceite falso desfeito: às 10:23 a tela do próprio Amigão foi lida como a 99")
                done += "R$ 14,20 das 10:06 sem o aceite falso"
            }
            card(1797244990230L)?.takeIf { OfferParser.sameAddress(it.optString("pickupAddress"), "Rua Angola, 283, Jardim Almeida") }?.let { o ->
                o.put("pickupAddress", "Rua dos Corretores de Imóveis, 105, Jardim Santa Emilia").put("pickupAddressConfirmed", "editado")
                o.put("edited", true)
                done += "Elaine (07:43) com embarque na Rua dos Corretores de Imóveis, 105"
            }
            card(1797251231026L)?.takeIf { it.optLong("tripEndedAt") == 1797253145793L }?.let { o ->
                val end = 1797252743039L // 09:52:23.039
                o.put("tripEndedAt", end).put("tripEndedAtText", formatDateTime(end)).put("tripEndedVia", "editado")
                val from = o.optLong("tripStartedAt", 0L).takeIf { it > 0L } ?: o.optLong("acceptedAt", o.optLong("time"))
                val elapsed = ((end - from) / 60_000L).toInt().coerceAtLeast(1)
                val total = o.optInt("totalMin", 0)
                o.put("actualDurationMin", elapsed).put("durationDiffMin", elapsed - total)
                    .put("durationArrow", when { elapsed < total -> "UP"; elapsed > total -> "DOWN"; else -> "EQUAL" })
                if (OfferParser.sameAddress(o.optString("dropoffAddress"), "Rua Conceição dos Ouros, 150, Vila")) {
                    o.put("dropoffAddress", "Rua José Santino da Silva, 119, Jardim Adriana")
                    o.remove("dropoffAddressConfirmed")
                }
                o.put("edited", true)
                done += "R$ 21,36 (09:27) com fim às 09:52:23 e destino na Rua José Santino da Silva, 119"
            }
            card(1797244556166L)?.takeIf {
                it.optBoolean("accepted") && unset(it, "tripStartedAt") && unset(it, "tripEndedAt") && unset(it, "canceledAt")
            }?.let { o ->
                val at = 1797244983406L // 07:43:03.406
                o.put("canceledAt", at).put("canceledAtText", formatDateTime(at)).put("canceledBy", "passageiro")
                done += "Deise (R$ 23, 07:36) cancelada pela passageira às 07:43"
            }
            return done
        }

        /**
         * Correção autorizada de 14/12 (2ª): valores finais da 99 no "Histórico de corridas" — 08:59 R$ 8,60 → 9,16 e
         * Elaine R$ 15,70 → 15,90 — como valor ajustado (o anterior fica riscado em "listedPrice"). Retorna os cards
         * alterados (o semáforo é recalculado por quem chama). Pura, para teste.
         */
        fun applyFix1412b(arr: JSONArray): List<JSONObject> {
            val out = ArrayList<JSONObject>()
            for ((t, from, to) in listOf(Triple(1797249554116L, 8.6, 9.16), Triple(1797244990230L, 15.7, 15.9))) {
                val o = (0 until arr.length()).map { arr.getJSONObject(it) }
                    .firstOrNull { it.optLong("time") == t && it.optString("source") == "99" } ?: continue
                if (kotlin.math.abs(o.optDouble("price", 0.0) - from) >= 0.005 || o.has("finalValue")) continue
                setAdjustedPrice(o, from, to)
                o.put("finalValue", to).put("edited", true)
                out += o
            }
            return out
        }

        private val markerLineRe = Regex(
            """^(\d\d/\d\d/\d\d \d\d:\d\d:\d\d)\.\d+ \[[^\]]*] \[MARCADOR] (\S+) (Aceite|Embarque|Fim): (\d+)º teste "(.*?)" \(([^)]*)\) → "(.*)" às (\d\d/\d\d/\d\d \d\d:\d\d:\d\d)$""")
        private val logTimeRe = Regex("""^(\d\d/\d\d/\d\d \d\d:\d\d:\d\d)""")

        private fun norm(s: String): String =
            java.text.Normalizer.normalize(s.lowercase().trim(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

        private fun parseDateTime(s: String): Long? = try {
            java.text.SimpleDateFormat("dd/MM/yy HH:mm:ss", java.util.Locale("pt", "BR")).parse(s)?.time
        } catch (_: Exception) { null }

        /**
         * Cards antigos ganham o marcador e o texto reconhecido a partir do diagnóstico ([lines], do mais antigo ao mais
         * recente): o FIM, que antes não guardava o marcador, e o aceite/embarque gravados só como "marcador Nº". No
         * "some da tela", o texto é o do botão no último quadro lido antes de sumir. A hora da etapa no card tem de bater
         * com a do marcador (até 5 s). Nunca troca outra origem (editado, inferido, toque). Retorna os cards alterados.
         * Pura, para teste.
         */
        fun applyMarkerViaFromLog(arr: JSONArray, lines: List<String>): List<JSONObject> {
            val changed = LinkedHashSet<JSONObject>()
            val recent = ArrayDeque<Pair<Long, String>>() // quadros lidos (OCR / textos) dos últimos minutos
            for (line in lines) {
                val m = markerLineRe.find(line.trimEnd())
                if (m == null) {
                    if (line.contains("-OCR] ") || line.contains("[TEXTOS] ")) {
                        val t = logTimeRe.find(line)?.let { parseDateTime(it.groupValues[1]) } ?: continue
                        recent.addLast(t to line.substringAfter(" | [", ""))
                        while (recent.isNotEmpty() && t - recent.first().first > 5 * 60_000L) recent.removeFirst()
                    }
                    continue
                }
                val (_, source, stageLabel, n, expr, kind, matched, atText) = m.destructured
                val at = parseDateTime(atText) ?: continue
                val idx = (n.toIntOrNull() ?: continue) - 1
                val text = if (kind.contains("some da tela")) {
                    val alts = expr.split(" ou ").map { norm(it) }.filter { it.isNotEmpty() }
                    recent.lastOrNull { (t, frame) -> t <= at + 999L && at - t <= 60_000L && alts.any { norm(frame).contains(it) } }
                        ?.second?.split(", ")?.firstOrNull { part -> alts.any { norm(part).contains(it) } }?.trim()
                } else matched.takeIf { !it.startsWith("sumiu") }
                val (atKey, viaKey) = when (stageLabel) {
                    "Aceite" -> "acceptedAt" to "acceptedVia"
                    "Embarque" -> "tripStartedAt" to "tripStartedVia"
                    else -> "tripEndedAt" to "tripEndedVia"
                }
                val plain = "marcador ${idx + 1}º"
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (!o.optString("source").equals(source, ignoreCase = true)) continue
                    if (o.isNull(atKey) || kotlin.math.abs(o.optLong(atKey, 0L) - at) > 5_999L) continue
                    val cur = if (o.isNull(viaKey)) "" else o.optString(viaKey, "")
                    val ok = if (viaKey == "tripEndedVia") cur.isBlank() else cur == plain
                    if (!ok) continue
                    val v = RideMarkers.via(idx, text)
                    if (v == cur) continue
                    o.put(viaKey, v)
                    changed += o
                }
            }
            return changed.toList()
        }

        /**
         * Card e campo que o endereço do topo da navegação corrige ([confirmNavAddress]): o destino da corrida iniciada
         * (sem paradas) ou, com [pickupOk], o embarque da aceita ainda sem início — nunca com o destino dela. Null = nada
         * a mudar. Pura, para teste.
         */
        fun navAddressTarget(arr: JSONArray, source: String, address: String, atMs: Long, pickupOk: Boolean): Pair<JSONObject, String>? {
            fun set(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var started: JSONObject? = null
            var acceptedOnly: JSONObject? = null
            // Embarques das corridas aceitas DEPOIS da iniciada (encadeadas): o topo da navegação pode já ser a ida a eles
            val nextPickups = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (set(o, "tripEndedAt") || set(o, "canceledAt")) { if (acceptedOnly == null && started == null) break else continue }
                if (set(o, "tripStartedAt")) { if (started == null && atMs - o.optLong("tripStartedAt") < 3 * 3600_000L) started = o }
                else {
                    if (started == null) o.optString("pickupAddress", "").takeIf { it.isNotBlank() && it != "null" }?.let { nextPickups += it }
                    if (acceptedOnly == null && atMs - o.optLong("acceptedAt", o.optLong("time")) < 3600_000L) acceptedOnly = o
                }
            }
            val (o, k) = when {
                started != null && started.optInt("stopCount", 0) == 0 -> started to "dropoffAddress"
                started == null && acceptedOnly != null && pickupOk -> acceptedOnly to "pickupAddress"
                else -> return null
            }
            // Escrito pelo motorista ou da coordenada mandada ao GPS (exata): nenhuma leitura o troca (21/12)
            if (CardAddress.isProtected(o, k)) return null
            val cur = CardAddress.str(o, k)
            // Mesma rua e número: só troca pelo texto mais completo (o da oferta às vezes vem cortado: "Rua X, 135, Jardim")
            if (CardAddress.sameAddress(source, cur, address)) { if (!CardAddress.moreComplete(source, cur, address, onScreen = true)) return null }
            else if (OfferParser.sameAddress(cur, address)) return null
            fun isOther(other: String) = OfferParser.sameAddress(other, address) || CardAddress.sameAddress(source, other, address)
            if (k == "pickupAddress" && isOther(o.optString("dropoffAddress"))) return null
            // 17/12 (99, R$ 21,36): o destino virou o próprio embarque (06:48) e depois o embarque da corrida seguinte
            // (06:50, "Rua Pérola, 248"); o certo era a Vila Renata. Nenhum dos dois é o destino da corrida em andamento.
            // 20/12 12:35 (99, R$ 9,00): "Rua Armazém, 328" era o embarque e passou, porque o nome tem menos de 10 letras.
            if (k == "dropoffAddress" && (isOther(o.optString("pickupAddress")) || nextPickups.any { isOther(it) })) return null
            return o to k
        }

        // ───────────── Aceite na oferta certa quando a 99 mostra várias solicitações (14/12 14:24) ─────────────

        private val genericAddressWords = setOf(
            "rua", "avenida", "alameda", "travessa", "estrada", "rodovia", "praca", "viaduto", "viela", "passagem",
            "vila", "jardim", "parque", "conjunto", "residencial", "bairro", "centro", "portal", "sala", "andar",
            "bloco", "casa", "loja", "perto", "proximo", "sao", "santa", "santo", "dos", "das", "parada", "paradas")

        // Mesma troca do OCR (l → i, 0 → o) que os endereços recebem em [normAddr]
        private val genericAddressWordsNorm = genericAddressWords.map { it.replace('l', 'i').replace('0', 'o') }.toSet()

        private fun normAddr(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{Mn}+"""), "").replace('l', 'i').replace('0', 'o')

        /** Palavras próprias de um endereço (sem tipo de logradouro nem termos genéricos): nomes com 4+ letras e números com 3+ dígitos. */
        fun addressWords(s: String?): Set<String> {
            if (s.isNullOrBlank() || s == "null") return emptySet()
            return normAddr(s).split(Regex("""[^a-z0-9]+""")).filter { w ->
                w !in genericAddressWordsNorm && (if (w.all { it.isDigit() }) w.length >= 3 else w.length >= 4 && w.any { it.isLetter() })
            }.toSet()
        }

        /**
         * [word] aparece em [hay] (sem espaços) com até 1 erro de leitura em palavras de 5 a 7 letras e 2 a partir de 8 —
         * o OCR da tela de aceite troca letras ("Saloado Flho" = "Salgado Filho"). Números só exatos.
         */
        fun fuzzyContains(hay: String, word: String): Boolean {
            if (word.all { it.isDigit() } || word.length < 5) return hay.contains(word)
            val k = if (word.length >= 8) 2 else 1
            val m = word.length
            var prev = IntArray(m + 1) { it }
            for (c in hay) {
                val cur = IntArray(m + 1)
                cur[0] = 0
                for (i in 1..m) {
                    val cost = if (word[i - 1] == c) 0 else 1
                    cur[i] = minOf(prev[i - 1] + cost, prev[i] + 1, cur[i - 1] + 1)
                }
                if (cur[m] <= k) return true
                prev = cur
            }
            return false
        }

        /**
         * Tela "Corrida aceita" da 99 ainda mostra o card aceito (endereços), mas o valor costuma sair ilegível. Escolhe,
         * entre as ofertas NÃO aceitas lidas nos últimos [windowMs], a que tem mais palavras dos endereços na tela — ao
         * menos 2, e mais que qualquer outra. Ofertas iguais lidas de novo (mesmo valor e endereços) contam como uma: fica a
         * mais recente. null = a tela não decide (vale a regra da última oferta lida). Pura, para teste.
         * 14/12 14:24: a lista "Solicitações (2)" mostrou 7,60 → 20,10 → 10,80, o motorista voltou e aceitou a de 7,60, e o
         * aceite caiu na de 10,80 (a última lida).
         */
        fun screenAcceptCandidate(arr: JSONArray, source: String, texts: List<String>, atMs: Long, windowMs: Long = 180_000L): JSONObject? {
            val hay = normAddr(texts.joinToString(" ")).replace(Regex("""[^a-z0-9]"""), "")
            if (hay.isBlank()) return null
            val scored = LinkedHashMap<String, Pair<JSONObject, Int>>() // chave = valor + endereços (oferta repetida conta uma vez)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("time", 0L)
                if (atMs - t >= windowMs) break
                if (t > atMs || !o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (o.optString("entryType", "offer") != "offer" || o.optBoolean("accepted", false)) continue
                val words = addressWords(o.optString("pickupAddress")) + addressWords(o.optString("dropoffAddress"))
                val score = words.count { fuzzyContains(hay, it) }
                val key = "${"%.2f".format(o.optDouble("price", 0.0))}|${o.optString("pickupAddress")}|${o.optString("dropoffAddress")}"
                if (key !in scored) scored[key] = o to score // o histórico vem do mais novo: fica a leitura mais recente
            }
            val ranked = scored.values.sortedByDescending { it.second }
            val best = ranked.firstOrNull() ?: return null
            val second = ranked.getOrNull(1)?.second ?: 0
            return best.first.takeIf { best.second >= 2 && best.second > second }
        }

        /** O aceite mudou de card: a coordenada que o app mandou ao GPS vai junto ([NavPoints.assign] refaz o resto pelos horários). */
        private fun moveNavPoint(from: JSONObject, to: JSONObject) {
            for (leg in listOf("pickup", "dropoff")) {
                for (f in listOf("Lat", "Lng", "GpsText", "GpsTries")) {
                    if (from.has(leg + f)) { to.put(leg + f, from.get(leg + f)); from.remove(leg + f) }
                }
            }
        }

        private val acceptStageKeys = listOf(
            "acceptedAt", "acceptedAtText", "acceptedVia", "arrivedAt", "arrivedAtText", "arrivedVia",
            "tripStartedAt", "tripStartedAtText", "tripStartedVia", "tripEndedAt", "tripEndedAtText", "tripEndedVia",
            "travelStartAt", "actualDurationMin", "durationDiffMin", "durationArrow")

        /**
         * Passa o aceite (e as etapas já gravadas) do card [from] para [to] e desfaz em [from] — com "acceptEditedAt", para
         * o outro aparelho não devolver o aceite na sincronização.
         */
        fun moveAccept(from: JSONObject, to: JSONObject, now: Long) {
            to.put("accepted", true)
            for (k in acceptStageKeys) if (from.has(k) && !from.isNull(k)) to.put(k, from.get(k))
            to.put("acceptMovedAt", now)
            from.put("accepted", false).put("acceptEditedAt", now)
            for (k in acceptStageKeys) if (from.has(k)) from.put(k, JSONObject.NULL)
        }

        /**
         * Topo da navegação antes do início mostra um embarque diferente do card aceito: se ele é o embarque de OUTRA oferta
         * não aceita lida até 5 min antes do aceite, o aceite foi para o card errado. Retorna (card errado, card certo); a
         * leitura mais recente com esse embarque vence. Pura, para teste.
         */
        fun navPickupSwap(arr: JSONArray, source: String, address: String, atMs: Long, pickupOk: Boolean): Pair<JSONObject, JSONObject>? {
            val (wrong, k) = navAddressTarget(arr, source, address, atMs, pickupOk) ?: return null
            if (k != "pickupAddress") return null
            val acc = wrong.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: return null
            if (atMs - acc > 30 * 60_000L) return null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o === wrong) continue
                val t = o.optLong("time", 0L)
                if (t > acc) continue
                if (acc - t > 5 * 60_000L) break
                if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (o.optString("entryType", "offer") != "offer" || o.optBoolean("accepted", false)) continue
                if (OfferParser.sameAddress(o.optString("pickupAddress"), address)) return wrong to o
            }
            return null
        }

        /**
         * "Valor da última corrida" do painel da 99 ([OfferParser.lastRideValue99]): o card da corrida concluída por
         * último (fim há até 15 min), se o valor difere do card. O painel demora a atualizar: valor igual ao de uma corrida
         * anterior (até 2 h) é dela (15/12 12:07: R$ 10,62 ainda da corrida das 11:38) e fica para a próxima leitura. Card editado
         * pelo motorista, já acertado pelo painel ou com isenção da Taxa99 fica como está. Pura, para teste.
         */
        fun lastRideValueTargetIn(arr: JSONArray, value: Double, atMs: Long): JSONObject? {
            fun set(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            val ended = (0 until arr.length()).map { arr.getJSONObject(it) }.filter {
                it.optString("source", "").equals("99", ignoreCase = true) && liveAccepted(it) &&
                    it.optString("entryType", "offer") != "bonus" && set(it, "tripEndedAt") && !set(it, "canceledAt") &&
                    it.optLong("tripEndedAt") <= atMs
            }.sortedByDescending { it.optLong("tripEndedAt") }
            val o = ended.firstOrNull() ?: return null
            if (atMs - o.optLong("tripEndedAt") > 15 * 60_000L) return null
            if (o.has("panelValue") || o.optBoolean("edited", false) || o.optDouble("feeExemption", 0.0) > 0.0) return null
            if (kotlin.math.abs(o.optDouble("price", 0.0) - value) < 0.01) return null
            // Painel ainda com o valor de uma corrida anterior (até 2 h antes): espera a próxima leitura
            val endAt = o.optLong("tripEndedAt")
            if (ended.drop(1).any { endAt - it.optLong("tripEndedAt") <= 2 * 3600_000L &&
                    kotlin.math.abs(it.optDouble("price", 0.0) - value) < 0.01 }) return null
            return o
        }

        /**
         * Correção autorizada de 15/12 (total da 99 no app R$ 237,64): R$ 29,20 das 11:17 interrompida e ajustada pela 99
         * para R$ 11,62 ("Valor da última corrida" no painel às 11:38); R$ 10,80 das 10:59 paga R$ 8,00 ("Seus ganhos" na
         * tela final); e o card das 12:05:26, criado pelo fim visto depois de a corrida das 11:48 já ter sido concluída
         * (duplicado), sai. Retorna (cards alterados, times a excluir). Pura, para teste.
         */
        fun applyFix1512(arr: JSONArray): Pair<List<JSONObject>, List<Long>> {
            fun card(t: Long) = (0 until arr.length()).map { arr.getJSONObject(it) }
                .firstOrNull { it.optLong("time") == t && it.optString("source") == "99" }
            val changed = ArrayList<JSONObject>()
            card(1797344251427L)?.takeIf { kotlin.math.abs(it.optDouble("price", 0.0) - 29.2) < 0.005 && !it.has("listedPrice") }?.let { o ->
                setAdjustedPrice(o, 29.2, 11.62)
                o.put("finalValue", 11.62).put("edited", true)
                if (o.optString("note", "").isBlank() || o.isNull("note")) o.put("note", "Corrida interrompida: a 99 ajustou o valor para R\$ 11,62")
                changed += o
            }
            card(1797343165218L)?.takeIf { kotlin.math.abs(it.optDouble("price", 0.0) - 10.8) < 0.005 && kotlin.math.abs(it.optDouble("finalValue", 0.0) - 8.0) < 0.005 }?.let { o ->
                setAdjustedPrice(o, 10.8, 8.0)
                o.put("edited", true)
                changed += o
            }
            val gone = listOfNotNull(card(1797347126564L)?.takeIf {
                it.optString("note", "").startsWith("Corrida sem oferta lida") && kotlin.math.abs(it.optDouble("price", 0.0) - 10.6) < 0.005
            }?.optLong("time"))
            return changed to gone
        }

        private val arriveByRe = Regex("""che[gq]u?e\s+antes\s+de\s+(\d{1,2})\s*[:h.]\s*(\d{2})""", RegexOption.IGNORE_CASE)

        /** Horário do aviso "Chegue antes de 10:34" (embarque da corrida aceita) como "HH:MM", ou null. */
        fun arriveBy(text: String): String? = arriveByRe.find(text)?.let { "%02d:%s".format(it.groupValues[1].toInt(), it.groupValues[2]) }

        /**
         * O aviso "Chegue antes de HH:MM" na tela agora já tinha sido visto ANTES da oferta lida por último (até 30 min): é o
         * embarque da corrida aceita em andamento, não o aceite da oferta nova (15/12 10:30: "Chegue antes de 10:34", da
         * corrida de R$ 10,90 aceita às 10:24, marcou aceita a oferta de R$ 14,80 lida às 10:29:58). [seen] = (horário,
         * 1ª vez visto). Pura, para teste.
         */
        fun staleArriveBanner(seen: Pair<String, Long>?, arrive: String?, offerTime: Long, now: Long): Boolean =
            arrive != null && seen != null && seen.first == arrive && offerTime > 0L && seen.second < offerTime &&
                now - seen.second <= 30 * 60_000L

        /**
         * A 99 voltou a "Buscando" (sem oferta na tela) pelo menos 10 s antes do aceite e depois da última oferta lida: ela
         * foi dispensada, e o aceite é de outra, não lida. No aceite certo o "Buscando" aparece no máximo 1 s antes (é a
         * transição da 99); 15/12 06:22 voltou 37 s antes e o aceite caiu na de R$ 20,70 (a aceita, de R$ 9,00, não foi
         * lida). Pura, para teste.
         */
        fun offerDismissed99(offerTime: Long, buscandoAt: Long, now: Long): Boolean =
            offerTime > 0L && buscandoAt > offerTime + 3_000L && now - buscandoAt >= 10_000L

        /**
         * Correção autorizada de 15/12 (2ª): a oferta de R$ 14,80 das 10:29:58 foi marcada aceita pelo aviso "Chegue antes de
         * 10:34", que era da corrida de R$ 10,90 já aceita; ela nunca começou. O aceite sai, como no toque longo do
         * motorista ("acceptEditedAt": a sincronização não devolve). Card com etapa gravada ou aceite já editado fica como
         * está. Retorna o card alterado. Pura, para teste.
         */
        fun applyFix1512b(arr: JSONArray, now: Long): JSONObject? {
            val o = (0 until arr.length()).map { arr.getJSONObject(it) }
                .firstOrNull { it.optLong("time") == 1797341398757L && it.optString("source") == "99" } ?: return null
            if (!o.optBoolean("accepted", false) || kotlin.math.abs(o.optDouble("price", 0.0) - 14.8) >= 0.005) return null
            if (o.optLong("acceptEditedAt", 0L) > 0L) return null
            if (listOf("arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt").any { o.has(it) && !o.isNull(it) && o.optLong(it, 0L) > 0L }) return null
            o.put("accepted", false)
            for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) o.put(k, JSONObject.NULL).put(k + "Text", JSONObject.NULL)
            o.put("acceptedVia", JSONObject.NULL).put("arrivedVia", JSONObject.NULL).put("tripStartedVia", JSONObject.NULL)
            o.put("acceptEditedAt", now)
            return o
        }

        /**
         * Correção autorizada de 14/12 (3ª): o aceite da 99 de R$ 7,60 (oferta das 14:24:06) caiu na de R$ 10,80 (14:24:37),
         * que o motorista editou para 7,60. Passa aceite, início, fim e valor final (R$ 8,50) para o card certo e devolve o
         * das 14:24:37 à oferta de R$ 10,80 não aceita (dados da mesma oferta lida às 14:23:03). Pura, para teste.
         */
        fun applyFix1412c(arr: JSONArray, now: Long): List<String> {
            fun card(t: Long) = (0 until arr.length()).map { arr.getJSONObject(it) }
                .firstOrNull { it.optLong("time") == t && it.optString("source") == "99" }
            val wrong = card(1797269077782L) ?: return emptyList()
            val right = card(1797269046891L) ?: return emptyList()
            if (!wrong.optBoolean("accepted") || wrong.optLong("acceptedAt") != 1797269093031L || right.optBoolean("accepted")) return emptyList()
            val src = card(1797268983215L) // R$ 10,80 lida às 14:23:03, mesma oferta
            moveAccept(wrong, right, now)
            right.put("acceptedVia", "editado")
            val total = right.optInt("totalMin", 0)
            val elapsed = right.optInt("actualDurationMin", 0)
            if (total > 0 && elapsed > 0) {
                right.put("durationDiffMin", elapsed - total)
                    .put("durationArrow", when { elapsed < total -> "UP"; elapsed > total -> "DOWN"; else -> "EQUAL" })
            }
            if (wrong.has("finalValue")) right.put("finalValue", wrong.optDouble("finalValue"))
            right.put("pickupAddressConfirmed", "navegação").put("dropoffAddressConfirmed", "navegação").put("edited", true)
            right.put("note", "Aceite corrigido: a 99 mostrava 2 solicitações e o aceite tinha caído na de R\$ 10,80, lida por último")
            // Card errado volta a ser a oferta de R$ 10,80
            if (src != null) {
                for (k in listOf("price", "pickupKm", "pickupMin", "tripKm", "tripMin", "totalKm", "totalMin", "rating", "dyn",
                        "passengerTrips", "passengerTripsPlus", "perKm", "perHour", "score", "verdict", "overallStatus", "kmStatus",
                        "hourStatus", "ratingStatus", "badReason", "pickupAddress", "dropoffAddress", "stopAddresses", "stopCount",
                        "costPerKm", "operatingCost", "pickupBairroCorreios", "pickupBairroDiffers", "dropoffBairroCorreios",
                        "dropoffBairroDiffers")) {
                    if (src.has(k)) wrong.put(k, src.get(k)) else wrong.remove(k)
                }
            } else wrong.put("price", 10.8)
            for (k in listOf("finalValue", "listedPrice", "pickupAddressConfirmed", "dropoffAddressConfirmed", "edited")) wrong.remove(k)
            wrong.put("note", "Oferta não aceita: o aceite das 14:24:53 era da de R\$ 7,60 (14:24:06)")
            return listOf("aceite, início, fim e valor final (R\$ 8,50) no card de R\$ 7,60 das 14:24:06",
                "card das 14:24:37 de volta à oferta de R\$ 10,80, não aceita")
        }

        /**
         * inDrive: a tela da corrida de fato (com "Cancelar viagem") confirmou o card [confirmedTime]. As contrapropostas
         * aceitas ANTES dele (até 3 h), ainda sem chegada/embarque/fim/cancelamento, não vieram: ficam marcadas com
         * "bidNotTakenAt" (08/12 12:07: o embarque da corrida de R$ 11 caiu na contraproposta de R$ 13). Pura, para teste.
         */
        fun markBidsNotTakenIn(arr: JSONArray, source: String, confirmedTime: Long, atMs: Long): List<Long> {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            var confirmedAcc = 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optLong("time") == confirmedTime) { confirmedAcc = t(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time"); break }
            }
            if (confirmedAcc <= 0L) return emptyList()
            val out = mutableListOf<Long>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optLong("time") == confirmedTime || !liveAccepted(o)) continue
                if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") != "offer") continue
                val acc = t(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time")
                if (acc >= confirmedAcc || confirmedAcc - acc > 3 * 3600_000L) continue
                if (listOf("arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt").any { t(o, it) > 0L }) continue
                o.put("bidNotTakenAt", atMs)
                out += o.optLong("time")
            }
            return out
        }

        /**
         * Corrida desta plataforma JÁ com embarque e sem fim (até 3 h) com o mesmo embarque [pickup] (sem endereço: a
         * mais recente): a tela "Cancelar viagem" da inDrive continua durante a viagem e não é um novo aceite. Pura.
         */
        fun startedSameIn(arr: JSONArray, source: String, pickup: String?, atMs: Long): Long? {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                val st = t(o, "tripStartedAt")
                if (st <= 0L || t(o, "tripEndedAt") > 0L || t(o, "canceledAt") > 0L || atMs - st > 3 * 3600_000L) continue
                if (pickup.isNullOrBlank()) return o.optLong("time")
                val p = o.optString("pickupAddress", "").takeIf { it.isNotBlank() && it != "null" } ?: return o.optLong("time")
                if (OfferParser.sameAddress(p, pickup)) return o.optLong("time")
            }
            return null
        }

        fun findActiveAcceptedIn(arr: JSONArray, source: String, pickup: String?, dropoff: String?, price: Double?, atMs: Long): Long? {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            fun str(o: JSONObject, k: String) = o.optString(k, "").takeIf { it.isNotBlank() && it != "null" }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                val acc = t(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time", 0L)
                if (atMs - acc > 3 * 3600_000L || acc > atMs + 60_000L) continue
                if (t(o, "tripEndedAt") > 0L || t(o, "canceledAt") > 0L) continue
                // Só antes do início: é aí que a tela de aceite reaparece. Corrida já iniciada nunca absorve um aceite
                // (se o fim dela se perdeu, a próxima corrida com o mesmo embarque continua sendo uma corrida nova)
                if (t(o, "tripStartedAt") > 0L) continue
                if (!pickup.isNullOrBlank()) {
                    val p = str(o, "pickupAddress") ?: continue
                    if (!OfferParser.sameAddress(p, pickup)) continue
                    val d = str(o, "dropoffAddress")
                    if (!dropoff.isNullOrBlank() && d != null && !OfferParser.sameAddress(d, dropoff)) continue
                    return o.optLong("time")
                }
                if (price != null && price > 0.0 && kotlin.math.abs(o.optDouble("price", 0.0) - price) < 0.01) return o.optLong("time")
            }
            return null
        }

        /** Corrida a encerrar numa tela de fim (ver [markTripEnded]). Pura, para teste. */
        fun pickTripToEnd(arr: JSONArray, source: String, atMs: Long, onlyStarted: Boolean = false): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            fun candidate(o: JSONObject) = o.optString("source", "").equals(source, ignoreCase = true) &&
                liveAccepted(o) && o.optString("entryType", "offer") != "bonus"
            // 1º: a corrida EM ANDAMENTO (iniciada, sem fim, não cancelada; início nas últimas 6h), mais recente.
            // Corrida encadeada da Uber: a aceita mais recente ainda nem começou — a avaliação é da que está rodando
            // (16/11 15:42: o fim da R$ 11,05 caiu na R$ 6,03 recém-aceita).
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!candidate(o)) continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt") || !done(o, "tripStartedAt")) continue
                if (atMs - o.optLong("tripStartedAt") <= 6 * 3600_000L) return o
            }
            if (onlyStarted) return null // toque em "Encerrar": só vale para corrida já iniciada
            // 20/12: logo depois de um fim, a tela de avaliação ou de pagamento ainda é da corrida que terminou — não
            // conclui a encadeada que nem começou (99: a R$ 16,20 terminou 13:52:56 e o "Avaliar como anônimo" das
            // 13:55:57 concluiu a R$ 16,10, que só foi embarcar às 14:01)
            if (endedJustBefore(arr, source, atMs)) return null
            // 2º: sem nenhuma iniciada (início não detectado), só a corrida comum aceita MAIS RECENTE — se ela já
            // terminou ou foi cancelada, nada (antes descia para aceites antigos: R$ 100, 16/11 10:00:20); e só
            // com aceite de até 2h.
            // Entre as aceitas ativas (até a primeira já encerrada/cancelada), a que CHEGOU ao embarque vem antes
            // da recém-aceita: corrida encadeada da Uber (22/11 14:16, o fim da R$ 66,31 — chegada 13:20, início
            // não visto — caiu na R$ 8,07 aceita 8 min antes).
            var newest: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!candidate(o) || o.optBoolean("reservation", false)) continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt")) break
                val acceptedAt = if (done(o, "acceptedAt")) o.optLong("acceptedAt") else o.optLong("time", 0L)
                if (atMs - acceptedAt > 2 * 3600_000L) break
                if (newest == null) newest = o
                if (done(o, "arrivedAt")) return o
            }
            return newest
        }

        /** Quanto tempo depois do fim de uma corrida as telas dela (avaliação, pagamento) ainda aparecem. */
        const val AFTER_END_SCREENS_MS = 5 * 60_000L

        private fun endedJustBefore(arr: JSONArray, source: String, atMs: Long): Boolean = (0 until arr.length()).any { i ->
            val o = arr.getJSONObject(i)
            o.optString("source", "").equals(source, ignoreCase = true) && liveAccepted(o) &&
                o.optString("entryType", "offer") != "bonus" && !o.isNull("tripEndedAt") &&
                atMs - o.optLong("tripEndedAt", 0L) in 0..AFTER_END_SCREENS_MS
        }

        /**
         * Uber (17/12, P1): "Destino de <nome>" só existe com a viagem começada. Retorna (corrida a iniciar, corrida aberta a
         * fechar) ou null. Alvo: a aceita mais recente da Uber, ainda sem início, fim ou cancelamento, aceita há até 2 h e
         * do mesmo passageiro (ou sem nome no card). Uma corrida mais antiga iniciada e aberta faz a tela ser DELA — salvo
         * quando os nomes provam o contrário (alvo com o nome da tela e a aberta com outro nome): aí a aberta acabou e é
         * devolvida para fechar. 17/12 15:30 (Milene, R$ 7,12 em dinheiro): o toque em "Iniciar UberX" não foi lido (a
         * fila estava no OCR do inDrive) e o "Coletar pagamento" das 15:40 não achou corrida iniciada para encerrar.
         * Pura, para teste.
         */
        fun uberDestStart(arr: JSONArray, name: String, atMs: Long): Pair<JSONObject, JSONObject?>? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            if (name.isBlank()) return null
            var target: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals("Uber", ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                val closed = done(o, "tripEndedAt") || done(o, "canceledAt")
                if (target == null) {
                    // A aceita mais recente decide: já iniciada, encerrada ou cancelada → nada a iniciar
                    if (closed || done(o, "tripStartedAt")) return null
                    val acc = if (done(o, "acceptedAt")) o.optLong("acceptedAt") else o.optLong("time", 0L)
                    if (atMs - acc > 2 * 3600_000L || acc > atMs + 60_000L) return null
                    val p = passengerNameOf(o)
                    if (p != null && !samePassenger(p, name)) return null
                    target = o
                    continue
                }
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (done(o, "tripStartedAt") && !closed && atMs - o.optLong("tripStartedAt") <= 3 * 3600_000L) {
                    val openName = passengerNameOf(o)
                    val proven = passengerNameOf(target) != null && openName != null && !samePassenger(openName, name)
                    return if (proven) target to o else null
                }
            }
            return target?.let { it to null }
        }

        /**
         * inDrive (17/12, P3): contrapropostas que o passageiro não pegou. O card aceito pela tela "Oferecendo sua tarifa"
         * ("bidAt") e que a tela da corrida ("Cancelar viagem", "rideScreenAt") nunca confirmou, sem chegada, embarque,
         * fim nem cancelamento, fica com "bidNotTakenAt" quando: uma oferta NOVA do inDrive (outro embarque) é lida 1 min
         * ou mais depois do lance ([newOfferAt], [newOfferPickup]) — o motorista voltou à lista; ou 30 min se passaram sem
         * a tela da corrida (marca no fim desse prazo). 17/12 10:20 (R$ 48, Gabriela): o lance ficou como "aceita sem
         * início" o dia todo; ofertas novas foram lidas às 10:23 e 10:26. Retorna os cards marcados. Pura, para teste.
         */
        fun expireBidsIn(arr: JSONArray, atMs: Long, newOfferAt: Long? = null, newOfferPickup: String? = null): List<Long> {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            val out = mutableListOf<Long>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals("inDrive", ignoreCase = true) || !liveAccepted(o)) continue
                val bidAt = t(o, "bidAt")
                if (bidAt <= 0L || t(o, "rideScreenAt") > 0L || atMs - bidAt > 6 * 3600_000L) continue
                if (listOf("arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt").any { t(o, it) > 0L }) continue
                val pickup = o.optString("pickupAddress", "").takeIf { it.isNotBlank() && it != "null" }
                val otherOffer = newOfferAt != null && newOfferAt - bidAt >= 60_000L &&
                    (newOfferPickup.isNullOrBlank() || pickup == null || !OfferParser.sameAddress(pickup, newOfferPickup))
                val at = when {
                    otherOffer -> newOfferAt!!
                    atMs - bidAt >= BID_TIMEOUT_MS -> bidAt + BID_TIMEOUT_MS
                    else -> continue
                }
                o.put("bidNotTakenAt", at).put("bidNotTakenVia", if (otherOffer) "nova oferta lida" else "sem a tela da corrida em 30 min")
                out += o.optLong("time")
            }
            return out
        }

        /** Prazo para a tela da corrida confirmar um lance do inDrive ([expireBidsIn]). */
        const val BID_TIMEOUT_MS = 30 * 60_000L

        /** Algum lance do inDrive ainda espera a tela da corrida ([expireBidsIn])? Pura, para teste. */
        fun hasPendingBidIn(arr: JSONArray, atMs: Long): Boolean {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals("inDrive", ignoreCase = true) || !liveAccepted(o)) continue
                val bidAt = t(o, "bidAt")
                if (bidAt <= 0L || t(o, "rideScreenAt") > 0L || atMs - bidAt > 6 * 3600_000L) continue
                if (listOf("arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt").any { t(o, it) > 0L }) continue
                return true
            }
            return false
        }

        /**
         * "Chegue antes de HH:MM" em milissegundos: o horário mais próximo de [now] (antes da meia-noite, depois dela).
         * Pura, para teste.
         */
        fun arriveByMs(hhmm: String, now: Long): Long? {
            val m = Regex("""^(\d{1,2}):(\d{2})$""").find(hhmm.trim()) ?: return null
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toInt()
            if (h > 23 || min > 59) return null
            val c = java.util.Calendar.getInstance().apply {
                timeInMillis = now
                set(java.util.Calendar.HOUR_OF_DAY, h); set(java.util.Calendar.MINUTE, min)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
            }
            var t = c.timeInMillis
            if (t - now > 12 * 3600_000L) t -= 24 * 3600_000L
            if (now - t > 12 * 3600_000L) t += 24 * 3600_000L
            return t
        }

        /**
         * 99 (17/12, P4): o aviso "Chegue antes de HH:MM" é da ida a um EMBARQUE. Com uma corrida iniciada e ainda aberta
         * (início há 3 min ou mais, até 3 h) e o horário do aviso [arriveMs] 5 min ou mais depois do início dela, o aviso
         * é da corrida SEGUINTE: a aberta acabou. O aviso já visto antes do início dela ([firstSeenAt]) é o dela mesma (início
         * marcado cedo demais) e não encerra nada. Retorna a corrida a encerrar. 17/12 06:12 (R$ 21,36): o fim só veio às
         * 06:54, no início da corrida seguinte, com o "Chegue antes de 07:00" dela na tela desde 06:50:49. Pura, para teste.
         */
        fun endedByNextRide99(arr: JSONArray, atMs: Long, arriveMs: Long?, firstSeenAt: Long = atMs): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            if (arriveMs == null) return null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals("99", ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (!done(o, "tripStartedAt") || done(o, "tripEndedAt") || done(o, "canceledAt")) continue
                val started = o.optLong("tripStartedAt")
                if (atMs - started < 3 * 60_000L || atMs - started > 3 * 3600_000L) return null
                return if (arriveMs - started >= 5 * 60_000L && firstSeenAt - started >= 60_000L) o else null
            }
            return null
        }

        /**
         * Corrida PAGA pelo aumento dos ganhos do dia ([delta]): a aceita (até 3 h), não cancelada, com o mesmo valor.
         * Prefere a ainda sem fim. Sem aceita com o valor, a oferta TOCADA ("Aceitar"/"Tenho interesse") com o mesmo valor
         * cuja confirmação pela Uber não foi vista (06/12 11:44, +R$ 26,08 da corrida pega por "Tenho interesse"). Sem
         * nenhuma das duas, a corrida aceita SEM VALOR (oferta não lida, 09/12 06:49) já em viagem ou recém-encerrada e
         * ainda não paga: o aumento é o valor dela ([isUnpricedPaidCandidate]). Pura, para teste.
         */
        fun pickByEarningsDelta(arr: JSONArray, source: String, delta: Double, atMs: Long): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var endedMatch: JSONObject? = null
            var tappedMatch: JSONObject? = null
            var unpriced: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (done(o, "canceledAt")) continue
                if (unpriced == null && isUnpricedPaidCandidate(o, atMs)) { unpriced = o; continue }
                if (kotlin.math.abs(o.optDouble("price", 0.0) - delta) > 0.02) continue
                if (!o.optBoolean("accepted", false)) {
                    if (tappedMatch == null && done(o, "tapAt") && o.optString("entryType", "offer") != "bonus") tappedMatch = o
                    continue
                }
                if (!done(o, "tripEndedAt")) return o
                if (endedMatch == null) endedMatch = o
            }
            return endedMatch ?: tappedMatch ?: unpriced
        }

        /**
         * Corrida aceita sem valor (oferta não lida) que os ganhos do dia podem pagar: em viagem (início há até 3 h) ou
         * encerrada há até 30 min, ainda não paga. Só aceita — sem início — fica de fora: o aumento não é dela. Pura.
         */
        fun isUnpricedPaidCandidate(o: JSONObject, atMs: Long): Boolean {
            fun at(k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            if (o.optDouble("price", 0.0) > 0.0 || !liveAccepted(o) || o.optString("entryType", "offer") == "bonus") return false
            if (at("paidConfirmedAt") > 0L || at("canceledAt") > 0L) return false
            val ended = at("tripEndedAt")
            if (ended > 0L) return atMs - ended in -60_000L..30 * 60_000L
            val started = at("tripStartedAt")
            return started > 0L && atMs - started in 0L..3 * 3600_000L
        }

        /** Exclusão em lote: (histórico sem os cards de [times], "time" dos que saíram). Ordem preservada. Pura, para teste. */
        fun withoutTimes(arr: JSONArray, times: Collection<Long>): Pair<JSONArray, List<Long>> {
            val wanted = times.toHashSet()
            val out = JSONArray()
            val gone = ArrayList<Long>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optLong("time", 0L)
                if (t in wanted) gone.add(t) else out.put(o)
            }
            return out to gone
        }

        /**
         * Oferta lida LOGO DEPOIS de um toque em "Aceitar" sem oferta lida: o card ainda estava na tela e a leitura chegou
         * atrasada — é a tocada. A mais recente da plataforma, não aceita, lida entre 3 s antes e
         * [UberTapTracker.UNREAD_LATE_READ_MS] depois do toque (com o valor da tela, se houver). Pura, para teste.
         */
        fun findOfferReadAfterTap(arr: JSONArray, source: String, tapAt: Long, screenPrice: Double? = null): JSONObject? {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("time", 0L)
                if (t > tapAt + UberTapTracker.UNREAD_LATE_READ_MS) continue
                if (t < tapAt - 3_000L) break
                if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (o.optString("entryType", "offer") == "bonus" || o.optBoolean("accepted", false)) continue
                if (o.optDouble("price", 0.0) <= 0.0) continue
                if (screenPrice != null && kotlin.math.abs(o.optDouble("price", 0.0) - screenPrice) >= 0.15) continue
                return o
            }
            return null
        }

        /**
         * Trecho "N min | D km" logo antes de [label] ("Encontro com <nome>" = ida ao embarque; "Destino de <nome>" =
         * viagem) na tela da Uber. Retorna (km, min) ou null. "375 m" vira 0,375 km; "1 h e 5 min" vira 65 min. Pura.
         */
        fun uberLegBefore(texts: List<String>, label: Regex): Pair<Double, Int>? {
            val t = texts.map { it.trim() }
            val i = t.indexOfFirst { label.containsMatchIn(it) }
            if (i < 1) return null
            var km: Double? = null
            var min: Int? = null
            for (s in t.subList(maxOf(0, i - 3), i).asReversed()) {
                if (km == null) {
                    Regex("""^(\d+(?:[.,]\d+)?)\s*(km|m)$""", RegexOption.IGNORE_CASE).find(s)?.let { m ->
                        val v = m.groupValues[1].replace(',', '.').toDoubleOrNull()
                        if (v != null) km = if (m.groupValues[2].equals("m", true)) v / 1000.0 else v
                    }
                    if (km != null) continue
                }
                if (min == null) {
                    Regex("""^(?:(\d+)\s*h(?:\s*e)?\s*)?(?:(\d+)\s*min)?$""", RegexOption.IGNORE_CASE).find(s)?.let { m ->
                        val h = m.groupValues[1].toIntOrNull() ?: 0
                        val mm = m.groupValues[2].toIntOrNull() ?: 0
                        if (m.groupValues[1].isNotEmpty() || m.groupValues[2].isNotEmpty()) min = h * 60 + mm
                    }
                }
            }
            val k = km ?: return null
            val m = min ?: return null
            return k to m
        }

        /**
         * Pura, para teste. Só a aceita mais recente de cada estado conta (uma antiga sem fim não prende as seguintes).
         * [excludeAcceptedAt]: a aceita nesse instante não conta (o card que o próprio toque da Uber marcou como aceito).
         */
        fun openTrips(arr: JSONArray, source: String, atMs: Long, excludeAcceptedAt: Long = 0L): OpenTrips {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var toPickup = false
            var onTrip = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (excludeAcceptedAt > 0L && o.optLong("acceptedAt", 0L) == excludeAcceptedAt) continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (done(o, "tripEndedAt") || done(o, "canceledAt")) break
                if (done(o, "tripStartedAt")) {
                    if (atMs - o.optLong("tripStartedAt") <= 3 * 3600_000L) onTrip = true
                    break
                }
                val acceptedAt = if (done(o, "acceptedAt")) o.optLong("acceptedAt") else o.optLong("time", 0L)
                if (atMs - acceptedAt <= 45 * 60_000L) toPickup = true
            }
            return OpenTrips(toPickup, onTrip)
        }

        /**
         * Oferta TOCADA às [tapAt] ("Aceitar"/"Tenho interesse"): a mais recente da plataforma com o valor [price], lida até
         * 2 min antes do toque (ou 5 s depois, gravação concorrente). Pura, para teste.
         */
        fun findTappedOffer(arr: JSONArray, source: String, price: Double, tapAt: Long): JSONObject? {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("time", 0L)
                if (t > tapAt + 5_000L) continue
                if (t < tapAt - 120_000L) break
                if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
                if (o.optString("entryType", "offer") == "bonus") continue
                if (kotlin.math.abs(o.optDouble("price", 0.0) - price) < 0.15) return o
            }
            return null
        }

        /** Mesmo passageiro? "Dougl" e "Douglas" (PIN lido em partes) contam como o mesmo. */
        fun samePassenger(a: String?, b: String?): Boolean {
            if (a.isNullOrBlank() || b.isNullOrBlank()) return false
            val x = a.trim().lowercase(); val y = b.trim().lowercase()
            return x.startsWith(y) || y.startsWith(x)
        }

        /**
         * Qual corrida um INÍCIO marca. Pura, para teste. Retorna (alvo, corridaAbertaAFechar):
         * - Já existe corrida INICIADA e aberta (sem fim/cancelamento, início há até 3 h): um sinal FRACO (tela de
         *   corrida em andamento) é dessa corrida → nada a iniciar (22/11, 99 11:48/12:12/16:18/17:28: a tela da
         *   corrida atual marcava início na encadeada recém-aceita e a avaliação encerrava a corrida errada). Um
         *   sinal FORTE de OUTRO passageiro (PIN com outro nome, toque em "Iniciar" da Uber) prova que a aberta
         *   terminou: ela é devolvida para fechar.
         * - Alvo: a aceita mais recente ainda não iniciada (até a primeira iniciada/encerrada/cancelada).
         */
        /** Só a aceita mais recente decide (uma aceita antiga que não aconteceu não bloqueia as seguintes). Pura, para teste. */
        fun hasActiveAcceptedTrip(arr: JSONArray, source: String, atMs: Long): Boolean {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt")) return false
                if (done(o, "tripStartedAt")) return atMs - o.optLong("tripStartedAt") <= 3 * 3600_000L
                val acceptedAt = if (done(o, "acceptedAt")) o.optLong("acceptedAt") else o.optLong("time", 0L)
                return atMs - acceptedAt <= 45 * 60_000L
            }
            return false
        }

        /** Há corrida desta plataforma iniciada e ainda sem fim/cancelamento (nas últimas 3 h)? */
        fun hasOpenStartedTrip(arr: JSONArray, source: String, atMs: Long): Boolean {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false)) continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (done(o, "tripStartedAt") && !done(o, "tripEndedAt") && !done(o, "canceledAt") &&
                    atMs - o.optLong("tripStartedAt") <= 3 * 3600_000L) return true
            }
            return false
        }

        /**
         * Corrida iniciada em [startAt] por botão que sumiu, mas o botão de início voltou à tela: o início era falso
         * (10/12 06:40 Uber: toque no nome da passageira abriu o chat e o "Iniciar Priority" sumiu). Só se ainda não
         * terminou e nenhuma corrida da plataforma foi aceita depois dela. Pura, para teste.
         */
        fun falseStartIn(arr: JSONArray, source: String, startAt: Long): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var newerAccepted = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !o.optBoolean("accepted", false)) continue
                if (done(o, "tripStartedAt") && o.optLong("tripStartedAt") == startAt) {
                    if (newerAccepted || done(o, "tripEndedAt") || done(o, "canceledAt")) return null
                    return o
                }
                newerAccepted = true // histórico do mais novo ao mais antigo: esta foi aceita depois da procurada
            }
            return null
        }

        /**
         * A oferta lida em [offerAt] é a da corrida ACEITA (card da mesma hora, aceito depois da leitura e não encerrado)?
         * Então um aviso de cancelamento logo depois é dela, não de outro pedido da lista. Pura, para teste.
         */
        fun acceptedFromOfferIn(arr: JSONArray, source: String, offerAt: Long): Boolean {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !o.optBoolean("accepted", false)) continue
                if (kotlin.math.abs(o.optLong("time", 0L) - offerAt) > 15_000L) continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt")) continue
                if (o.optLong("acceptedAt", 0L) >= offerAt - 1_000L) return true
            }
            return false
        }

        /** Corrida desta plataforma encerrada há até [windowMs] antes de [atMs] (fim falso a desfazer). Pura, para teste. */
        fun falseEndIn(arr: JSONArray, source: String, atMs: Long, windowMs: Long = 20_000L): JSONObject? {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !o.optBoolean("accepted", false)) continue
                if (!o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L) continue
                val end = if (o.isNull("tripEndedAt")) 0L else o.optLong("tripEndedAt", 0L)
                if (end > 0L && atMs - end in 0L..windowMs) return o
            }
            return null
        }

        /**
         * Aviso de cancelamento SEM AUTOR ("ok, corrida cancelada" da 99, "pedido cancelado" da inDrive) só vale para a
         * corrida aceita há até 3 min: é o passageiro desistindo logo após o aceite. Depois disso, é aviso de PEDIDO novo
         * (11/12 08:43 e 08:54: a 99 cancelou as corridas aceitas às 08:30 e 08:44, ambas concluídas). Cancelamento de
         * verdade vem com autor: "você cancelou a corrida", "passageiro cancelou".
         */
        const val GENERIC_CANCEL_MAX_MS = 3 * 60_000L

        /**
         * Há quanto tempo foi aceita a corrida que um aviso de cancelamento SEM AUTOR em [atMs] cancelaria (a aceita
         * mais recente da plataforma, até 3h, sem início, fim nem cancelamento)? null = nenhuma. Pura, para teste.
         */
        fun genericCancelTargetAge(arr: JSONArray, source: String, atMs: Long): Long? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                val limit = if (o.optBoolean("reservation", false)) 14 * 24 * 3600_000L else 3 * 3600_000L
                if (atMs - o.optLong("time", 0L) > limit) continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt") || done(o, "tripStartedAt")) return null
                val acceptedAt = o.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: o.optLong("time", 0L)
                return atMs - acceptedAt
            }
            return null
        }

        /**
         * Alguma corrida da plataforma foi aceita DEPOIS de [atMs] (aceites das últimas 3 h)? O botão "Iniciar corrida"
         * da 99 visto pela última vez em [atMs] era então da corrida anterior (cancelada na espera do embarque), não da
         * nova. Pura, para teste.
         */
        fun acceptedAfterIn(arr: JSONArray, source: String, atMs: Long): Boolean {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                val acceptedAt = o.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: o.optLong("time", 0L)
                if (acceptedAt > atMs && acceptedAt - atMs <= 3 * 3600_000L) return true
            }
            return false
        }

        /**
         * Card do ajuste "Ganhos aumentados | Estimado" ([OfferParser.adjustedEarnings99]): a ÚLTIMA corrida encerrada
         * da plataforma (o painel fica na tela inicial da 99 até a próxima), se o valor original dela é o estimado — ou,
         * sem valor lido, se encerrou há até 10 min. Ajuste já gravado (finalValue igual) não volta: não desfaz edição
         * do motorista. Pura, para teste.
         */
        fun adjustedPriceTargetIn(arr: JSONArray, source: String, estimate: Double, final: Double, atMs: Long): JSONObject? {
            var last: JSONObject? = null
            var lastEnd = 0L
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optString("entryType", "offer") == "bonus") continue
                if (!o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L) continue
                val end = if (o.isNull("tripEndedAt")) 0L else o.optLong("tripEndedAt", 0L)
                if (end <= 0L || end > atMs + 60_000L || atMs - end > 12 * 3600_000L) continue
                if (end > lastEnd) { last = o; lastEnd = end }
            }
            val o = last ?: return null
            if (kotlin.math.abs(o.optDouble("finalValue", Double.NaN) - final) < 0.01) return null
            val original = o.optDouble("listedPrice", 0.0).takeIf { it > 0.0 } ?: o.optDouble("price", 0.0)
            val matches = kotlin.math.abs(original - estimate) < 0.01 || (original <= 0.0 && atMs - lastEnd <= 10 * 60_000L)
            return o.takeIf { matches }
        }

        /**
         * Valor ajustado lançado à mão ("Editar corrida", quando a leitura do fim escapou): diferente do valor da
         * corrida [price], vira o valor do card e o da corrida fica em "listedPrice", riscado ao lado. Vazio ou igual
         * desfaz o ajuste. [price] null = o valor da corrida que o card já tem. Pura, para teste.
         */
        fun setAdjustedPrice(o: JSONObject, price: Double?, adjusted: Double?) {
            val base = price ?: o.optDouble("listedPrice", 0.0).takeIf { it > 0.0 } ?: o.optDouble("price", 0.0)
            val adj = adjusted?.takeIf { it > 0.0 && kotlin.math.abs(it - base) >= 0.01 }
            if (adj == null) {
                o.put("price", base)
                o.remove("listedPrice")
            } else {
                o.put("listedPrice", base).put("price", adj)
            }
        }

        /** Card encadeado tocado vale por até 90 min (a corrida em andamento termina e a encadeada é aceita antes disso). */
        const val CHAINED_TAP_TTL_MS = 90 * 60_000L

        /** O toque guardado em [tapAt] ainda vale em [now]? Pura, para teste. */
        fun chainedTapFresh(tapAt: Long, now: Long): Boolean = tapAt > 0L && now - tapAt in 0L..CHAINED_TAP_TTL_MS

        /** Hora do aceite marcado à mão: a da leitura da oferta (o relógio do card). Pura, para teste. */
        fun manualAcceptAt(card: JSONObject, now: Long = System.currentTimeMillis()): Long =
            card.optLong("time", 0L).takeIf { it > 0L } ?: now

        /**
         * Aceite visto SEM oferta lida com corrida aceita em andamento: é de OUTRA corrida (encadeada)? Só se a aceita
         * mais recente já está INICIADA (passageiro a bordo) há [minStartedMs] ou mais — no embarque, a tela de aceite
         * é da própria corrida (e logo no início ela ainda pode estar na tela). Pura, para teste.
         */
        fun isChainedAcceptIn(arr: JSONArray, source: String, atMs: Long, minStartedMs: Long = 2 * 60_000L): Boolean {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt") || !done(o, "tripStartedAt")) return false
                val since = atMs - o.optLong("tripStartedAt")
                return since >= minStartedMs && since <= 3 * 3600_000L
            }
            return false
        }

        /**
         * A aceita mais recente da plataforma, ainda antes do início e SEM endereço de embarque (card criado sem oferta
         * lida, ou aceita pelo preço): a tela da corrida com endereços é dela. Pura, para teste.
         */
        fun openAcceptedWithoutPickupIn(arr: JSONArray, source: String, atMs: Long): Long? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (done(o, "tripEndedAt") || done(o, "canceledAt") || done(o, "tripStartedAt")) return null
                val acc = if (done(o, "acceptedAt")) o.optLong("acceptedAt") else o.optLong("time", 0L)
                if (atMs - acc > 45 * 60_000L) return null
                val p = o.optString("pickupAddress", "")
                return if (p.isBlank() || p == "null") o.optLong("time") else null
            }
            return null
        }

        /**
         * Início visto sem corrida aceita a iniciar: pode virar card vazio já iniciado? Não se há corrida aberta da
         * plataforma (aceita a caminho do embarque ou já iniciada) nem se a última terminou/foi cancelada há menos de
         * 2 min — a tela da viagem ainda pode estar aparecendo depois do fim. Pura, para teste.
         */
        fun canStartWithoutAcceptIn(arr: JSONArray, source: String, atMs: Long): Boolean {
            fun t(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
                if (atMs - o.optLong("time", 0L) > 6 * 3600_000L) return true
                val closedAt = maxOf(t(o, "tripEndedAt"), t(o, "canceledAt"))
                if (closedAt > 0L) return atMs - closedAt >= 2 * 60_000L
                val started = t(o, "tripStartedAt")
                if (started > 0L) return atMs - started > 3 * 3600_000L
                val acc = t(o, "acceptedAt").takeIf { it > 0L } ?: o.optLong("time", 0L)
                return atMs - acc > 45 * 60_000L
            }
            return true
        }

        /**
         * Tempo do card pelos horários (aceite → início → fim): (até o embarque, viagem) em minutos; null sem início e
         * fim. Para o card criado sem oferta lida, em que o tempo não veio da oferta. Pura, para teste.
         */
        fun minutesFromStamps(o: JSONObject, previousEnd: Long = 0L): Pair<Int, Int>? {
            fun t(k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
            val start = t("tripStartedAt"); val end = t("tripEndedAt")
            if (start <= 0L || end <= start) return null
            val acc = t("acceptedAt").takeIf { it in 1..start } ?: start
            // Encadeada: aceita com o passageiro anterior a bordo — o deslocamento até o embarque só começa quando ele desce
            val from = if (previousEnd in (acc + 1)..start) previousEnd else acc
            return ((start - from) / 60_000L).toInt() to ((end - start) / 60_000L).toInt().coerceAtLeast(1)
        }

        /**
         * Fim da corrida (de qualquer plataforma) que ainda estava em andamento quando [o] foi aceita: é quando o deslocamento até
         * o embarque começou ("o tempo envolve o meu início de deslocamento", 21/12). 0 = não havia. Pura, para teste.
         */
        fun previousEndIn(arr: JSONArray, o: JSONObject): Long {
            fun t(c: JSONObject, k: String) = if (c.has(k) && !c.isNull(k)) c.optLong(k, 0L) else 0L
            val acc = t(o, "acceptedAt"); val start = t(o, "tripStartedAt")
            if (acc <= 0L || start <= acc) return 0L
            var best = 0L
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                if (c.optLong("time") == o.optLong("time") || !liveAccepted(c) || c.optString("entryType", "offer") == "bonus") continue
                if (acc - c.optLong("time") > 12 * 3600_000L) break
                val end = t(c, "tripEndedAt")
                val from = t(c, "tripStartedAt").takeIf { it > 0L } ?: t(c, "acceptedAt")
                if (end in (acc + 1)..start && from in 1..acc && end > best) best = end
            }
            return best
        }

        /** Nome do passageiro do card para a tela (sem espaços sobrando; vazio/"null" = sem nome). Pura. */
        fun passengerNameOf(o: JSONObject): String? =
            if (!o.has("passengerName") || o.isNull("passengerName")) null
            else o.optString("passengerName").trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() && it != "null" }

        /** Card de corrida aceita (não cancelada) ainda sem valor, distância ou tempo? */
        fun missingData(o: JSONObject): Boolean {
            if (!liveAccepted(o) || o.optString("entryType", "offer") == "bonus") return false
            if (o.has("canceledAt") && !o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L) return false
            return o.optDouble("price", 0.0) <= 0.0 ||
                o.optDouble("pickupKm", 0.0) + o.optDouble("tripKm", 0.0) <= 0.0 ||
                o.optInt("pickupMin", 0) + o.optInt("tripMin", 0) <= 0
        }

        /**
         * Fim de corrida: card criado sem oferta lida ("needsFill"/"offerUnread"), encerrado há até 10 min e ainda
         * sem valor, distância ou tempo — o pop-up de preencher aparece de novo, uma vez só ("fillAskedAtEnd"). Pura.
         */
        fun cardToAskAfterEndIn(arr: JSONArray, atMs: Long): JSONObject? {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (atMs - o.optLong("time", 0L) > 6 * 3600_000L) break
                val end = if (o.has("tripEndedAt") && !o.isNull("tripEndedAt")) o.optLong("tripEndedAt", 0L) else 0L
                if (end <= 0L || atMs - end > 10 * 60_000L || end > atMs + 60_000L) continue
                if (!(o.optBoolean("needsFill", false) || o.optBoolean("offerUnread", false))) continue
                if (o.optBoolean("fillAskedAtEnd", false) || !missingData(o)) continue
                return o
            }
            return null
        }

        /**
         * Totais digitados no pop-up → trechos do card. O trecho até o embarque já gravado fica (se couber no total);
         * a viagem é o resto. null = campo em branco (não mexe). Retorna (pickupKm, pickupMin, tripKm, tripMin). Pura.
         */
        fun splitTotals(pickupKm: Double, pickupMin: Int, totalKm: Double?, totalMin: Int?, tripKm: Double, tripMin: Int): Legs {
            var pKm = pickupKm; var tKm = tripKm; var pMin = pickupMin; var tMin = tripMin
            if (totalKm != null && totalKm > 0.0) {
                if (pKm > totalKm) pKm = 0.0
                tKm = Math.round((totalKm - pKm) * 100) / 100.0
            }
            if (totalMin != null && totalMin > 0) {
                if (pMin > totalMin) pMin = 0
                tMin = totalMin - pMin
            }
            return Legs(pKm, pMin, tKm, tMin)
        }

        data class Legs(val pickupKm: Double, val pickupMin: Int, val tripKm: Double, val tripMin: Int)

        fun pickTripToStart(arr: JSONArray, source: String, atMs: Long, strong: Boolean, passenger: String?): Pair<JSONObject?, JSONObject?> {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var open: JSONObject? = null
            var target: JSONObject? = null
            var blocked = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optBoolean("reservation", false)) continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                val closed = done(o, "tripEndedAt") || done(o, "canceledAt")
                if (done(o, "tripStartedAt") && !closed) {
                    if (open == null && atMs - o.optLong("tripStartedAt") <= 3 * 3600_000L) open = o
                    blocked = true
                    continue
                }
                if (closed) { blocked = true; continue }
                if (!blocked && target == null) target = o
            }
            if (open != null) {
                if (!strong) return null to null
                // Mesmo passageiro (PIN repetido): é a corrida aberta, nada a fazer
                if (passenger != null && samePassenger(open.optString("passengerName", ""), passenger)) return null to null
                // Início visto há menos de 2 min: é a mesma corrida (toque repetido / confirmação), não a seguinte
                if (atMs - open.optLong("tripStartedAt") < 2 * 60_000L) return null to null
                // Sem corrida aceita à espera e sem PIN de outro passageiro, não há "seguinte": o toque é da corrida
                // aberta (10/12 inDrive R$ 23: "Estou aqui" de verdade às 13:48 encerrava a corrida iniciada por engano)
                if (target == null && passenger == null) return null to null
                return target to open
            }
            return target to null
        }

        /**
         * Corrida desta plataforma iniciada há menos de 2 min e ainda aberta: um PIN lido logo depois é dela (30/11 05:10 e
         * 08:13, o 1º PIN veio sem nome e o 2º, com nome, criava um card encadeado duplicado). Pura, para teste.
         */
        fun recentOpenStart(arr: JSONArray, source: String, atMs: Long): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
                if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
                if (!done(o, "tripStartedAt") || done(o, "tripEndedAt") || done(o, "canceledAt")) continue
                if (atMs - o.optLong("tripStartedAt") in 0 until 2 * 60_000L) return o
            }
            return null
        }

        /**
         * 99 sem corrida aberta: "Finalizar corrida" até 5 min depois de um fim é a MESMA corrida finalizada de novo
         * (30/11 08:00:50 fim falso ao sair para o WhatsApp; o fim real às 08:02:35 virou um card inventado de R$ 17,70).
         * Visto ANTES do fim gravado (até 10 min, depois do início) também é dela: o "some da tela" chega atrasado, com a
         * hora em que o botão foi visto pela última vez, e a avaliação (2º teste) já tinha encerrado a corrida (15/12
         * 12:07: visto até 12:05:26, corrida encerrada às 12:06:47 — virou um card duplicado de R$ 10,60).
         * Retorna a corrida encerrada mais recente nessa janela. Pura, para teste.
         */
        fun recentlyEnded99(arr: JSONArray, atMs: Long): JSONObject? {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var best: JSONObject? = null
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (!o.optString("source", "").equals("99", ignoreCase = true) || !liveAccepted(o)) continue
                if (o.optString("entryType", "offer") == "bonus" || done(o, "canceledAt") || !done(o, "tripEndedAt")) continue
                val end = o.optLong("tripEndedAt")
                val start = when {
                    done(o, "tripStartedAt") -> o.optLong("tripStartedAt")
                    done(o, "acceptedAt") -> o.optLong("acceptedAt")
                    else -> o.optLong("time")
                }
                val after = atMs - end in 0..5 * 60_000L
                val before = atMs < end && end - atMs <= 10 * 60_000L && atMs >= start
                if (!after && !before) continue
                if (best == null || end > best.optLong("tripEndedAt")) best = o
            }
            return best
        }

        /** Ganhos da 99 em [start, end) como o relatório conta: corridas concluídas + taxas de deslocamento. Pura, para teste. */
        fun dayRides99(arr: JSONArray, start: Long, end: Long): Double {
            fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
            var sum = 0.0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("time")
                if (t < start || t >= end || !o.optString("source", "").equals("99", ignoreCase = true)) continue
                if (o.optString("entryType", "offer") == "bonus" || !liveAccepted(o)) continue
                if (done(o, "canceledAt")) { sum += o.optDouble("cancelFee", 0.0); continue }
                val realized = done(o, "tripStartedAt") || o.optBoolean("manual", false) || o.optString("acceptedVia") == "print"
                if (done(o, "tripEndedAt") && realized) sum += o.optDouble("price", 0.0)
            }
            return sum
        }

        /**
         * Recompensas que faltam no dia: as da central de ganhos, limitadas ao que falta para o total do dia (26/11 parte
         * do extra já estava no valor final de cards — "Valor da corrida" — e o card inteiro duplicava). Pura, para teste.
         */
        fun missingRewards(total: Double, rewards: Double, rides: Double): Double =
            minOf(rewards, total - rides).coerceAtLeast(0.0).let { Math.round(it * 100) / 100.0 }

        /**
         * Bônus da 99 lançados À MÃO no dia (não o card automático de recompensas): já cobrem parte das recompensas da
         * central de ganhos. Sem isso o card automático duplicava a Recompensa lançada pelo motorista (14/12). Pura, para teste.
         */
        fun manualBonus99(arr: JSONArray, start: Long, end: Long): Double {
            var sum = 0.0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optLong("time")
                if (t < start || t >= end || !o.optString("source", "").equals("99", ignoreCase = true)) continue
                if (o.optString("entryType") != "bonus" || o.optBoolean("autoRewards", false)) continue
                sum += o.optDouble("price", 0.0)
            }
            return sum
        }


        @Volatile
        var sharedCachedSettings: Settings? = null
        private const val KEY_CHAINED_TAP_99 = "chained_tap_99"
        private const val MAX_HISTORY = 200 // (legado) ver [retainHistory]
        private const val MAX_READ_ONLY = 300 // ofertas só lidas (não aceitas): as mais recentes
        private const val MAX_KEPT = 4000 // corridas aceitas, recompensas e cards manuais: meses de relatório

        /**
         * Corte do histórico (lista da mais recente para a mais antiga). Antes eram 200 itens de qualquer tipo — com
         * ~100 ofertas lidas por dia, a quinta-feira 19/11 já tinha sumido no domingo, e o relatório de datas passadas
         * ficava vazio. Agora as ofertas só lidas ficam nas 300 mais recentes; aceitas, recompensas e manuais ficam.
         */
        /** Taxa que a OFERTA do inDrive mostra ("Pagamento do serviço 1%", "Taxa de serviço 9,5%"); null = usa a padrão. */
        fun offerFeePct(source: String, texts: List<String>): Double? {
            if (!source.equals("inDrive", true)) return null
            val re = Regex("""(?:pagamento|taxa|tarifa)\s+d[oe]\s+servi[cç]o\s*:?\s*(\d{1,2}(?:[.,]\d{1,2})?)\s*%""", RegexOption.IGNORE_CASE)
            return texts.firstNotNullOfOrNull { t -> re.find(t)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() }
                ?.takeIf { it in 0.0..50.0 }
                // A taxa da oferta é o incentivo (1%), nunca maior que a normal: "19%" é o "1%" mal lido (21/12, 07:08)
                ?.let { if (it > INDRIVE_NORMAL_FEE) INDRIVE_INCENTIVE_FEE else it }
        }

        /** Taxa normal do inDrive (a padrão das Configurações) e a do incentivo que a oferta mostra ("Pagamento do serviço 1%"). */
        const val INDRIVE_NORMAL_FEE = 12.81
        const val INDRIVE_INCENTIVE_FEE = 1.0

        /**
         * Ajustes próprios de cada aparelho: não viajam na sincronização nem no backup restaurado (tablet e celular
         * têm papéis diferentes — tela dividida, quem lê as ofertas, para onde os botões de mapa abrem, pasta dos prints).
         */
        val DEVICE_SETTING_KEYS = setOf(
            "overlayEnabled", "saveScreenshots", "saveVideos", "securityCamera", "customStorageDirUri", "customStorageDirPath",
            "syncMethod", "peerSyncIp", "tabletSplitMode", "linkTransport", "gpsWindow",
            "idlePopupEnabled", "idlePopupMinutes", "idlePopupRepeat",
            "overlayKmScale", "overlayDetailScale", "overlayRatingScale", // tamanho da letra da tarja: cada tela tem o seu
        )

        private fun isEmptySetting(v: Any?): Boolean = when (v) {
            null, JSONObject.NULL -> true
            is String -> v.isBlank() || v == "null" || v == "[]" || v == "{}"
            is JSONArray -> v.length() == 0
            is JSONObject -> v.length() == 0
            else -> false
        }

        // Custos com o formulário todo zerado não são "vazios" como texto, mas não valem nada (26/11)
        private fun isEmptySetting(k: String, v: Any?): Boolean =
            isEmptySetting(v) || (k == "costConfigJson" && VehicleCost.perKm(v as? String) == null)

        /** Chave do mapa nas junções: o "id", senão o nome, senão o conteúdo. */
        private fun mapKey(o: Any?): String = (o as? JSONObject)?.let { j ->
            j.optString("id").ifBlank { j.optString("name") }.ifBlank { j.toString() }
        } ?: o.toString()

        /** Contorno de verdade (3 pontos ou mais); null se o mapa não tem. */
        private fun contourOf(m: JSONObject): JSONArray? = m.optJSONArray("polygonPoints")?.takeIf { it.length() >= 3 }

        /** Campo de texto que pode faltar ou ser null (o org.json do Android devolve "null" no optString de um null). */
        private fun field(o: JSONObject, k: String): String = if (o.isNull(k)) "" else o.optString(k)

        /** A mesma regra do mapa: a mesma rua ([CepBairro.sameStreet]), o mesmo município e a mesma condição de número. */
        private fun sameRule(a: JSONObject, b: JSONObject): Boolean =
            CepBairro.sameStreet(field(a, "street"), field(b, "street")) &&
                CepBairro.norm(field(a, "city")) == CepBairro.norm(field(b, "city")) &&
                field(a, "operator") == field(b, "operator") &&
                (if (a.isNull("number")) null else a.optInt("number")) == (if (b.isNull("number")) null else b.optInt("number"))

        /** Conteúdo do mapa com as chaves em ordem e sem as datas de edição: compara dois mapas sem depender da ordem. */
        private fun mapContent(v: Any?): String = when (v) {
            is JSONObject -> v.keys().asSequence().filter { it != "updatedAt" && it != "contourAt" }.sorted()
                .joinToString(",", "{", "}") { "\"$it\":${mapContent(v.opt(it))}" }
            is JSONArray -> (0 until v.length()).joinToString(",", "[", "]") { mapContent(v.opt(it)) }
            null, JSONObject.NULL -> "null"
            is String -> JSONObject.quote(v)
            else -> v.toString()
        }

        /**
         * O mesmo mapa vindo de um arquivo de mapas ([mergeMapsBackup]). 20/12: o contorno da origem não chegava a quem
         * já tinha recebido o mapa antes, porque qualquer mudança dele depois (aprovar ou ignorar uma rua sugerida)
         * deixava o mapa inteiro "mais novo" e o arquivo era descartado. Agora cada parte tem a sua regra:
         * - contorno: o do arquivo, a não ser que o daqui tenha sido redesenhado depois ("contourAt"); arquivo sem
         *   contorno nunca apaga o contorno daqui;
         * - ruas: somadas (as do arquivo que faltam entram, as daqui ficam); a mesma rua dos dois lados fica com a versão
         *   do mapa editado por último ("updatedAt");
         * - bairros: somados; nome e ligado/desligado: do mapa editado por último.
         * Retorna null se nada muda. Mudando, o mapa ganha a data de agora, para ir assim ao outro aparelho de quem recebeu.
         */
        private fun mergeImportedMap(loc: JSONObject, inc: JSONObject, now: Long): JSONObject? {
            val locAt = loc.optLong("updatedAt", 0L)
            val incAt = inc.optLong("updatedAt", 0L)
            val out = JSONObject((if (incAt > locAt) inc else loc).toString())
            val other = if (incAt > locAt) loc else inc
            val rules = out.optJSONArray("rules") ?: JSONArray()
            val addresses = out.optJSONArray("addresses") ?: JSONArray()
            val moreRules = other.optJSONArray("rules") ?: JSONArray()
            // "addresses" é o texto de cada regra, na mesma ordem (o editor grava assim); só acompanha se estiver alinhado
            val moreAddr = other.optJSONArray("addresses")?.takeIf { it.length() == moreRules.length() }
            for (j in 0 until moreRules.length()) {
                val r = moreRules.optJSONObject(j) ?: continue
                if (field(r, "street").isBlank()) continue
                if ((0 until rules.length()).any { k -> rules.optJSONObject(k)?.let { sameRule(it, r) } == true }) continue
                rules.put(JSONObject(r.toString()))
                moreAddr?.optString(j)?.takeIf { it.isNotBlank() }?.let { addresses.put(it) }
            }
            if (out.has("rules") || rules.length() > 0) out.put("rules", rules)
            if (addresses.length() > 0) out.put("addresses", addresses)
            for (k in listOf("neighborhoods", "fakeNeighborhoods")) {
                val have = out.optJSONArray(k) ?: JSONArray()
                val seen = (0 until have.length()).map { CepBairro.norm(have.optString(it)) }.toMutableSet()
                other.optJSONArray(k)?.let { a ->
                    for (j in 0 until a.length()) a.optString(j).trim().let { n -> if (n.isNotEmpty() && seen.add(CepBairro.norm(n))) have.put(n) }
                }
                if (have.length() > 0) out.put(k, have)
            }
            val fileContour = contourOf(inc)
            val hereContour = contourOf(loc)
            val src = when {
                fileContour != null && (hereContour == null || inc.optLong("contourAt", 0L) >= loc.optLong("contourAt", 0L)) -> inc
                hereContour != null -> loc
                else -> null
            }
            if (src != null) {
                out.put("polygonPoints", JSONArray(src.getJSONArray("polygonPoints").toString()))
                src.optLong("contourAt", 0L).let { if (it > 0L) out.put("contourAt", it) else out.remove("contourAt") }
            }
            if (mapContent(out) == mapContent(loc)) return null
            return out.put("updatedAt", maxOf(now, locAt, incAt))
        }

        /**
         * Restaura um arquivo de mapas ("Restaurar mapas", de outro motorista ou deste): mapa novo entra como veio; o que
         * já existe aqui é juntado parte a parte ([mergeImportedMap]). Nada é apagado. Retorna (mapas, novos,
         * atualizados). Pura, para teste.
         */
        fun mergeMapsBackup(local: String?, incoming: JSONArray, now: Long = System.currentTimeMillis()): Triple<String, Int, Int> {
            val out = try { JSONArray(local ?: "[]") } catch (_: Exception) { JSONArray() }
            val index = (0 until out.length()).associateBy { mapKey(out.opt(it)) }.toMutableMap()
            var added = 0
            var updated = 0
            for (i in 0 until incoming.length()) {
                val m = incoming.optJSONObject(i) ?: continue
                val at = index[mapKey(m)]
                if (at == null) {
                    index[mapKey(m)] = out.length()
                    out.put(JSONObject(m.toString()))
                    added++
                    continue
                }
                val merged = mergeImportedMap(out.optJSONObject(at) ?: continue, m, now) ?: continue
                out.put(at, merged)
                updated++
            }
            return Triple(out.toString(), added, updated)
        }

        /**
         * Junta mapas (zoneMapsJson) dos dois lados na sincronização e no backup geral (pelo "id", senão "name", senão o
         * conteúdo): mapa novo é somado; o mesmo mapa fica com a versão editada por último ("updatedAt"), ou, sem essa
         * data, com a das configurações mais recentes. Antes a versão recebida era ignorada e a edição não chegava ao
         * outro aparelho (01/12). 20/12: o contorno redesenhado depois ("contourAt") vale mesmo vindo da versão mais
         * velha — contorno mudado num aparelho e rua aprovada no outro, as duas mudanças ficam (os dois chegam ao mesmo).
         */
        private fun unionMaps(local: String?, incoming: String, incomingNewer: Boolean): String {
            val out = try { JSONArray(local ?: "[]") } catch (_: Exception) { JSONArray() }
            val index = (0 until out.length()).associateBy { mapKey(out.opt(it)) }.toMutableMap()
            val inc = try { JSONArray(incoming) } catch (_: Exception) { return out.toString() }
            for (i in 0 until inc.length()) {
                val m = inc.opt(i)
                val at = index[mapKey(m)]
                if (at == null) {
                    index[mapKey(m)] = out.length()
                    out.put(m)
                    continue
                }
                val loc = out.opt(at)
                val locAt = (loc as? JSONObject)?.optLong("updatedAt", 0L) ?: 0L
                val incAt = (m as? JSONObject)?.optLong("updatedAt", 0L) ?: 0L
                val take = if (locAt > 0L || incAt > 0L) incAt > locAt else incomingNewer
                val win = if (take) m else loc
                val lose = if (take) loc else m
                if (win is JSONObject && lose is JSONObject && lose.optLong("contourAt", 0L) > win.optLong("contourAt", 0L)) {
                    out.put(at, JSONObject(win.toString())
                        .put("polygonPoints", JSONArray(lose.optJSONArray("polygonPoints")?.toString() ?: "[]"))
                        .put("contourAt", lose.optLong("contourAt", 0L)))
                } else if (take) out.put(at, m)
            }
            return out.toString()
        }

        /**
         * Junta as configurações vindas do outro aparelho/backup em [local] (sem os ajustes próprios do aparelho):
         * valor vazio nunca apaga valor preenchido (26/11: custos do veículo vazios no celular e preenchidos no tablet);
         * locais indesejados e mapas são SOMADOS (o mesmo mapa: vale a edição mais recente, ver [unionMaps]); nos
         * demais campos, com valor dos dois lados, vale o mais recente
         * ([incomingNewer]). Retorna true se mudou algo.
         */
        fun mergeSharedSettings(local: JSONObject, incoming: JSONObject, incomingNewer: Boolean): Boolean {
            val before = local.toString()
            for (k in incoming.keys()) {
                if (k in DEVICE_SETTING_KEYS) continue
                val inc = incoming.opt(k)
                if (isEmptySetting(k, inc)) continue
                val loc = local.opt(k)
                when {
                    k == "blacklistedAddresses" && inc is JSONArray -> {
                        val out = (loc as? JSONArray) ?: JSONArray()
                        val have = (0 until out.length()).map { out.optString(it).trim().lowercase() }.toMutableSet()
                        for (i in 0 until inc.length()) inc.optString(i).trim().let { if (it.isNotEmpty() && have.add(it.lowercase())) out.put(it) }
                        local.put(k, out)
                    }
                    k == "zoneMapsJson" && inc is String -> local.put(k, unionMaps(loc as? String, inc, incomingNewer))
                    isEmptySetting(k, loc) || incomingNewer -> local.put(k, inc)
                }
            }
            return local.toString() != before
        }

        fun retainHistory(items: List<JSONObject>): JSONArray {
            val out = JSONArray()
            var readOnly = 0
            var kept = 0
            for (o in items) {
                val keep = o.optBoolean("accepted", false) || o.optString("entryType", "offer") != "offer" ||
                    o.optBoolean("manual", false) || (o.has("tripStartedAt") && !o.isNull("tripStartedAt"))
                if (keep) { if (kept++ < MAX_KEPT) out.put(o) }
                else if (readOnly++ < MAX_READ_ONLY) out.put(o)
            }
            return out
        }
        /** Card que entra nos ganhos (corrida aceita ou recompensa): o resto não precisa ser guardado. Pura. */
        fun earningsCard(o: JSONObject): Boolean =
            o.optString("entryType", "offer") == "bonus" || o.optBoolean("accepted", false)

        /** Campos que o relatório do mês usa (o resto do card fica de fora da cópia). */
        private val ARCHIVE_KEYS = setOf(
            "time", "source", "price", "feePct", "feeFromOffer", "feeBonus", "tip", "toll", "cancelFee", "netPrice",
            "pickupKm", "pickupMin", "tripKm", "tripMin", "totalKm", "totalMin", "costPerKm", "operatingCost",
            "accepted", "entryType", "manual", "acceptedAt", "acceptedVia", "canceledAt", "canceledBy",
            "tripStartedAt", "tripEndedAt", "listedPrice", "offerPrice", "reservation",
        )

        /** Cópia enxuta de um card já convertido ([dartMap]), com quando foi guardada. Pura. */
        fun slimArchive(m: Map<String, Any?>, now: Long): JSONObject {
            val o = JSONObject()
            for ((k, v) in m) if (k in ARCHIVE_KEYS && v != null) o.put(k, v)
            return o.put("archivedAt", now)
        }

        /** Início do mês retrasado: a cópia guarda o mês atual e os 2 anteriores. Pura. */
        fun archiveFloor(now: Long): Long {
            val c = java.util.Calendar.getInstance().apply {
                timeInMillis = now
                set(java.util.Calendar.DAY_OF_MONTH, 1)
                set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                add(java.util.Calendar.MONTH, -2)
            }
            return c.timeInMillis
        }

        /** Junta as cópias pelo "time" (vale a guardada por último) e tira o que é mais antigo que [floor]. Pura. */
        fun mergeArchive(mine: JSONArray, other: JSONArray, floor: Long): JSONArray {
            val byTime = LinkedHashMap<Long, JSONObject>()
            for (a in listOf(mine, other)) for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val t = o.optLong("time")
                if (t < floor) continue
                val prev = byTime[t]
                if (prev == null || o.optLong("archivedAt") >= prev.optLong("archivedAt")) byTime[t] = o
            }
            return JSONArray(byTime.values.sortedBy { it.optLong("time") })
        }

        private val LIFECYCLE_KEYS = listOf(
            "reservation", "acceptedAt", "acceptedAtText", "acceptedVia",
            "arrivedAt", "arrivedAtText", "arrivedVia", "offerPrice",
            "canceledAt", "canceledAtText", "canceledBy",
            "tripStartedAt", "tripStartedAtText", "tripStartedVia",
            "tripEndedAt", "tripEndedAtText", "actualDurationMin", "durationDiffMin", "durationArrow",
            // bairro dos Correios (CepBairro): não some quando a mesma oferta é relida
            "pickupBairroCorreios", "pickupBairroDiffers", "dropoffBairroCorreios", "dropoffBairroDiffers",
            // coordenada que o app da corrida mandou ao GPS ([NavPoints])
            "pickupLat", "pickupLng", "pickupGpsText", "dropoffLat", "dropoffLng", "dropoffGpsText",
        )

        /**
         * Grava no card [o] o bairro dos Correios do embarque/destino (null = não muda). Retorna true se mudou algo. Pura.
         */
        fun putCorreiosBairros(o: JSONObject, pickup: String?, pickupDiffers: Boolean, drop: String?, dropDiffers: Boolean): Boolean {
            var changed = false
            fun put(k: String, v: Any) {
                if (o.opt(k) != v) { o.put(k, v); changed = true }
            }
            if (pickup != null) { put("pickupBairroCorreios", pickup); put("pickupBairroDiffers", pickupDiffers) }
            if (drop != null) { put("dropoffBairroCorreios", drop); put("dropoffBairroDiffers", dropDiffers) }
            return changed
        }
    }

    private val prefChangeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "settings_v2") {
            val json = prefs.getString("settings_v2", null)
            val updated = if (json != null) Settings.fromJson(json) else null
            sharedCachedSettings = updated
            OfferAccessibilityService.instance?.notifySettingsChanged(updated ?: Settings())
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefChangeListener)
    }

    fun settings(): Settings {
        sharedCachedSettings?.let { return it }
        val json = prefs.getString("settings_v2", null)
        if (json != null) {
            val s = Settings.fromJson(json)
            sharedCachedSettings = s
            return s
        }
        // Migração suave das configurações antigas, se houverem
        val legacyKm = prefs.getFloat("minPerKm", -1f)
        val legacyHour = prefs.getFloat("minPerHour", -1f)
        val overlay = prefs.getBoolean("overlayEnabled", true)
        if (legacyKm > 0 || legacyHour > 0) {
            val defaults = SemaforoThresholds(
                kmRuim = if (legacyKm > 0) (legacyKm * 0.9).coerceAtLeast(1.0) else 1.90,
                kmBom = if (legacyKm > 0) legacyKm.toDouble() else 2.00,
                horaRuim = if (legacyHour > 0) (legacyHour * 0.9).coerceAtLeast(20.0) else 43.0,
                horaBom = if (legacyHour > 0) legacyHour.toDouble() else 48.0,
            )
            val s = Settings(overlayEnabled = overlay, global = defaults)
            save(s)
            return s
        }
        val s = Settings()
        sharedCachedSettings = s
        return s
    }

    /** [notify] = false: grava sem avisar o serviço (que limparia as assinaturas das ofertas e releria a que está na tela). */
    fun save(s: Settings, notify: Boolean = true) {
        sharedCachedSettings = s
        // Mudou algo que vale para os dois aparelhos? Marca a hora (na sincronização, a mais recente vence)
        val before = try { JSONObject(prefs.getString("settings_v2", null) ?: "{}").apply { DEVICE_SETTING_KEYS.forEach { remove(it) } }.toString() } catch (_: Exception) { "" }
        val after = JSONObject(s.toJson()).apply { DEVICE_SETTING_KEYS.forEach { remove(it) } }.toString()
        prefs.edit()
            .apply { if (before != after) putLong("shared_settings_at", System.currentTimeMillis()) }
            .putString("settings_v2", s.toJson())
            // Mantém chaves antigas sincronizadas por segurança
            .putFloat("minPerKm", s.global.kmBom.toFloat())
            .putFloat("minPerHour", s.global.horaBom.toFloat())
            .putBoolean("overlayEnabled", s.overlayEnabled)
            .apply()
        if (notify) OfferAccessibilityService.instance?.notifySettingsChanged(s)
    }

    @Synchronized
    fun addHistory(offer: Offer, e: Evaluation, reservation: Boolean = false): String {
        if (offer.price < 4.0 || e.totalKm <= 0.1 || e.totalMin <= 0) return "descartada (valor/km/min inválido)"
        if (e.perHour > 300.0) return "descartada (R$/hora > 300)" // Bloqueia gravações espúrias de leituras parciais

        val arr = JSONArray(prefs.getString("history", "[]"))
        val now = System.currentTimeMillis()

        // Deduplicação inteligente por plataforma e preço nos últimos 45 segundos:
        if (arr.length() > 0) {
            val last = arr.getJSONObject(0)
            val lastTime = last.optLong("time", 0L)
            val lastSource = last.optString("source", "")
            val lastPrice = last.optDouble("price", 0.0)
            val lastKm = last.optDouble("totalKm", 0.0)
            val lastAccepted = last.optBoolean("accepted", false)

            if (now - lastTime < 45_000L &&
                lastSource.equals(offer.source, ignoreCase = true) &&
                kotlin.math.abs(lastPrice - offer.price) < 0.05
            ) {
                // Mesma corrida sendo reanalisada:
                // Se a nova leitura for mais completa (maior km), atualiza o registro mais recente em vez de duplicar
                if (e.totalKm > lastKm + 0.1) {
                    val updatedItem = buildHistoryItem(offer, e, lastTime, accepted = lastAccepted)
                    // Preserva o ciclo de vida já registrado (aceite/início/fim) e a marca de reserva
                    for (k in LIFECYCLE_KEYS) {
                        if (last.has(k) && !last.isNull(k)) updatedItem.put(k, last.get(k))
                    }
                    for (k in listOf("pickupAddress", "dropoffAddress")) if (CardAddress.isProtected(last, k)) {
                        updatedItem.put(k, last.get(k)).put(k + "Via", last.get(k + "Via"))
                        updatedItem.remove(k + "Raw")
                    }
                    if (reservation) updatedItem.put("reservation", true)
                    arr.put(0, updatedItem)
                    saveHistory(arr)
                    return "atualizada (leitura mais completa da mesma oferta)"
                } else if (reservation && !last.optBoolean("reservation", false)) {
                    last.put("reservation", true)
                    saveHistory(arr)
                }
                return "duplicada (mesma oferta nos últimos 45s)"
            }
        }

        val item = buildHistoryItem(offer, e, now, accepted = false)
        if (reservation) item.put("reservation", true)

        // Mais recente primeiro; corte em [retainHistory]
        val list = ArrayList<JSONObject>(arr.length() + 1).apply { add(item) }
        for (i in 0 until arr.length()) list.add(arr.getJSONObject(i))
        saveHistory(retainHistory(list))
        return "registrada"
    }

    private fun inDriveOfferFeePct(offer: Offer): Double? = offerFeePct(offer.source, offer.rawTexts)

    /** [typed]: endereços escritos pelo motorista — entram como estão; os lidos pelo app passam pela regra ([CardAddress]). */
    private fun buildHistoryItem(offer: Offer, e: Evaluation, timeMs: Long, accepted: Boolean = false, typed: Boolean = false): JSONObject {
        return JSONObject()
            .put("time", timeMs)
            .put("source", offer.source)
            .put("price", offer.price)
            .put("pickupKm", offer.pickupKm)
            .put("pickupMin", offer.pickupMin)
            .put("tripKm", offer.tripKm)
            .put("tripMin", offer.tripMin)
            .put("totalKm", if (offer.pickupKm + offer.tripKm <= 0.0) 0.0 else e.totalKm) // em branco fica 0, não o mínimo do cálculo
            .put("totalMin", if (offer.pickupMin + offer.tripMin <= 0) 0 else e.totalMin)
            .put("rating", offer.rating ?: JSONObject.NULL)
            .apply { if (offer.source.equals("99", ignoreCase = true)) put("dyn", Campaign99.dyn(offer.rawTexts)) }
            .put("passengerTrips", offer.passengerTrips ?: JSONObject.NULL)
            .put("passengerTripsPlus", offer.passengerTripsPlus)
            .put("perKm", e.perKm)
            .put("perHour", e.perHour)
            .put("score", e.score)
            .put("verdict", e.verdict.name)
            .put("overallStatus", e.overallStatus.name)
            .put("kmStatus", e.kmStatus.name)
            .put("hourStatus", e.hourStatus.name)
            .put("ratingStatus", e.ratingStatus.name)
            .put("badReason", e.badReason ?: JSONObject.NULL)
            .put("matchedBlacklist", e.matchedBlacklist ?: JSONObject.NULL)
            .apply {
                for ((k, a) in listOf("pickupAddress" to offer.pickupAddress, "dropoffAddress" to offer.dropoffAddress)) {
                    if (typed) CardAddress.putTyped(this, k, a) else CardAddress.put(this, k, offer.source, a)
                }
            }
            .put("stopAddresses", if (offer.stopAddresses.isEmpty()) JSONObject.NULL else JSONArray(offer.stopAddresses))
            .put("stopCount", maxOf(offer.stopCount, offer.stopAddresses.size))
            .put("entryType", "offer")
            .apply { inDriveOfferFeePct(offer)?.let { put("feePct", it) } }
            .apply { VehicleCost.perKm(settings().costConfigJson)?.let { put("costPerKm", it).put("operatingCost", e.totalKm * it) } }
            .put("manual", false)
            .put("note", JSONObject.NULL)
            .put("accepted", accepted)
            .put("reservation", false)
            .put("acceptedAt", JSONObject.NULL)
            .put("acceptedAtText", JSONObject.NULL)
            .put("acceptedVia", JSONObject.NULL)
            .put("arrivedAt", JSONObject.NULL)
            .put("arrivedAtText", JSONObject.NULL)
            .put("arrivedVia", JSONObject.NULL)
            .put("tripStartedAt", JSONObject.NULL)
            .put("tripStartedAtText", JSONObject.NULL)
            .put("tripStartedVia", JSONObject.NULL)
            .put("tripEndedAt", JSONObject.NULL)
            .put("tripEndedAtText", JSONObject.NULL)
            .put("actualDurationMin", JSONObject.NULL)
            .put("durationDiffMin", JSONObject.NULL)
            .put("durationArrow", JSONObject.NULL)
    }

    @Synchronized
    /** Identificador deste aparelho (gerado uma vez): marca a ORIGEM dos cards criados aqui. */
    fun deviceId(): String = prefs.getString("device_id", null) ?: java.util.UUID.randomUUID().toString().also {
        prefs.edit().putString("device_id", it).apply()
    }

    /**
     * Grava o histórico. Com [stamp], cards NOVOS recebem "origin" = este aparelho, e todo card novo ou ALTERADO
     * (leitura automática ou edição) recebe "updatedAt" = agora: na sincronização vale a versão alterada por último
     * (ver [mergeCard]). A sincronização grava sem [stamp], mantendo a hora de quem alterou.
     */
    private fun saveHistory(arr: JSONArray, stamp: Boolean = true) {
        // Aceite, início ou fim mudou: a coordenada mandada ao GPS acha a corrida e o trecho dela ([NavPoints]). Antes da
        // releitura da área de risco, que confere o endereço, e do carimbo, para ir ao outro aparelho
        val gps = if (stamp) try { NavPoints.assign(arr, navPoints()) } catch (_: Exception) { emptyList() } else emptyList()
        // Releitura da área de risco da corrida aceita em andamento com endereço novo ([RiskRecheck]): antes do carimbo,
        // para o card que ficou roxo ir ao outro aparelho. Só nas mudanças feitas aqui
        val riskHits = if (stamp) try { riskRecheck(arr) } catch (_: Exception) { emptyList() } else emptyList()
        if (stamp) {
            val prev = try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }
            val me = deviceId()
            val known = HashSet<Long>()
            for (i in 0 until prev.length()) prev.optJSONObject(i)?.let { known.add(it.optLong("time")) }
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (!known.contains(o.optLong("time")) && o.optString("origin", "").isBlank()) o.put("origin", me)
            }
            stampUpdated(prev, arr, System.currentTimeMillis())
        }
        // Campanha da 99: card de bônus de cada fase cumprida ([Campaign99.applyPhaseCards])
        val phaseCards = try { campaign99PhaseCards(arr) } catch (_: Exception) { emptyList() }
        prefs.edit().putString("history", arr.toString()).apply()
        // Mudança feita AQUI (o que veio do outro aparelho grava sem carimbo): vai ao outro em tempo real
        if (stamp || phaseCards.isNotEmpty()) {
            prefs.edit().putLong("history_local_at", System.currentTimeMillis()).apply()
            try { HistoryPush.changed(appContext) } catch (_: Exception) {}
        }
        if (riskHits.isNotEmpty()) try { announceRisk(riskHits) } catch (_: Exception) {}
        if (gps.any { o -> NavPoints.LEGS.any { NavPoints.wants(o, it) } }) try { NavPoints.fillSoon(appContext, this) } catch (_: Exception) {}
    }

    // ------------------------------------------------- coordenadas mandadas ao GPS ([NavPoints])

    @Volatile private var navPointsCache: Pair<String, List<NavPoints.Point>>? = null

    /** Coordenadas dos últimos 2 dias que os apps de corrida DESTE aparelho mandaram ao GPS. */
    private fun navPoints(): List<NavPoints.Point> {
        val json = prefs.getString("nav_points", null) ?: return emptyList()
        navPointsCache?.takeIf { it.first == json }?.let { return it.second }
        val a = try { JSONArray(json) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(NavPoints::fromJson) }.also { navPointsCache = json to it }
    }

    /** Guarda a coordenada [p] e a leva à corrida dela. Retorna o card e o trecho ("embarque de R$ 13,90 (…)"); null = nenhuma ainda. */
    @Synchronized
    fun addNavPoint(p: NavPoints.Point): String? {
        val list = NavPoints.add(navPoints(), p)
        prefs.edit().putString("nav_points", JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
        assignNavPoints()
        val arr = historyArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (p.at - o.optLong("time") > NavPoints.KEEP_MS) break
            if (!o.optString("source").equals(p.source, ignoreCase = true)) continue
            val leg = NavPoints.LEGS.firstOrNull { NavPoints.isAt(o, it, p) } ?: continue
            return "${if (leg == "pickup") "embarque" else "destino"} de R$ ${"%.2f".format(o.optDouble("price", 0.0))} (${formatDateTime(o.optLong("time"))})"
        }
        return null
    }

    /** Coordenadas guardadas → corrida e trecho, pelos horários de agora. */
    @Synchronized
    fun assignNavPoints() {
        val arr = historyArray()
        if (NavPoints.assign(arr, navPoints()).isNotEmpty()) saveHistory(arr)
    }

    /** Endereços que a leitura da tela errou e a coordenada pode dar ([NavPoints.pending]). */
    @Synchronized
    fun gpsPending(): List<NavPoints.Want> = NavPoints.pending(historyArray(), System.currentTimeMillis())

    /** O Google não respondeu (sem internet) ou não achou a rua: conta a tentativa, sem mandar o card ao outro aparelho. */
    @Synchronized
    fun gpsFailed(time: Long, leg: String) {
        val arr = historyArray()
        val o = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull { it.optLong("time") == time } ?: return
        o.put(leg + "GpsTries", o.optInt(leg + "GpsTries", 0) + 1)
        saveHistory(arr, stamp = false)
    }

    /** Endereço da coordenada no card ([NavPoints.apply]). */
    @Synchronized
    fun applyGpsAddress(time: Long, leg: String, address: String) {
        val arr = historyArray()
        val o = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.firstOrNull { it.optLong("time") == time } ?: return
        val key = leg + "Address"
        val before = CardAddress.str(o, key) ?: CardAddress.str(o, key + "Raw")?.let { "não lido: \"$it\"" } ?: "vazio"
        if (!NavPoints.apply(o, leg, address)) return
        val changed = o.optString(key + "Via") == CardAddress.VIA_GPS
        saveHistory(arr, stamp = changed)
        DiagLog.log("NAV-GPS", "${o.optString("source")} R$ ${"%.2f".format(o.optDouble("price", 0.0))} (${formatDateTime(time)}): " +
            "${if (leg == "pickup") "embarque" else "destino"} " + (if (changed) "$before → ${o.optString(key)} (coordenada enviada ao GPS)"
                else "$before fica: a coordenada diz \"$address\""))
    }

    /**
     * Endereço [address] numa área de risco: regra de um mapa ligado ou, pelo bairro dos Correios já guardado (sem
     * internet), rua fora do mapa num bairro dele — que entra nas pendências de aprovação, como na oferta ([riskFromCache]).
     * [learn] = false só confere as regras (endereço antigo, que não deve gerar sugestão). (descrição, rua) ou null.
     */
    private fun riskForAddress(address: String, s: Settings, learn: Boolean = true): Pair<String, String>? {
        DecisionEngine.riskRule(address, s)?.let { return it.displayDescription() to it.street }
        if (!learn) return null
        val maps = s.zoneMapsJson?.takeIf { it.isNotBlank() } ?: return null
        val found = try { CepBairro.cached(appContext, address) } catch (_: Exception) { null } ?: return null
        val plan = RiskLearn.plan(maps, address, found) ?: return null
        val active = proposeRisk(listOf(plan)).first.firstOrNull() ?: return null
        return riskPendingDescription(active) to active.rule.optString("street")
    }

    private fun riskRecheck(arr: JSONArray): List<RiskRecheck.Hit> {
        // Os ajustes só são lidos se houver corrida em andamento a conferir (a gravação acontece a cada oferta lida)
        val s by lazy { settings() }
        return RiskRecheck.apply(arr, System.currentTimeMillis(), deviceId()) { a ->
            if (s.zoneMapsJson.isNullOrBlank() && s.blacklistedAddresses.isEmpty()) null else riskForAddress(a, s)
        }
    }

    /** Corrida em andamento numa área de risco que a releitura achou: diário e aviso falado (se os avisos estão ligados). */
    private fun announceRisk(hits: List<RiskRecheck.Hit>) {
        val voice = settings().voiceAlerts
        for (h in hits) {
            val o = h.card
            val text = RiskRecheck.spokenText(h.legs)
            DiagLog.log("RISCO", "releitura ${o.optString("source")} R$ ${o.optDouble("price", 0.0)} (${formatDateTime(o.optLong("time"))}): " +
                h.legs.joinToString(", ") { "${it.leg} (${it.description})" } +
                (if (h.newlyPurple) " → card roxo" else " (já estava roxo)") + (if (voice) " · falado" else " · avisos por voz desligados"))
            if (voice) VoiceAlerts.speak(appContext, "risco|${o.optLong("time")}|${h.legs.joinToString(",") { it.leg }}", text)
        }
    }

    private fun campaign99PhaseCards(arr: JSONArray): List<JSONObject> {
        val c = campaign99() ?: return emptyList()
        val now = System.currentTimeMillis()
        if (!Campaign99.active(c, now)) return emptyList()
        val me = deviceId()
        val out = Campaign99.applyPhaseCards(c, arr, now, me) { t, v, note -> bonusCardJson(t, "99", v, note) }
        for (o in out) {
            o.put("updatedAt", now)
            DiagLog.log("CAMPANHA", "99 ${if (o.has("campaign99Completa")) "completa" else "fase ${o.optInt("campaign99Phase") + 1}"}: card de bônus de R$ ${"%.2f".format(o.optDouble("price"))} " +
                "às ${formatDateTime(o.optLong("time"))}")
        }
        return out
    }

    /** Último envio em tempo real que o outro aparelho confirmou (hora deste aparelho). */
    fun historyPushAt(): Long = prefs.getLong("history_push_at", 0L)

    fun setHistoryPushAt(at: Long) = prefs.edit().putLong("history_push_at", at).apply()

    /** Com quem e por onde foi o último envio confirmado (status em Ajustes). */
    fun setHistoryPushPeer(device: String?, via: String?) =
        prefs.edit().putString("history_push_device", device ?: "").putString("history_push_via", via ?: "").apply()

    /** Status do tempo real: último envio confirmado, última mudança local e com quem. */
    fun historyPushStatus(): Map<String, Any> = mapOf(
        "pushAt" to historyPushAt(),
        "localAt" to historyLocalChangeAt(),
        "device" to (prefs.getString("history_push_device", "") ?: ""),
        "via" to (prefs.getString("history_push_via", "") ?: ""),
    )

    /** Última mudança do histórico feita neste aparelho. */
    fun historyLocalChangeAt(): Long = prefs.getLong("history_local_at", 0L)

    /** Cards alterados e exclusões feitas desde [sinceMs] (envio em tempo real). */
    @Synchronized
    fun historyChangesSince(sinceMs: Long): Pair<JSONArray, JSONObject> {
        val arr = try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }
        val del = try { JSONObject(deletedJson()) } catch (_: Exception) { JSONObject() }
        return Pair(changedSince(arr, sinceMs), deletedSince(del, sinceMs))
    }

    /** Versão atual dos cards com estes [times] (resposta ao envio em tempo real). */
    fun historyCards(times: Set<Long>): JSONArray =
        pickCards(try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }, times)

    /** Cards excluídos (time → quando): a sincronização não os traz de volta do outro aparelho. */
    fun deletedJson(): String = prefs.getString("history_deleted", "{}") ?: "{}"

    /**
     * Card automático de recompensas da 99 excluído (aqui ou no outro aparelho): o dia dele não ganha outro. Antes, cada visita
     * à central de ganhos criava um card novo, com outra hora, e a exclusão não o segurava (21/12, 14:10 e 21:18).
     */
    private fun noteRewardsGone(o: JSONObject) {
        if (o.optString("entryType") != "bonus" || !o.optBoolean("autoRewards", false) || !o.optString("source").equals("99", ignoreCase = true)) return
        val off = try { JSONArray(prefs.getString("rewards99_off", "[]")) } catch (_: Exception) { JSONArray() }
        val day = Campaign99.startOfDay(o.optLong("time"))
        if ((0 until off.length()).none { off.optLong(it) == day }) prefs.edit().putString("rewards99_off", off.put(day).toString()).apply()
    }

    private fun rewardsOff(day: Long): Boolean = try {
        JSONArray(prefs.getString("rewards99_off", "[]")).let { a -> (0 until a.length()).any { a.optLong(it) == day } }
    } catch (_: Exception) { false }

    @Synchronized
    fun applyDeleted(remote: String?) {
        if (remote.isNullOrBlank()) return
        try {
            val mine = JSONObject(deletedJson())
            val other = JSONObject(remote)
            other.keys().forEach { k -> if (!mine.has(k)) mine.put(k, other.get(k)) }
            prefs.edit().putString("history_deleted", mine.toString()).apply()
            val arr = JSONArray(prefs.getString("history", "[]"))
            val out = JSONArray()
            var removed = 0
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (mine.has(o.optLong("time").toString())) { removed++; noteRewardsGone(o) } else out.put(o)
            }
            if (removed > 0) saveHistory(out, stamp = false)
        } catch (_: Exception) {}
    }

    fun deleteHistoryItem(time: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val out = JSONArray()
        var removed = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) == time) {
                removed = true
                noteRewardsGone(o)
                android.util.Log.i("amigão", "Item do histórico excluído: time=$time")
            } else {
                out.put(o)
            }
        }
        if (removed) {
            saveHistory(out)
            val del = JSONObject(deletedJson()).put(time.toString(), System.currentTimeMillis())
            prefs.edit().putString("history_deleted", del.toString()).apply()
        }
        return removed
    }

    /**
     * Exclusão em lote (seleção no Histórico): uma passada só, e cada card excluído vai para "history_deleted"
     * para a sincronização não trazê-lo de volta do outro aparelho. Retorna quantos cards saíram.
     */
    @Synchronized
    fun deleteHistoryItems(times: Collection<Long>, byUser: Boolean = true): Int {
        if (times.isEmpty()) return 0
        val all = JSONArray(prefs.getString("history", "[]"))
        val (out, gone) = withoutTimes(all, times)
        if (gone.isEmpty()) return 0
        if (byUser) (0 until all.length()).mapNotNull { all.optJSONObject(it) }.filter { it.optLong("time") in gone }.forEach { noteRewardsGone(it) }
        saveHistory(out)
        val now = System.currentTimeMillis()
        val del = JSONObject(deletedJson())
        gone.forEach { del.put(it.toString(), now) }
        prefs.edit().putString("history_deleted", del.toString()).apply()
        android.util.Log.i("amigão", "Histórico: ${gone.size} card(s) excluído(s) em lote")
        return gone.size
    }

    /**
     * INÍCIO da corrida (passageiro embarcou / "Iniciar viagem" / "Iniciar UberX").
     * Alvo: a corrida comum ACEITA mais recente (até 3h) que ainda não iniciou; se não houver, a RESERVA
     * aceita mais antiga ainda não iniciada (reservas podem ser aceitas dias antes — até 14 dias).
     * Nunca marca uma oferta recusada como aceita. Retorna o "time" da corrida iniciada, ou null.
     */
    /**
     * Ganhos do dia da plataforma lidos na tela inicial. Subiu → a corrida com o valor do aumento foi concluída:
     * encerra-a se ainda estava aberta (início inferido se não visto). Retorna (delta, time da corrida) quando subiu.
     */
    /** Aumento dos ganhos do dia: [time] da corrida paga (null = nenhuma); [pricedNow]: o aumento virou o valor dela. */
    data class Earnings(val delta: Double, val time: Long?, val pricedNow: Boolean = false)

    @Synchronized
    fun onDayEarnings(source: String, value: Double, atMs: Long = System.currentTimeMillis()): Earnings? {
        val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(atMs))
        val key = "earn_" + source.lowercase()
        val prevDay = prefs.getString(key + "_day", null)
        val prev = prefs.getFloat(key + "_value", -1f).toDouble()
        prefs.edit().putString(key + "_day", day).putFloat(key + "_value", value.toFloat()).apply()
        if (prevDay != day || prev < 0.0 || value - prev < 0.01) return null
        val delta = Math.round((value - prev) * 100.0) / 100.0
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = pickByEarningsDelta(arr, source, delta, atMs) ?: return Earnings(delta, null)
        // Corrida sem valor (oferta não lida): o aumento é o valor dela
        val pricedNow = o.optDouble("price", 0.0) <= 0.0
        if (pricedNow) {
            o.put("price", delta).put("priceVia", "ganhos do dia")
            reevaluate(o)
        }
        if (!o.optBoolean("accepted", false)) {
            val tapAt = o.optLong("tapAt", o.optLong("time"))
            o.put("accepted", true).put("acceptedAt", tapAt).put("acceptedAtText", formatDateTime(tapAt))
                .put("acceptedVia", "ganhos do dia (${o.optString("tapVia", "toque")})")
        }
        if (o.has("tripEndedAt") && !o.isNull("tripEndedAt") && o.optLong("tripEndedAt", 0L) > 0L) {
            o.put("paidConfirmedAt", atMs)
            saveHistory(arr)
            return Earnings(delta, o.optLong("time"), pricedNow)
        }
        if (o.isNull("tripStartedAt") || o.optLong("tripStartedAt", 0L) == 0L) {
            val arrived = if (o.isNull("arrivedAt")) 0L else o.optLong("arrivedAt", 0L)
            val st = if (arrived > 0L) arrived else o.optLong("acceptedAt", o.optLong("time"))
            o.put("tripStartedAt", st).put("tripStartedAtText", formatDateTime(st)).put("tripStartedVia", "inferido")
        }
        closeInferred(o, atMs, "ganhos do dia +R$ ${"%.2f".format(delta)}")
        o.put("paidConfirmedAt", atMs)
        saveHistory(arr)
        return Earnings(delta, o.optLong("time"), pricedNow)
    }

    /**
     * Taxa de deslocamento que a plataforma paga quando julga o cancelamento justo (99: "Você cancelou a corrida |
     * Taxa de Deslocamento | +R$5,00", ou "Detalhes" da corrida). Vai no PRÓPRIO card cancelado ("cancelFee", conta nos
     * ganhos): a aceita cancelada em até 3 h antes de [atMs]. Sem esse card (aceite não lido, 26/11 09:08), cria o card
     * aceito e cancelado. Uma vez por corrida. Retorna "aplicada", "criada" ou null (já tinha / excluído).
     */
    @Synchronized
    fun applyCancelFee(source: String, atMs: Long, value: Double, cancelOpen: Boolean = false, by: String = "motorista"): String? {
        // Tela do cancelamento: a aceita ainda aberta é a cancelada (o aviso pode ter sido ignorado antes)
        if (cancelOpen) markCanceled(source, atMs, by)
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) < atMs - 6 * 3600_000L) break
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            val c = if (o.isNull("canceledAt")) 0L else o.optLong("canceledAt", 0L)
            if (c == 0L || c < atMs - 3 * 3600_000L || c > atMs + 10 * 60_000L) continue
            if (o.optDouble("cancelFee", 0.0) > 0.0) return null
            o.put("cancelFee", value)
            saveHistory(arr)
            return "aplicada"
        }
        if (JSONObject(deletedJson()).has(atMs.toString())) return null
        addAcceptedWithoutOffer(source, atMs, "cancelamento com taxa", "Corrida cancelada com taxa de deslocamento (aceite não lido)") { card ->
            card.put("canceledAt", atMs).put("canceledAtText", formatDateTime(atMs)).put("canceledBy", by).put("cancelFee", value)
        }
        return "criada"
    }

    /**
     * Card de RECOMPENSAS do dia da 99 (central de ganhos): cria, atualiza ou remove (nada falta). [dayMs]: um instante
     * do dia. Retorna o valor gravado, ou null se nada mudou.
     */
    @Synchronized
    fun upsertDayRewards99(dayMs: Long, total: Double, rewards: Double): Double? {
        val cal = java.util.Calendar.getInstance().apply {
            timeInMillis = dayMs; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        val end = start + 24 * 3600_000L
        val arr = JSONArray(prefs.getString("history", "[]"))
        val manual = manualBonus99(arr, start, end)
        val auto = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull {
            it.optLong("time") in start until end && it.optString("entryType") == "bonus" && it.optBoolean("autoRewards", false) &&
                it.optString("source").equals("99", ignoreCase = true)
        }
        // Bônus conquistado em dia anterior e creditado hoje: é do card daquele dia, nunca de hoje ([Campaign99.creditLate])
        val (late, credited) = Campaign99.creditLate(arr, start, rewards, manual, auto?.optDouble("price", 0.0) ?: 0.0)
        for (o in credited) DiagLog.log("GANHOS", "99: recompensa creditada em ${formatDateTime(start).substringBefore(' ')} é o bônus de " +
            "${formatDateTime(o.optLong("time"))}: R$ ${"%.2f".format(o.optDouble("campaign99Paid"))} (conta no dia em que foi conquistado)")
        val value = missingRewards(total - late, (rewards - late - manual).coerceAtLeast(0.0), dayRides99(arr, start, end) + manual)
        if (auto != null) {
            val same = kotlin.math.abs(auto.optDouble("price", 0.0) - value) < 0.005
            if (same || auto.optBoolean("edited", false)) {
                if (credited.isNotEmpty()) saveHistory(arr)
                return null
            }
            if (value > 0.0) { auto.put("price", value); saveHistory(arr); return value }
            // Nada de hoje: o card automático sai (antes ficava com R$ 0,00)
            if (credited.isNotEmpty()) saveHistory(arr)
            deleteHistoryItems(listOf(auto.optLong("time")), byUser = false)
            return 0.0
        }
        if (credited.isNotEmpty()) saveHistory(arr)
        if (value <= 0.0) return null
        if (rewardsOff(start)) {
            DiagLog.log("GANHOS", "99: card de recompensas de ${formatDateTime(start).substringBefore(' ')} excluído por você: não volta")
            return null
        }
        val time = (end - 60_000L).coerceAtMost(maxOf(start + 12 * 3600_000L, System.currentTimeMillis()))
        val t = addManualEntry(mapOf("type" to "bonus", "source" to "99", "price" to value, "time" to time,
            "note" to "Recompensas do dia (central de ganhos da 99: R$ ${"%.2f".format(rewards)}, total R$ ${"%.2f".format(total)})"))
        updateFlag(t, "autoRewards", true)
        return value
    }

    @Synchronized
    private fun updateFlag(time: Long, key: String, v: Any) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time") != time) continue
            o.put(key, v); saveHistory(arr); return
        }
    }

    /** Resultado do início: corrida iniciada, corrida anterior encerrada por inferência e corrida criada sem oferta. */
    data class StartResult(val started: Long?, val closedPrevious: Long?, val created: Boolean)

    /** Corrida aceita em aberto: na ida ao embarque (aceita há até 45 min, sem início) e/ou já em viagem (início há até 3 h). */
    data class OpenTrips(val toPickup: Boolean, val onTrip: Boolean)

    /**
     * INÍCIO com regra de corrida encadeada (ver [pickTripToStart]). [strong]: PIN / toque em "Iniciar"; [passenger]:
     * nome do PIN. PIN sem corrida aceita a iniciar = corrida encadeada sem oferta lida ("Solicitações seguidas" da 99,
     * 22/11 Danie e Áurea): cria o card para a corrida contar, com valor a preencher.
     */
    @Synchronized
    fun markTripStartedChained(source: String, atMs: Long, via: String, strong: Boolean, passenger: String?,
                               allowCreate: Boolean = true): StartResult {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val (target, open) = pickTripToStart(arr, source, atMs, strong, passenger)
        var closed: Long? = null
        if (open != null) {
            closeInferred(open, atMs, "início da corrida seguinte")
            closed = open.optLong("time")
        }
        if (target == null) {
            if (closed != null) saveHistory(arr)
            // Sem passageiro (tela/toque): regra antiga, que também cobre reservas — só sem corrida aberta
            if (!strong || passenger == null) {
                // Corrida aberta: sinal fraco não começa outra pela regra antiga (deixava a anterior aberta)
                val started = if (open == null && (closed != null || !hasOpenStartedTrip(arr, source, atMs))) markTripStarted(source, atMs, via) else null
                // Início de corrida que o Amigão não pegou (aceite não visto): card vazio já iniciado agora; o fim fecha
                // e dá o tempo — o motorista só informa valor e distância (pop-up no fim)
                if (allowCreate && started == null && open == null && closed == null && canStartWithoutAcceptIn(arr, source, atMs)) {
                    val t = addAcceptedWithoutOffer(source, atMs, "início sem aceite visto",
                        "Corrida iniciada sem aceite visto — informe valor e distância (o tempo vem do início e do fim)") { c ->
                        c.put("tripStartedAt", atMs).put("tripStartedAtText", formatDateTime(atMs)).put("tripStartedVia", via)
                        if (c.optDouble("price", 0.0) <= 0.0) c.put("offerUnread", true).put("needsFill", true)
                    }
                    return StartResult(t, null, true)
                }
                return StartResult(started, closed, false)
            }
            // PIN repetido do mesmo passageiro (já iniciado): nada a criar
            if (isRecentStartedSame(arr, source, passenger, atMs)) return StartResult(null, closed, false)
            recentOpenStart(arr, source, atMs)?.let { o ->
                if (o.optString("passengerName", "").isBlank()) { o.put("passengerName", passenger); saveHistory(arr) }
                return StartResult(null, closed, false)
            }
            // Card completo (km/min/R$ zerados, a preencher; na 99, o card encadeado tocado, se guardado)
            val t = addAcceptedWithoutOffer(source, atMs, "PIN sem oferta",
                "Corrida encadeada sem oferta lida (PIN de $passenger) — preencha o valor") { c ->
                c.put("tripStartedAt", atMs).put("tripStartedAtText", formatDateTime(atMs))
                    .put("tripStartedVia", via).put("passengerName", passenger)
                if (c.optDouble("price", 0.0) <= 0.0) c.put("offerUnread", true).put("needsFill", true)
            }
            return StartResult(t, closed, true)
        }
        target.put("tripStartedAt", atMs).put("tripStartedAtText", formatDateTime(atMs)).put("tripStartedVia", via)
        if (passenger != null) target.put("passengerName", passenger)
        saveHistory(arr)
        return StartResult(target.optLong("time"), closed, false)
    }

    /**
     * 99: "Finalizar corrida" deslizado prova uma corrida concluída. Encerra a iniciada; senão a aceita sem início
     * (início inferido); senão — oferta nunca lida, aceite e PIN não vistos (26/11 13:35–13:50) — cria o card com
     * aceite/início inferidos em [navSince] (1ª tela de navegação depois do fim anterior) e valor a preencher (a tela
     * final "Valor da corrida" preenche). Retorna "concluída", "inferida", "criada".
     */
    @Synchronized
    fun markFinalized99(atMs: Long, navSince: Long, via: String? = null): String {
        if (markTripEnded("99", atMs, onlyStarted = true, via = via)) return "realizada"
        if (markTripEnded("99", atMs, onlyStarted = false, via = via)) return "inferida"
        val arr = JSONArray(prefs.getString("history", "[]"))
        recentlyEnded99(arr, atMs)?.let { o ->
            // Visto antes do fim gravado: o botão sumiu ali (fim mais preciso que a tela de avaliação), salvo card editado
            if (atMs < o.optLong("tripEndedAt") && o.optBoolean("edited", false)) return "repetida"
            val from = if (!o.isNull("tripStartedAt") && o.optLong("tripStartedAt", 0L) > 0L) o.optLong("tripStartedAt") else o.optLong("time")
            o.put("tripEndedAt", atMs).put("tripEndedAtText", formatDateTime(atMs))
                .put("actualDurationMin", ((atMs - from) / 60000L).toInt().coerceAtLeast(1))
            if (via != null) o.put("tripEndedVia", via)
            saveHistory(arr)
            return "repetida"
        }
        val from = if (navSince in 1 until atMs && atMs - navSince <= 3 * 3600_000L) navSince else atMs
        addAcceptedWithoutOffer("99", from, "inferido: Finalizar sem oferta",
            "Corrida sem oferta lida (\"Finalizar corrida\" visto) — confira o valor") { card ->
            card.put("tripStartedAt", from).put("tripStartedAtText", formatDateTime(from)).put("tripStartedVia", "inferido")
                .put("tripEndedAt", atMs).put("tripEndedAtText", formatDateTime(atMs)).put("tripEndedVia", via ?: JSONObject.NULL)
                .put("actualDurationMin", ((atMs - from) / 60000L).toInt().coerceAtLeast(1))
                .put("offerUnread", true).put("needsFill", true)
        }
        return "criada"
    }

    /**
     * Valor do "Histórico de corridas" da 99 ([at] = horário da lista ≈ aceite) no card SEM valor (aceite sem oferta lida,
     * "Solicitações seguidas" — 27/11 cinco cards ficaram com R$ 0): a corrida da 99 aceita entre 3 min antes e 15 min
     * depois, a mais próxima. Nunca troca um valor já preenchido, e não repete um valor que já está em card próximo.
     * Retorna o "time" do card preenchido.
     */
    @Synchronized
    fun fillPriceFromHistory99(at: Long, value: Double): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        var best: JSONObject? = null
        var bestDist = Long.MAX_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals("99", ignoreCase = true) || !liveAccepted(o)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val acc = if (!o.isNull("acceptedAt") && o.optLong("acceptedAt", 0L) > 0L) o.optLong("acceptedAt") else o.optLong("time")
            if (acc < at - 3 * 60_000L || acc > at + 15 * 60_000L) continue
            if (kotlin.math.abs(o.optDouble("price", 0.0) - value) < 0.01) return null
            if (o.optDouble("price", 0.0) > 0.0) continue
            if (!o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L) continue
            // Card com início (a corrida feita) antes do duplicado sem início (27/11 07:00 no tablet, 07:03 no celular)
            val started = !o.isNull("tripStartedAt") && o.optLong("tripStartedAt", 0L) > 0L
            val d = kotlin.math.abs(acc - at) + if (started) 0L else 60 * 60_000L
            if (d < bestDist) { best = o; bestDist = d }
        }
        val t = best?.optLong("time") ?: return null
        return if (updateHistoryItem(t, mapOf("price" to value))) t else null
    }

    /**
     * O "time" identifica o card (edição, cancelamento, sincronização): dois cards no mesmo instante se confundiam
     * (26/11 09:37:00, o card manual e o criado pela taxa de deslocamento — um sumiu na sincronização). Avança 1 ms.
     */
    @Synchronized
    fun uniqueTime(t: Long): Long {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val used = (0 until arr.length()).map { arr.getJSONObject(it).optLong("time") }.toHashSet()
        var x = t
        while (x in used) x++
        return x
    }

    /**
     * 99 com corrida em andamento: card da oferta encadeada tocado (aceite). Fica guardado, por até
     * [CHAINED_TAP_TTL_MS], até a próxima corrida aceita sem oferta usá-lo ("Chegue antes de", PIN, "Finalizar
     * corrida"); outro toque em card o substitui.
     */
    @Synchronized
    fun setChainedTap99(offer: Offer, offerAt: Long, tapAt: Long) {
        val o = JSONObject().put("price", offer.price).put("pickupKm", offer.pickupKm).put("pickupMin", offer.pickupMin)
            .put("tripKm", offer.tripKm).put("tripMin", offer.tripMin).put("rating", offer.rating ?: JSONObject.NULL)
            .put("pickupAddress", offer.pickupAddress ?: JSONObject.NULL).put("dropoffAddress", offer.dropoffAddress ?: JSONObject.NULL)
            .put("stopCount", offer.stopCount).put("offerAt", offerAt).put("tapAt", tapAt)
        prefs.edit().putString(KEY_CHAINED_TAP_99, o.toString()).apply()
    }

    /**
     * Card encadeado guardado, se ainda vale. Velho demais (ver [chainedTapFresh]) é descartado: em 10/12 um toque
     * de 09/12 14:33 (R$ 11,50) ficou guardado, travou o aceite da oferta lida R$ 12,00 e virou card falso de ontem.
     */
    @Synchronized
    fun chainedTap99(now: Long = System.currentTimeMillis()): JSONObject? {
        val b = prefs.getString(KEY_CHAINED_TAP_99, null)?.let { try { JSONObject(it) } catch (_: Exception) { null } } ?: return null
        if (chainedTapFresh(b.optLong("tapAt", 0L), now)) return b
        clearChainedTap99()
        DiagLog.log("99-TOQUE", "card tocado às ${formatDateTime(b.optLong("tapAt", 0L))} (R$ ${b.optDouble("price", 0.0)}) " +
            "guardado há mais de ${CHAINED_TAP_TTL_MS / 60_000L} min: descartado")
        return null
    }

    private fun clearChainedTap99() { prefs.edit().remove(KEY_CHAINED_TAP_99).apply() }

    /** Esquece o card tocado guardado ([why]: a 99 ficou offline — não há próxima corrida para ele). */
    @Synchronized
    fun discardChainedTap99(why: String) {
        val b = prefs.getString(KEY_CHAINED_TAP_99, null)?.let { try { JSONObject(it) } catch (_: Exception) { null } } ?: return
        clearChainedTap99()
        DiagLog.log("99-TOQUE", "card tocado às ${formatDateTime(b.optLong("tapAt", 0L))} (R$ ${b.optDouble("price", 0.0)}) descartado: $why")
    }

    private class TapUse(val card: JSONObject, val isNew: Boolean, val tapAt: Long)

    /** Consome o card tocado guardado: o card da oferta em [arr] (lida e não aceita) ou um novo com os dados dela. */
    private fun takeChainedTap99(arr: JSONArray): TapUse? {
        val b = chainedTap99() ?: return null
        clearChainedTap99()
        val price = b.optDouble("price", 0.0)
        if (price <= 0.0) return null
        val offerAt = b.optLong("offerAt", 0L)
        val tapAt = b.optLong("tapAt", 0L)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals("99", ignoreCase = true) || o.optBoolean("accepted", false)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val t = o.optLong("time", 0L)
            if (t < offerAt - 60_000L || t > tapAt + 5_000L) continue
            if (kotlin.math.abs(o.optDouble("price", 0.0) - price) < 0.15) return TapUse(o, false, tapAt)
        }
        fun str(k: String) = if (b.isNull(k)) null else b.optString(k).takeIf { it.isNotBlank() }
        val offer = Offer(source = "99", price = price, pickupKm = b.optDouble("pickupKm", 0.0), pickupMin = b.optInt("pickupMin", 0),
            tripKm = b.optDouble("tripKm", 0.0), tripMin = b.optInt("tripMin", 0),
            rating = if (b.isNull("rating")) null else b.optDouble("rating"),
            pickupAddress = str("pickupAddress"), dropoffAddress = str("dropoffAddress"), stopCount = b.optInt("stopCount", 0))
        val card = buildHistoryItem(offer, DecisionEngine.evaluate(offer, settings()), uniqueTime(tapAt), accepted = true)
            .put("type", "ride").put("auto", true).put("entryType", "offer")
        return TapUse(card, true, tapAt)
    }

    /** Card de corrida ACEITA cuja oferta não foi lida: valor/km zerados, a preencher (tela final da 99 ou à mão). */
    @Synchronized
    fun addAcceptedWithoutOffer(source: String, acceptedAt: Long, via: String, note: String, extra: (JSONObject) -> Unit = {}): Long {
        val arr = JSONArray(prefs.getString("history", "[]"))
        // 99: card encadeado tocado e guardado — a corrida é ela, com o valor do card
        val tap = if (source.equals("99", ignoreCase = true)) takeChainedTap99(arr) else null
        if (tap != null) {
            val c = tap.card
            c.put("accepted", true).put("acceptedAt", tap.tapAt).put("acceptedAtText", formatDateTime(tap.tapAt))
                .put("acceptedVia", "toque no card ($via)")
                .put("note", "Corrida encadeada: valor do card tocado às ${formatDateTime(tap.tapAt)} ($via)")
            extra(c)
            saveHistory(if (tap.isNew) insertByTime(arr, c) else arr)
            return c.optLong("time", tap.tapAt)
        }
        val time = uniqueTime(acceptedAt)
        val offer = Offer(source = source, price = 0.0, pickupKm = 0.0, pickupMin = 0, tripKm = 0.0, tripMin = 0, rating = null)
        val card = buildHistoryItem(offer, DecisionEngine.evaluate(offer, settings()), time, accepted = true)
            .put("perHour", 0.0).put("hourStatus", "REGULAR")
            .put("type", "ride").put("auto", true).put("entryType", "offer")
            .put("price", 0.0).put("accepted", true).put("acceptedAt", acceptedAt).put("acceptedAtText", formatDateTime(acceptedAt))
            .put("acceptedVia", via).put("note", note)
        extra(card)
        saveHistory(insertByTime(arr, card))
        return card.optLong("time", acceptedAt)
    }

    /**
     * Uber deu a viagem de um toque em "Aceitar" SEM oferta lida (09/12 06:49: Uber aberta da janela minimizada e aceite
     * em segundos — a corrida inteira se perdia: início, fim e ganhos sem card). Aceita no instante do toque a oferta lida
     * logo depois dele ([findOfferReadAfterTap]); sem ela, cria o card da corrida — valor da "Viagem encontrada"
     * ([screenPrice]) ou, sem ele, dos ganhos do dia ([onDayEarnings]); trechos pela tela ([fillUnreadLeg]); endereços
     * pela navegação ([confirmNavAddress]). Retorna o "time" do card aceito/criado; null se a oferta já estava aceita.
     */
    @Synchronized
    fun acceptUnreadTap(source: String, tapAt: Long, via: String, passenger: String?, screenPrice: Double?): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        findOfferReadAfterTap(arr, source, tapAt, screenPrice)?.let { o ->
            o.put("accepted", true).put("acceptedAt", tapAt).put("acceptedAtText", formatDateTime(tapAt))
                .put("acceptedVia", "$via (oferta lida depois do toque)").put("acceptConfirmedVia", via)
            if (!passenger.isNullOrBlank() && o.optString("passengerName", "").isBlank()) o.put("passengerName", passenger)
            saveHistory(arr)
            return o.optLong("time")
        }
        val price = screenPrice?.takeIf { it > 0.0 }
        return addAcceptedWithoutOffer(source, tapAt, "$via (oferta não lida)",
            if (price != null) "Corrida aceita sem oferta lida — valor da tela \"Viagem encontrada\"; trechos pela navegação"
            else "Corrida aceita sem oferta lida — valor pelos ganhos do dia; trechos pela navegação") { c ->
            c.put("offerUnread", true)
            if (!passenger.isNullOrBlank()) c.put("passengerName", passenger)
            if (price != null) { c.put("price", price).put("priceVia", "tela"); reevaluate(c) }
        }
    }

    /**
     * Trecho lido na tela da Uber no card criado sem oferta ([acceptUnreadTap]): [pickup] = ida ao embarque ("Encontro
     * com", antes do início), senão a viagem ("Destino de", depois do início). Só preenche o que está zerado — a 1ª
     * leitura é a do trecho inteiro. Retorna o "time" do card quando preencheu.
     */
    @Synchronized
    fun fillUnreadLeg(source: String, pickup: Boolean, km: Double, min: Int, atMs: Long = System.currentTimeMillis()): Long? {
        if (km <= 0.0 && min <= 0) return null
        val arr = JSONArray(prefs.getString("history", "[]"))
        fun at(o: JSONObject, k: String) = if (o.has(k) && !o.isNull(k)) o.optLong(k, 0L) else 0L
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            // A aceita mais recente decide: só o card criado sem oferta, ainda aberto
            if (!o.optBoolean("offerUnread", false) || at(o, "tripEndedAt") > 0L || at(o, "canceledAt") > 0L) return null
            val started = at(o, "tripStartedAt") > 0L
            if (pickup == started) return null
            val (kKm, kMin) = if (pickup) "pickupKm" to "pickupMin" else "tripKm" to "tripMin"
            if (o.optDouble(kKm, 0.0) > 0.0 || o.optInt(kMin, 0) > 0) return null
            o.put(kKm, km).put(kMin, min)
            reevaluate(o)
            saveHistory(arr)
            return o.optLong("time")
        }
        return null
    }

    /** [card] na posição cronológica do histórico (mais recente primeiro): o card criado depois pode ter "time" antigo. */
    private fun insertByTime(arr: JSONArray, card: JSONObject): JSONArray {
        val t = card.optLong("time", 0L)
        val out = JSONArray()
        var placed = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!placed && o.optLong("time", 0L) < t) { out.put(card); placed = true }
            out.put(o)
        }
        if (!placed) out.put(card)
        return out
    }

    /** A aceita mais recente da plataforma está aberta (sem fim nem cancelamento, aceita há até 3 h)? */
    @Synchronized
    fun hasOpenAccepted(source: String, atMs: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val done = { k: String -> !o.isNull(k) && o.optLong(k, 0L) > 0L }
            return !done("tripEndedAt") && !done("canceledAt") && atMs - o.optLong("time", 0L) <= 3 * 3600_000L
        }
        return false
    }

    /** Há corrida aceita em curso? Iniciada e sem fim, ou aceita há até 45 min sem início (a caminho do embarque). */
    @Synchronized
    fun hasActiveAcceptedTrip(source: String, atMs: Long): Boolean = hasActiveAcceptedTrip(JSONArray(prefs.getString("history", "[]")), source, atMs)

    fun isChainedAccept(source: String, atMs: Long): Boolean = isChainedAcceptIn(JSONArray(prefs.getString("history", "[]")), source, atMs)

    /**
     * Ajuste dos marcadores combinado em 09/12 ([RideMarkers.migrate1570]), uma vez por aparelho. Salva como mudança
     * compartilhada (com hora): o outro aparelho, se ainda não aplicou, recebe na sincronização.
     */
    @Synchronized
    fun migrateRideMarkers1570() {
        if (prefs.getBoolean("markers_mig_1570", false)) return
        val s = settings()
        val next = RideMarkers.migrate1570(s.rideMarkersJson)
        if (next != null) save(s.copy(rideMarkersJson = next))
        prefs.edit().putBoolean("markers_mig_1570", true).apply()
        DiagLog.log("MARCADOR", if (next != null) "marcadores ajustados (09/12): 99 início pelo PIN, 99 fim quando o botão some, " +
            "inDrive avaliação sem título, Uber Comfort" else "ajuste dos marcadores de 09/12: nada a mudar")
    }

    /**
     * Ajuste dos marcadores da 99 autorizado em 11/12 ([RideMarkers.migrate1112]), uma vez por aparelho, como o de 09/12:
     * salvo como mudança compartilhada, o outro aparelho recebe na sincronização.
     */
    @Synchronized
    fun migrateRideMarkers1112() {
        if (prefs.getBoolean("markers_mig_1112", false)) return
        val s = settings()
        val next = RideMarkers.migrate1112(s.rideMarkersJson)
        if (next != null) save(s.copy(rideMarkersJson = next))
        prefs.edit().putBoolean("markers_mig_1112", true).apply()
        DiagLog.log("MARCADOR", if (next != null) "marcadores da 99 ajustados (11/12): início quando o \"Iniciar corrida\" some, " +
            "2º início pelo PIN, 2º fim pela tela de avaliação" else "ajuste dos marcadores de 11/12: nada a mudar")
    }

    /**
     * Ajuste da 99 combinado em 14/12 ([RideMarkers.migrate1412]), uma vez por aparelho: só acrescenta as telas da cobrança
     * em dinheiro ao 2º fim. Salvo como mudança compartilhada, o outro aparelho recebe na sincronização.
     */
    /**
     * Ajuste da 99 autorizado em 17/12 ([RideMarkers.migrate1712]), uma vez por aparelho: só acrescenta "Ótima corrida" e
     * "Deixe um elogio" ao 2º fim. Salvo como mudança compartilhada, o outro aparelho recebe na sincronização.
     */
    @Synchronized
    fun migrateRideMarkers1712() {
        if (prefs.getBoolean("markers_mig_1712", false)) return
        val s = settings()
        val next = RideMarkers.migrate1712(s.rideMarkersJson)
        if (next != null) save(s.copy(rideMarkersJson = next))
        prefs.edit().putBoolean("markers_mig_1712", true).apply()
        DiagLog.log("MARCADOR", if (next != null) "marcadores da 99 acrescidos (17/12): 2º fim também por \"Ótima corrida\" e " +
            "\"Deixe um elogio\"" else "ajuste dos marcadores de 17/12: nada a mudar")
    }

    @Synchronized
    fun migrateRideMarkers1412() {
        if (prefs.getBoolean("markers_mig_1412", false)) return
        val s = settings()
        val next = RideMarkers.migrate1412(s.rideMarkersJson)
        if (next != null) save(s.copy(rideMarkersJson = next))
        prefs.edit().putBoolean("markers_mig_1412", true).apply()
        DiagLog.log("MARCADOR", if (next != null) "marcadores da 99 acrescidos (14/12): 2º fim também pela cobrança em dinheiro " +
            "(\"Cobrar do passageiro\", \"O passageiro pagou\")" else "ajuste dos marcadores de 14/12: nada a mudar")
    }

    /**
     * Correção do histórico autorizada pelo motorista em 10/12, uma vez por aparelho (só age se os cards ainda estão como
     * os erros deixaram; o que veio corrigido do outro aparelho fica como está):
     * - inDrive Gabrielly R$ 25: apaga o card duplicado das 13:29 e acerta o das 13:15 (início 13:21:47, fim 13:32:34);
     * - 99: apaga o card falso de 09/12 14:33:50 (R$ 11,50, toque guardado que travou o aceite de 10/12).
     * Grava pelos caminhos normais (excluir/editar), que sincronizam com o outro aparelho.
     */
    @Synchronized
    fun fixHistory1012() {
        if (prefs.getBoolean("history_fix_1012", false)) return
        prefs.edit().putBoolean("history_fix_1012", true).apply()
        val dup = 1796920165825L; val real = 1796919306327L; val fake99 = 1796837630178L
        val startAt = 1796919707471L; val endAt = 1796920354275L
        val arr = JSONArray(prefs.getString("history", "[]"))
        fun card(t: Long): JSONObject? = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optLong("time") == t }
        val del = ArrayList<Long>()
        card(dup)?.takeIf { it.optString("source") == "inDrive" && it.optDouble("price") == 25.0 }?.let { del.add(dup) }
        card(fake99)?.takeIf { it.optString("source") == "99" && it.optDouble("price") == 11.5 && it.isNull("tripEndedAt") }?.let { del.add(fake99) }
        val fixReal = card(real)?.let { it.optString("source") == "inDrive" && it.optLong("tripEndedAt") == startAt } == true
        val gone = if (del.isNotEmpty()) deleteHistoryItems(del) else 0
        if (fixReal) updateHistoryItem(real, mapOf("tripStartedAt" to startAt, "tripEndedAt" to endAt))
        DiagLog.log("HISTORICO", "correção autorizada de 10/12: $gone card(s) apagado(s)" +
            (if (fixReal) "; inDrive R$ 25 das 13:15 com início 13:21:47 e fim 13:32:34" else "; card das 13:15 já estava certo"))
    }

    /**
     * 3ª correção autorizada em 10/12: Uber R$ 17,08 (Bruna, 06:38) com início real às 06:45:11 e fim às 06:58:24 (o
     * início 06:40:11 era o toque que abriu o chat). Uma vez por aparelho, só se o card ainda está com o fim 06:52.
     */
    @Synchronized
    fun fixHistory1012c() {
        if (prefs.getBoolean("history_fix_1012c", false)) return
        prefs.edit().putBoolean("history_fix_1012c", true).apply()
        val t = 1796895506274L
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optLong("time") == t }
        if (o == null || o.optString("source") != "Uber" || o.optLong("tripEndedAt") != 1796896320000L) {
            DiagLog.log("HISTORICO", "correção autorizada de 10/12 (Uber R$ 17,08): card já estava certo")
            return
        }
        updateHistoryItem(t, mapOf("tripStartedAt" to 1796895911000L, "tripEndedAt" to 1796896704000L))
        val arr2 = JSONArray(prefs.getString("history", "[]"))
        (0 until arr2.length()).map { arr2.getJSONObject(it) }.firstOrNull { it.optLong("time") == t }?.let { c ->
            c.put("tripStartedVia", "editado").put("tripEndedVia", "editado")
            val elapsed = ((1796896704000L - c.optLong("acceptedAt", t)) / 60_000L).toInt().coerceAtLeast(1)
            val total = c.optInt("totalMin", 0)
            c.put("actualDurationMin", elapsed).put("durationDiffMin", elapsed - total)
                .put("durationArrow", when { elapsed < total -> "UP"; elapsed > total -> "DOWN"; else -> "EQUAL" })
            saveHistory(arr2)
        }
        DiagLog.log("HISTORICO", "correção autorizada de 10/12: Uber R$ 17,08 das 06:38 com início 06:45:11 e fim 06:58:24")
    }

    /** Desfaz o início falso (ver [falseStartIn]); a chegada fica. Retorna o "time" do card ou null. */
    @Synchronized
    fun undoFalseStart(source: String, startAt: Long): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = falseStartIn(arr, source, startAt) ?: return null
        o.put("tripStartedAt", JSONObject.NULL).put("tripStartedAtText", JSONObject.NULL).put("tripStartedVia", JSONObject.NULL)
        saveHistory(arr)
        return o.optLong("time")
    }

    fun isAcceptedFromOffer(source: String, offerAt: Long): Boolean =
        acceptedFromOfferIn(JSONArray(prefs.getString("history", "[]")), source, offerAt)

    /**
     * 2ª correção autorizada em 10/12: inDrive R$ 16,50 (Gisele, 15:27) foi CANCELADA pelo motorista às 15:27:53 (o
     * aviso foi ignorado; chegada/início 15:27:32 e fim 15:35:12 eram falsos). Uma vez por aparelho, só se o card
     * ainda está como o erro deixou.
     */
    @Synchronized
    fun fixHistory1012b() {
        if (prefs.getBoolean("history_fix_1012b", false)) return
        prefs.edit().putBoolean("history_fix_1012b", true).apply()
        val t = 1796927237752L; val falseEnd = 1796927713522L; val canceledAt = 1796927273214L
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optLong("time") == t }
        if (o == null || o.optString("source") != "inDrive" || o.optLong("tripEndedAt") != falseEnd) {
            DiagLog.log("HISTORICO", "correção autorizada de 10/12 (R$ 16,50): card já estava certo")
            return
        }
        for (k in listOf("arrivedAt", "tripStartedAt", "tripEndedAt")) o.put(k, JSONObject.NULL).put(k + "Text", JSONObject.NULL)
        for (k in listOf("arrivedVia", "tripStartedVia", "actualDurationMin", "durationDiffMin", "durationArrow")) o.put(k, JSONObject.NULL)
        o.put("canceledAt", canceledAt).put("canceledAtText", formatDateTime(canceledAt)).put("canceledBy", "motorista")
        o.put("edited", true)
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 10/12: inDrive R$ 16,50 das 15:27 cancelada pelo motorista às 15:27:53")
    }

    /**
     * Pedido do motorista em 11/12: a 99 R$ 11,90 das 08:30 NÃO foi cancelada (o aviso "ok, corrida cancelada" das
     * 08:43 era de um pedido novo) e o cancelamento desfeito à mão voltava pela sincronização. Tira o cancelamento uma
     * vez por aparelho, só se o card ainda está como o erro deixou; o carimbo "cancelEditedAt" segura a mudança.
     */
    @Synchronized
    fun fixHistory1112() {
        if (prefs.getBoolean("history_fix_1112", false)) return
        prefs.edit().putBoolean("history_fix_1112", true).apply()
        val t = 1796988645799L; val falseCancel = 1796989400784L
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optLong("time") == t }
        if (o == null || o.optString("source") != "99" || o.optLong("canceledAt") != falseCancel || o.optString("canceledBy") != "desconhecido") {
            DiagLog.log("HISTORICO", "correção autorizada de 11/12 (99 R$ 11,90): card já estava certo")
            return
        }
        o.put("canceledAt", JSONObject.NULL).put("canceledAtText", JSONObject.NULL).put("canceledBy", JSONObject.NULL)
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 11/12: 99 R$ 11,90 das 08:30 sem o cancelamento falso das 08:43")
    }

    /**
     * Pedido do motorista em 11/12 (print do "Ganhos aumentados"): a 99 R$ 19,80 das 12:26 pagou R$ 23,80 (tela das
     * 13:01:44, antes de o Amigão ler esse ajuste). Grava como o ajuste automático ([applyAdjustedPrice]), uma vez
     * por aparelho, só se o card ainda está com o estimado.
     */
    @Synchronized
    fun fixHistory1112b() {
        if (prefs.getBoolean("history_fix_1112b", false)) return
        prefs.edit().putBoolean("history_fix_1112b", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optLong("time") == 1797002779870L }
        if (o == null || o.optString("source") != "99" || kotlin.math.abs(o.optDouble("price", 0.0) - 19.8) >= 0.01 ||
            o.optDouble("listedPrice", 0.0) > 0.0) {
            DiagLog.log("HISTORICO", "ajuste de 11/12 (99 R$ 19,80 → R$ 23,80): card já estava certo")
            return
        }
        o.put("listedPrice", 19.8).put("finalValue", 23.8).put("price", 23.8)
        reevaluate(o)
        saveHistory(arr)
        DiagLog.log("HISTORICO", "ajuste de 11/12: 99 das 12:26 com o valor pago pela 99 (estimado R$ 19,80 → R$ 23,80)")
    }

    /**
     * Correção autorizada de 14/12 (99, celular), com as provas do diagnóstico. Cada card só muda se ainda estiver como o
     * diagnóstico mostrou (editado à mão depois, fica como está); no outro aparelho, o card já corrigido chega pela
     * sincronização e aqui não muda nada.
     * - R$ 14,20 (oferta das 10:06): o aceite das 10:23 veio da tela do próprio Amigão — desfeito.
     * - Elaine (aceita 07:43): o destino tinha virado embarque no início; embarque na Rua dos Corretores de Imóveis, 105.
     * - R$ 21,36 (aceita 09:27): fim às 09:52:23 ("Cobrar pagamento" lido uma vez), não às 09:59 da seguinte; com o fim
     *   perdido, a ida à corrida seguinte virou o destino às 09:53 — volta o da oferta, Rua José Santino da Silva, 119.
     * - Deise (R$ 23, aceita 07:36): cancelada pela passageira (chat às 07:42; a 99 voltou a "Buscando" às 07:43:03).
     */
    @Synchronized
    fun fixHistory1412() {
        if (prefs.getBoolean("history_fix_1412", false)) return
        prefs.edit().putBoolean("history_fix_1412", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val done = applyFix1412(arr, System.currentTimeMillis())
        if (done.isEmpty()) {
            DiagLog.log("HISTORICO", "correção autorizada de 14/12: os cards já estavam certos")
            return
        }
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 14/12: ${done.joinToString("; ")}")
    }

    /**
     * Uma vez por aparelho: marcador e texto reconhecido nos cards antigos, pelo diagnóstico ainda guardado
     * ([applyMarkerViaFromLog]). Só alcança os dias que ainda estão no diagnóstico (diag.log + 3 anteriores).
     */
    @Synchronized
    fun fixMarkerViaFromLog() {
        if (prefs.getBoolean("marker_via_backfill", false)) return
        prefs.edit().putBoolean("marker_via_backfill", true).apply()
        val dir = appContext.filesDir
        val lines = (3 downTo 1).map { java.io.File(dir, "diag.log.$it") }.plus(java.io.File(dir, "diag.log"))
            .filter { it.exists() }
            .flatMap { f -> try { f.readLines() } catch (_: Exception) { emptyList() } }
        val arr = JSONArray(prefs.getString("history", "[]"))
        val changed = applyMarkerViaFromLog(arr, lines)
        if (changed.isNotEmpty()) saveHistory(arr)
        DiagLog.log("HISTORICO", "marcador e texto reconhecido recuperados do diagnóstico em ${changed.size} card(s)")
    }

    /** Correção autorizada de 21/12 ([HistoryFix2112]); os cards de antes ficam em "history_fix_2112.json" (arquivos do app). */
    @Synchronized
    fun fixHistory2112() {
        if (prefs.getBoolean("history_fix_2112", false)) return
        prefs.edit().putBoolean("history_fix_2112", true).apply()
        val arr = historyArray()
        val gone = JSONObject(deletedJson()).keys().asSequence().mapNotNull { it.toLongOrNull() }.toSet()
        val r = HistoryFix2112.apply(arr, gone) { t, v, note -> bonusCardJson(t, "99", v, note) }
        if (r.isEmpty) { DiagLog.log("HISTORICO", "correção autorizada de 21/12: os cards já estavam certos"); return }
        try { java.io.File(appContext.filesDir, "history_fix_2112.json").writeText(r.before.toString()) } catch (_: Exception) {}
        r.recalc.forEach { reevaluate(it) }
        val (out, removed) = withoutTimes(arr, r.deleted)
        saveHistory(out)
        if (removed.isNotEmpty()) {
            val del = JSONObject(deletedJson())
            removed.forEach { del.put(it.toString(), System.currentTimeMillis()) }
            prefs.edit().putString("history_deleted", del.toString()).apply()
        }
        DiagLog.log("HISTORICO", "correção autorizada de 21/12: ${r.changed.size} card(s) alterado(s), ${removed.size} excluído(s)")
        for (l in r.log) DiagLog.log("HISTORICO", "21/12: $l")
    }

    /**
     * Correção autorizada na noite de 21/12 ([HistoryFix2112b]): Uber 15:26 em um card só, Uber 16:04 excluído, taxa de 1% do
     * inDrive. Os cards de antes ficam em "history_fix_2112b.json". O card de recompensas da 99 de 21/12, que você excluiu duas
     * vezes, não volta mais.
     */
    @Synchronized
    fun fixHistory2112b() {
        if (prefs.getBoolean("history_fix_2112b", false)) return
        prefs.edit().putBoolean("history_fix_2112b", true).apply()
        val day = Campaign99.startOfDay(HistoryFix2112b.UBER_1527)
        val off = try { JSONArray(prefs.getString("rewards99_off", "[]")) } catch (_: Exception) { JSONArray() }
        if ((0 until off.length()).none { off.optLong(it) == day }) prefs.edit().putString("rewards99_off", off.put(day).toString()).apply()
        val arr = historyArray()
        val r = HistoryFix2112b.apply(arr)
        if (r.isEmpty) { DiagLog.log("HISTORICO", "correção autorizada de 21/12 (noite): os cards já estavam certos"); return }
        try { java.io.File(appContext.filesDir, "history_fix_2112b.json").writeText(r.before.toString()) } catch (_: Exception) {}
        r.changed.forEach { reevaluate(it) }
        val (out, removed) = withoutTimes(arr, r.deleted)
        saveHistory(out)
        if (removed.isNotEmpty()) {
            val del = JSONObject(deletedJson())
            removed.forEach { del.put(it.toString(), System.currentTimeMillis()) }
            prefs.edit().putString("history_deleted", del.toString()).apply()
        }
        DiagLog.log("HISTORICO", "correção autorizada de 21/12 (noite): ${r.changed.size} card(s) alterado(s), ${removed.size} excluído(s)")
        for (l in r.log) DiagLog.log("HISTORICO", "21/12 noite: $l")
    }

    @Synchronized
    fun fixHistory1512() {
        if (prefs.getBoolean("history_fix_1512", false)) return
        prefs.edit().putBoolean("history_fix_1512", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val (changed, gone) = applyFix1512(arr)
        if (changed.isEmpty() && gone.isEmpty()) {
            DiagLog.log("HISTORICO", "correção autorizada de 15/12 (valores da 99): os cards já estavam certos")
            return
        }
        changed.forEach { reevaluate(it) }
        val (out, removed) = withoutTimes(arr, gone)
        saveHistory(out)
        if (removed.isNotEmpty()) {
            val del = JSONObject(deletedJson())
            removed.forEach { del.put(it.toString(), System.currentTimeMillis()) }
            prefs.edit().putString("history_deleted", del.toString()).apply()
        }
        DiagLog.log("HISTORICO", "correção autorizada de 15/12 (valores da 99): " +
            (changed.map { "card ${formatDateTime(it.optLong("time"))} R$ ${"%.2f".format(it.optDouble("listedPrice"))} → R$ ${"%.2f".format(it.optDouble("price"))}" } +
                removed.map { "card duplicado ${formatDateTime(it)} excluído" }).joinToString("; "))
    }

    fun fixHistory1512b() {
        if (prefs.getBoolean("history_fix_1512b", false)) return
        prefs.edit().putBoolean("history_fix_1512b", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = applyFix1512b(arr, System.currentTimeMillis())
        if (o == null) {
            DiagLog.log("HISTORICO", "correção autorizada de 15/12 (aceite de R\$ 14,80): o card já estava certo")
            return
        }
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 15/12 (aceite de R\$ 14,80): card ${formatDateTime(o.optLong("time"))} " +
            "volta a oferta não aceita (o aviso \"Chegue antes de 10:34\" era da corrida de R\$ 10,90)")
    }

    fun fixHistory1412c() {
        if (prefs.getBoolean("history_fix_1412c", false)) return
        prefs.edit().putBoolean("history_fix_1412c", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val done = applyFix1412c(arr, System.currentTimeMillis())
        if (done.isEmpty()) {
            DiagLog.log("HISTORICO", "correção autorizada de 14/12 (aceite de R$ 7,60): os cards já estavam certos")
            return
        }
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 14/12 (aceite de R$ 7,60): " + done.joinToString("; "))
    }

    fun fixHistory1412b() {
        if (prefs.getBoolean("history_fix_1412b", false)) return
        prefs.edit().putBoolean("history_fix_1412b", true).apply()
        val arr = JSONArray(prefs.getString("history", "[]"))
        val changed = applyFix1412b(arr)
        if (changed.isEmpty()) {
            DiagLog.log("HISTORICO", "correção autorizada de 14/12 (valores): os cards já estavam certos")
            return
        }
        changed.forEach { reevaluate(it) }
        saveHistory(arr)
        DiagLog.log("HISTORICO", "correção autorizada de 14/12 (valores): " +
            changed.joinToString("; ") { "card ${formatDateTime(it.optLong("time"))} R$ ${"%.2f".format(it.optDouble("listedPrice"))} → R$ ${"%.2f".format(it.optDouble("price"))}" })
    }

    /** Corrida da plataforma aceita depois de [atMs]? ([acceptedAfterIn]) */
    fun acceptedAfter(source: String, atMs: Long): Boolean =
        acceptedAfterIn(JSONArray(prefs.getString("history", "[]")), source, atMs)

    /** Há quanto tempo foi aceita a corrida que um aviso de cancelamento sem autor cancelaria ([genericCancelTargetAge]). */
    fun genericCancelAge(source: String, atMs: Long): Long? =
        genericCancelTargetAge(JSONArray(prefs.getString("history", "[]")), source, atMs)

    /** Nome do passageiro da aceita mais recente da plataforma (null se não houver). */
    fun activePassenger(source: String): String? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            if (o.optBoolean("reservation", false) || o.optString("entryType", "offer") == "bonus") continue
            return o.optString("passengerName", "").takeIf { it.isNotBlank() && it != "null" }
        }
        return null
    }

    fun openAcceptedWithoutPickup(source: String, atMs: Long): Long? =
        openAcceptedWithoutPickupIn(JSONArray(prefs.getString("history", "[]")), source, atMs)

    /** Card do histórico pelo "time" (cópia). */
    fun historyItemJson(time: Long): JSONObject? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optLong("time", 0L) == time }?.let { return it }
        return null
    }

    /** Fim de corrida: card sem dados a pedir de novo no pop-up ([cardToAskAfterEndIn]); já marcado como pedido. */
    @Synchronized
    fun cardToAskAfterEnd(atMs: Long): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = cardToAskAfterEndIn(arr, atMs) ?: return null
        o.put("fillAskedAtEnd", true)
        // Tempo pelos horários vistos (aceite, início, fim): no pop-up só faltam valor e distância
        if (o.optInt("pickupMin", 0) + o.optInt("tripMin", 0) <= 0) minutesFromStamps(o, previousEndIn(arr, o))?.let { (p, t) ->
            o.put("pickupMin", p).put("tripMin", t).put("minutesVia", "horários")
            reevaluate(o)
        }
        saveHistory(arr)
        return if (missingData(o)) o.optLong("time") else null
    }

    /**
     * Pop-up "Preencher card": valor, distância percorrida e tempo total (null = em branco, não mexe). Os totais são
     * divididos em trechos por [splitTotals]; recalcula R$/km, R$/hora e semáforo. O card deixa de pedir preenchimento.
     */
    @Synchronized
    /**
     * Pop-up "Preencher card". [pickup]/[dropoff]: endereços lidos do print escolhido ("Usar este print"): entram só no campo
     * vazio, pela regra do endereço, e nunca no digitado ou no do GPS. [via]: "pop-up" (digitado) ou "print".
     */
    fun fillCard(time: Long, price: Double?, totalKm: Double?, totalMin: Int?, pickup: String? = null, dropoff: String? = null,
                 via: String = "pop-up"): Boolean {
        val o = historyItemJson(time) ?: return false
        val legs = splitTotals(o.optDouble("pickupKm", 0.0), o.optInt("pickupMin", 0), totalKm, totalMin,
            o.optDouble("tripKm", 0.0), o.optInt("tripMin", 0))
        val m = HashMap<String, Any?>()
        price?.takeIf { it > 0.0 }?.let { m["price"] = it }
        if (totalKm != null && totalKm > 0.0) { m["pickupKm"] = legs.pickupKm; m["tripKm"] = legs.tripKm }
        if (totalMin != null && totalMin > 0) { m["pickupMin"] = legs.pickupMin; m["tripMin"] = legs.tripMin }
        if (!updateHistoryItem(time, m)) return false
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            if (c.optLong("time", 0L) != time) continue
            c.remove("needsFill")
            c.put("filledVia", via).put("filledAt", System.currentTimeMillis())
            PrintFill.applyAddresses(c, pickup, dropoff)
            saveHistory(arr)
            break
        }
        return true
    }

    private fun isRecentStartedSame(arr: JSONArray, source: String, passenger: String?, atMs: Long): Boolean {
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            val st = if (o.isNull("tripStartedAt")) 0L else o.optLong("tripStartedAt", 0L)
            if (st > 0L && atMs - st < 3 * 3600_000L && samePassenger(o.optString("passengerName", ""), passenger)) return true
        }
        return false
    }

    /** Fecha uma corrida aberta por inferência (a seguinte começou): conta como concluída, marcada como inferida. */
    private fun closeInferred(o: JSONObject, atMs: Long, why: String) {
        val acceptedAt = if (!o.isNull("acceptedAt")) o.optLong("acceptedAt", 0L) else 0L
        val from = if (acceptedAt > 0L) acceptedAt else o.optLong("time", atMs)
        o.put("tripEndedAt", atMs).put("tripEndedAtText", formatDateTime(atMs)).put("tripEndedVia", "inferido: $why")
        o.put("actualDurationMin", ((atMs - from) / 60000L).toInt().coerceAtLeast(1))
    }

    @Synchronized
    fun markTripStarted(source: String, atMs: Long = System.currentTimeMillis(), via: String = "tela"): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        var target: JSONObject? = null
        var reservationTarget: JSONObject? = null
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!liveAccepted(o)) continue
            val started = !o.isNull("tripStartedAt") && o.optLong("tripStartedAt", 0L) > 0L
            val ended = (!o.isNull("tripEndedAt") && o.optLong("tripEndedAt", 0L) > 0L) ||
                (o.has("canceledAt") && !o.isNull("canceledAt") && o.optLong("canceledAt", 0L) > 0L)
            val age = atMs - o.optLong("time", 0L)
            val isReservation = o.optBoolean("reservation", false)
            if (!isReservation) {
                if (age > 3 * 3600_000L) continue
                if (target == null) {
                    // A corrida comum aceita mais recente decide: se já iniciou/terminou, não há o que marcar
                    if (started || ended) break
                    target = o
                }
            } else if (!started && !ended && age <= 14 * 24 * 3600_000L) {
                reservationTarget = o // lista é da mais recente para a mais antiga: fica a mais antiga
            }
        }
        val o = target ?: reservationTarget ?: return null
        o.put("tripStartedAt", atMs)
        o.put("tripStartedAtText", formatDateTime(atMs))
        o.put("tripStartedVia", via)
        saveHistory(arr)
        val kind = if (o.optBoolean("reservation", false)) "RESERVA" else "corrida"
        android.util.Log.i("amigão", "🚗 INÍCIO da $kind registrado: $source R$ ${o.optDouble("price", 0.0)} em ${formatDateTime(atMs)} (via $via)")
        return o.optLong("time", 0L)
    }

    /**
     * CHEGADA ao embarque ("Cheguei" na 99/Uber, "Estou aqui" no inDrive). Alvo: corrida ACEITA mais recente
     * (até 3h; reservas até 14 dias) que ainda não chegou, não iniciou e não terminou.
     */
    @Synchronized
    fun markArrived(source: String, atMs: Long = System.currentTimeMillis(), via: String = "tela"): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!liveAccepted(o)) continue
            val age = atMs - o.optLong("time", 0L)
            val limit = if (o.optBoolean("reservation", false)) 14 * 24 * 3600_000L else 3 * 3600_000L
            if (age > limit) continue
            val done = { k: String -> !o.isNull(k) && o.optLong(k, 0L) > 0L }
            // A corrida aceita mais recente decide
            if (done("arrivedAt") || done("tripStartedAt") || done("tripEndedAt") || done("canceledAt")) return false
            o.put("arrivedAt", atMs).put("arrivedAtText", formatDateTime(atMs)).put("arrivedVia", via)
            saveHistory(arr)
            android.util.Log.i("amigão", "📍 CHEGADA ao embarque registrada: $source R$ ${o.optDouble("price", 0.0)} em ${formatDateTime(atMs)} (via $via)")
            return true
        }
        return false
    }

    /**
     * CANCELAMENTO da corrida (pelo motorista ou pelo passageiro). Alvo: corrida ACEITA mais recente (até 3h;
     * reservas até 14 dias) ainda não finalizada nem cancelada. Retorna o "time" da corrida cancelada (ou null). [by]: "motorista" | "passageiro" | "desconhecido".
     */
    @Synchronized
    fun markCanceled(source: String, atMs: Long = System.currentTimeMillis(), by: String = "desconhecido", beforePickup: Boolean = false): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!liveAccepted(o)) continue
            val age = atMs - o.optLong("time", 0L)
            val limit = if (o.optBoolean("reservation", false)) 14 * 24 * 3600_000L else 3 * 3600_000L
            if (age > limit) continue
            val done = { k: String -> o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L }
            // Uber/99: o pedido de avaliação marca o fim, e o motorista pode cancelar logo depois pela tela de motivo
            // (28/11: R$ 14,39 ficou concluída e cancelada não contou). Cancelamento do motorista até 10 min após o fim vale.
            val cancelAfterEnd = by == "motorista" && done("tripEndedAt") && !done("canceledAt") &&
                atMs - o.optLong("tripEndedAt", 0L) < 10 * 60_000L
            if (!cancelAfterEnd && (done("tripEndedAt") || done("canceledAt"))) return null
            // Aviso genérico ("ok, corrida cancelada", sem dizer quem) não cancela corrida JÁ INICIADA: 22/11 15:40
            // a 99 mostrou o aviso a 45 m do destino da corrida da Branca, que foi concluída
            if ((by == "desconhecido" || beforePickup) && done("tripStartedAt")) return null
            // Aviso sem autor só vale logo após o aceite (ver GENERIC_CANCEL_MAX_MS)
            if (by == "desconhecido") {
                val acceptedAt = o.optLong("acceptedAt", 0L).takeIf { it > 0L } ?: o.optLong("time", 0L)
                if (atMs - acceptedAt > GENERIC_CANCEL_MAX_MS) return null
            }
            if (cancelAfterEnd) o.put("tripEndedAt", JSONObject.NULL).put("tripEndedAtText", JSONObject.NULL)
            o.put("canceledAt", atMs).put("canceledAtText", formatDateTime(atMs)).put("canceledBy", by)
            saveHistory(arr)
            android.util.Log.i("amigão", "❌ CANCELAMENTO registrado: $source R$ ${o.optDouble("price", 0.0)} em ${formatDateTime(atMs)} (por $by)")
            return o.optLong("time")
        }
        return null
    }

    /**
     * Endereço de parada que a Uber/99 mostraram durante a corrida: preenche a vaga reservada ([n] = nº da
     * parada, ou a próxima vaga vazia). Alvo: corrida aceita mais recente da plataforma, em andamento (até 3h),
     * com paradas. Retorna o "time" da corrida se mudou algo.
     */
    @Synchronized
    fun setStopAddress(source: String, n: Int?, address: String, atMs: Long = System.currentTimeMillis()): Long? {
        // Nome de rua que o mapa escreve ("T0:04 Never Gonr AV.") já virou parada (21/12, 99 R$ 12,00): só endereço que passa na regra
        val kind = CardAddress.classify(source, address)
        if (!OfferParser.isStrongAddress(address) || (kind != CardAddress.Kind.NUMBERED && kind != CardAddress.Kind.PLACE)) return null
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!liveAccepted(o)) continue
            if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) return null
            val done = { k: String -> o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L }
            if (done("tripEndedAt") || done("canceledAt")) return null
            val count = o.optInt("stopCount", 0)
            if (count <= 0) return null
            // Endereço do topo da navegação só é PARADA com o passageiro a bordo (antes, é o embarque) e se não
            // for o destino (o card mostra o destino abreviado; o topo, completo: comparação por logradouro)
            if (!done("tripStartedAt")) return null
            fun isAt(other: String) = OfferParser.sameAddress(address, other) || CardAddress.sameAddress(source, other, address)
            if (isAt(o.optString("pickupAddress")) || isAt(o.optString("dropoffAddress"))) return null
            val stops = o.optJSONArray("stopAddresses")?.let { a -> (0 until a.length()).map { a.optString(it) } }?.toMutableList()
                ?: mutableListOf()
            while (stops.size < count) stops.add("")
            if (stops.any { it.isNotBlank() && isAt(it) }) return null
            val idx = n?.minus(1)?.takeIf { it in stops.indices } ?: stops.indexOfFirst { it.isBlank() }.takeIf { it >= 0 } ?: return null
            stops[idx] = address
            o.put("stopAddresses", JSONArray(stops))
            saveHistory(arr)
            android.util.Log.i("amigão", "📍 Parada ${idx + 1} de $source preenchida: $address")
            return o.optLong("time")
        }
        return null
    }

    /** inDrive: marca as contrapropostas que não vieram ([markBidsNotTakenIn]) e grava. */
    @Synchronized
    fun markBidsNotTaken(source: String, confirmedTime: Long, atMs: Long = System.currentTimeMillis()): List<Long> {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val out = markBidsNotTakenIn(arr, source, confirmedTime, atMs)
        if (out.isNotEmpty()) saveHistory(arr)
        return out
    }

    @Synchronized
    fun startedSame(source: String, pickup: String?, atMs: Long = System.currentTimeMillis()): Long? =
        startedSameIn(JSONArray(prefs.getString("history", "[]")), source, pickup, atMs)

    /** Corrida aceita ainda ativa (sem fim nem cancelamento) com o mesmo embarque/destino — ver [findActiveAcceptedIn]. */
    @Synchronized
    fun findActiveAccepted(source: String, pickup: String?, dropoff: String?, price: Double?, atMs: Long): Long? =
        findActiveAcceptedIn(JSONArray(prefs.getString("history", "[]")), source, pickup, dropoff, price, atMs)

    /**
     * Aceite pelo ENDEREÇO DE EMBARQUE mostrado na tela da corrida aceita (inDrive): escolhe, entre as ofertas lidas
     * na janela, a que tem o mesmo embarque. Pelo preço escolhia a oferta errada quando o motorista olhou várias
     * (17/11: 3 de 7 corridas do inDrive com endereços de outra oferta). Retorna o "time" ou null.
     */
    @Synchronized
    fun markAcceptedByPickup(source: String, pickup: String, atMs: Long, via: String, windowMs: Long, dropoff: String? = null): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (atMs - o.optLong("time", 0L) >= windowMs) break
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (o.optString("entryType", "offer") == "bonus" || o.optBoolean("accepted", false)) continue
            if (!OfferParser.sameAddress(o.optString("pickupAddress"), pickup)) continue
            val offerDrop = o.optString("dropoffAddress", "")
            if (!dropoff.isNullOrBlank() && offerDrop.isNotBlank() && offerDrop != "null" &&
                !OfferParser.sameAddress(offerDrop, dropoff)) continue // mesmo embarque, outra viagem
            o.put("accepted", true).put("acceptedAt", atMs).put("acceptedAtText", formatDateTime(atMs)).put("acceptedVia", via)
            saveHistory(arr)
            return o.optLong("time")
        }
        return null
    }

    /**
     * Endereço do topo da navegação (Uber/99) confirma o card: antes do início é o EMBARQUE da corrida aceita mais
     * recente; depois do início (sem paradas) é o DESTINO da corrida em andamento. Se divergir, corrige. Retorna
     * (time, campo) quando mudou algo. [pickupOk] = a tela é com certeza de antes do início: sem isso, o card ainda sem
     * início não tem o embarque trocado (o topo pode ser o destino da viagem que acabou de começar, 14/12 07:48). O
     * destino do próprio card nunca vira embarque. Só o texto completo da plataforma (tipo, nome, vírgula e número) entra: os
     * nomes de rua escritos no mapa trocaram o endereço certo em 13 de 46 corridas da 99 entre 18 e 21/12.
     */
    @Synchronized
    fun confirmNavAddress(source: String, seen: String, atMs: Long = System.currentTimeMillis(), pickupOk: Boolean = true): Pair<Long, String>? {
        val address = CardAddress.navHeader(seen)?.takeIf { OfferParser.isStrongAddress(it) } ?: return null
        val arr = JSONArray(prefs.getString("history", "[]"))
        // Embarque de OUTRA oferta lida pouco antes do aceite: o aceite caiu no card errado — passa para o certo, em vez
        // de trocar o embarque do errado (14/12 14:24: R$ 10,80 aceita no lugar da de 7,60, com o embarque "corrigido")
        navPickupSwap(arr, source, address, atMs, pickupOk)?.let { (wrong, right) ->
            moveAccept(wrong, right, atMs)
            right.put("pickupAddressConfirmed", "navegação")
            moveNavPoint(wrong, right)
            saveHistory(arr)
            DiagLog.log("ACEITE", "$source: embarque da navegação ($address) é da oferta de R$ ${right.optDouble("price")} " +
                "(${formatDateTime(right.optLong("time"))}) — aceite passado do card de R$ ${wrong.optDouble("price")} " +
                "(${formatDateTime(wrong.optLong("time"))})")
            return right.optLong("time") to "acceptMoved"
        }
        val (o, k) = navAddressTarget(arr, source, address, atMs, pickupOk) ?: return null
        o.put(k, address).put(k + "Confirmed", "navegação")
        o.remove(k + "Raw"); o.remove(k + "Via")
        saveHistory(arr)
        return o.optLong("time") to k
    }

    /** Endereços da tela de detalhes da corrida da 99 no card dela ([RideDetails99.apply]). Retorna o "time" se mudou. */
    @Synchronized
    fun applyDetails99(addresses: List<String>, atMs: Long = System.currentTimeMillis()): Long? {
        val arr = historyArray()
        val before = HashMap<Long, String>()
        for (i in 0 until minOf(arr.length(), 40)) arr.optJSONObject(i)?.let { before[it.optLong("time")] = RiskRecheck.key(it) }
        val (o, legs) = RideDetails99.apply(arr, addresses, atMs) ?: return null
        saveHistory(arr)
        DiagLog.log("ENDERECO", "99: ${legs.joinToString(", ") { when (it) { "pickupAddress" -> "embarque"; "dropoffAddress" -> "destino"; else -> "paradas" } }} " +
            "pela tela de detalhes da corrida (R$ ${o.optDouble("price", 0.0)}, ${formatDateTime(o.optLong("time"))}): " +
            "${before[o.optLong("time")]} → ${RiskRecheck.key(o)}")
        return o.optLong("time")
    }

    /**
     * Aceite pelos endereços da tela "Corrida aceita" ([screenAcceptCandidate]). Retorna o "time" da oferta aceita agora,
     * ou null se a tela não decide.
     */
    @Synchronized
    fun markAcceptedByScreen(source: String, texts: List<String>, atMs: Long, via: String, windowMs: Long = 180_000L): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = screenAcceptCandidate(arr, source, texts, atMs, windowMs) ?: return null
        o.put("accepted", true).put("acceptedAt", atMs).put("acceptedAtText", formatDateTime(atMs)).put("acceptedVia", via)
        saveHistory(arr)
        if (source.equals("99", ignoreCase = true)) chainedTap99()?.let { b ->
            if (kotlin.math.abs(b.optDouble("price", 0.0) - o.optDouble("price", 0.0)) < 0.15) clearChainedTap99()
        }
        return o.optLong("time")
    }

    /**
     * Tela final da 99 ("Valor da corrida +R$ 25,60"). O valor da corrida é o do CARD e nunca fica menor que ele: a
     * tela final pode repetir esse valor, mostrar só uma parte (o resto vem como "Isenção da Taxa99", 26/11: 25,60 +
     * 10,60 = 36,20 do card) ou somar bônus/espera. A isenção é um ACRÉSCIMO ao "Valor da corrida": vale o MAIOR entre
     * o card e valor + isenção. As partes ficam no card (listedPrice, finalValue, feeExemption) para leituras repetidas
     * não somarem de novo. Card sem valor (oferta não lida) recebe o da tela. Retorna o novo valor quando mudou.
     */
    @Synchronized
    fun fixFinalPrice(source: String, finalValue: Double? = null, exemption: Double? = null, atMs: Long = System.currentTimeMillis()): Double? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            val ended = if (o.isNull("tripEndedAt")) 0L else o.optLong("tripEndedAt", 0L)
            // Encadeada: a próxima já está aceita (sem início) quando a tela final aparece — o valor é da ENCERRADA
            // (27/11). Iniciada sem fim = a atual, cujo fim ainda vai ser gravado: espera a próxima leitura da tela.
            if (ended == 0L) {
                if (!o.isNull("tripStartedAt") && o.optLong("tripStartedAt", 0L) > 0L) return null
                continue
            }
            if (atMs - ended > 10 * 60_000L) return null
            val before = o.toString()
            if (!o.has("listedPrice")) o.put("listedPrice", o.optDouble("price", 0.0))
            finalValue?.let { o.put("finalValue", it) }
            exemption?.let { o.put("feeExemption", it) }
            if (o.toString() != before) saveHistory(arr)
            val fv = o.optDouble("finalValue", Double.NaN)
            if (fv.isNaN()) return null
            val p = maxOf(o.optDouble("listedPrice", 0.0), fv + o.optDouble("feeExemption", 0.0))
            if (kotlin.math.abs(o.optDouble("price", 0.0) - p) < 0.01) return null
            return if (updateHistoryItem(o.optLong("time"), mapOf("price" to p))) p else null
        }
        return null
    }

    /**
     * Ganhos ajustados pela plataforma depois do fim ([adjustedPriceTargetIn]): o valor final vira o valor do card (é
     * o que conta nos ganhos) e o estimado fica em "listedPrice", riscado no histórico. Retorna o card alterado.
     */
    @Synchronized
    fun applyAdjustedPrice(source: String, estimate: Double, final: Double, atMs: Long = System.currentTimeMillis()): JSONObject? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = adjustedPriceTargetIn(arr, source, estimate, final, atMs) ?: return null
        if (o.optDouble("listedPrice", 0.0) <= 0.0) o.put("listedPrice", estimate)
        o.put("finalValue", final).put("price", final)
        reevaluate(o)
        saveHistory(arr)
        return o
    }

    /** "Valor da última corrida" do painel da 99 ([lastRideValueTargetIn]): vira o valor do card; o da oferta fica riscado. */
    @Synchronized
    fun applyLastRideValue99(value: Double, atMs: Long = System.currentTimeMillis()): JSONObject? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = lastRideValueTargetIn(arr, value, atMs) ?: return null
        if (o.optDouble("listedPrice", 0.0) <= 0.0) o.put("listedPrice", o.optDouble("price", 0.0))
        o.put("finalValue", value).put("price", value).put("panelValue", value)
        reevaluate(o)
        saveHistory(arr)
        return o
    }

    // ------------------------------------------------- conferência com a lista da 99 ([RideList99])

    /** Os prints já lidos ([pages]) contra o histórico: o que falta ou está diferente em cada card. Não grava nada. */
    @Synchronized
    fun reviewList99(pages: List<RideList99.Page>): RideList99.Review = reviewJoined(RideList99.join(pages))

    /** A mesma conferência com uma lista já juntada (99, ou Uber e inDrive por [RideListApps.join]). */
    @Synchronized
    fun reviewJoined(joined: RideList99.Joined): RideList99.Review {
        val arr = historyArray()
        val deleted = JSONObject(deletedJson()).keys().asSequence().mapNotNull { it.toLongOrNull() }.toSet()
        return RideList99.review(arr, joined, earningsArchiveArr(), deleted) { o -> minutesFromStamps(o, previousEndIn(arr, o)) }
    }

    /** Prints de qualquer das listas: cada plataforma conferida com os cards dela. [pages]: o JSON de cada print lido. */
    @Synchronized
    fun reviewLists(pages: List<String>): RideList99.Review {
        val (apps, list99) = pages.partition { RideListApps.isAppPage(it) }
        val reviews = ArrayList<RideList99.Review>()
        if (list99.isNotEmpty()) reviews += reviewList99(list99.map { RideList99.fromJson(it) })
        apps.map { RideListApps.fromJson(it) }.groupBy { it.app }.values.forEach { reviews += reviewJoined(RideListApps.join(it)) }
        return if (reviews.size == 1) reviews.first() else RideList99.merge(reviews)
    }

    /**
     * Grava de uma vez só o que o motorista aceitou na conferência ([RideList99.applyTo]) e cria os cards que ele quis criar. Os
     * cards de antes ficam guardados para "Desfazer". Retorna (cards alterados, cards criados).
     */
    @Synchronized
    fun applyList99(items: List<Map<*, *>>, now: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val arr = historyArray()
        val byTime = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.associateBy { it.optLong("time") }
        val before = JSONArray()
        val changed = ArrayList<Long>()
        for (m in items) {
            val o = byTime[(m["time"] as? Number)?.toLong() ?: continue] ?: continue
            val old = JSONObject(o.toString())
            if (!RideList99.applyTo(o, m, now)) continue
            if (o.optString("entryType") != "bonus") {
                if (RiskRecheck.key(old) != RiskRecheck.key(o)) try { refreshRiskByAddress(o, old) } catch (_: Exception) {}
                reevaluate(o)
            }
            before.put(old); changed += o.optLong("time")
        }
        if (changed.isNotEmpty()) saveHistory(arr)
        val created = items.filter { it["create"] == true }.mapNotNull { m ->
            val at = (m["at"] as? Number)?.toLong() ?: return@mapNotNull null
            val src = (m["source"] as? String)?.takeIf { it.isNotBlank() } ?: "99"
            val listed = (m["price"] as? Number)?.toDouble()?.takeIf { it > 0 } ?: return@mapNotNull null
            // inDrive: o valor oferecido (a lista mostra sem a taxa de 1%) e a hora da lista é a do fim
            val price = if (src == RideListApps.INDRIVE) RideList99.grossInDrive(listed) else listed
            val min = (m["tripMin"] as? Number)?.toInt() ?: 0
            val ended = m["ended"] == true
            val accepted = if (ended) at - maxOf(min, 15) * 60_000L else at
            val end = if (ended) at else at + maxOf(min, 1) * 60_000L
            val of = if (src == RideListApps.INDRIVE) "do inDrive" else "da $src"
            addManualEntry(m.entries.associate { it.key.toString() to it.value }.filterKeys { it != "ended" } + mapOf("type" to "ride", "auto" to true,
                "source" to src, "price" to price, "time" to accepted, "acceptedAt" to accepted, "acceptedVia" to "print", "tripEndedAt" to end,
                "note" to "Criado pela lista $of"))
        }
        // O card como ficou depois de gravado (inclusive no que outra regra completou): só se desfaz o que não mudou depois
        val after = JSONObject()
        val saved = historyArray()
        val mine = (changed + created).toSet()
        for (i in 0 until saved.length()) saved.optJSONObject(i)?.takeIf { it.optLong("time") in mine }?.let { after.put(it.optLong("time").toString(), contentOf(it)) }
        try { undoFile().writeText(JSONObject().put("at", now).put("cards", before).put("after", after).put("created", JSONArray(created)).toString()) } catch (_: Exception) {}
        return changed.size to created.size
    }

    private fun undoFile() = java.io.File(appContext.filesDir, "list99_undo.json")

    /**
     * Desfaz a última conferência: os cards voltam ao que eram, e os criados saem. Card que mudou depois dela fica como está.
     * Retorna (cards desfeitos, cards que ficaram) ou null se não há o que desfazer.
     */
    @Synchronized
    fun undoList99(now: Long = System.currentTimeMillis()): Pair<Int, Int>? {
        val u = try { JSONObject(undoFile().readText()) } catch (_: Exception) { return null }
        val after = u.optJSONObject("after") ?: return null
        val arr = historyArray()
        val index = (0 until arr.length()).associateBy { arr.optJSONObject(it)?.optLong("time") ?: 0L }
        fun untouched(t: Long) = index[t]?.let { contentOf(arr.getJSONObject(it)) == after.optString(t.toString()) } ?: false
        var undone = 0; var kept = 0
        val cards = u.optJSONArray("cards") ?: JSONArray()
        for (i in 0 until cards.length()) {
            val back = cards.getJSONObject(i)
            val t = back.optLong("time")
            if (!untouched(t)) { kept++; continue }
            RideList99.markCleared(back, arr.getJSONObject(index.getValue(t)), now)
            arr.put(index.getValue(t), back)
            undone++
        }
        val created = u.optJSONArray("created") ?: JSONArray()
        val times = (0 until created.length()).map { created.optLong(it) }
        val gone = times.filter { untouched(it) }
        kept += times.size - gone.size
        if (undone > 0) saveHistory(arr)
        undone += deleteHistoryItems(gone)
        undoFile().delete()
        return undone to kept
    }

    /**
     * Taxa que a tela da corrida aceita do inDrive mostra ("Pagamento do serviço 1%") no card que ainda não tem nenhuma: sem
     * ela, a carteira descontava a padrão (12,81%) do card criado por essa tela (21/12, 07:10 e 16:17).
     */
    @Synchronized
    fun setFeeIfBlank(time: Long, pct: Double): Boolean {
        val arr = historyArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optLong("time") != time) continue
            if (o.has("feePct") && !o.isNull("feePct")) return false
            o.put("feePct", pct)
            reevaluate(o)
            saveHistory(arr)
            return true
        }
        return false
    }

    /** Reescreve as paradas de um card (lista vazia = sem paradas). */
    @Synchronized
    fun setStops(time: Long, stops: List<String>): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) != time) continue
            o.put("stopAddresses", if (stops.isEmpty()) JSONObject.NULL else JSONArray(stops))
            saveHistory(arr)
            return true
        }
        return false
    }

    /** Marca/desmarca manualmente (histórico) uma corrida como cancelada. Retorna o novo estado. */
    @Synchronized
    fun toggleCanceled(time: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) != time) continue
            val canceled = o.has("canceledAt") && !o.isNull("canceledAt")
            if (canceled) {
                o.put("canceledAt", JSONObject.NULL).put("canceledAtText", JSONObject.NULL).put("canceledBy", JSONObject.NULL)
            } else {
                val now = System.currentTimeMillis()
                o.put("canceledAt", now).put("canceledAtText", formatDateTime(now)).put("canceledBy", "manual")
            }
            saveHistory(arr)
            return !canceled
        }
        return false
    }

    /**
     * Edição de um card do histórico (toque longo → Editar). Campos aceitos: price, pickupKm, pickupMin, tripKm,
     * tripMin, rating, pickupAddress, dropoffAddress, note, acceptedAt, arrivedAt, tripStartedAt, tripEndedAt
     * (0 = limpar). Recalcula R$/km, R$/hora e semáforo. [byApp]: leitura do app (tela de aceite do inDrive), não o motorista —
     * o endereço passa pela regra ([CardAddress]) e não troca o que ele escreveu nem o da coordenada do GPS.
     */
    @Synchronized
    fun updateHistoryItem(time: Long, m: Map<*, *>, byApp: Boolean = false): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) != time) continue
            fun num(k: String): Double? = (m[k] as? Number)?.toDouble()
            // Plataforma trocada na edição (15/12: bônus lançado na Uber não voltava para a 99)
            (m["source"] as? String)?.trim()?.takeIf { it in listOf("Uber", "99", "inDrive") }?.let { o.put("source", it) }
            if (m.containsKey("adjustedPrice")) setAdjustedPrice(o, num("price"), num("adjustedPrice"))
            else num("price")?.let { o.put("price", it) }
            num("pickupKm")?.let { o.put("pickupKm", it) }
            num("pickupMin")?.let { o.put("pickupMin", it.toInt()) }
            num("tripKm")?.let { o.put("tripKm", it) }
            num("tripMin")?.let { o.put("tripMin", it.toInt()) }
            if (m.containsKey("rating")) o.put("rating", num("rating") ?: JSONObject.NULL)
            // inDrive: taxa de serviço do card (null = volta para a padrão das Configurações)
            if (m.containsKey("feePct")) {
                val f = num("feePct")?.takeIf { it in 0.0..50.0 }
                if (f != null) o.put("feePct", f) else o.remove("feePct")
            }
            val addrBefore = JSONObject().put("pickupAddress", o.opt("pickupAddress") ?: JSONObject.NULL)
                .put("dropoffAddress", o.opt("dropoffAddress") ?: JSONObject.NULL).put("stopAddresses", o.opt("stopAddresses") ?: JSONObject.NULL)
            if (m.containsKey("note")) o.put("note", (m["note"] as? String)?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            for (k in listOf("pickupAddress", "dropoffAddress")) {
                if (!m.containsKey(k)) continue
                val text = (m[k] as? String)?.trim()?.takeIf { it.isNotEmpty() }
                if (byApp) {
                    if (CardAddress.isProtected(o, k) || text == null) continue
                    // Leitura recusada pela regra não apaga o endereço bom que a oferta já deu
                    if (CardAddress.str(o, k) == null || CardAddress.forCard(o.optString("source"), text).text != null) {
                        CardAddress.put(o, k, o.optString("source"), text)
                    }
                } else if (text != CardAddress.str(o, k)) {
                    CardAddress.putTyped(o, k, text)
                    // Apagado pelo motorista: a cópia do outro aparelho não o devolve ([completeCard])
                    if (text == null) o.put("cleared", (o.optJSONObject("cleared") ?: JSONObject()).put(k, System.currentTimeMillis()))
                }
            }
            if (RiskRecheck.key(addrBefore) != RiskRecheck.key(o)) try { refreshRiskByAddress(o, addrBefore) } catch (_: Exception) {}
            if (m.containsKey("tip")) setTip(o, num("tip"))
            if (m.containsKey("toll")) setToll(o, num("toll"))
            if (m.containsKey("cancelFee")) {
                val fee = num("cancelFee")?.takeIf { it > 0.0 }
                if (fee == null) o.remove("cancelFee") else {
                    o.put("cancelFee", fee)
                    // Taxa de deslocamento só existe em corrida cancelada: marca o cancelamento se faltava
                    if (o.isNull("canceledAt") || o.optLong("canceledAt", 0L) <= 0L) {
                        val at = if (!o.isNull("acceptedAt") && o.optLong("acceptedAt", 0L) > 0L) o.optLong("acceptedAt") else o.optLong("time")
                        o.put("canceledAt", at).put("canceledAtText", formatDateTime(at)).put("canceledBy", "motorista")
                    }
                }
            }
            for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) {
                if (!m.containsKey(k)) continue
                val v = (m[k] as? Number)?.toLong() ?: 0L
                if (v > 0L) {
                    o.put(k, v).put(k + "Text", formatDateTime(v))
                    if (k == "acceptedAt") o.put("accepted", true)
                } else {
                    o.put(k, JSONObject.NULL).put(k + "Text", JSONObject.NULL)
                    if (k == "acceptedAt") {
                        o.put("accepted", false).put("acceptedVia", JSONObject.NULL).put("acceptEditedAt", System.currentTimeMillis())
                    }
                }
            }
            if (o.optString("entryType", "offer") != "bonus") reevaluate(o)
            if (!byApp) o.put("edited", true)
            saveHistory(arr)
            android.util.Log.i("amigão", "✏️ Card do histórico editado: time=$time")
            return true
        }
        return false
    }

    /**
     * Endereço editado à mão (20/12): a área de risco é conferida pelos endereços novos. Trecho novo na área → roxo com a
     * regra dele. Nenhum → o roxo sai só se veio de um endereço antigo que estava na área (o roxo que a oferta deu por
     * outro texto dela fica: o card não guarda esses textos). A cor é refeita em seguida ([reevaluate]).
     */
    private fun refreshRiskByAddress(o: JSONObject, before: JSONObject) {
        val s = settings()
        val now = RiskRecheck.legs(o) { riskForAddress(it, s) }
        if (now.isNotEmpty()) {
            if (!RiskRecheck.isPurple(o)) o.put("riskVia", "edição").put("riskBaseStatus", o.optString("overallStatus", "REGULAR"))
            o.put("matchedBlacklist", now.first().description)
            return
        }
        if (!RiskRecheck.isPurple(o)) return
        val old = RiskRecheck.legs(before) { riskForAddress(it, s, learn = false) }
        if (old.isNotEmpty() || o.optString("riskVia") in listOf("releitura", "edição")) {
            o.put("matchedBlacklist", JSONObject.NULL)
            o.remove("riskVia")
            o.remove("riskBaseStatus")
        }
    }

    /** Recalcula o que deriva do valor e dos trechos: R$/km, R$/h, semáforo, custo operacional e duração real. */
    private fun reevaluate(o: JSONObject) {
        val offer = Offer(
            source = o.optString("source", ""),
            price = o.optDouble("price", 0.0),
            pickupKm = o.optDouble("pickupKm", 0.0),
            pickupMin = o.optInt("pickupMin", 0),
            tripKm = o.optDouble("tripKm", 0.0),
            tripMin = o.optInt("tripMin", 0),
            rating = if (o.isNull("rating")) null else o.optDouble("rating"),
        )
        // A área de risco do card fica (20/12): o card não guarda os textos da oferta, e sem eles a conta refeita pelo
        // valor ou por um horário tirava o roxo. O endereço editado confere o risco de novo ([refreshRiskByAddress])
        val risk = if (o.isNull("matchedBlacklist")) null else o.optString("matchedBlacklist", "").ifBlank { null }
        val e = DecisionEngine.evaluate(offer, settings(), if (o.has("feePct") && !o.isNull("feePct")) o.optDouble("feePct") else null,
            forceRisk = risk)
        // Distância/tempo em branco ficam 0 no card (não o mínimo de 0,1 km / 1 min do cálculo)
        val rawKm = offer.pickupKm + offer.tripKm
        o.put("totalKm", if (rawKm <= 0.0) 0.0 else e.totalKm).put("totalMin", if (offer.pickupMin + offer.tripMin <= 0) 0 else e.totalMin)
            .put("perKm", e.perKm).put("perHour", if (offer.pickupMin + offer.tripMin == 0) 0.0 else e.perHour)
            .put("kmStatus", e.kmStatus.name).put("hourStatus", e.hourStatus.name)
            .put("ratingStatus", e.ratingStatus.name).put("overallStatus", e.overallStatus.name)
            .put("verdict", e.verdict.name).put("score", e.score)
        // Cor sem o roxo da releitura, se o endereço for corrigido para fora da área ([RiskRecheck.apply])
        if (o.has("riskBaseStatus")) o.put("riskBaseStatus", e.baseStatus.name)
        // Custo operacional: mantém o custo/km gravado no card (senão, o atual) × deslocamento total novo
        (if (o.has("costPerKm") && !o.isNull("costPerKm")) o.optDouble("costPerKm") else VehicleCost.perKm(settings().costConfigJson))
            ?.let { o.put("costPerKm", it).put("operatingCost", e.totalKm * it) }
        // Duração real recalculada se houver fim
        val end = if (o.isNull("tripEndedAt")) 0L else o.optLong("tripEndedAt", 0L)
        if (end > 0L) {
            val from = listOf("tripStartedAt", "acceptedAt").map { if (o.isNull(it)) 0L else o.optLong(it, 0L) }
                .firstOrNull { it > 0L } ?: o.optLong("time")
            val elapsed = ((end - from) / 60000L).toInt().coerceAtLeast(1)
            o.put("actualDurationMin", elapsed).put("durationDiffMin", elapsed - e.totalMin)
                .put("durationArrow", when { elapsed < e.totalMin -> "UP"; elapsed > e.totalMin -> "DOWN"; else -> "EQUAL" })
        }
    }

    /** true se a oferta (pelo "time") é uma reserva agendada. */
    @Synchronized
    fun isReservation(time: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) == time) return o.optBoolean("reservation", false)
        }
        return false
    }

    /**
     * FIM da corrida ("Finalizar viagem" / "Encerrar UberX" / tela de avaliação).
     * Alvo: a corrida comum ACEITA MAIS RECENTE da plataforma, se ainda não terminou nem foi cancelada (iniciada
     * nas últimas 6h, ou aceita nas últimas 2h sem início detectado); ou uma reserva iniciada. Duração real: corrida comum desde o ACEITE (o previsto inclui a
     * busca); reserva desde o INÍCIO (o aceite pode ter sido dias antes).
     */
    @Synchronized
    fun markTripEnded(source: String, atMs: Long = System.currentTimeMillis(), onlyStarted: Boolean = false, via: String? = null,
                      undoCancel: Boolean = true): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        var target = pickTripToEnd(arr, source, atMs, onlyStarted)
        if (target == null && !onlyStarted && undoCancel) {
            // A AVALIAÇÃO VENCE um cancelamento recente: corrida iniciada e "cancelada" há até 15 min — o aviso era de
            // outro pedido (17/11: 99 07:57/08:11, inDrive 12:40). Desfaz o cancelamento e encerra.
            target = pickRecentlyCanceledStarted(arr, source, atMs)?.also { c ->
                android.util.Log.i("amigão", "↩️ Cancelamento desfeito pela avaliação: $source R$ ${c.optDouble("price")}")
                c.put("canceledAt", JSONObject.NULL).put("canceledAtText", JSONObject.NULL).put("canceledBy", JSONObject.NULL)
                c.put("cancelUndoneBy", "avaliação")
            }
        }
        val o = target ?: return false
        val oTime = o.optLong("time", 0L)
        val acceptedAt = if (!o.isNull("acceptedAt")) o.optLong("acceptedAt", 0L) else 0L
        var startedAt = if (!o.isNull("tripStartedAt")) o.optLong("tripStartedAt", 0L) else 0L
        if (startedAt == 0L) {
            // Concluída = início + fim. A avaliação/encerramento prova que a plataforma deu a corrida ao motorista e
            // que ela começou; o início não foi visto (ex.: PIN não lido). Grava o início como INFERIDO: chegada,
            // senão o aceite.
            val arrivedAt = if (!o.isNull("arrivedAt")) o.optLong("arrivedAt", 0L) else 0L
            startedAt = if (arrivedAt > 0L) arrivedAt else if (acceptedAt > 0L) acceptedAt else oTime
            o.put("tripStartedAt", startedAt).put("tripStartedAtText", formatDateTime(startedAt)).put("tripStartedVia", "inferido")
        }
        val isReservation = o.optBoolean("reservation", false)
        val from = when {
            isReservation && startedAt > 0L -> startedAt
            acceptedAt > 0L -> acceptedAt
            startedAt > 0L -> startedAt
            else -> oTime
        }
        val elapsedMin = ((atMs - from) / 60000L).toInt().coerceAtLeast(1)
        val totalMin = o.optInt("totalMin", 0)
        val diff = elapsedMin - totalMin
        val arrow = when {
            elapsedMin < totalMin -> "UP"
            elapsedMin > totalMin -> "DOWN"
            else -> "EQUAL"
        }
        o.put("tripEndedAt", atMs)
        o.put("tripEndedAtText", formatDateTime(atMs))
        // Como o fim foi visto (ex.: "marcador 1º"), igual ao aceite e ao início
        o.put("tripEndedVia", via ?: JSONObject.NULL)
        o.put("actualDurationMin", elapsedMin)
        o.put("durationDiffMin", diff)
        o.put("durationArrow", arrow)
        saveHistory(arr)
        val kind = if (isReservation) "RESERVA" else "corrida"
        android.util.Log.i("amigão", "🏁 FIM da $kind registrado: $source em ${formatDateTime(atMs)} duração real=${elapsedMin}min (previsto=${totalMin}min, diff=${diff}min, seta=$arrow)")
        return true
    }

    /**
     * Uber (P1): a tela "Destino de [name]" começou a corrida aceita sem início ([uberDestStart]). Retorna (card iniciado,
     * card aberto fechado) ou null.
     */
    @Synchronized
    fun startUberByDestination(name: String, atMs: Long): Pair<Long, Long?>? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val (t, open) = uberDestStart(arr, name, atMs) ?: return null
        if (open != null) closeInferred(open, atMs, "início da corrida seguinte (tela \"Destino de $name\")")
        t.put("tripStartedAt", atMs).put("tripStartedAtText", formatDateTime(atMs)).put("tripStartedVia", "tela \"Destino de $name\"")
        if (passengerNameOf(t) == null) t.put("passengerName", name)
        saveHistory(arr)
        return t.optLong("time") to open?.optLong("time")
    }

    /**
     * Uber: o toque em "Iniciar" chegou depois (fila ocupada), mas é de ANTES do início marcado pela tela "Destino de"
     * (até 2 min): o toque é o instante certo. Retorna o card ajustado.
     */
    @Synchronized
    fun preferTapStart(source: String, atMs: Long, via: String): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!o.optString("source", "").equals(source, ignoreCase = true) || !liveAccepted(o)) continue
            if (atMs - o.optLong("time", 0L) > 3 * 3600_000L) break
            val st = if (o.isNull("tripStartedAt")) 0L else o.optLong("tripStartedAt", 0L)
            if (st <= 0L) continue
            if (!o.optString("tripStartedVia", "").startsWith("tela \"Destino de")) return null
            if (!o.isNull("tripEndedAt") && o.optLong("tripEndedAt", 0L) > 0L) return null
            if (atMs >= st || st - atMs > 2 * 60_000L) return null
            val acc = o.optLong("acceptedAt", 0L)
            if (acc > 0L && atMs < acc) return null
            o.put("tripStartedAt", atMs).put("tripStartedAtText", formatDateTime(atMs)).put("tripStartedVia", via)
            saveHistory(arr)
            return o.optLong("time")
        }
        return null
    }

    /** inDrive (P3): o card [time] foi aceito pela tela "Oferecendo sua tarifa" — lance à espera do passageiro. */
    @Synchronized
    fun markBidPending(time: Long, atMs: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time") != time) continue
            if (o.optLong("bidAt", 0L) > 0L || o.optLong("rideScreenAt", 0L) > 0L) return false
            o.put("bidAt", atMs)
            saveHistory(arr)
            return true
        }
        return false
    }

    /** inDrive (P3): a tela da corrida ("Cancelar viagem") confirmou o card [time]: o lance foi pego. */
    @Synchronized
    fun markRideScreen(time: Long, atMs: Long) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time") != time) continue
            if (o.optLong("rideScreenAt", 0L) > 0L) return
            o.put("rideScreenAt", atMs)
            saveHistory(arr)
            return
        }
    }

    /** inDrive (P3): marca os lances que não vieram ([expireBidsIn]) e grava. Retorna (marcados, ainda há lance à espera). */
    @Synchronized
    fun expireBids(atMs: Long, newOfferAt: Long? = null, newOfferPickup: String? = null): Pair<List<Long>, Boolean> {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val out = expireBidsIn(arr, atMs, newOfferAt, newOfferPickup)
        if (out.isNotEmpty()) saveHistory(arr)
        return out to hasPendingBidIn(arr, atMs)
    }

    /**
     * 99 (P4): o "Chegue antes de" da corrida seguinte encerra a iniciada que ficou aberta ([endedByNextRide99]), no
     * instante do aviso. Retorna o card encerrado.
     */
    @Synchronized
    fun end99BeforeNext(atMs: Long, arriveMs: Long?, firstSeenAt: Long, via: String): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = endedByNextRide99(arr, atMs, arriveMs, firstSeenAt) ?: return null
        return if (markTripEnded("99", atMs, onlyStarted = true, via = via)) o.optLong("time") else null
    }

    /**
     * inDrive: o clique em "Iniciar viagem" chega com o texto do botão SEGUINTE ("Viagem concluída") e encerrava a
     * corrida (10/12 13:21 R$ 25: concluída no embarque; a tela de aceite depois virou um 2º card de R$ 25). Se a tela
     * "Aperte o cinto" aparece até 20 s depois do fim, o toque foi o INÍCIO: reabre a corrida, iniciada na hora do toque.
     * Retorna o "time" do card reaberto.
     */
    @Synchronized
    fun reopenFalseEndAsStart(source: String, atMs: Long): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = falseEndIn(arr, source, atMs) ?: return null
        val endAt = o.optLong("tripEndedAt")
        o.put("tripStartedAt", endAt).put("tripStartedAtText", formatDateTime(endAt)).put("tripStartedVia", "toque (era o início)")
        for (k in listOf("tripEndedAt", "tripEndedAtText", "actualDurationMin", "durationDiffMin", "durationArrow")) o.put(k, JSONObject.NULL)
        saveHistory(arr)
        return o.optLong("time")
    }

    @Synchronized
    fun toggleAccepted(time: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        var newStatus = false
        var changed = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) == time) {
                newStatus = !o.optBoolean("accepted", false)
                o.put("accepted", newStatus)
                if (newStatus) {
                    if (o.isNull("acceptedAt") || o.optLong("acceptedAt", 0L) == 0L) {
                        // Aceite à mão: vale a hora da leitura da oferta (relógio do card), não a hora do toque longo
                        val at = manualAcceptAt(o)
                        o.put("acceptedAt", at)
                        o.put("acceptedAtText", formatDateTime(at))
                        o.put("acceptedVia", "manual")
                    }
                } else {
                    // Não foi aceita: chegada/início/fim gravados depois do aceite falso também não valem
                    // (senão a corrida aparecia em "Concluídas" e nos ganhos do Assistente)
                    for (k in listOf("acceptedAt", "arrivedAt", "tripStartedAt", "tripEndedAt")) {
                        o.put(k, JSONObject.NULL).put(k + "Text", JSONObject.NULL)
                    }
                    o.put("acceptedVia", JSONObject.NULL).put("arrivedVia", JSONObject.NULL).put("tripStartedVia", JSONObject.NULL)
                    o.put("actualDurationMin", JSONObject.NULL).put("durationDiffMin", JSONObject.NULL).put("durationArrow", JSONObject.NULL)
                }
                o.put("acceptEditedAt", System.currentTimeMillis()) // decisão do motorista: a sincronização respeita
                changed = true
                android.util.Log.i("amigão", "Toggle corrida aceita: time=$time, novoStatus=$newStatus")
                break
            }
        }
        if (changed) {
            saveHistory(arr)
        }
        return newStatus
    }

    /**
     * ACEITE da corrida. Marca a oferta mais recente da plataforma (últimos 75s, mesmo preço) com o instante
     * exato do aceite (timestamp + "dd/MM/yy HH:mm:ss") e a origem (clique / tela / manual).
     * Retorna o "time" da oferta aceita AGORA, ou null se nada novo foi aceito (já aceita, recusada, antiga).
     * É o único gatilho válido para a notificação de corrida aceita.
     */
    @Synchronized
    fun markAccepted(
        source: String,
        price: Double? = null,
        atMs: Long = System.currentTimeMillis(),
        via: String = "clique",
        windowMs: Long = 75_000L,
        altPrices: List<Double> = emptyList(),
    ): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        var acceptedTime: Long? = null
        val prices = (listOfNotNull(price) + altPrices).filter { it > 0.0 }
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val oTime = o.optLong("time", 0L)
            if (atMs - oTime >= windowMs) break
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val oPrice = o.optDouble("price", 0.0)
            if (prices.isNotEmpty() && prices.none { kotlin.math.abs(oPrice - it) < 0.15 }) continue
            if (!o.optBoolean("accepted", false)) {
                o.put("accepted", true)
                o.put("acceptedAt", atMs)
                o.put("acceptedAtText", formatDateTime(atMs))
                o.put("acceptedVia", via)
                acceptedTime = oTime
                android.util.Log.i("amigão", "✅ ACEITE da corrida registrado: $source R$ $oPrice em ${formatDateTime(atMs)} (via $via)")
            }
            break
        }
        if (acceptedTime != null) {
            saveHistory(arr)
            // O card encadeado tocado foi registrado pelo aviso/tela: não fica guardado para outra corrida
            if (source.equals("99", ignoreCase = true)) chainedTap99()?.let { b ->
                if (prices.isEmpty() || prices.any { kotlin.math.abs(b.optDouble("price", 0.0) - it) < 0.15 }) clearChainedTap99()
            }
        }
        return acceptedTime
    }

    /**
     * Uber: toque em "Aceitar"/"Tenho interesse" ainda NÃO é corrida — a Uber pode dar a viagem a outro motorista (06/12
     * 10:12 "Aceitar" e 11:00/11:43 "Tenho interesse" sem viagem). Grava o toque na oferta ("tapAt"/"tapVia"), que só vira
     * aceite com a confirmação da Uber ([acceptTappedOffer]) ou com os ganhos do dia ([onDayEarnings]). Retorna o "time".
     */
    @Synchronized
    fun markTapped(source: String, price: Double, tapAt: Long, via: String): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = findTappedOffer(arr, source, price, tapAt) ?: return null
        if (o.optBoolean("accepted", false)) return null
        o.put("tapAt", tapAt).put("tapVia", via)
        saveHistory(arr)
        return o.optLong("time")
    }

    /**
     * Uber deu a viagem tocada às [tapAt] (tela "Encontro com", navegação ao embarque, chegada, PIN ou "Iniciar"): ACEITE
     * no instante do toque. [passenger] ("Encontro com Eduarda") vai para o card. Retorna o "time" do card aceito agora;
     * null se não achou a oferta ou ela já estava aceita (aí só completa o passageiro).
     */
    @Synchronized
    fun acceptTappedOffer(source: String, price: Double, tapAt: Long, via: String, passenger: String?): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = findTappedOffer(arr, source, price, tapAt) ?: return null
        val named = !passenger.isNullOrBlank() && o.optString("passengerName", "").isBlank()
        if (named) o.put("passengerName", passenger)
        if (o.optBoolean("accepted", false)) {
            if (named) saveHistory(arr)
            return null
        }
        o.put("accepted", true).put("acceptedAt", tapAt).put("acceptedAtText", formatDateTime(tapAt)).put("acceptedVia", via)
        saveHistory(arr)
        android.util.Log.i("amigão", "✅ ACEITE confirmado pela $source: R$ ${o.optDouble("price")} tocada em ${formatDateTime(tapAt)} (via $via)")
        return o.optLong("time")
    }

    @Synchronized
    fun openTrips(source: String, atMs: Long, excludeAcceptedAt: Long = 0L): OpenTrips =
        openTrips(JSONArray(prefs.getString("history", "[]")), source, atMs, excludeAcceptedAt)

    /**
     * Uber: a viagem tocada foi dada (confirmação). O toque já gravou o aceite ([acceptTappedOffer]); aqui completa o
     * passageiro e aceita se ainda não estava. Retorna o "time" do card (para a notificação); null se não achou a oferta.
     */
    @Synchronized
    fun confirmTappedOffer(source: String, price: Double, tapAt: Long, via: String, passenger: String?): Long? {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = findTappedOffer(arr, source, price, tapAt) ?: return null
        if (!passenger.isNullOrBlank() && o.optString("passengerName", "").isBlank()) o.put("passengerName", passenger)
        if (!o.optBoolean("accepted", false)) {
            o.put("accepted", true).put("acceptedAt", tapAt).put("acceptedAtText", formatDateTime(tapAt)).put("acceptedVia", via)
        }
        o.put("acceptConfirmedVia", via)
        saveHistory(arr)
        return o.optLong("time")
    }

    /**
     * Uber: o toque em "Aceitar"/"Tenho interesse" marcou o aceite, mas a viagem foi para outro motorista (nova oferta
     * antes da confirmação, outro toque, ou nenhum sinal da viagem em 30 min). Desfaz o aceite gravado NESSE toque — só se
     * nada mais aconteceu na corrida (chegada, início, fim, cancelamento) e o motorista não mexeu no card. Retorna o "time".
     */
    @Synchronized
    fun revertTappedAccept(source: String, price: Double, tapAt: Long, reason: String): Long? {
        fun done(o: JSONObject, k: String) = o.has(k) && !o.isNull(k) && o.optLong(k, 0L) > 0L
        val arr = JSONArray(prefs.getString("history", "[]"))
        val o = findTappedOffer(arr, source, price, tapAt) ?: return null
        if (!o.optBoolean("accepted", false) || o.optLong("acceptedAt", 0L) != tapAt) return null
        if (done(o, "acceptEditedAt") || listOf("arrivedAt", "tripStartedAt", "tripEndedAt", "canceledAt").any { done(o, it) }) return null
        o.put("accepted", false).put("acceptedAt", JSONObject.NULL).put("acceptedAtText", JSONObject.NULL).put("acceptedVia", JSONObject.NULL)
            .put("tapRevertedAt", System.currentTimeMillis()).put("tapRevertReason", reason)
        saveHistory(arr)
        android.util.Log.i("amigão", "↩️ Aceite do toque desfeito: $source R$ ${o.optDouble("price")} tocada em ${formatDateTime(tapAt)} ($reason)")
        return o.optLong("time")
    }

    /** Há corrida desta plataforma iniciada e ainda aberta? */
    fun hasOpenStartedTrip(source: String, atMs: Long): Boolean =
        hasOpenStartedTrip(JSONArray(prefs.getString("history", "[]")), source, atMs)

    /**
     * Bairro dos Correios no card da oferta com estes endereços (mesma plataforma, lida nos últimos 10 min). Retorna true
     * se gravou (o card muda de hora de edição e vai ao outro aparelho na sincronização).
     */
    @Synchronized
    fun setCorreiosBairros(source: String, pickupAddr: String?, dropAddr: String?, pickup: String?, pickupDiffers: Boolean,
                           drop: String?, dropDiffers: Boolean, atMs: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (atMs - o.optLong("time", 0L) > 10 * 60_000L) break
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!CardAddress.isReading(o, "pickupAddress", pickupAddr) || !CardAddress.isReading(o, "dropoffAddress", dropAddr)) continue
            if (!putCorreiosBairros(o, pickup, pickupDiffers, drop, dropDiffers)) return false
            saveHistory(arr)
            return true
        }
        return false
    }

    // ------------------------------------------------- áreas de risco que aprendem: ruas pendentes de aprovação

    private fun riskPendingArr(): JSONArray = try { JSONArray(prefs.getString("risk_pending", "[]")) } catch (_: Exception) { JSONArray() }

    /** Como a regra aparece no card e na tarja enquanto a rua espera a aprovação. */
    fun riskPendingDescription(p: RiskLearn.Plan) = p.description + " · aguardando aprovação"

    /**
     * As ruas sugeridas ([RiskLearn.learn]) viram pendências (nada entra no mapa sem o motorista aprovar). Rua recusada não
     * volta; a que já está pendente só atualiza a última vez vista. Retorna (ruas que valem agora para a oferta, as que
     * são novas na lista). Quem é novo avisa o motorista ([RiskPendingNotifier]).
     */
    @Synchronized
    fun proposeRisk(plans: List<RiskLearn.Plan>, notify: Boolean = true): Pair<List<RiskLearn.Plan>, List<RiskLearn.Plan>> {
        if (plans.isEmpty()) return emptyList<RiskLearn.Plan>() to emptyList()
        val arr = riskPendingArr()
        val now = System.currentTimeMillis()
        val active = ArrayList<RiskLearn.Plan>()
        val fresh = ArrayList<RiskLearn.Plan>()
        for (p in plans) {
            val at = (0 until arr.length()).firstOrNull { arr.optJSONObject(it)?.optString("id") == p.id }
            if (at == null) {
                arr.put(JSONObject().put("id", p.id).put("street", p.rule.optString("street")).put("city", p.rule.optString("city"))
                    .put("bairro", p.bairro).put("mapId", p.mapId).put("mapName", p.mapName).put("example", p.example)
                    .put("firstAt", now).put("lastAt", now).put("seen", 1).put("status", "pending"))
                active += p; fresh += p
                continue
            }
            val e = arr.getJSONObject(at)
            if (e.optString("status") == "rejected") continue
            e.put("lastAt", now).put("seen", e.optInt("seen", 1) + 1)
            active += p
        }
        prefs.edit().putString("risk_pending", arr.toString()).apply()
        if (fresh.isNotEmpty() && notify) {
            try { RiskPendingNotifier.show(appContext, riskPendingCount(), fresh.map { it.rule.optString("street") }) } catch (_: Exception) {}
        }
        return active to fresh
    }

    /** Pendentes de aprovação (já tiradas as que o mapa passou a ter, por exemplo pela sincronização). */
    @Synchronized
    fun riskPending(): List<JSONObject> {
        val arr = riskPendingArr()
        val maps = settings().zoneMapsJson
        val keep = JSONArray()
        val out = ArrayList<JSONObject>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            // Já decidida (no mapa dela ou em outro, aprovada ou ignorada): sai da lista
            if (RiskLearn.inMap(maps, e.optString("mapId"), e.optString("mapName"), e.optString("street")) ||
                RiskLearn.inAnyMap(maps, e.optString("street"), e.optString("city"))) continue
            keep.put(e)
            if (e.optString("status") == "pending") out += e
        }
        if (keep.length() != arr.length()) prefs.edit().putString("risk_pending", keep.toString()).apply()
        return out.sortedByDescending { it.optLong("lastAt") }
    }

    fun riskPendingCount(): Int = riskPending().size

    /**
     * O motorista decide uma rua pendente. Nos dois casos ela entra no mapa (e vai ao outro aparelho), e por isso não é
     * sugerida de novo: aprovada vale como roxo; ignorada fica na lista marcada "ignorada" (não deixa a tarja roxa e pode
     * ser reativada ou excluída no mapa). Retorna quantas ainda esperam.
     */
    @Synchronized
    fun decideRisk(id: String, approve: Boolean): Int {
        val arr = riskPendingArr()
        val at = (0 until arr.length()).firstOrNull { arr.optJSONObject(it)?.optString("id") == id } ?: return riskPendingCount()
        val e = arr.getJSONObject(at)
        val s = settings()
        val idx = RiskLearn.indexOf(s.zoneMapsJson, e.optString("mapId"), e.optString("mapName"))
        if (idx >= 0 && !RiskLearn.inMap(s.zoneMapsJson, e.optString("mapId"), e.optString("mapName"), e.optString("street")) &&
            !RiskLearn.inAnyMap(s.zoneMapsJson, e.optString("street"), e.optString("city"))) {
            val rule = JSONObject().put("street", e.optString("street")).put("city", e.optString("city"))
                .put("operator", JSONObject.NULL).put("number", JSONObject.NULL).put("matchType", "contains")
                .put("neighborhood", e.optString("bairro")).put("auto", true)
            if (!approve) rule.put("ignored", true)
            val json = RiskLearn.apply(s.zoneMapsJson!!, RiskLearn.Plan(idx, e.optString("mapName"), rule, e.optString("bairro")), System.currentTimeMillis())
            save(s.copy(zoneMapsJson = json))
            try { LinkManager.pushMaps(appContext, json) } catch (_: Exception) {}
        }
        arr.remove(at)
        DiagLog.log("RISCO", "rua \"${e.optString("street")}\" (${e.optString("bairro")}, ${e.optString("city")}) " +
            (if (approve) "aprovada: entrou no mapa ${e.optString("mapName")}" else "ignorada: está no mapa ${e.optString("mapName")} sem deixar a tarja roxa"))
        prefs.edit().putString("risk_pending", arr.toString()).apply()
        val left = riskPendingCount()
        if (left == 0) try { RiskPendingNotifier.cancel(appContext) } catch (_: Exception) {}
        return left
    }

    /**
     * Ruas pendentes que valem para a oferta, SÓ com o que já está guardado dos Correios (sem internet): a oferta já nasce
     * roxa. Rua nova entra na lista de pendências e avisa o motorista. Retorna as ruas que valem agora.
     */
    fun riskFromCache(pickupAddr: String?, dropAddr: String?): List<RiskLearn.Plan> {
        val maps = settings().zoneMapsJson
        if (maps.isNullOrBlank()) return emptyList()
        val p = CepBairro.cached(appContext, pickupAddr)
        val d = CepBairro.cached(appContext, dropAddr)
        if (p == null && d == null) return emptyList()
        return proposeRisk(RiskLearn.learn(maps, pickupAddr, p, dropAddr, d)).first
    }

    /** Depois da consulta dos Correios (internet): o mesmo de [riskFromCache]. */
    fun riskFromLookup(pickupAddr: String?, pickup: CepBairro.Found?, dropAddr: String?, drop: CepBairro.Found?): List<RiskLearn.Plan> {
        val maps = settings().zoneMapsJson
        if (maps.isNullOrBlank()) return emptyList()
        return proposeRisk(RiskLearn.learn(maps, pickupAddr, pickup, dropAddr, drop)).first
    }

    /**
     * Uma vez: as ruas que ficaram de fora dos mapas nas ofertas já no histórico (bairro dos Correios guardado nos cards)
     * entram como pendentes de aprovação — 15/12: Wilson Silva, João de Aquino, Flor de Ouro, Antônio Vieira de Carvalho,
     * São Joaquim e Bastos. Um único aviso no fim.
     */
    fun seedRiskPending() {
        if (prefs.getBoolean("risk_seed_1512", false)) return
        prefs.edit().putBoolean("risk_seed_1512", true).apply()
        val maps = settings().zoneMapsJson
        if (maps.isNullOrBlank()) return
        val arr = JSONArray(prefs.getString("history", "[]"))
        val plans = ArrayList<RiskLearn.Plan>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            for ((a, b) in listOf("pickupAddress" to "pickupBairroCorreios", "dropoffAddress" to "dropoffBairroCorreios")) {
                val addr = if (o.isNull(a)) null else o.optString(a)
                val f = RiskLearn.foundFromText(if (o.isNull(b)) null else o.optString(b)) ?: continue
                RiskLearn.plan(maps, addr, f)?.let { plans += it }
            }
        }
        val (_, fresh) = proposeRisk(plans.distinctBy { it.id }, notify = false)
        DiagLog.log("RISCO", "ruas do histórico fora dos mapas, em bairros do mapa: ${fresh.size} pendente(s) de aprovação" +
            if (fresh.isEmpty()) "" else " (" + fresh.joinToString("; ") { "${it.rule.optString("street")} — ${it.bairro}" } + ")")
        if (fresh.isNotEmpty()) try { RiskPendingNotifier.show(appContext, riskPendingCount(), fresh.map { it.rule.optString("street") }) } catch (_: Exception) {}
    }

    /** O card da oferta (mesmos endereços, até 10 min) passa a mostrar a regra de risco e a tarja roxa. */
    @Synchronized
    fun markRiskOnCard(source: String, pickupAddr: String?, dropAddr: String?, description: String, atMs: Long): Boolean {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (atMs - o.optLong("time", 0L) > 10 * 60_000L) break
            if (!o.optString("source", "").equals(source, ignoreCase = true)) continue
            if (!CardAddress.isReading(o, "pickupAddress", pickupAddr) || !CardAddress.isReading(o, "dropoffAddress", dropAddr)) continue
            if (!o.isNull("matchedBlacklist") && o.optString("matchedBlacklist").isNotBlank()) return false
            o.put("matchedBlacklist", description).put("overallStatus", SemaforoStatus.PURPLE.name)
            // Já aceita e em andamento: a releitura confere de novo e avisa por voz ([RiskRecheck])
            o.remove("riskCheckKey")
            saveHistory(arr)
            return true
        }
        return false
    }

    /** Nome do passageiro ("Encontro com Eduarda") no card que ainda não tem. */
    @Synchronized
    fun setPassengerIfBlank(time: Long, name: String) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time") != time) continue
            if (o.optString("passengerName", "").isBlank()) { o.put("passengerName", name); saveHistory(arr) }
            return
        }
    }

    /**
     * Card criado manualmente pelo motorista no histórico:
     * - type "ride": corrida com todas as informações (valor, trechos, nota, endereços, aceite/início/fim)
     * - type "bonus": bônus/promoção da plataforma (valor, data, descrição)
     * Inserido na posição cronológica correta. Retorna o "time" do card.
     */
    /**
     * Recupera cards a partir do diário (diag.log) depois de um "Limpar histórico" acidental.
     * Cada item é uma oferta lida ({kind:"offer", time, source, price, pickupKm, pickupMin, tripKm, tripMin, rawTexts?,
     * endereços?, accepted?, acceptedAt?, arrivedAt?, tripStartedAt?, tripEndedAt?, canceledAt?, canceledBy?, note?})
     * ou um card manual/recompensa ({kind:"manual", ...campos do [addManualEntry]}).
     * Avalia com as configurações atuais (mesma tarja do app) e NUNCA mexe em card existente: pula o que já está
     * no histórico (mesmo time, ou mesma plataforma/valor em até 10 s). Retorna (criados, total).
     */
    @Synchronized
    fun rebuildFromLog(items: JSONArray): Pair<Int, Int> {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val list = (0 until arr.length()).map { arr.getJSONObject(it) }.toMutableList()
        fun exists(t: Long, src: String, price: Double) = list.any {
            val dt = kotlin.math.abs(it.optLong("time") - t)
            dt == 0L || (dt <= 10_000L && it.optString("source").equals(src, true) && kotlin.math.abs(it.optDouble("price") - price) < 0.01)
        }
        val s = settings()
        var created = 0
        val manuals = mutableListOf<JSONObject>() // gravados depois das ofertas (addManualEntry grava sozinho)
        for (i in 0 until items.length()) {
            val m = items.optJSONObject(i) ?: continue
            val t = m.optLong("time"); val src = m.optString("source"); val price = m.optDouble("price", 0.0)
            if (t <= 0L || src.isBlank() || exists(t, src, price)) continue
            if (m.optString("kind") == "manual") { manuals.add(m); continue }
            val raw = m.optJSONArray("rawTexts")?.let { r -> (0 until r.length()).map { r.optString(it) } } ?: emptyList()
            fun str(k: String) = m.optString(k, "").trim().takeIf { it.isNotEmpty() && it != "null" }
            val addrs = if (raw.isNotEmpty()) OfferParser.extractAddresses(raw, src) else Pair(null, null)
            val offer = Offer(
                source = src, price = price,
                pickupKm = m.optDouble("pickupKm", 0.0), pickupMin = m.optInt("pickupMin", 0),
                tripKm = m.optDouble("tripKm", 0.0), tripMin = m.optInt("tripMin", 0),
                rating = if (m.has("rating") && !m.isNull("rating")) m.optDouble("rating") else null,
                rawTexts = raw,
                pickupAddress = str("pickupAddress") ?: addrs.first,
                dropoffAddress = str("dropoffAddress") ?: addrs.second,
            )
            val e = DecisionEngine.evaluate(offer, s)
            val o = buildHistoryItem(offer, e, t, accepted = m.optBoolean("accepted", false))
            for ((k, via) in listOf("acceptedAt" to "acceptedVia", "arrivedAt" to "arrivedVia", "tripStartedAt" to "tripStartedVia", "canceledAt" to "canceledBy")) {
                val v = m.optLong(k, 0L)
                if (v > 0L) o.put(k, v).put(k + "Text", formatDateTime(v)).put(via, m.optString(via, "diário"))
            }
            val end = m.optLong("tripEndedAt", 0L)
            if (end > 0L) {
                val from = m.optLong("tripStartedAt", 0L).takeIf { it > 0L } ?: m.optLong("acceptedAt", t)
                val el = ((end - from) / 60000L).toInt().coerceAtLeast(1)
                o.put("tripEndedAt", end).put("tripEndedAtText", formatDateTime(end))
                    .put("actualDurationMin", el).put("durationDiffMin", el - e.totalMin)
                    .put("durationArrow", if (el < e.totalMin) "UP" else if (el > e.totalMin) "DOWN" else "EQUAL")
            }
            str("note")?.let { o.put("note", it) }
            o.put("rebuilt", true)
            list.add(o)
            created++
        }
        list.sortByDescending { it.optLong("time") }
        saveHistory(retainHistory(list))
        for (m in manuals) {
            val map = HashMap<String, Any?>()
            for (k in m.keys()) if (k != "kind") map[k] = m.get(k)
            addManualEntry(map)
            created++
        }
        return created to JSONArray(prefs.getString("history", "[]")).length()
    }

    @Synchronized
    fun addManualEntry(m: Map<*, *>): Long {
        fun num(k: String): Double? = (m[k] as? Number)?.toDouble()
        fun int(k: String): Int = (m[k] as? Number)?.toInt() ?: 0
        fun long(k: String): Long? = (m[k] as? Number)?.toLong()?.takeIf { it > 0L }
        fun str(k: String): String? = (m[k] as? String)?.trim()?.takeIf { it.isNotEmpty() }

        val type = str("type") ?: "ride"
        val source = str("source") ?: "Uber"
        val listed = num("price") ?: 0.0
        // Valor ajustado pela plataforma depois do fim: é o que conta; o da corrida fica riscado ([setAdjustedPrice])
        val adjusted = num("adjustedPrice")?.takeIf { type != "bonus" && it > 0.0 && kotlin.math.abs(it - listed) >= 0.01 }
        val price = adjusted ?: listed
        val time = uniqueTime(long("time") ?: System.currentTimeMillis())
        val note = str("note")

        val item: JSONObject = if (type == "bonus") {
            bonusCardJson(time, source, price, note)
        } else {
            val offer = Offer(
                source = source,
                price = price,
                pickupKm = num("pickupKm") ?: 0.0,
                pickupMin = int("pickupMin"),
                tripKm = num("tripKm") ?: 0.0,
                tripMin = int("tripMin"),
                rating = num("rating"),
                rawTexts = emptyList(),
                pickupAddress = str("pickupAddress"),
                dropoffAddress = str("dropoffAddress"),
            )
            val e = DecisionEngine.evaluate(offer, settings())
            val auto = m["auto"] as? Boolean ?: false // criado pelo app (aceite detectado), não pelo motorista
            val o = buildHistoryItem(offer, e, time, accepted = true, typed = !auto)
            val offerOnly = m["offerOnly"] as? Boolean ?: false // só registro da oferta (sem aceite)
            o.put("entryType", if (auto) "offer" else "ride").put("manual", !auto).put("note", note ?: JSONObject.NULL)
            o.put("reservation", m["reservation"] as? Boolean ?: false)
            if (adjusted != null) o.put("listedPrice", listed)
            if (m.containsKey("tip")) setTip(o, num("tip"))
            if (m.containsKey("toll")) setToll(o, num("toll"))
            // Endereço da lista da 99 em que o motorista informou o número: é dele, e nenhuma leitura o troca
            if (!offerOnly && auto) for (k in listOf("pickupAddress", "dropoffAddress")) if (m[k + "Typed"] == true) CardAddress.putTyped(o, k, str(k))
            // Taxa de deslocamento (99): a corrida nasce CANCELADA com a taxa
            num("cancelFee")?.takeIf { it > 0.0 }?.let { fee ->
                val at = long("acceptedAt") ?: time
                o.put("cancelFee", fee).put("canceledAt", at).put("canceledAtText", formatDateTime(at)).put("canceledBy", "motorista")
            }
            if (offer.pickupMin + offer.tripMin == 0) {
                // Sem minutos conhecidos: não inventa R$/hora
                o.put("perHour", 0.0).put("hourStatus", "REGULAR")
            }
            val acceptedAt = long("acceptedAt") ?: time
            if (offerOnly) {
                o.put("accepted", false).put("acceptedAt", JSONObject.NULL)
            } else {
                o.put("acceptedAt", acceptedAt).put("acceptedAtText", formatDateTime(acceptedAt))
                    .put("acceptedVia", str("acceptedVia") ?: "manual")
            }
            val startedAt = long("tripStartedAt")
            if (startedAt != null) {
                o.put("tripStartedAt", startedAt).put("tripStartedAtText", formatDateTime(startedAt)).put("tripStartedVia", "manual")
            }
            val endedAt = long("tripEndedAt")
            if (endedAt != null) {
                val from = startedAt ?: acceptedAt
                val elapsedMin = ((endedAt - from) / 60000L).toInt().coerceAtLeast(1)
                val totalMin = e.totalMin
                o.put("tripEndedAt", endedAt).put("tripEndedAtText", formatDateTime(endedAt))
                    .put("actualDurationMin", elapsedMin).put("durationDiffMin", elapsedMin - totalMin)
                    .put("durationArrow", when {
                        elapsedMin < totalMin -> "UP"
                        elapsedMin > totalMin -> "DOWN"
                        else -> "EQUAL"
                    })
            }
            o
        }

        // Inserção cronológica (lista da mais recente para a mais antiga)
        val arr = JSONArray(prefs.getString("history", "[]"))
        val out = JSONArray()
        var inserted = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (!inserted && o.optLong("time", 0L) <= time) {
                out.put(item)
                inserted = true
            }
            out.put(o)
        }
        if (!inserted) out.put(item)
        saveHistory(retainHistory((0 until out.length()).map { out.getJSONObject(it) }))
        android.util.Log.i("amigão", "📝 Card manual ($type) criado no histórico: $source R$ $price em ${formatDateTime(time)}")
        return time
    }

    /**
     * Valor COMBINADO da corrida (inDrive: contra-oferta aceita pelo passageiro). Guarda o valor original
     * da oferta em "offerPrice" e recalcula R$/km e R$/hora com o valor combinado.
     */
    @Synchronized
    fun updateAgreedPrice(time: Long, agreedPrice: Double) {
        if (agreedPrice <= 0.0) return
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) != time) continue
            val current = o.optDouble("price", 0.0)
            if (kotlin.math.abs(current - agreedPrice) < 0.01) return
            if (!o.has("offerPrice") || o.isNull("offerPrice")) o.put("offerPrice", current)
            o.put("price", agreedPrice)
            // R$/km e R$/h do que fica com o motorista (tarifa − taxa do inDrive), como na oferta (27/11: o valor
            // combinado era dividido cheio e o card do inDrive mostrava R$/km e R$/h acima do real)
            val offer = Offer(
                source = o.optString("source", ""), price = agreedPrice,
                pickupKm = o.optDouble("pickupKm", 0.0), pickupMin = o.optInt("pickupMin", 0),
                tripKm = o.optDouble("tripKm", 0.0), tripMin = o.optInt("tripMin", 0),
                rating = if (o.isNull("rating")) null else o.optDouble("rating"),
            )
            val e = DecisionEngine.evaluate(offer, settings(), if (o.has("feePct") && !o.isNull("feePct")) o.optDouble("feePct") else null)
            o.put("perKm", e.perKm).put("perHour", if (offer.pickupMin + offer.tripMin == 0) 0.0 else e.perHour)
                .put("kmStatus", e.kmStatus.name).put("hourStatus", e.hourStatus.name).put("score", e.score)
            // Sem os textos da oferta a reavaliação não vê local indesejado: o roxo fica
            if (o.optString("overallStatus") != "PURPLE") o.put("overallStatus", e.overallStatus.name).put("verdict", e.verdict.name)
            saveHistory(arr)
            android.util.Log.i("amigão", "💰 Valor combinado registrado: R$ $agreedPrice (oferta original R$ $current)")
            return
        }
    }

    /** Marca a oferta (pelo "time") como RESERVA agendada. */
    @Synchronized
    fun markReservation(time: Long) {
        val arr = JSONArray(prefs.getString("history", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optLong("time", 0L) == time) {
                if (!o.optBoolean("reservation", false)) {
                    o.put("reservation", true)
                    saveHistory(arr)
                }
                return
            }
        }
    }

    /** Compatibilidade: aceite sem retorno do item. */
    fun markLastOfferAccepted(source: String, price: Double? = null): Boolean =
        markAccepted(source, price) != null

    /** Extra/gorjeta da corrida: somado ao valor do motorista, sem taxa. 0/vazio remove. Marca a edição para a sincronização. */
    private fun setTip(o: JSONObject, tip: Double?) {
        val v = tip?.takeIf { it > 0.0 }
        if (v == o.optDouble("tip", 0.0).takeIf { it > 0.0 }) return
        if (v != null) o.put("tip", v) else o.remove("tip")
        o.put("tipEditedAt", System.currentTimeMillis())
    }

    /** Pedágio pago pelo motorista: custo da corrida (não muda o bruto). 0/vazio remove. Marca a edição para a sincronização. */
    private fun setToll(o: JSONObject, toll: Double?) {
        val v = toll?.takeIf { it > 0.0 }
        if (v == o.optDouble("toll", 0.0).takeIf { it > 0.0 }) return
        if (v != null) o.put("toll", v) else o.remove("toll")
        o.put("tollEditedAt", System.currentTimeMillis())
    }

    private fun inDriveFeeOf(o: JSONObject, default: Double): Double =
        if (!o.optString("source").equals("inDrive", true) || o.optString("entryType") == "bonus") 0.0
        else if (o.has("feePct") && !o.isNull("feePct")) o.optDouble("feePct", default) else default

    @Synchronized
    fun history(): List<Map<String, Any?>> {
        val arr = JSONArray(prefs.getString("history", "[]"))
        val currentCpk = VehicleCost.perKm(settings().costConfigJson)
        val inDriveFee = settings().inDriveFeePct
        val bonusPaid = inDriveBonusPaid(arr)
        // Card com campo faltando é pulado (antes um único card derrubava a lista inteira: Histórico vazio em 24/11)
        return (0 until arr.length()).mapNotNull { i -> try {
            dartMap(arr.getJSONObject(i), currentCpk, inDriveFee, bonusPaid)
        } catch (e: Exception) {
            android.util.Log.w("amigão", "card ilegível pulado: ${e.message}"); null
        } }
    }

    /** Rua sem número, como a própria plataforma mostrou (o que o motorista escreveu não é conferido). */
    private fun addressNoNumber(o: JSONObject, k: String): Boolean = o.optString(k + "Via") != CardAddress.VIA_MANUAL &&
        CardAddress.kindOf(o.optString("source"), CardAddress.str(o, k)) == CardAddress.Kind.STREET_ONLY

    private fun coord(o: JSONObject, k: String): Double? = if (o.has(k) && !o.isNull(k)) o.optDouble(k) else null

    /** Card como o Flutter lê ([history]): já com o valor pago ao motorista (taxa do inDrive, bônus, gorjeta) e o custo. */
    private fun dartMap(o: JSONObject, currentCpk: Double?, inDriveFee: Double, bonusPaid: Map<Long, Double>): Map<String, Any?> {
            val feeBonus = bonusPaid[o.optLong("time")] ?: 0.0
            return mapOf(
                "time" to o.getLong("time"),
                "source" to o.getString("source"),
                "price" to o.optDouble("price", 0.0),
                // inDrive: tarifa − taxa de serviço (a da oferta, ou a padrão das Configurações) = valor pago ao motorista
                "feePct" to inDriveFeeOf(o, inDriveFee),
                "feeFromOffer" to (o.has("feePct") && !o.isNull("feePct")),
                // Parte da taxa paga pelo bônus do inDrive: volta ao motorista (fica com o valor inteiro)
                "feeBonus" to feeBonus,
                "tip" to o.optDouble("tip", 0.0),
                "toll" to o.optDouble("toll", 0.0),
                "cancelFee" to o.optDouble("cancelFee", 0.0),
                // + extra/gorjeta, que não paga taxa
                "netPrice" to o.optDouble("price", 0.0) * (1 - inDriveFeeOf(o, inDriveFee) / 100.0) + feeBonus + o.optDouble("tip", 0.0),
                "pickupKm" to o.optDouble("pickupKm", 0.0),
                "pickupMin" to o.optInt("pickupMin", 0),
                "tripKm" to o.optDouble("tripKm", 0.0),
                "tripMin" to o.optInt("tripMin", 0),
                "totalKm" to o.optDouble("totalKm", o.optDouble("pickupKm", 0.0) + o.optDouble("tripKm", 0.0)),
                "totalMin" to o.optInt("totalMin", o.optInt("pickupMin", 0) + o.optInt("tripMin", 0)),
                "rating" to if (o.isNull("rating")) null else o.getDouble("rating"),
                "perKm" to o.optDouble("perKm", 0.0),
                "perHour" to o.optDouble("perHour", 0.0),
                "score" to o.optInt("score", 50),
                "verdict" to o.optString("verdict", "MAYBE"),
                "overallStatus" to o.optString("overallStatus", "REGULAR"),
                "kmStatus" to o.optString("kmStatus", "REGULAR"),
                "hourStatus" to o.optString("hourStatus", "REGULAR"),
                "ratingStatus" to o.optString("ratingStatus", "REGULAR"),
                "badReason" to if (o.isNull("badReason")) null else o.optString("badReason"),
                "matchedBlacklist" to if (o.isNull("matchedBlacklist")) null else o.optString("matchedBlacklist"),
                "pickupAddress" to if (o.isNull("pickupAddress")) null else o.optString("pickupAddress"),
                "dropoffAddress" to if (o.isNull("dropoffAddress")) null else o.optString("dropoffAddress"),
                // Leitura que a regra recusou ("Endereço não lido"), quem escreveu o endereço ("gps", "manual"…) e se falta o número
                "pickupAddressRaw" to CardAddress.str(o, "pickupAddressRaw"),
                "dropoffAddressRaw" to CardAddress.str(o, "dropoffAddressRaw"),
                "pickupAddressVia" to CardAddress.str(o, "pickupAddressVia"),
                "dropoffAddressVia" to CardAddress.str(o, "dropoffAddressVia"),
                "pickupNoNumber" to addressNoNumber(o, "pickupAddress"),
                "dropoffNoNumber" to addressNoNumber(o, "dropoffAddress"),
                // Coordenada que o app da corrida mandou ao GPS: a rota do card parte dela
                "pickupLat" to coord(o, "pickupLat"), "pickupLng" to coord(o, "pickupLng"),
                "dropoffLat" to coord(o, "dropoffLat"), "dropoffLng" to coord(o, "dropoffLng"),
                // Bairro dos Correios (base de CEP) e se a plataforma mostrou outro
                "pickupBairroCorreios" to o.optString("pickupBairroCorreios", "").ifBlank { null },
                "pickupBairroDiffers" to o.optBoolean("pickupBairroDiffers", false),
                "dropoffBairroCorreios" to o.optString("dropoffBairroCorreios", "").ifBlank { null },
                "dropoffBairroDiffers" to o.optBoolean("dropoffBairroDiffers", false),
                "stopAddresses" to o.optJSONArray("stopAddresses")?.let { a -> (0 until a.length()).map { a.optString(it) } },
                "stopCount" to o.optInt("stopCount", 0),
                // Custo operacional da corrida (deslocamento total × custo/km). Cards antigos, sem o valor gravado,
                // usam o custo/km atual das Settings.
                "costPerKm" to (if (o.has("costPerKm") && !o.isNull("costPerKm")) o.optDouble("costPerKm") else currentCpk),
                "operatingCost" to (if (o.has("operatingCost") && !o.isNull("operatingCost")) o.optDouble("operatingCost")
                    else currentCpk?.let { it * o.optDouble("totalKm", 0.0) }),
                "accepted" to o.optBoolean("accepted", false),
                "bidNotTakenAt" to if (o.isNull("bidNotTakenAt") || o.optLong("bidNotTakenAt", 0L) <= 0L) null else o.optLong("bidNotTakenAt"),
                "entryType" to o.optString("entryType", "offer"),
                "manual" to o.optBoolean("manual", false),
                "note" to if (o.isNull("note")) null else o.optString("note"),
                "reservation" to o.optBoolean("reservation", false),
                "acceptedAt" to if (o.isNull("acceptedAt")) null else o.optLong("acceptedAt"),
                "acceptedAtText" to if (o.isNull("acceptedAtText")) null else o.optString("acceptedAtText"),
                "acceptedVia" to if (o.isNull("acceptedVia")) null else o.optString("acceptedVia"),
                "arrivedAt" to if (o.isNull("arrivedAt")) null else o.optLong("arrivedAt"),
                "canceledAt" to if (!o.has("canceledAt") || o.isNull("canceledAt")) null else o.optLong("canceledAt"),
                "canceledBy" to if (!o.has("canceledBy") || o.isNull("canceledBy")) null else o.optString("canceledBy"),
                "arrivedVia" to if (o.isNull("arrivedVia")) null else o.optString("arrivedVia"),
                "offerPrice" to if (o.isNull("offerPrice")) null else o.optDouble("offerPrice"),
                "listedPrice" to if (o.isNull("listedPrice")) null else o.optDouble("listedPrice"),
                "tripStartedAt" to if (o.isNull("tripStartedAt")) null else o.optLong("tripStartedAt"),
                "tripStartedAtText" to if (o.isNull("tripStartedAtText")) null else o.optString("tripStartedAtText"),
                "tripStartedVia" to if (o.isNull("tripStartedVia")) null else o.optString("tripStartedVia"),
                "tripEndedAt" to if (o.isNull("tripEndedAt")) null else o.optLong("tripEndedAt"),
                "tripEndedAtText" to if (o.isNull("tripEndedAtText")) null else o.optString("tripEndedAtText"),
                "tripEndedVia" to if (o.isNull("tripEndedVia")) null else o.optString("tripEndedVia"),
                "actualDurationMin" to if (o.isNull("actualDurationMin")) null else o.optInt("actualDurationMin"),
                "durationDiffMin" to if (o.isNull("durationDiffMin")) null else o.optInt("durationDiffMin"),
                "durationArrow" to if (o.isNull("durationArrow")) null else o.optString("durationArrow"),
                // Passageiro: nome (PIN, "Encontro com", tela da inDrive) e nº de corridas lidos na oferta — no
                // Histórico, antes da nota, para achar o card (antes não iam para a tela: as corridas nunca apareciam)
                "passengerName" to passengerNameOf(o),
                "passengerTrips" to if (!o.has("passengerTrips") || o.isNull("passengerTrips")) null else o.optInt("passengerTrips"),
                "passengerTripsPlus" to o.optBoolean("passengerTripsPlus", false),
            )
    }

    /**
     * Ganhos guardados à parte quando o motorista limpa o histórico: o relatório do mês (acumulado e projeção) continua
     * certo depois do "Limpar histórico". Só o que conta no ganho (corridas aceitas e recompensas), enxuto e já com o
     * valor pago calculado; vai ao outro aparelho junto com as exclusões. Guarda o mês atual e os 2 anteriores.
     */
    @Synchronized
    fun archiveEarnings(arr: JSONArray, now: Long = System.currentTimeMillis()): Int {
        val currentCpk = VehicleCost.perKm(settings().costConfigJson)
        val inDriveFee = settings().inDriveFeePct
        val bonusPaid = inDriveBonusPaid(arr)
        val add = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!earningsCard(o)) continue
            val m = try { dartMap(o, currentCpk, inDriveFee, bonusPaid) } catch (_: Exception) { continue }
            add.put(slimArchive(m, now))
        }
        if (add.length() == 0) return 0
        val merged = mergeArchive(earningsArchiveArr(), add, archiveFloor(now))
        prefs.edit().putString("earnings_archive", merged.toString()).apply()
        return add.length()
    }

    /** Cópia recebida do outro aparelho (ele limpou o histórico lá). */
    @Synchronized
    fun mergeEarningsArchive(remote: JSONArray?) {
        if (remote == null || remote.length() == 0) return
        val merged = mergeArchive(earningsArchiveArr(), remote, archiveFloor(System.currentTimeMillis()))
        prefs.edit().putString("earnings_archive", merged.toString()).apply()
    }

    private fun earningsArchiveArr(): JSONArray =
        try { JSONArray(prefs.getString("earnings_archive", "[]")) } catch (_: Exception) { JSONArray() }

    /** Para o envio: a cópia toda ([sinceMs] = 0) ou só o que foi guardado desde então. */
    @Synchronized
    fun earningsArchiveSince(sinceMs: Long): JSONArray {
        val arr = earningsArchiveArr()
        if (sinceMs <= 0L) return arr
        val out = JSONArray()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optLong("archivedAt") >= sinceMs }?.let { out.put(it) }
        return out
    }

    /** Ganhos guardados, no formato do [history] (o Flutter soma ao histórico, sem repetir o mesmo card). */
    @Synchronized
    fun earningsArchive(): List<Map<String, Any?>> {
        val arr = earningsArchiveArr()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            o.keys().asSequence().associateWith { k -> if (o.isNull(k)) null else o.get(k) }
        }
    }

    /**
     * "Limpar histórico": apaga todos os cards como a exclusão em lote — cada um vai para "history_deleted" e o envio
     * em tempo real leva as exclusões ao outro aparelho, que apaga os mesmos cards (e a sincronização não os traz de
     * volta). Corridas registradas depois não são afetadas. Retorna quantos cards saíram.
     */
    @Synchronized
    fun clearHistory(): Int {
        val arr = historyArray()
        // Os ganhos do mês ficam guardados à parte (relatório do mês: acumulado e projeção)
        val kept = try { archiveEarnings(arr) } catch (_: Exception) { 0 }
        if (kept > 0) DiagLog.log("HISTORICO", "ganhos de $kept card(s) guardados para o relatório do mês antes de limpar")
        val times = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optLong("time", 0L)?.takeIf { t -> t > 0L } }
        val n = deleteHistoryItems(times)
        // Card sem "time" (inválido, não sincroniza): sai também
        if (historyArray().length() > 0) saveHistory(JSONArray())
        return n
    }

    @Synchronized
    fun getHistoryRawJson(): String {
        return prefs.getString("history", "[]") ?: "[]"
    }

    @Synchronized
    fun mergeHistoryJson(remoteJsonStr: String): Pair<Int, Int> {
        return try {
            val remoteArr = JSONArray(remoteJsonStr)
            val localArr = JSONArray(prefs.getString("history", "[]"))

            val map = mutableMapOf<Long, JSONObject>()
            for (i in 0 until localArr.length()) {
                val o = localArr.getJSONObject(i)
                val t = o.optLong("time", 0L)
                if (t > 0) map[t] = o
            }

            val deleted = JSONObject(deletedJson())
            var newCount = 0
            for (i in 0 until remoteArr.length()) {
                val o = remoteArr.getJSONObject(i)
                val t = o.optLong("time", 0L)
                if (t > 0) {
                    if (deleted.has(t.toString())) continue // excluído aqui: não volta
                    val localItem = map[t]
                    if (localItem == null) {
                        map[t] = o
                        newCount++
                        continue
                    }
                    // Vale a versão alterada por último (em qualquer aparelho), completada com o que só a outra tem
                    map[t] = mergeCard(localItem, o)
                }
            }

            val sortedList = map.values.sortedByDescending { it.optLong("time", 0L) }
            val mergedArr = retainHistory(sortedList)
            saveHistory(mergedArr, stamp = false)
            Pair(newCount, mergedArr.length())
        } catch (e: Exception) {
            android.util.Log.e("amigão", "Erro ao mesclar historico: ${e.message}")
            Pair(0, 0)
        }
    }

    @Synchronized
    fun getSavedPrompts(): List<String> {
        val arr = JSONArray(prefs.getString("saved_prompts", "[]"))
        return (0 until arr.length()).map { arr.getString(it) }
    }

    @Synchronized
    fun savePrompt(prompt: String): Boolean {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return false
        val arr = JSONArray(prefs.getString("saved_prompts", "[]"))
        for (i in 0 until arr.length()) {
            if (arr.getString(i).equals(trimmed, ignoreCase = true)) return false
        }
        arr.put(trimmed)
        prefs.edit().putString("saved_prompts", arr.toString()).apply()
        return true
    }

    @Synchronized
    fun deleteSavedPrompt(prompt: String): Boolean {
        val trimmed = prompt.trim()
        val arr = JSONArray(prefs.getString("saved_prompts", "[]"))
        val newArr = JSONArray()
        var removed = false
        for (i in 0 until arr.length()) {
            val p = arr.getString(i)
            if (p.equals(trimmed, ignoreCase = true)) {
                removed = true
            } else {
                newArr.put(p)
            }
        }
        if (removed) {
            prefs.edit().putString("saved_prompts", newArr.toString()).apply()
        }
        return removed
    }

    @Synchronized
    /**
     * Backup em JSON. kind = "geral": configurações (semáforo, mapas, custos, IA…) e prompts, SEM histórico;
     * "historico": só o histórico (e as exclusões); "completo": tudo (formato antigo).
     */
    fun exportBackupJson(kind: String = "completo"): String {
        val root = JSONObject()
        root.put("app", "amigão")
        root.put("version", 2)
        root.put("kind", kind)
        root.put("timestamp", System.currentTimeMillis())
        if (kind == "mapas") {
            // Só os mapas (zonas e logradouros): para compartilhar com outro motorista sem levar mais nada
            val maps = try { JSONArray(settings().zoneMapsJson ?: "[]") } catch (_: Exception) { JSONArray() }
            root.put("maps", maps)
            return root.toString(2)
        }
        if (kind != "historico") {
            val settingsJson = prefs.getString("settings_v2", null)
            root.put("settings", if (settingsJson != null) JSONObject(settingsJson) else JSONObject(settings().toJson()))
            root.put("saved_prompts", JSONArray(prefs.getString("saved_prompts", "[]")))
        }
        if (kind != "geral") {
            root.put("history", JSONArray(prefs.getString("history", "[]")))
            root.put("history_deleted", JSONObject(deletedJson()))
        }
        return root.toString(2)
    }

    /**
     * Restaura um backup (qualquer tipo). Configurações: as do arquivo, mas os ajustes PRÓPRIOS deste aparelho
     * ([DEVICE_SETTING_KEYS]) ficam como estão. Histórico: SOMA ao atual (não apaga nada; card que já existe fica).
     * Prompts: junta os do arquivo com os atuais.
     */
    @Synchronized
    fun restoreBackupJson(jsonStr: String): Map<String, Any> {
        return try {
            val root = JSONObject(jsonStr)
            if (root.has("maps") && !root.has("settings")) {
                // Backup só de mapas (de outro motorista ou deste): SOMA aos mapas daqui; nada mais muda
                val (merged, added, updated) = mergeMapsBackup(settings().zoneMapsJson, root.getJSONArray("maps"))
                save(settings().copy(zoneMapsJson = merged))
                return mapOf(
                    "success" to true, "mapsCount" to added, "mapsUpdated" to updated, "historyCount" to 0, "promptsCount" to 0,
                    "message" to "Mapas restaurados: $added novo(s)${if (updated > 0) ", $updated atualizado(s)" else ""}."
                )
            }
            if (!root.has("settings") && !root.has("history")) {
                return mapOf("success" to false, "message" to "Arquivo de backup inválido.")
            }
            var mapsCount = 0
            var historyCount = 0
            var promptsCount = 0
            if (root.has("settings")) {
                val incoming = root.getJSONObject("settings")
                if (incoming.has("zoneMapsJson")) {
                    try { mapsCount = JSONArray(incoming.getString("zoneMapsJson")).length() } catch (_: Exception) {}
                }
                applySharedSettings(incoming, System.currentTimeMillis())
            }
            if (root.has("history")) {
                root.optJSONObject("history_deleted")?.let { applyDeleted(it.toString()) }
                historyCount = mergeHistoryJson(root.getJSONArray("history").toString()).first
            }
            if (root.has("saved_prompts")) promptsCount = mergePrompts(root.getJSONArray("saved_prompts"))
            mapOf(
                "success" to true,
                "mapsCount" to mapsCount,
                "historyCount" to historyCount,
                "promptsCount" to promptsCount,
                "message" to "Backup restaurado com sucesso!"
            )
        } catch (e: Exception) {
            mapOf("success" to false, "message" to "Erro ao restaurar: ${e.message}")
        }
    }

    // ------------------------------------------------- abastecimentos (km/l real)

    fun fuelLog(): JSONArray = FuelLog.parse(prefs.getString("fuel_log", null))

    /** Abastecimento: km do odômetro parcial, valor pago e preço do litro. Vai ao outro aparelho na hora. */
    @Synchronized
    fun addFuelEntry(km: Double, amount: Double, price: Double, fuel: String): JSONArray {
        val before = fuelLog()
        val log = FuelLog.withEntry(before, System.currentTimeMillis(), km, amount, price, fuel)
        prefs.edit().putString("fuel_log", log.toString()).apply()
        applyFuelToCost(before, log, "abastecimento")
        try { LinkManager.pushFuelLog(appContext, log) } catch (_: Exception) {}
        return log
    }

    /** Corrige um abastecimento lançado errado. */
    @Synchronized
    fun editFuelEntry(id: Long, km: Double, amount: Double, price: Double, fuel: String): JSONArray {
        val before = fuelLog()
        val log = FuelLog.withEdited(before, id, km, amount, price, fuel, System.currentTimeMillis())
        prefs.edit().putString("fuel_log", log.toString()).apply()
        applyFuelToCost(before, log, "abastecimento corrigido")
        try { LinkManager.pushFuelLog(appContext, log) } catch (_: Exception) {}
        return log
    }

    /** Apaga (ou, com [deleted] = false, desfaz a exclusão de) um abastecimento. */
    @Synchronized
    fun deleteFuelEntry(id: Long, deleted: Boolean = true): JSONArray {
        val before = fuelLog()
        val log = FuelLog.withDeleted(before, id, deleted)
        prefs.edit().putString("fuel_log", log.toString()).apply()
        applyFuelToCost(before, log, if (deleted) "abastecimento apagado" else "abastecimento restaurado")
        try { LinkManager.pushFuelLog(appContext, log) } catch (_: Exception) {}
        return log
    }

    /** Abastecimentos do outro aparelho ([FuelLog.merge]). Retorna true se mudou. */
    @Synchronized
    fun mergeFuelLog(incoming: JSONArray): Boolean {
        val before = fuelLog()
        val merged = FuelLog.merge(before, incoming)
        if (merged.toString() == before.toString()) return false
        prefs.edit().putString("fuel_log", merged.toString()).apply()
        applyFuelToCost(before, merged, "abastecimento do outro aparelho")
        return true
    }

    /**
     * Custos do veículo acompanham os abastecimentos ([FuelLog.costWithFuel]): rendimento = média do Início; preço =
     * o do abastecimento mais novo. Cada aparelho aplica ao receber o registro do outro, então os dois ficam iguais.
     */
    private fun applyFuelToCost(before: JSONArray, after: JSONArray, why: String) {
        try {
            val s = settings()
            val json = FuelLog.costWithFuel(s.costConfigJson, before, after) ?: return
            save(s.copy(costConfigJson = json))
            val o = JSONObject(json)
            DiagLog.log("CUSTO", "custos do veículo pelo $why: ${o.optString("fuelInUse")} " +
                "R$ ${o.optDouble("fuelPrice")}/un, ${o.optDouble("kmPerLiter")} km/un")
        } catch (e: Exception) {
            DiagLog.log("CUSTO", "custos do veículo não atualizados pelo $why: ${e.message}")
        }
    }

    /**
     * Uma vez (19/12): o rendimento das configurações passa a ser a média dos abastecimentos já registrados. O preço
     * fica como está (pode ter sido digitado depois do último abastecimento); ele segue os próximos.
     */
    @Synchronized
    fun migrateFuelCost1912() {
        if (prefs.getBoolean("fuel_cost_mig_1912", false)) return
        prefs.edit().putBoolean("fuel_cost_mig_1912", true).apply()
        val log = fuelLog()
        applyFuelToCost(log, log, "registro de abastecimentos (ajuste único)")
    }

    fun fuelLogStatus(): Map<String, Any?> = FuelLog.status(fuelLog())

    // ------------------------------------------------- odômetro parcial do turno (zerado no começo do turno; km do dia)

    fun odometerLog(): JSONArray = FuelLog.parse(prefs.getString("odometer_log", null))

    /** Leitura do odômetro do turno informada no Assistente (já são os km do turno). Vai ao outro aparelho na hora. */
    @Synchronized
    fun addOdometer(km: Double, at: Long? = null, kind: String = "end"): JSONArray {
        val now = System.currentTimeMillis()
        // [at]: leitura de um turno que já acabou (ex.: informada no Relatório do turno), gravada no fim dele
        val cur = odometerLog()
        val used = (0 until cur.length()).mapNotNull { cur.optJSONObject(it)?.optLong("id") }.toSet()
        var id = at ?: now
        while (id in used) id++
        val entry = JSONObject().put("id", id).put("km", km).put("updatedAt", now)
        if (kind == "start") entry.put("kind", "start") // início de sessão; sem "kind" = fim (leituras antigas)
        val log = JSONArray(cur.toString()).put(entry)
        prefs.edit().putString("odometer_log", log.toString()).apply()
        try { LinkManager.pushOdometerLog(appContext, log) } catch (_: Exception) {}
        return log
    }

    @Synchronized
    fun deleteOdometer(id: Long, deleted: Boolean = true): JSONArray {
        val log = FuelLog.withDeleted(odometerLog(), id, deleted)
        prefs.edit().putString("odometer_log", log.toString()).apply()
        try { LinkManager.pushOdometerLog(appContext, log) } catch (_: Exception) {}
        return log
    }

    /** Leituras do outro aparelho (mesma junção dos abastecimentos: a alteração mais recente vale). */
    @Synchronized
    fun mergeOdometerLog(incoming: JSONArray): Boolean {
        val before = odometerLog()
        val merged = FuelLog.merge(before, incoming)
        if (merged.toString() == before.toString()) return false
        prefs.edit().putString("odometer_log", merged.toString()).apply()
        return true
    }

    /** Para o app: leituras válidas, da mais antiga à mais nova. */
    fun odometerReadings(): List<Map<String, Any?>> {
        val log = odometerLog()
        return (0 until log.length()).mapNotNull { log.optJSONObject(it) }
            .filter { !it.optBoolean("deleted", false) && (it.optDouble("km", 0.0) > 0 || it.optString("kind") == "start") }
            .sortedBy { it.optLong("id") }
            .map { mapOf("id" to it.optLong("id"), "km" to it.optDouble("km", 0.0), "kind" to it.optString("kind", "end").ifBlank { "end" }) }
    }

    // ------------------------------------------------- carteira do inDrive (saldo pré-pago)

    fun inDriveWallet(): JSONObject = InDriveWallet.parse(prefs.getString("indrive_wallet", null))

    private fun historyArray(): JSONArray = try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }

    /** O motorista informa o saldo que a carteira do inDrive mostra agora (primeira vez ou correção). */
    @Synchronized
    fun setInDriveBalance(amount: Double): JSONObject {
        val w = InDriveWallet.withBase(inDriveWallet(), amount, System.currentTimeMillis())
        prefs.edit().putString("indrive_wallet", w.toString()).apply()
        DiagLog.log("CARTEIRA", "saldo do inDrive informado: ${InDriveWallet.brl(amount)}")
        try { LinkManager.pushInDriveWallet(appContext, w) } catch (_: Exception) {}
        return w
    }

    /** Recarga feita na carteira do inDrive: soma ao saldo na hora. */
    @Synchronized
    fun addInDriveRecharge(amount: Double): JSONObject {
        val w = InDriveWallet.withRecharge(inDriveWallet(), amount, System.currentTimeMillis())
        prefs.edit().putString("indrive_wallet", w.toString()).apply()
        try { LinkManager.pushInDriveWallet(appContext, w) } catch (_: Exception) {}
        return w
    }

    /** O motorista informa o bônus que o inDrive mostra agora (separado da carteira; zero = acabou). */
    @Synchronized
    fun setInDriveBonus(amount: Double): JSONObject {
        val w = InDriveWallet.withBonus(inDriveWallet(), amount, System.currentTimeMillis())
        prefs.edit().putString("indrive_wallet", w.toString()).apply()
        DiagLog.log("CARTEIRA", "bônus do inDrive informado: ${InDriveWallet.brl(amount)}")
        try { LinkManager.pushInDriveWallet(appContext, w) } catch (_: Exception) {}
        return w
    }

    /** Carteira vinda do outro aparelho (junção sem conflito: ver [InDriveWallet.merge]). Retorna true se mudou. */
    @Synchronized
    fun mergeInDriveWallet(incoming: JSONObject): Boolean {
        val before = inDriveWallet()
        val merged = InDriveWallet.merge(before, incoming)
        if (merged.toString() == before.toString()) return false
        prefs.edit().putString("indrive_wallet", merged.toString()).apply()
        return true
    }

    /** Saldo (já sem as taxas das corridas aceitas) e mais uma de taxa [extraFee]; null se a carteira não foi configurada. */
    fun inDriveProjected(extraFee: Double = 0.0): Double? {
        try { creditInDriveCampaignIfDue() } catch (_: Exception) {}
        val w = inDriveWallet()
        if (!InDriveWallet.configured(w)) return null
        return InDriveWallet.projected(w, historyArray(), settings().inDriveFeePct, System.currentTimeMillis(), extraFee)
    }

    /** Para o app: saldo agora, bônus, taxas das corridas em andamento e a última recarga. */
    fun inDriveWalletStatus(): Map<String, Any?> {
        try { creditInDriveCampaignIfDue() } catch (_: Exception) {}
        val w = inDriveWallet()
        val hist = historyArray()
        val pct = settings().inDriveFeePct
        val now = System.currentTimeMillis()
        val l = InDriveWallet.ledger(w, hist, pct, now)
        val rs = w.optJSONArray("recharges") ?: JSONArray()
        val all = (0 until rs.length()).mapNotNull { rs.optJSONObject(it) }
        val last = all.filter { !it.optBoolean("bonus", false) }.maxByOrNull { it.optLong("id") }
        return mapOf(
            "configured" to InDriveWallet.configured(w),
            "balance" to l.balance,
            "projected" to l.balance,
            "reserved" to l.reserved,
            "bonus" to l.bonus,
            "reservedFromBonus" to l.reservedFromBonus,
            "baseAt" to w.optLong("baseAt", 0L),
            "lastRechargeAmount" to last?.optDouble("amount"),
            "lastRechargeAt" to last?.optLong("id"),
        )
    }

    // ------------------------------------------------- campanha da 99 por fases (Multiplica 99)

    fun campaign99(): Campaign99.Config? = Campaign99.parse(prefs.getString("campaign_99", null))

    /** Configuração da campanha vinda do app (null = desligar). Vai ao outro aparelho na hora. */
    @Synchronized
    fun setCampaign99(json: JSONObject?) {
        val now = System.currentTimeMillis()
        val c = json?.let { Campaign99.parse(JSONObject(it.toString()).put("updatedAt", now).toString()) }
        val out = c?.let { Campaign99.toJson(it) }
            ?: JSONObject().put("day", "").put("phases", JSONArray()).put("updatedAt", now) // desligada (data vazia)
        prefs.edit().putString("campaign_99", out.toString()).apply()
        try { LinkManager.pushCampaign(appContext, "campaign_99", out) } catch (_: Exception) {}
    }

    /** Campanha vinda do outro aparelho: vale a alteração mais recente. Retorna true se mudou. */
    @Synchronized
    fun mergeCampaign99(incoming: JSONObject): Boolean {
        val localAt = try { JSONObject(prefs.getString("campaign_99", null) ?: "{}").optLong("updatedAt", 0L) } catch (_: Exception) { 0L }
        if (incoming.optLong("updatedAt", 0L) <= localAt) return false
        prefs.edit().putString("campaign_99", incoming.toString()).apply()
        return true
    }

    private fun campaign99Raw(): JSONObject = try { JSONObject(prefs.getString("campaign_99", null) ?: "{}") } catch (_: Exception) { JSONObject() }

    /** Para o app: configuração e, se a campanha é hoje, o andamento. */
    fun campaign99Status(): Map<String, Any?> {
        try { completaCardDue() } catch (_: Exception) {}
        val c = campaign99()
        val now = System.currentTimeMillis()
        val active = Campaign99.active(c, now)
        val p = if (active) Campaign99.progress(c!!, historyArray(), now) else null
        return mapOf(
            "config" to (c?.let { Campaign99.toJson(it).toString() }),
            "active" to active,
            "running" to Campaign99.running(c, now),
            "today" to Campaign99.dayOf(now),
            "done" to p?.done, "phaseIdx" to p?.phaseIdx, "inPhase" to p?.inPhase, "phaseRides" to p?.phaseRides,
            "bonus" to p?.bonus, "phaseBonus" to p?.phaseBonus, "pendingBonus" to p?.pendingBonus, "concluded" to p?.concluded,
            "notFinished" to p?.notFinished, "open" to p?.open, "tf" to p?.tf, "eligible" to p?.eligible,
            "cancelsLeft" to p?.cancelsLeft?.takeIf { it != Int.MAX_VALUE }, "nextPct" to p?.nextPct,
            "earned" to p?.earned, "guarantee" to p?.guarantee, "nextGuarantee" to p?.nextGuarantee,
        )
    }

    /**
     * Completa: o card da diferença até o valor garantido nasce quando o horário acaba. Se nenhuma corrida foi gravada
     * depois disso, o Início o cria ao abrir (pela gravação normal do histórico, que o envia ao outro aparelho).
     */
    private fun completaCardDue() {
        val c = campaign99() ?: return
        val now = System.currentTimeMillis()
        if (!c.completa || !Campaign99.active(c, now) || !Campaign99.windowOver(c, now)) return
        val probe = Campaign99.applyPhaseCards(c, historyArray(), now, deviceId()) { t, v, n -> bonusCardJson(t, "99", v, n) }
        if (probe.isNotEmpty()) saveHistory(historyArray(), stamp = false)
    }

    /** Tarja da oferta da 99 na Completa ([Campaign99.completaTag]); null fora dela. */
    fun campaign99CompletaTag(offer: Offer): String? {
        if (!offer.source.equals("99", ignoreCase = true)) return null
        val c = campaign99() ?: return null
        val now = System.currentTimeMillis()
        if (!c.completa || !Campaign99.running(c, now)) return null
        val arr = historyArray()
        val p = Campaign99.progress(c, arr, now)
        // Valor das corridas da 99 aceitas no horário e ainda em andamento
        var openEarned = 0.0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optString("source").equals("99", ignoreCase = true) || !o.optBoolean("accepted", false)) continue
            if (o.optString("entryType", "offer") == "bonus") continue
            val at = o.optLong("acceptedAt", o.optLong("time", 0L))
            val ended = o.optLong("tripEndedAt", 0L) > 0L || o.optLong("canceledAt", 0L) > 0L
            if (!ended && Campaign99.inWindow(c, at) && now - at < 3 * 3600_000L) openEarned += o.optDouble("price", 0.0)
        }
        return Campaign99.completaTag(c, p, offer.price, openEarned)
    }

    /** Oferta da 99 com a campanha de hoje: (% da fase, bônus em R$) que ela rende se concluída; null fora da campanha. */
    fun campaign99OfferBonus(offer: Offer): Pair<Double, Double>? {
        if (!offer.source.equals("99", ignoreCase = true)) return null
        val c = campaign99() ?: return null
        val now = System.currentTimeMillis()
        if (!Campaign99.running(c, now)) return null
        val p = Campaign99.progress(c, historyArray(), now)
        return Campaign99.nextBonus(c, p, offer.price, Campaign99.dyn(offer.rawTexts))
    }

    // ------------------------------------------------- campanha do inDrive por período (bônus na carteira)

    fun inDriveCampaign(): InDriveCampaign.Config? = InDriveCampaign.parse(prefs.getString("indrive_campaign", null))

    private fun inDriveCampaignRaw(): JSONObject = try { JSONObject(prefs.getString("indrive_campaign", null) ?: "{}") } catch (_: Exception) { JSONObject() }

    /** Configuração da campanha do inDrive (null = desligar). Vai ao outro aparelho na hora. */
    @Synchronized
    fun setInDriveCampaign(json: JSONObject?) {
        val now = System.currentTimeMillis()
        val out = json?.let { JSONObject(it.toString()).put("updatedAt", now) }?.takeIf { InDriveCampaign.parse(it.toString()) != null }
            ?: JSONObject().put("start", "").put("end", "").put("rides", 0).put("updatedAt", now)
        prefs.edit().putString("indrive_campaign", out.toString()).apply()
        try { LinkManager.pushCampaign(appContext, "indrive_campaign", out) } catch (_: Exception) {}
    }

    @Synchronized
    fun mergeInDriveCampaign(incoming: JSONObject): Boolean {
        if (incoming.optLong("updatedAt", 0L) <= inDriveCampaignRaw().optLong("updatedAt", 0L)) return false
        prefs.edit().putString("indrive_campaign", incoming.toString()).apply()
        return true
    }

    /**
     * Meta da campanha batida e o dia seguinte ao fim chegou: lança o bônus (separado da carteira, paga as taxas) com
     * id fixo (o início desse dia) — os dois aparelhos lançam o mesmo id e a junção não duplica. Só com a carteira
     * configurada. Até a v1.5.118 o bônus entrava como recarga na carteira: essa recarga passa a ser bônus.
     */
    @Synchronized
    fun creditInDriveCampaignIfDue() {
        var w = inDriveWallet()
        // Crédito de campanha lançado como recarga (id = início do dia em ponto, nunca o de uma recarga digitada)
        InDriveWallet.markCampaignCredits(w, InDriveCampaign::isDayStart)?.let { nw ->
            prefs.edit().putString("indrive_wallet", nw.toString()).apply()
            DiagLog.log("CARTEIRA", "bônus da campanha do inDrive lançado como recarga saiu da carteira e foi para o bônus")
            try { LinkManager.pushInDriveWallet(appContext, nw) } catch (_: Exception) {}
            w = nw
        }
        val c = inDriveCampaign() ?: return
        val id = InDriveCampaign.creditAt(c)
        if (!InDriveWallet.configured(w) || !InDriveCampaign.dueCredit(c, historyArray(), System.currentTimeMillis())) return
        val rs = w.optJSONArray("recharges") ?: JSONArray()
        if ((0 until rs.length()).any { rs.optJSONObject(it)?.optLong("id") == id }) return
        if (w.optLong("bonusAt", 0L) >= id) return // bônus informado depois do crédito já o inclui
        val nw = InDriveWallet.withRecharge(w, c.bonus, id, bonus = true)
        prefs.edit().putString("indrive_wallet", nw.toString()).apply()
        DiagLog.log("CARTEIRA", "bônus da campanha do inDrive (${c.rides} corridas de ${c.start} a ${c.end}): +R$ ${c.bonus} no bônus")
        try { LinkManager.pushInDriveWallet(appContext, nw) } catch (_: Exception) {}
    }

    /** Quanto da taxa de cada corrida do inDrive ("time" do card) o bônus pagou: o motorista fica com o valor inteiro. */
    private fun inDriveBonusPaid(arr: JSONArray): Map<Long, Double> = try {
        val w = inDriveWallet()
        val hasBonus = w.optLong("bonusAt", 0L) > 0L || (w.optJSONArray("recharges")?.let { rs ->
            (0 until rs.length()).any { rs.optJSONObject(it)?.optBoolean("bonus", false) == true }
        } ?: false)
        if (!hasBonus) emptyMap() else InDriveWallet.ledger(w, arr, settings().inDriveFeePct).paidByBonus
    } catch (_: Exception) { emptyMap() }

    /** Para o app: configuração, se está no período e quantas corridas já contam. */
    fun inDriveCampaignStatus(): Map<String, Any?> {
        val c = inDriveCampaign()
        val now = System.currentTimeMillis()
        val arr = historyArray()
        val times = c?.let { InDriveCampaign.concludedTimes(it, arr) } ?: emptyList()
        return mapOf(
            "config" to c?.let { InDriveCampaign.toJson(it).toString() },
            "active" to InDriveCampaign.active(c, now),
            "today" to InDriveCampaign.dayOf(now),
            "done" to (times.size + (c?.adjust ?: 0)).coerceAtLeast(0),
            "rideTimes" to times,
        )
    }

    // ------------------------------------------------- missões da Uber (bônus por número de viagens, com fases)

    private fun uberMissionsRaw(): JSONObject = try { JSONObject(prefs.getString("uber_missions", null) ?: "{}") } catch (_: Exception) { JSONObject() }

    fun uberMissions(): List<UberMission.Config> = UberMission.parseList(prefs.getString("uber_missions", null))

    /** Grava a lista de missões (a atual e as próximas). Vai ao outro aparelho na hora. */
    @Synchronized
    fun setUberMissions(missions: JSONArray) {
        val now = System.currentTimeMillis()
        val list = UberMission.keep((0 until missions.length()).mapNotNull { missions.optJSONObject(it)?.let(UberMission::parse) }, now)
        val out = JSONObject().put("missions", JSONArray().apply { list.forEach { put(UberMission.toJson(it)) } })
            .put("updatedAt", now)
        prefs.edit().putString("uber_missions", out.toString()).apply()
        try { LinkManager.pushCampaign(appContext, "uber_missions", out) } catch (_: Exception) {}
    }

    @Synchronized
    fun mergeUberMissions(incoming: JSONObject): Boolean {
        if (incoming.optLong("updatedAt", 0L) <= uberMissionsRaw().optLong("updatedAt", 0L)) return false
        prefs.edit().putString("uber_missions", incoming.toString()).apply()
        return true
    }

    /** Para o app: missões que ainda não acabaram, cada uma com quantas viagens já contam. */
    fun uberMissionsStatus(): Map<String, Any?> {
        val now = System.currentTimeMillis()
        val arr = historyArray()
        val cur = UberMission.current(uberMissions(), now)
        return mapOf(
            "now" to now,
            "currentId" to cur?.id,
            "missions" to UberMission.pending(uberMissions(), now).map { c ->
                mapOf("config" to UberMission.toJson(c).toString(), "rideTimes" to UberMission.concludedTimes(c, arr))
            },
        )
    }

    // ------------------------------------------------- configurações compartilhadas (sincronização e backup)

    /** Configurações iguais nos dois aparelhos (sem os ajustes próprios de cada um). */
    fun sharedSettingsJson(): JSONObject {
        val o = JSONObject(prefs.getString("settings_v2", null) ?: settings().toJson())
        DEVICE_SETTING_KEYS.forEach { o.remove(it) }
        // Carteira do inDrive: viaja junto, mas é juntada à parte (não depende do horário das configurações)
        o.put("inDriveWallet", inDriveWallet())
        o.put("fuelLog", fuelLog())
        o.put("odometerLog", odometerLog())
        o.put("campaign99", campaign99Raw())
        o.put("inDriveCampaign", inDriveCampaignRaw())
        o.put("uberMissions", uberMissionsRaw())
        return o
    }

    /** Quando as configurações compartilhadas mudaram por último neste aparelho. */
    fun sharedSettingsAt(): Long = prefs.getLong("shared_settings_at", 0L)

    /**
     * Aplica configurações vindas do outro aparelho ou de um backup, mantendo os ajustes próprios deste aparelho.
     * Só aplica se [at] for mais recente que as daqui. Retorna true se mudou algo.
     */
    @Synchronized
    fun applySharedSettings(incomingRaw: JSONObject, at: Long): Boolean {
        val incoming = JSONObject(incomingRaw.toString())
        val walletChanged = incoming.optJSONObject("inDriveWallet")?.let { mergeInDriveWallet(it) } ?: false
        incoming.remove("inDriveWallet")
        val fuelChanged = incoming.optJSONArray("fuelLog")?.let { mergeFuelLog(it) } ?: false
        incoming.remove("fuelLog")
        val odoChanged = incoming.optJSONArray("odometerLog")?.let { mergeOdometerLog(it) } ?: false
        incoming.remove("odometerLog")
        val campaignChanged = incoming.optJSONObject("campaign99")?.let { mergeCampaign99(it) } ?: false
        incoming.remove("campaign99")
        val idcChanged = incoming.optJSONObject("inDriveCampaign")?.let { mergeInDriveCampaign(it) } ?: false
        incoming.remove("inDriveCampaign")
        val umChanged = incoming.optJSONObject("uberMissions")?.let { mergeUberMissions(it) } ?: false
        incoming.remove("uberMissions")
        if (incoming.length() == 0) return walletChanged || fuelChanged || odoChanged || campaignChanged || idcChanged || umChanged
        val newer = at > sharedSettingsAt()
        val local = JSONObject(prefs.getString("settings_v2", null) ?: settings().toJson())
        val changed = mergeSharedSettings(local, incoming, newer)
        if (!changed && !newer) return walletChanged || fuelChanged || odoChanged || campaignChanged || idcChanged || umChanged
        val s = Settings.fromJson(local.toString())
        sharedCachedSettings = s
        prefs.edit().putString("settings_v2", s.toJson())
            .apply { if (newer) putLong("shared_settings_at", at) }
            .apply()
        OfferAccessibilityService.instance?.notifySettingsChanged(s)
        return changed || walletChanged || fuelChanged || odoChanged || campaignChanged || idcChanged || umChanged
    }

    /** Junta prompts salvos (sem repetir). Retorna quantos entraram. */
    @Synchronized
    fun mergePrompts(incoming: JSONArray): Int {
        val arr = JSONArray(prefs.getString("saved_prompts", "[]"))
        val have = (0 until arr.length()).map { arr.getString(it).trim().lowercase() }.toMutableSet()
        var n = 0
        for (i in 0 until incoming.length()) {
            val p = incoming.optString(i).trim()
            if (p.isNotEmpty() && have.add(p.lowercase())) { arr.put(p); n++ }
        }
        if (n > 0) prefs.edit().putString("saved_prompts", arr.toString()).apply()
        return n
    }

    fun savedPromptsJson(): JSONArray = JSONArray(prefs.getString("saved_prompts", "[]"))
}
