package ai.gcodeflow

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var pendingResult: MethodChannel.Result? = null
    private var pendingFolderResult: MethodChannel.Result? = null
    private var pendingBackupPickResult: MethodChannel.Result? = null
    private var pendingSpeechResult: MethodChannel.Result? = null
    private var pendingAttachmentResult: MethodChannel.Result? = null
    private var pendingTripResult: MethodChannel.Result? = null
    private var pendingTripPrintsResult: MethodChannel.Result? = null
    private var pendingListPrintsResult: MethodChannel.Result? = null
    private var pendingGoogleResult: MethodChannel.Result? = null
    private lateinit var store: Store
    private var pendingCameraResult: MethodChannel.Result? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Celular: só retrato. Tablet (menor lado >= 600dp): retrato e paisagem.
        requestedOrientation = if (resources.configuration.smallestScreenWidthDp >= 600)
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        store = Store(this)
        // Ajuste dos marcadores de 09/12 (uma vez): antes de a tela do Semáforo ler as configurações
        try { store.migrateRideMarkers1570() } catch (_: Exception) {}
        try { store.migrateRideMarkers1112() } catch (_: Exception) {}
        try { store.migrateRideMarkers1412() } catch (_: Exception) {}
        try { store.migrateRideMarkers1712() } catch (_: Exception) {}
        try { store.migrateFuelCost1912() } catch (_: Exception) {}
        try { store.fixHistory1012() } catch (_: Exception) {}
        try { store.fixHistory1012b() } catch (_: Exception) {}
        try { store.fixHistory1012c() } catch (_: Exception) {}
        try { store.fixHistory1112() } catch (_: Exception) {}
        try { store.fixHistory1112b() } catch (_: Exception) {}
        ScreenshotHelper.ensureFoldersExist(this)
    }

    // Visível de verdade (onStart/onStop): no tablet com várias janelas o Amigão segue "ativo" mesmo coberto pela corrida
    override fun onStart() {
        super.onStart()
        AmigaoBubble.uiVisible = true
        AmigaoBubble.refresh(this, visible = false)
        resumeSecurityCamera()
    }

    /**
     * Câmera de segurança ligada nos ajustes mas parada (aparelho reiniciado, app fechado): volta a gravar ao abrir o
     * app — o Android só libera a câmera para o serviço com o app na frente.
     */
    private fun resumeSecurityCamera() {
        try {
            if (store.settings().securityCamera && !SecurityCameraService.running && SecurityCameraService.canRecord(this)) {
                SecurityCameraService.start(this)
            }
        } catch (e: Exception) {
            DiagLog.log("CAMERA", "não retomou a gravação: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CODE_CAMERA) return
        val result = pendingCameraResult ?: return
        pendingCameraResult = null
        result.success(startSecurityCamera())
    }

    /** Liga a gravação se a câmera foi permitida (o microfone é opcional: sem ele, vídeo sem áudio). */
    private fun startSecurityCamera(): Map<String, Any?> {
        if (!SecurityCameraService.canRecord(this)) {
            return mapOf("ok" to false, "message" to "Sem permissão da câmera: libere em Configurações do Android > Apps > Amigão > Permissões.")
        }
        val audio = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        return try {
            SecurityCameraService.start(this)
            DiagLog.init(this)
            DiagLog.log("CAMERA", "ligada pelo app (${if (audio) "com" else "sem"} áudio)")
            mapOf("ok" to true, "audio" to audio,
                "message" to if (audio) "Gravando o interior (com áudio)." else "Gravando o interior sem áudio (microfone não permitido).")
        } catch (e: Exception) {
            mapOf("ok" to false, "message" to "Não foi possível ligar a câmera: ${e.message}")
        }
    }

    override fun onStop() {
        AmigaoBubble.uiVisible = false
        AmigaoBubble.refresh(this, visible = true)
        super.onStop()
    }

    override fun onDestroy() {
        // Fechado nos recentes: o botão fica para trazê-lo de volta
        if (!isChangingConfigurations) {
            AmigaoBubble.uiVisible = false
            AmigaoBubble.refresh(this, visible = true)
        }
        super.onDestroy()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE_PICK_IMAGE) {
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                pendingResult?.success(mapOf("success" to false, "message" to "Nenhum print selecionado."))
                pendingResult = null
                return
            }
            processScreenshotUri(uri)
        } else if (requestCode == DriveBackup.RC_SIGN_IN) {
            val cb = pendingGoogleResult
            pendingGoogleResult = null
            try {
                val acc = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(data)
                    .getResult(com.google.android.gms.common.api.ApiException::class.java)
                DiagLog.log("BACKUP", "conta Google conectada")
                cb?.success(mapOf("success" to true, "email" to acc?.email))
            } catch (e: com.google.android.gms.common.api.ApiException) {
                // 10 = cliente OAuth (pacote/SHA-1) não confere; 12501 = cancelado pelo usuário
                val msg = when (e.statusCode) {
                    12501 -> "Login cancelado."
                    10 -> "O Google recusou o app (código 10): confira o pacote e o SHA-1 do cliente Android no Google Cloud."
                    7 -> "Sem internet para entrar na conta Google."
                    else -> "Falha no login Google (código ${e.statusCode})."
                }
                DiagLog.log("BACKUP", "login Google falhou: ${e.statusCode}")
                cb?.success(mapOf("success" to false, "message" to msg))
            }
        } else if (requestCode == REQUEST_CODE_PICK_TRIP_PRINTS) {
            val cb = pendingTripPrintsResult
            pendingTripPrintsResult = null
            val uris = ArrayList<Uri>()
            data?.clipData?.let { c -> for (i in 0 until c.itemCount) uris.add(c.getItemAt(i).uri) }
            if (uris.isEmpty()) data?.data?.let { uris.add(it) }
            if (resultCode != Activity.RESULT_OK || uris.isEmpty()) {
                cb?.success(mapOf("success" to false, "canceled" to true, "message" to "Nenhum print selecionado."))
                return
            }
            readTripPrints(uris.take(3), cb)
        } else if (requestCode == REQUEST_CODE_PICK_LIST_PRINTS) {
            val cb = pendingListPrintsResult
            pendingListPrintsResult = null
            val uris = LinkedHashSet<String>()
            data?.clipData?.let { c -> for (i in 0 until c.itemCount) uris.add(c.getItemAt(i).uri.toString()) }
            if (uris.isEmpty()) data?.data?.let { uris.add(it.toString()) }
            cb?.success(if (resultCode == Activity.RESULT_OK) uris.toList() else emptyList<String>())
        } else if (requestCode == REQUEST_CODE_PICK_TRIP) {
            val cb = pendingTripResult
            pendingTripResult = null
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                cb?.success(mapOf("success" to false, "canceled" to true, "message" to "Nenhum print selecionado."))
                return
            }
            readTripImage(uri, cb)
        } else if (requestCode == REQUEST_CODE_PICK_FOLDER) {
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                pendingFolderResult?.success(mapOf("success" to false, "message" to "Nenhuma pasta selecionada."))
                pendingFolderResult = null
                return
            }

            try {
                // Concede permissão persistente de leitura e escrita para esta pasta se suportado
                val takeFlags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                try {
                    contentResolver.takePersistableUriPermission(uri, takeFlags)
                } catch (e: Exception) {
                    android.util.Log.w("amigão", "takePersistableUriPermission falhou ou não necessário: ${e.message}")
                }

                val displayPath = formatFolderDisplayPath(uri)
                val current = store.settings()
                val updated = current.copy(
                    customStorageDirUri = uri.toString(),
                    customStorageDirPath = displayPath,
                )
                store.save(updated)
                ScreenshotHelper.ensureFoldersExist(this)

                pendingFolderResult?.success(mapOf(
                    "success" to true,
                    "uri" to uri.toString(),
                    "displayPath" to displayPath,
                ))
            } catch (e: Exception) {
                pendingFolderResult?.success(mapOf(
                    "success" to false,
                    "message" to "Erro ao configurar permissões da pasta: ${e.message}",
                ))
            } finally {
                pendingFolderResult = null
            }
        } else if (requestCode == REQUEST_CODE_PICK_BACKUP) {
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                pendingBackupPickResult?.success(mapOf("success" to false, "message" to "Nenhum arquivo selecionado."))
                pendingBackupPickResult = null
                return
            }
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val content = inputStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                if (content.isEmpty()) {
                    pendingBackupPickResult?.success(mapOf("success" to false, "message" to "O arquivo selecionado está vazio."))
                } else {
                    pendingBackupPickResult?.success(mapOf(
                        "success" to true,
                        "content" to content,
                    ))
                }
            } catch (e: Exception) {
                pendingBackupPickResult?.success(mapOf("success" to false, "message" to "Erro ao ler arquivo: ${e.message}"))
            } finally {
                pendingBackupPickResult = null
            }
        } else if (requestCode == REQUEST_CODE_SPEECH_INPUT) {
            val callback = pendingSpeechResult
            pendingSpeechResult = null
            if (resultCode == Activity.RESULT_OK && data != null) {
                val results = data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                val text = results?.firstOrNull() ?: ""
                if (text.isNotEmpty()) {
                    callback?.success(mapOf("success" to true, "text" to text))
                } else {
                    callback?.success(mapOf("success" to false, "message" to "Nenhuma fala detectada."))
                }
            } else {
                callback?.success(mapOf("success" to false, "message" to "Gravação cancelada."))
            }
        } else if (requestCode == REQUEST_CODE_PICK_ATTACHMENT) {
            val uri = data?.data
            if (resultCode != Activity.RESULT_OK || uri == null) {
                pendingAttachmentResult?.success(mapOf("success" to false, "message" to "Nenhum anexo selecionado."))
                pendingAttachmentResult = null
                return
            }
            processAttachmentUri(uri)
        }
    }

    /** Android 12+: a ligação por Bluetooth precisa da permissão BLUETOOTH_CONNECT (pedida na 1ª vez). */
    private fun requestLinkBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val s = store.settings().linkTransport
        if (s == "wifi") return
        if (checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runOnUiThread {
                requestPermissions(
                    arrayOf(android.Manifest.permission.BLUETOOTH_CONNECT, android.Manifest.permission.BLUETOOTH_SCAN),
                    902,
                )
            }
        }
    }

    /** Métodos que salvam algo que o outro aparelho também deve ter → texto do diário da sincronização automática. */
    // O histórico vai ao outro aparelho sozinho, em tempo real (HistoryPush, a cada gravação); aqui ficam só os
    // prompts e o backup restaurado, que seguem pela sincronização completa
    private fun autoSyncLabel(method: String): String? = when (method) {
        "savePrompt" -> "prompt salvo"
        "restoreBackup" -> "backup restaurado"
        else -> null
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)

        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, CHANNEL).setMethodCallHandler { call, result ->
            // Salvou prompts/backup: o outro aparelho recebe sozinho em 3 s (AutoSync espera o salvamento
            // terminar; vários salvamentos seguidos viram uma sincronização só)
            autoSyncLabel(call.method)?.let { AutoSync.afterSave(this, it) }
            when (call.method) {
                "isAccessibilityEnabled" -> result.success(isAccessibilityEnabled())

                "securityCameraStart" -> {
                    val missing = SecurityCameraService.missingPermissions(this)
                    if (missing.isEmpty()) {
                        result.success(startSecurityCamera())
                    } else {
                        pendingCameraResult?.success(mapOf("ok" to false, "message" to "Pedido substituído"))
                        pendingCameraResult = result
                        requestPermissions(missing.toTypedArray(), REQUEST_CODE_CAMERA)
                    }
                }

                "securityCameraStop" -> {
                    SecurityCameraService.stop(this)
                    result.success(true)
                }

                "securityCameraStatus" -> result.success(SecurityCameraService.status())

                // Histórico em tempo real com o outro aparelho: último envio confirmado e se há algo pendente
                "historyPushStatus" -> result.success(store.historyPushStatus())

                // Carteira do inDrive: saldo estimado, saldo informado pelo motorista e recargas
                "inDriveWallet" -> result.success(store.inDriveWalletStatus())

                // Abastecimentos: odômetro parcial + valor pago → litros e km/l
                "fuelLog" -> result.success(store.fuelLogStatus())
                // Odômetro parcial do turno: leituras informadas no Assistente (km rodados de verdade no relatório)
                "odometerLog" -> result.success(store.odometerReadings())
                "addOdometer" -> {
                    val km = call.argument<Double>("km")
                    // "start": odômetro no início da sessão (pode ser 0); "end" (padrão): no fim
                    val kind = call.argument<String>("kind")?.takeIf { it == "start" } ?: "end"
                    if (km == null || km < 0.0 || (kind == "end" && km <= 0.0)) result.error("ARG", "km", null)
                    else { store.addOdometer(km, call.argument<Number>("at")?.toLong(), kind); result.success(store.odometerReadings()) }
                }
                // Corrida em andamento no Início: hora de chegada do Waze (deste aparelho ou do outro)
                "navEta" -> result.success(NavEta.current()?.toMap())
                "navEtaAccess" -> result.success(NavEta.accessGranted(this))
                "openNavEtaAccess" -> result.success(NavEta.openAccess(this))
                "routeDistance" -> {
                    // Km de carro entre o embarque e o destino do card (18/12): Geocoder + rota do OpenStreetMap
                    val from = call.argument<String>("from").orEmpty()
                    val to = call.argument<String>("to").orEmpty()
                    // Coordenada que o app da corrida mandou ao GPS: exata, vale no lugar do endereço procurado
                    fun exact(leg: String, label: String): RouteDistance.Point? {
                        val lat = call.argument<Number>(leg + "Lat")?.toDouble() ?: return null
                        val lng = call.argument<Number>(leg + "Lng")?.toDouble() ?: return null
                        return RouteDistance.Point(lat, lng, label.ifBlank { "ponto do GPS" })
                    }
                    val fromAt = exact("from", from); val toAt = exact("to", to)
                    Thread {
                        val r: Map<String, Any> = try {
                            val x = RouteDistance.compute(this, from, to, fromAt, toAt)
                            DiagLog.log("ROTA", "${x.km} km (~${x.min} min) de \"${x.from.label}\" até \"${x.to.label}\"")
                            mapOf("ok" to true, "km" to x.km, "min" to x.min, "from" to x.from.label, "to" to x.to.label)
                        } catch (e: RouteDistance.Failure) {
                            DiagLog.log("ROTA", "sem rota (${e.code}): ${e.message}")
                            mapOf("ok" to false, "code" to e.code, "message" to (e.message ?: ""))
                        } catch (e: Exception) {
                            mapOf("ok" to false, "code" to "error", "message" to "Não foi possível calcular a rota agora.")
                        }
                        runOnUiThread { result.success(r) }
                    }.start()
                }
                "deleteOdometer" -> {
                    val id = call.argument<Number>("id")?.toLong()
                    if (id == null) result.error("ARG", "id", null)
                    else { store.deleteOdometer(id, call.argument<Boolean>("deleted") ?: true); result.success(store.odometerReadings()) }
                }
                "addFuelEntry", "editFuelEntry" -> {
                    val km = call.argument<Double>("km")
                    val amount = call.argument<Double>("amount")
                    val price = call.argument<Double>("price")
                    val fuel = call.argument<String>("fuel")?.takeIf { it.isNotBlank() } ?: "gasolina"
                    val id = call.argument<Number>("id")?.toLong()
                    if (km == null || amount == null || price == null || km <= 0.0 || amount <= 0.0 || price <= 0.0)
                        result.error("ARG", "km/amount/price", null)
                    else if (call.method == "editFuelEntry") {
                        if (id == null) result.error("ARG", "id", null)
                        else { store.editFuelEntry(id, km, amount, price, fuel); result.success(store.fuelLogStatus()) }
                    } else { store.addFuelEntry(km, amount, price, fuel); result.success(store.fuelLogStatus()) }
                }
                "deleteFuelEntry" -> {
                    val id = call.argument<Number>("id")?.toLong()
                    if (id == null) result.error("ARG", "id", null)
                    else { store.deleteFuelEntry(id, call.argument<Boolean>("deleted") ?: true); result.success(store.fuelLogStatus()) }
                }
                "riskPending" -> result.success(store.riskPending().map { e ->
                    mapOf("id" to e.optString("id"), "street" to e.optString("street"), "city" to e.optString("city"),
                        "bairro" to e.optString("bairro"), "mapName" to e.optString("mapName"), "example" to e.optString("example"),
                        "seen" to e.optInt("seen", 1), "lastAt" to e.optLong("lastAt"))
                })
                "riskDecide" -> result.success(store.decideRisk(call.argument<String>("id") ?: "", call.argument<Boolean>("approve") == true))
                "campaign99" -> result.success(store.campaign99Status())
                "inDriveCampaign" -> result.success(store.inDriveCampaignStatus())
                "uberMissions" -> result.success(store.uberMissionsStatus())
                "setUberMissions" -> {
                    store.setUberMissions(org.json.JSONArray(call.argument<String>("missions") ?: "[]"))
                    result.success(store.uberMissionsStatus())
                }
                "setInDriveCampaign" -> {
                    val raw = call.argument<String>("config")
                    store.setInDriveCampaign(raw?.let { org.json.JSONObject(it) })
                    result.success(store.inDriveCampaignStatus())
                }
                "setCampaign99" -> {
                    val raw = call.argument<String>("config")
                    store.setCampaign99(raw?.let { org.json.JSONObject(it) })
                    result.success(store.campaign99Status())
                }
                "setInDriveBalance" -> {
                    val v = call.argument<Double>("amount")
                    if (v == null) result.error("ARG", "amount", null)
                    else { store.setInDriveBalance(v); result.success(store.inDriveWalletStatus()) }
                }
                "addInDriveRecharge" -> {
                    val v = call.argument<Double>("amount")
                    if (v == null || v <= 0.0) result.error("ARG", "amount", null)
                    else { store.addInDriveRecharge(v); result.success(store.inDriveWalletStatus()) }
                }
                "setInDriveBonus" -> {
                    val v = call.argument<Double>("amount")
                    if (v == null || v < 0.0) result.error("ARG", "amount", null)
                    else { store.setInDriveBonus(v); result.success(store.inDriveWalletStatus()) }
                }

                "rideMarkerDefaults" -> result.success(RideMarkers.DEFAULT_JSON)

                "openAccessibilitySettings" -> {
                    startActivity(
                        Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    result.success(null)
                }

                "getSettings" -> {
                    val s = store.settings()
                    result.success(s.toMap())
                }

                "saveSettings" -> {
                    val args = call.arguments as? Map<*, *>
                    if (args != null) {
                        val before = store.settings()
                        val sharedBefore = store.sharedSettingsAt()
                        val s = Settings.fromMap(args)
                        store.save(s)
                        // Mudou algo que vale para os dois aparelhos (semáforo, marcadores, mapas, taxa…): vai sozinho
                        if (store.sharedSettingsAt() != sharedBefore) AutoSync.afterSave(this, "configurações salvas")
                        // Notificações com mapa desligadas neste aparelho: some com as que estão na bandeja
                        val tablet = LinkManager.isTablet(this)
                        if (OfferNotificationController.enabledFor(tablet, before.mapNotifTablet, before.mapNotifPhone) &&
                            !OfferNotificationController.enabledFor(tablet, s.mapNotifTablet, s.mapNotifPhone)) {
                            OfferNotificationController(this).cancel()
                        }
                        // Modo de trabalho, Street View/Rota e GPS padrão valem na hora no outro aparelho
                        if (before.workMode != s.workMode || before.mapMode != s.mapMode || before.gpsApp != s.gpsApp) {
                            LinkManager.pushRoleSettings(this, s)
                        }
                    }
                    result.success(null)
                }

                "testOverlay" -> {
                    val source = call.argument<String>("source") ?: "inDrive"
                    val price = call.argument<Double>("price") ?: 17.0
                    val totalKm = call.argument<Double>("totalKm") ?: 10.2
                    val totalMin = call.argument<Int>("totalMin") ?: 23
                    val rating = call.argument<Double>("rating") ?: 5.0
                    val rawTexts = (call.argument<List<*>>("rawTexts"))?.mapNotNull { it?.toString() } ?: emptyList()

                    val offer = Offer(
                        source = source,
                        price = price,
                        pickupKm = 0.0,
                        pickupMin = 0,
                        tripKm = totalKm,
                        tripMin = totalMin,
                        rating = rating,
                        rawTexts = rawTexts,
                        // Exemplo real (09/12): a Uber pôs "Taboão"; para os Correios é Jardim Paraíso → linha 📮 no topo
                        pickupAddress = call.argument<String>("pickupAddress") ?: "Avenida Silvestre Pires de Freitas, Taboão, Guarulhos",
                        dropoffAddress = call.argument<String>("dropoffAddress") ?: "Rua Marli, 316, Bananal, Guarulhos",
                    )

                    val settings = store.settings()
                    val evaluation = DecisionEngine.evaluate(offer, settings)

                    val service = OfferAccessibilityService.instance
                    if (service != null) {
                        service.showTestOverlay(offer, evaluation)
                        result.success(mapOf("shown" to true, "message" to "Tarja exibida no topo da tela!"))
                    } else {
                        result.success(mapOf("shown" to false, "message" to "Ative a Acessibilidade para ver a tarja flutuante."))
                    }
                }

                "diagLog" -> {
                    DiagLog.init(this)
                    DiagLog.log(call.argument<String>("tag") ?: "APP", (call.argument<String>("message") ?: "").replace("\n", " ⏎ "))
                    result.success(null)
                }

                "speakTest" -> {
                    VoiceAlerts.speak(this, null, VoiceAlerts.offerText(1))
                    VoiceAlerts.speak(this, null, VoiceAlerts.startText(1))
                    VoiceAlerts.speak(this, null, RiskRecheck.spokenText(listOf(RiskRecheck.Leg("destino", "", "Rua Quarenta e Três"))))
                    result.success(true)
                }

                "shareImage" -> {
                    // Assistente → Relatório: compartilha a imagem do relatório (WhatsApp, e-mail, Drive…)
                    try {
                        val bytes = call.argument<ByteArray>("bytes") ?: throw IllegalArgumentException("sem imagem")
                        val name = (call.argument<String>("name") ?: "relatorio.png").replace(Regex("""[\\/:*?"<>|]"""), "_")
                        val file = java.io.File(cacheDir, name)
                        file.writeBytes(bytes)
                        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, call.argument<String>("subject") ?: "Relatório — Amigão")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(send, "Compartilhar relatório")
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(chooser)
                        result.success(true)
                    } catch (e: Exception) {
                        android.util.Log.w("amigão", "Falha ao compartilhar imagem: ${e.message}")
                        result.success(false)
                    }
                }

                "saveImage" -> {
                    val bytes = call.argument<ByteArray>("bytes")
                    val name = (call.argument<String>("name") ?: "relatorio.png").replace(Regex("""[\\/:*?"<>|]"""), "_")
                    Thread {
                        val path = try { if (bytes == null) null else saveImageToPictures(name, bytes) } catch (e: Exception) {
                            android.util.Log.w("amigão", "Falha ao salvar imagem: ${e.message}"); null
                        }
                        runOnUiThread { result.success(path) }
                    }.start()
                }

                "saveTextFile" -> {
                    // Assistente: salva texto (resumo, relatório) em Downloads/Amigão
                    val name = (call.argument<String>("name") ?: "amigao.txt").replace(Regex("""[\\/:*?"<>|]"""), "_")
                        .let { if (it.contains('.')) it else "$it.txt" }
                    val content = call.argument<String>("content") ?: ""
                    Thread {
                        val path = try { saveTextToDownloads(name, content) } catch (e: Exception) {
                            android.util.Log.w("amigão", "Falha ao salvar texto: ${e.message}"); null
                        }
                        runOnUiThread { result.success(path) }
                    }.start()
                }

                // ---- Conta Google e backup no Drive (pasta oculta do app)
                "googleStatus" -> result.success(mapOf("email" to DriveBackup.email(this)))
                "googleSignIn" -> {
                    pendingGoogleResult = result
                    try {
                        startActivityForResult(DriveBackup.client(this).signInIntent, DriveBackup.RC_SIGN_IN)
                    } catch (e: Exception) {
                        pendingGoogleResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir o login: ${e.message}"))
                    }
                }
                "googleSignOut" -> {
                    DriveBackup.signOut(this)
                    result.success(true)
                }
                "driveBackup" -> {
                    val kind = call.argument<String>("kind") ?: "geral"
                    Thread {
                        val r = try {
                            val name = DriveBackup.backup(this, store, kind)
                            DiagLog.log("BACKUP", "backup '$kind' salvo na conta Google ($name)")
                            mapOf("success" to true, "message" to "Backup ${if (kind == "historico") "do histórico" else "geral"} salvo na sua conta Google.")
                        } catch (e: Exception) {
                            DiagLog.log("BACKUP", "backup '$kind' no Drive falhou: ${e.message}")
                            mapOf("success" to false, "message" to (e.message ?: "Falha ao salvar no Google Drive."))
                        }
                        runOnUiThread { result.success(r) }
                    }.start()
                }
                "driveRestore" -> {
                    val kind = call.argument<String>("kind") ?: "geral"
                    Thread {
                        val r: Map<String, Any> = try {
                            DriveBackup.restore(this, store, kind).also {
                                DiagLog.log("BACKUP", "backup '$kind' restaurado da conta Google: $it")
                                AutoSync.afterSave(this, "backup restaurado")
                            }
                        } catch (e: Exception) {
                            DiagLog.log("BACKUP", "restauração '$kind' do Drive falhou: ${e.message}")
                            mapOf("success" to false, "message" to (e.message ?: "Falha ao restaurar do Google Drive."))
                        }
                        runOnUiThread { result.success(r) }
                    }.start()
                }

                "pickTripPrints" -> {
                    // Completar card: 1 ou 2 prints da tela de DETALHES (escolhidos juntos), abrindo em DCIM/Screenshots
                    pendingTripPrintsResult = result
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                                    android.provider.DocumentsContract.buildDocumentUri(
                                        "com.android.externalstorage.documents", "primary:DCIM/Screenshots"))
                            }
                        }, REQUEST_CODE_PICK_TRIP_PRINTS)
                    } catch (e: Exception) {
                        pendingTripPrintsResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir os prints: ${e.message}"))
                    }
                }

                // Conferência com a lista da 99 (21/12): escolher os prints, ler um a um (a tela mostra o andamento), comparar com o
                // histórico e gravar só o que o motorista aceitou
                "pickListPrints" -> {
                    pendingListPrintsResult = result
                    try {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                                    android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:DCIM/Screenshots"))
                            }
                        }, REQUEST_CODE_PICK_LIST_PRINTS)
                    } catch (e: Exception) {
                        pendingListPrintsResult = null
                        result.error("PICK", "Não foi possível abrir os prints: ${e.message}", null)
                    }
                }
                "readListPrint" -> {
                    val uri = Uri.parse(call.argument<String>("uri").orEmpty())
                    Thread {
                        val r: Map<String, Any?> = try {
                            val lines = ListPrintReader.read(this, uri)
                            val height = ListPrintReader.height(this, uri)
                            DiagLog.init(this)
                            // A lista da Uber ou do inDrive tem outra cara: cada uma com a sua leitura
                            when (val app = RideListApps.detect(lines)) {
                                RideListApps.UBER, RideListApps.INDRIVE -> {
                                    val page = if (app == RideListApps.UBER) RideListApps.parseUber(lines, height) else RideListApps.parseInDrive(lines, height)
                                    DiagLog.log("LISTA99", "print ${if (app == RideListApps.INDRIVE) "do" else "da"} $app: ${page.items.size} corrida(s)${if (page.top.isNotEmpty()) " + o resto da de cima" else ""}")
                                    mapOf("ok" to true, "rides" to page.items.size, "app" to app, "page" to RideListApps.toJson(page))
                                }
                                else -> {
                                    val page = RideList99.parse(lines, height)
                                    DiagLog.log("LISTA99", "print: ${page.rides.size} corrida(s)${if (page.top != null) " + o resto da de cima" else ""}")
                                    mapOf("ok" to true, "rides" to page.rides.size, "app" to "99", "page" to RideList99.toJson(page))
                                }
                            }
                        } catch (e: Exception) {
                            DiagLog.log("LISTA99", "print não lido: ${e.message}")
                            mapOf("ok" to false, "message" to ListPrintReader.reason(e))
                        }
                        runOnUiThread { result.success(r) }
                    }.start()
                }
                "reviewList99" -> {
                    val pages = call.argument<List<String>>("pages").orEmpty()
                    Thread {
                        val r: Map<String, Any?>? = try {
                            val v = store.reviewLists(pages)
                            DiagLog.log("LISTA99", "${v.items.size} corrida(s): ${v.items.count { it.card != null }} com card, ${v.items.count { it.changes.isNotEmpty() }} com proposta, " +
                                "${v.missing.size} só no Amigão, ${v.lost} sem data")
                            RideList99.toMap(v)
                        } catch (e: Exception) {
                            DiagLog.log("LISTA99", "conferência falhou: ${e.message}"); null
                        }
                        runOnUiThread { if (r != null) result.success(r) else result.error("REVIEW", "Não foi possível comparar com o histórico.", null) }
                    }.start()
                }
                "applyList99" -> {
                    val items = call.argument<List<Map<*, *>>>("items").orEmpty()
                    val (changed, created) = store.applyList99(items)
                    DiagLog.log("LISTA99", "aceito: $changed card(s) alterado(s), $created criado(s)")
                    result.success(mapOf("changed" to changed, "created" to created))
                }
                "undoList99" -> {
                    val r = store.undoList99()
                    if (r != null) DiagLog.log("LISTA99", "desfeito: ${r.first} card(s), ${r.second} ficaram")
                    result.success(r?.let { mapOf("undone" to it.first, "kept" to it.second) })
                }
                // Endereço digitado passa pela mesma regra das leituras: tipo de logradouro, nome e número, ou o nome de um lugar
                "checkAddress" -> {
                    val text = CardAddress.tidy(call.argument<String>("text"))
                    val kind = CardAddress.classify("99", text)
                    result.success(mapOf("text" to text, "ok" to (kind == CardAddress.Kind.NUMBERED || kind == CardAddress.Kind.PLACE), "kind" to kind.name))
                }

                "importTripImage" -> {
                    // Histórico, caminho reverso: print dos DETALHES de uma corrida feita → campos do card
                    pendingTripResult = result
                    try {
                        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }, REQUEST_CODE_PICK_TRIP)
                    } catch (e: Exception) {
                        pendingTripResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir a galeria: ${e.message}"))
                    }
                }

                "analyzeScreenshot" -> {
                    pendingResult = result
                    try {
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivityForResult(intent, REQUEST_CODE_PICK_IMAGE)
                    } catch (e: Exception) {
                        pendingResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir a galeria: ${e.message}"))
                    }
                }

                "pickStorageFolder" -> {
                    pendingFolderResult = result
                    try {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                            addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                            )
                        }
                        startActivityForResult(intent, REQUEST_CODE_PICK_FOLDER)
                    } catch (e: Exception) {
                        pendingFolderResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir o seletor de pastas: ${e.message}"))
                    }
                }

                "resetStorageFolder" -> {
                    val current = store.settings()
                    val updated = current.copy(
                        customStorageDirUri = null,
                        customStorageDirPath = null,
                    )
                    store.save(updated)
                    ScreenshotHelper.ensureFoldersExist(this)
                    result.success(mapOf("success" to true))
                }

                "earningsArchive" -> {
                    Thread {
                        val h = try { store.earningsArchive() } catch (_: Exception) { emptyList() }
                        runOnUiThread { result.success(h) }
                    }.start()
                }

                "getHistory" -> {
                    // Leitura/conversão do histórico (até 200 itens) fora da main thread: travava a UI ~1,2s
                    Thread {
                        val h = try { store.history() } catch (e: Exception) { emptyList() }
                        runOnUiThread { result.success(h) }
                    }.start()
                }

                "linkSend" -> {
                    // Envia endereço ao OUTRO aparelho: action "navigate" (GPS padrão) ou "map" (mapa/Street View)
                    val action = call.argument<String>("action") ?: "navigate"
                    val address = call.argument<String>("address") ?: ""
                    requestLinkBluetoothPermissionIfNeeded()
                    LinkManager.sendAsync(this, action, address) { r ->
                        runOnUiThread { result.success(mapOf("success" to r.success, "message" to r.message)) }
                    }
                }

                "openMap" -> {
                    // Botão de mapa: o nativo decide onde abrir (celular ligado ou este aparelho)
                    val address = call.argument<String>("address") ?: ""
                    requestLinkBluetoothPermissionIfNeeded()
                    Thread {
                        val r = try { LinkManager.openMap(this, address) } catch (_: Exception) { LinkManager.Result(false, "Não foi possível abrir o mapa") }
                        runOnUiThread { result.success(mapOf("success" to r.success, "message" to r.message)) }
                    }.start()
                }

                "linkTest" -> {
                    requestLinkBluetoothPermissionIfNeeded()
                    Thread {
                        val r = LinkManager.test(this)
                        runOnUiThread { result.success(mapOf("success" to r.success, "message" to r.message)) }
                    }.start()
                }

                "openLocal" -> {
                    val action = call.argument<String>("action") ?: "navigate"
                    val address = call.argument<String>("address") ?: ""
                    // Fora da main thread: o Street View converte o endereço em coordenada (rede) antes de abrir
                    Thread {
                        val ok = try { LinkManager.openLocal(this, action, address) } catch (_: Exception) { false }
                        runOnUiThread { result.success(ok) }
                    }.start()
                }

                "streetsInContour" -> {
                    val poly = (call.argument<List<List<Number>>>("points") ?: emptyList())
                        .filter { it.size >= 2 }.map { ContourStreets.Pt(it[0].toDouble(), it[1].toDouble()) }
                    Thread {
                        val r = try { ContourStreets.find(this, poly) } catch (_: Exception) { emptyList() }
                        runOnUiThread { result.success(r) }
                    }.start()
                }

                "updateHistoryItem" -> {
                    val time = (call.argument<Number>("time"))?.toLong() ?: 0L
                    val data = call.argument<Map<String, Any?>>("data") ?: emptyMap()
                    result.success(store.updateHistoryItem(time, data))
                }

                "toggleCanceled" -> {
                    val time = (call.argument<Number>("time"))?.toLong() ?: 0L
                    val canceled = store.toggleCanceled(time)
                    if (canceled && DeviceRole.of(this).sendsRides) RideRelay.cancelRide(this, time, null)
                    if (canceled) {
                        sendBroadcast(Intent("ai.gcodeflow.CANCEL_NOTIFICATION").apply { setPackage(packageName) })
                    }
                    result.success(canceled)
                }

                "addManualHistoryEntry" -> {
                    val data = call.arguments as? Map<*, *>
                    if (data == null) {
                        result.error("ARG", "Dados do card ausentes", null)
                    } else {
                        result.success(store.addManualEntry(data))
                    }
                }

                "getLocalIp" -> {
                    result.success(DeviceSyncManager.getLocalIpAddress())
                }

                "clearHistory" -> {
                    val n = store.clearHistory()
                    DiagLog.log("HISTORICO", "histórico APAGADO pelo \"Limpar histórico\" (confirmado): $n card(s), " +
                        "marcados como excluídos para o outro aparelho apagar também")
                    result.success(n)
                }

                "syncHistory" -> {
                    val method = call.argument<String>("method") ?: store.settings().syncMethod
                    val peerIp = call.argument<String>("peerIp") ?: store.settings().peerSyncIp
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && method == "bluetooth") {
                        val hasConnect = checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (!hasConnect) {
                            requestPermissions(
                                arrayOf(
                                    android.Manifest.permission.BLUETOOTH_CONNECT,
                                    android.Manifest.permission.BLUETOOTH_SCAN
                                ),
                                901
                            )
                            result.success(
                                mapOf(
                                    "success" to false,
                                    "message" to "Permissão de Bluetooth solicitada. Permita o acesso e tente novamente."
                                )
                            )
                            return@setMethodCallHandler
                        }
                    }
                    // 1º: pela ligação entre os aparelhos — basta apertar o botão em UM aparelho. Se o outro não
                    // responder, cai no método antigo (que exige apertar nos dois).
                    Thread {
                        val viaLink = try { LinkManager.syncHistory(this, store) } catch (e: Exception) { null }
                        if (viaLink != null && viaLink.success) {
                            runOnUiThread { result.success(mapOf("success" to true, "message" to viaLink.message)) }
                        } else {
                            DeviceSyncManager.sync(this, store, method, peerIp) { res ->
                                runOnUiThread { result.success(res) }
                            }
                        }
                    }.start()
                }

                "toggleAccepted" -> {
                    val time = (call.argument<Number>("time"))?.toLong() ?: 0L
                    val newStatus = store.toggleAccepted(time)
                    if (newStatus) {
                        sendBroadcast(Intent("ai.gcodeflow.NOTIFY_ACCEPTED_ITEM").apply {
                            putExtra("time", time)
                            setPackage(packageName)
                        })
                    } else {
                        sendBroadcast(Intent("ai.gcodeflow.CANCEL_NOTIFICATION").apply {
                            setPackage(packageName)
                        })
                    }
                    result.success(newStatus)
                }

                "deleteHistoryItem" -> {
                    val time = (call.argument<Number>("time"))?.toLong() ?: 0L
                    val deleted = store.deleteHistoryItem(time)
                    result.success(deleted)
                }

                "deleteHistoryItems" -> {
                    val times = (call.argument<List<Any?>>("times") ?: emptyList())
                        .mapNotNull { (it as? Number)?.toLong() }
                    Thread {
                        val n = try { store.deleteHistoryItems(times) } catch (_: Exception) { 0 }
                        runOnUiThread { result.success(n) }
                        // O outro aparelho apaga os mesmos cards em instantes (HistoryPush, em tempo real)
                    }.start()
                }

                "getSavedPrompts" -> result.success(store.getSavedPrompts())

                // Últimos valores dos campos variáveis dos prompts ({litro}, {km/l}…)
                "getAppTheme" -> {
                    // Padrão novo: "sistema" (claro/escuro do aparelho). Instalação que já vinha sendo usada sem
                    // tema escolhido estava no Neon (padrão antigo): grava "neon" para não mudar o visual dela.
                    val p = getSharedPreferences("copilot", MODE_PRIVATE)
                    val saved = p.getString("app_theme", null)
                    val theme = saved ?: run {
                        val used = (p.getString("history", null)?.length ?: 0) > 2
                        (if (used) "neon" else "sistema").also { p.edit().putString("app_theme", it).apply() }
                    }
                    result.success(theme)
                }
                "setAppTheme" -> {
                    getSharedPreferences("copilot", MODE_PRIVATE).edit()
                        .putString("app_theme", call.argument<String>("name") ?: "sistema").apply()
                    result.success(true)
                }
                // Marcas da interface (ex.: dica já vista), só deste aparelho
                "uiFlag" -> result.success(
                    getSharedPreferences("copilot", MODE_PRIVATE)
                        .getBoolean("ui_flag_" + (call.argument<String>("name") ?: ""), false)
                )
                "setUiFlag" -> {
                    getSharedPreferences("copilot", MODE_PRIVATE).edit()
                        .putBoolean("ui_flag_" + (call.argument<String>("name") ?: ""), call.argument<Boolean>("value") ?: true)
                        .apply()
                    result.success(true)
                }
                "getPromptVars" -> result.success(
                    getSharedPreferences("copilot", MODE_PRIVATE).getString("prompt_vars", "{}") ?: "{}"
                )
                "savePromptVars" -> {
                    getSharedPreferences("copilot", MODE_PRIVATE).edit()
                        .putString("prompt_vars", call.argument<String>("json") ?: "{}").apply()
                    result.success(true)
                }

                "savePrompt" -> {
                    val prompt = call.argument<String>("prompt") ?: ""
                    result.success(store.savePrompt(prompt))
                }

                "deleteSavedPrompt" -> {
                    val prompt = call.argument<String>("prompt") ?: ""
                    result.success(store.deleteSavedPrompt(prompt))
                }

                "exportBackup" -> {
                    try {
                        // "geral" (sem histórico) | "historico" | "completo"
                        val kind = call.argument<String>("kind") ?: "completo"
                        val backupJson = store.exportBackupJson(kind)
                        val sdf = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                        val filename = "amigao_backup_${kind}_${sdf.format(java.util.Date())}.json"

                        val cacheFile = java.io.File(cacheDir, filename)
                        cacheFile.writeText(backupJson, Charsets.UTF_8)

                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            this,
                            "$packageName.fileprovider",
                            cacheFile
                        )

                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "Backup Amigão (${when (kind) { "historico" -> "histórico"; "geral" -> "geral"; "mapas" -> "mapas"; else -> "completo" }}) - ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date())}")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }

                        val chooser = Intent.createChooser(sendIntent, if (kind == "mapas")
                            "Compartilhar mapas — WhatsApp, e-mail ou Drive; quem receber usa \"Restaurar mapas\" no Amigão"
                            else "Salvar backup — escolha \"Salvar no Drive\" para guardar na sua conta Google")
                        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(chooser)

                        result.success(mapOf("success" to true, "filename" to filename))
                    } catch (e: Exception) {
                        result.success(mapOf("success" to false, "message" to "Erro ao exportar backup: ${e.message}"))
                    }
                }

                "pickBackupFile" -> {
                    pendingBackupPickResult = result
                    try {
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "*/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivityForResult(intent, REQUEST_CODE_PICK_BACKUP)
                    } catch (e: Exception) {
                        pendingBackupPickResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir seletor: ${e.message}"))
                    }
                }

                "restoreBackup" -> {
                    val jsonStr = call.argument<String>("json") ?: ""
                    val res = store.restoreBackupJson(jsonStr)
                    result.success(res)
                }

                "getAppVersion" -> {
                    try {
                        val pInfo = packageManager.getPackageInfo(packageName, 0)
                        val vName = pInfo.versionName ?: "1.0.0"
                        val vCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            pInfo.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            pInfo.versionCode.toLong()
                        }
                        result.success(mapOf(
                            "versionName" to vName,
                            "versionCode" to vCode,
                            "versionDisplay" to "v$vName ($vCode)"
                        ))
                    } catch (e: Exception) {
                        result.success(mapOf(
                            "versionName" to "1.0.0",
                            "versionCode" to 1L,
                            "versionDisplay" to "v1.0.0 (1)"
                        ))
                    }
                }

                "startSpeechInput" -> {
                    pendingSpeechResult = result
                    try {
                        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                            putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Fale sua pergunta para o Assistente amigão...")
                        }
                        startActivityForResult(intent, REQUEST_CODE_SPEECH_INPUT)
                    } catch (e: Exception) {
                        pendingSpeechResult = null
                        result.success(mapOf("success" to false, "message" to "Reconhecimento de voz não disponível no aparelho: ${e.message}"))
                    }
                }

                "pickAttachment" -> {
                    pendingAttachmentResult = result
                    try {
                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                            type = "image/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        startActivityForResult(intent, REQUEST_CODE_PICK_ATTACHMENT)
                    } catch (e: Exception) {
                        pendingAttachmentResult = null
                        result.success(mapOf("success" to false, "message" to "Não foi possível abrir a galeria: ${e.message}"))
                    }
                }

                else -> result.notImplemented()
            }
        }
    }

    /** Salva o PNG em Imagens/Amigão (a galeria enxerga). Retorna o caminho para mostrar ao motorista. */
    private fun saveImageToPictures(name: String, bytes: ByteArray): String {
        val folder = "Amigão"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_PICTURES}/$folder")
            }
            val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore recusou")
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            return "Imagens/$folder/$name"
        }
        @Suppress("DEPRECATION")
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES), folder)
        dir.mkdirs()
        java.io.File(dir, name).writeBytes(bytes)
        return "Imagens/$folder/$name"
    }

    private fun saveTextToDownloads(name: String, content: String): String {
        val folder = "Amigão"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "${android.os.Environment.DIRECTORY_DOWNLOADS}/$folder")
            }
            val uri = contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore recusou")
            contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            return "Downloads/$folder/$name"
        }
        @Suppress("DEPRECATION")
        val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), folder)
        dir.mkdirs()
        java.io.File(dir, name).writeText(content)
        return "Downloads/$folder/$name"
    }

    /** OCR do print de detalhes da corrida e leitura dos campos ([TripDetailsParser]). */
    /** OCR de cada print e junção (o 1º manda, os outros preenchem o que faltou: Uber/99 usam 2 telas). */
    private fun readTripPrints(uris: List<Uri>, cb: MethodChannel.Result?) {
        val parsed = ArrayList<TripDetailsParser.TripImport>()
        fun next(i: Int) {
            if (i >= uris.size) {
                if (parsed.isEmpty()) {
                    cb?.success(mapOf("success" to false, "message" to "Não consegui ler os prints."))
                    return
                }
                val m = parsed.reduce { a, b -> TripDetailsParser.merge(a, b) }
                DiagLog.log("IMPORT", "completar card por ${parsed.size} print(s): ${m.toMap()}")
                cb?.success(mapOf("success" to true, "count" to parsed.size) + m.toMap())
                return
            }
            try {
                val image = InputImage.fromFilePath(this, uris[i])
                TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                    .addOnSuccessListener { vt ->
                        val lines = vt.textBlocks.flatMap { it.lines }.mapNotNull { ln ->
                            val b = ln.boundingBox ?: return@mapNotNull null
                            TripDetailsParser.Line(ln.text, b.left, b.top, b.right, b.bottom)
                        }
                        DiagLog.log("IMPORT", "print ${i + 1}: ${lines.take(40).map { it.text }}")
                        parsed.add(TripDetailsParser.parse(lines, image.height))
                        next(i + 1)
                    }
                    .addOnFailureListener { next(i + 1) }
            } catch (e: Exception) {
                next(i + 1)
            }
        }
        next(0)
    }

    private fun readTripImage(uri: Uri, cb: MethodChannel.Result?) {
        try {
            val image = InputImage.fromFilePath(this, uri)
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                .addOnSuccessListener { vt ->
                    val lines = vt.textBlocks.flatMap { it.lines }.mapNotNull { ln ->
                        val b = ln.boundingBox ?: return@mapNotNull null
                        TripDetailsParser.Line(ln.text, b.left, b.top, b.right, b.bottom)
                    }
                    val r = TripDetailsParser.parse(lines, image.height)
                    DiagLog.log("IMPORT", "print de detalhes: ${r.toMap()} | ${lines.take(40).map { it.text }}")
                    cb?.success(mapOf("success" to true) + r.toMap())
                }
                .addOnFailureListener { e ->
                    cb?.success(mapOf("success" to false, "message" to "Não consegui ler o print: ${e.message}"))
                }
        } catch (e: Exception) {
            cb?.success(mapOf("success" to false, "message" to "Não consegui abrir o print: ${e.message}"))
        }
    }

    private fun processScreenshotUri(uri: Uri) {
        val resultCallback = pendingResult
        pendingResult = null

        try {
            val image = InputImage.fromFilePath(this, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val texts = ArrayList<String>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val txt = line.text.trim()
                            if (txt.isNotEmpty()) texts.add(txt)
                        }
                    }

                    if (texts.isEmpty()) {
                        resultCallback?.success(mapOf(
                            "success" to false,
                            "message" to "Nenhum texto legível foi encontrado neste print.",
                        ))
                        return@addOnSuccessListener
                    }

                    val joined = texts.joinToString(" ")
                    val source = when {
                        // 1. Uber: verifica primeiro os indicadores explícitos do Uber para evitar
                        // falso positivo quando a bolha flutuante da 99 estiver visível sobre a tela
                        joined.contains("uber", ignoreCase = true) ||
                        joined.contains("est. de r$", ignoreCase = true) ||
                        joined.contains("est de r$", ignoreCase = true) ||
                        joined.contains("fazer viagem", ignoreCase = true) -> "Uber"

                        // 2. inDrive: indicadores específicos de corrida no inDrive
                        joined.contains("indrive", ignoreCase = true) ||
                        joined.contains("sinet", ignoreCase = true) ||
                        joined.contains("aceitar por", ignoreCase = true) ||
                        joined.contains("passageiro oferece", ignoreCase = true) ||
                        joined.contains("pedido de viagem", ignoreCase = true) ||
                        joined.contains("preço justo", ignoreCase = true) ||
                        joined.contains("preco justo", ignoreCase = true) ||
                        joined.contains("ofereça sua tarifa", ignoreCase = true) ||
                        joined.contains("ofereca sua tarifa", ignoreCase = true) -> "inDrive"

                        // 3. 99: categorias da 99 ou identificador do app
                        joined.contains("99pop", ignoreCase = true) ||
                        joined.contains("99moto", ignoreCase = true) ||
                        joined.contains("99plus", ignoreCase = true) ||
                        joined.contains("99taxi", ignoreCase = true) ||
                        joined.contains("99negocia", ignoreCase = true) ||
                        joined.contains("99entrega", ignoreCase = true) ||
                        joined.contains("99 poupa", ignoreCase = true) ||
                        joined.contains("99", ignoreCase = true) ||
                        joined.contains("didi", ignoreCase = true) ||
                        joined.contains("recusar", ignoreCase = true) ||
                        joined.contains("tarifa base", ignoreCase = true) ||
                        joined.contains("pqto", ignoreCase = true) ||
                        joined.contains("pgto", ignoreCase = true) ||
                        joined.contains("corridas", ignoreCase = true) -> "99"

                        else -> "Uber"
                    }

                    val offer = OfferParser.parse(texts, source)
                    if (offer != null) {
                        val settings = store.settings()
                        val eval = DecisionEngine.evaluate(offer, settings)
                        android.util.Log.d("amigãoOCR", "Sucesso: $source | R$ ${offer.price} | Emb: ${offer.pickupKm}km ${offer.pickupMin}min | Viag: ${offer.tripKm}km ${offer.tripMin}min | Total: ${eval.totalKm}km ${eval.totalMin}min | $/km: ${eval.perKm}")
                        store.addHistory(offer, eval)

                        // Salva cópia do print categorizado na galeria (Pictures/amigão/<Platform>/)
                        ScreenshotHelper.copyFromUri(this, uri, offer.source, offer)

                        // Tenta disparar a tarja na tela se a acessibilidade estiver ativa
                        OfferAccessibilityService.instance?.showTestOverlay(offer, eval)

                        resultCallback?.success(mapOf(
                            "success" to true,
                            "time" to System.currentTimeMillis(),
                            "source" to offer.source,
                            "price" to offer.price,
                            "pickupKm" to offer.pickupKm,
                            "pickupMin" to offer.pickupMin,
                            "tripKm" to offer.tripKm,
                            "tripMin" to offer.tripMin,
                            "totalKm" to eval.totalKm,
                            "totalMin" to eval.totalMin,
                            "rating" to (offer.rating ?: -1.0),
                            "perKm" to eval.perKm,
                            "perHour" to eval.perHour,
                            "score" to eval.score,
                            "verdict" to eval.verdict.name,
                            "overallStatus" to eval.overallStatus.name,
                            "kmStatus" to eval.kmStatus.name,
                            "hourStatus" to eval.hourStatus.name,
                            "ratingStatus" to eval.ratingStatus.name,
                        ))
                    } else {
                        resultCallback?.success(mapOf(
                            "success" to false,
                            "message" to "Não foi possível identificar dados da corrida (preço, distância ou tempo) neste print.",
                            "extractedText" to texts.take(15).joinToString("\n"),
                        ))
                    }
                }
                .addOnFailureListener { ex ->
                    resultCallback?.success(mapOf(
                        "success" to false,
                        "message" to "Falha no reconhecimento de imagem: ${ex.message}",
                    ))
                }
        } catch (e: Exception) {
            resultCallback?.success(mapOf(
                "success" to false,
                "message" to "Erro ao abrir imagem: ${e.message}",
            ))
        }
    }

    private fun processAttachmentUri(uri: Uri) {
        val resultCallback = pendingAttachmentResult
        pendingAttachmentResult = null

        try {
            // 1. Salva cópia no cacheDir para que o Flutter possa exibir o thumbnail no chat
            val cacheFile = java.io.File(cacheDir, "copilot_attach_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri)?.use { input ->
                cacheFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            // 2. Extrai texto e parâmetros da oferta via Google ML Kit
            val image = InputImage.fromFilePath(this, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val texts = ArrayList<String>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            val txt = line.text.trim()
                            if (txt.isNotEmpty()) texts.add(txt)
                        }
                    }

                    val joined = texts.joinToString(" ")
                    val source = when {
                        joined.contains("uber", ignoreCase = true) ||
                        joined.contains("est. de r$", ignoreCase = true) ||
                        joined.contains("est de r$", ignoreCase = true) ||
                        joined.contains("fazer viagem", ignoreCase = true) -> "Uber"

                        joined.contains("indrive", ignoreCase = true) ||
                        joined.contains("sinet", ignoreCase = true) ||
                        joined.contains("aceitar por", ignoreCase = true) ||
                        joined.contains("passageiro oferece", ignoreCase = true) ||
                        joined.contains("pedido de viagem", ignoreCase = true) ||
                        joined.contains("preço justo", ignoreCase = true) ||
                        joined.contains("preco justo", ignoreCase = true) ||
                        joined.contains("ofereça sua tarifa", ignoreCase = true) ||
                        joined.contains("ofereca sua tarifa", ignoreCase = true) -> "inDrive"

                        joined.contains("99pop", ignoreCase = true) ||
                        joined.contains("99moto", ignoreCase = true) ||
                        joined.contains("99plus", ignoreCase = true) ||
                        joined.contains("99taxi", ignoreCase = true) ||
                        joined.contains("99negocia", ignoreCase = true) ||
                        joined.contains("99entrega", ignoreCase = true) ||
                        joined.contains("99 poupa", ignoreCase = true) ||
                        joined.contains("99", ignoreCase = true) ||
                        joined.contains("didi", ignoreCase = true) ||
                        joined.contains("recusar", ignoreCase = true) ||
                        joined.contains("tarifa base", ignoreCase = true) ||
                        joined.contains("pqto", ignoreCase = true) ||
                        joined.contains("pgto", ignoreCase = true) ||
                        joined.contains("corridas", ignoreCase = true) -> "99"

                        else -> "Uber"
                    }

                    val offer = OfferParser.parse(texts, source)
                    if (offer != null) {
                        val settings = store.settings()
                        val eval = DecisionEngine.evaluate(offer, settings)
                        resultCallback?.success(mapOf(
                            "success" to true,
                            "filePath" to cacheFile.absolutePath,
                            "ocrText" to joined,
                            "hasOffer" to true,
                            "source" to offer.source,
                            "price" to offer.price,
                            "pickupKm" to offer.pickupKm,
                            "pickupMin" to offer.pickupMin,
                            "tripKm" to offer.tripKm,
                            "tripMin" to offer.tripMin,
                            "totalKm" to eval.totalKm,
                            "totalMin" to eval.totalMin,
                            "perKm" to eval.perKm,
                            "perHour" to eval.perHour,
                            "score" to eval.score,
                            "verdict" to eval.verdict.name,
                            "overallStatus" to eval.overallStatus.name,
                        ))
                    } else {
                        resultCallback?.success(mapOf(
                            "success" to true,
                            "filePath" to cacheFile.absolutePath,
                            "ocrText" to joined,
                            "hasOffer" to false,
                        ))
                    }
                }
                .addOnFailureListener {
                    resultCallback?.success(mapOf(
                        "success" to true,
                        "filePath" to cacheFile.absolutePath,
                        "ocrText" to "",
                        "hasOffer" to false,
                    ))
                }
        } catch (e: Exception) {
            resultCallback?.success(mapOf(
                "success" to false,
                "message" to "Erro ao processar anexo: ${e.message}",
            ))
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = AndroidSettings.Secure.getString(
            contentResolver,
            AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val id = "$packageName/${OfferAccessibilityService::class.java.name}"
        return enabled.split(':').any { it.equals(id, ignoreCase = true) }
    }

    private fun formatFolderDisplayPath(uri: Uri): String {
        return try {
            val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
            when {
                docId.startsWith("primary:") -> {
                    val sub = docId.removePrefix("primary:").trim('/')
                    if (sub.isEmpty()) "Armazenamento Principal" else "Armazenamento Principal > " + sub.replace("/", " > ")
                }
                docId.contains(":") -> {
                    val parts = docId.split(":", limit = 2)
                    "Cartão SD (${parts[0]}) > " + parts[1].trim('/').replace("/", " > ")
                }
                else -> docId.replace("/", " > ")
            }
        } catch (_: Exception) {
            uri.lastPathSegment ?: "Pasta Personalizada"
        }
    }

    private companion object {
        const val CHANNEL = "ai.gcodeflow/native"
        const val REQUEST_CODE_PICK_IMAGE = 1001
        const val REQUEST_CODE_PICK_FOLDER = 1002
        const val REQUEST_CODE_PICK_BACKUP = 1003
        const val REQUEST_CODE_SPEECH_INPUT = 1004
        const val REQUEST_CODE_PICK_ATTACHMENT = 1005
        const val REQUEST_CODE_PICK_TRIP = 1006
        const val REQUEST_CODE_PICK_TRIP_PRINTS = 1007
        const val REQUEST_CODE_PICK_LIST_PRINTS = 1008
        const val REQUEST_CODE_CAMERA = 903
    }
}
