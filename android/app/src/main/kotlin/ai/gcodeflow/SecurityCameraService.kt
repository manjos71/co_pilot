package ai.gcodeflow

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.display.DisplayManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Display
import android.view.Surface
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Câmera de segurança do interior: grava a câmera frontal (com áudio, se permitido) em segundo plano, sem prévia na
 * tela, em trechos de 10 min em Movies/amigão/CameraSeguranca. Os trechos mais antigos são apagados para o total não
 * passar de [MAX_TOTAL_BYTES] nem deixar o aparelho com menos de [MIN_FREE_BYTES] livres.
 *
 * Só começa com o app em primeiro plano (o Android não libera a câmera para um serviço iniciado do segundo plano);
 * depois continua com a tela apagada ou com outro app aberto. Se outro app tomar a câmera, o trecho é salvo e o
 * serviço tenta de novo até ela ficar livre.
 */
class SecurityCameraService : Service() {
    companion object {
        const val FOLDER = "CameraSeguranca"
        val RELATIVE_DIR = "${Environment.DIRECTORY_MOVIES}/amigão/$FOLDER"
        private const val SEGMENT_MS = 10 * 60_000
        private const val MAX_TOTAL_BYTES = 8L * 1024 * 1024 * 1024
        private const val MIN_FREE_BYTES = 2L * 1024 * 1024 * 1024
        private const val VIDEO_BITRATE = 2_000_000
        private const val CHANNEL_ID = "amigao_protecao"
        private const val NOTIF_ID = 4711

        @Volatile var running = false
            private set
        @Volatile var since = 0L
            private set
        @Volatile var lastFile: String? = null
            private set
        @Volatile var lastError: String? = null
            private set

        /** Permissões que faltam: câmera (obrigatória) e microfone (áudio do vídeo). */
        fun missingPermissions(ctx: Context): List<String> =
            listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
                .filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }

        fun canRecord(ctx: Context): Boolean =
            ctx.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

        /**
         * Só com o app na frente. startService (e não startForegroundService): se o Android recusar a notificação de
         * câmera, o serviço só para; com startForegroundService ele derrubaria o app inteiro, acessibilidade junto.
         */
        fun start(ctx: Context) {
            lastError = null
            ctx.startService(Intent(ctx, SecurityCameraService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, SecurityCameraService::class.java))
        }

        fun status(): Map<String, Any?> = mapOf(
            "running" to running, "since" to since, "file" to lastFile, "error" to lastError, "folder" to RELATIVE_DIR,
        )
    }

    private class Output(val name: String, val pfd: ParcelFileDescriptor, val uri: Uri?, val file: File?)

    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var recorder: MediaRecorder? = null
    private var output: Output? = null
    private var cameraId: String? = null
    private var videoSize = Size(1280, 720)
    private var fpsRange: Range<Int>? = null
    private var sensorOrientation = 270
    private var frontFacing = true
    @Volatile private var stopping = false
    private var retries = 0

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        DiagLog.init(this)
        thread = HandlerThread("amigao-camera").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startInForeground()
        } catch (e: Exception) {
            lastError = "o Android não liberou a câmera em segundo plano (${e.message})"
            DiagLog.log("CAMERA", lastError!!)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            stopping = false
            lastError = null
            since = System.currentTimeMillis()
            handler.post { openCamera() }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopping = true
        val done = CountDownLatch(1)
        handler.post {
            releaseAll(keep = true)
            done.countDown()
        }
        try { done.await(3, TimeUnit.SECONDS) } catch (_: Exception) {}
        thread.quitSafely()
        running = false
        since = 0L
        DiagLog.log("CAMERA", "gravação desligada")
        super.onDestroy()
    }

    /** Notificação mínima ("Amigão — Proteção ativa"), obrigatória para gravar em segundo plano. */
    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Proteção", NotificationManager.IMPORTANCE_MIN).apply {
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_SECRET
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amigao)
            .setContentTitle("Amigão")
            .setContentText("Proteção ativa")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIF_ID, n, type)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (stopping) return
        if (!canRecord(this)) {
            fail("sem permissão da câmera")
            return
        }
        val cm = getSystemService(CameraManager::class.java)
        if (cameraId == null && !pickCamera(cm)) {
            fail("nenhuma câmera encontrada")
            return
        }
        try {
            cm.openCamera(cameraId!!, object : CameraDevice.StateCallback() {
                override fun onOpened(c: CameraDevice) {
                    if (stopping) {
                        c.close()
                        return
                    }
                    camera = c
                    retries = 0
                    startSegment()
                }

                override fun onDisconnected(c: CameraDevice) {
                    DiagLog.log("CAMERA", "câmera tomada por outro app: trecho salvo, volto a gravar quando ela ficar livre")
                    if (camera == null) c.close()
                    releaseAll(keep = true)
                    retryLater()
                }

                override fun onError(c: CameraDevice, error: Int) {
                    DiagLog.log("CAMERA", "erro da câmera ($error)")
                    if (camera == null) c.close()
                    releaseAll(keep = true)
                    retryLater()
                }
            }, handler)
        } catch (e: Exception) {
            DiagLog.log("CAMERA", "não abriu a câmera: ${e.message}")
            retryLater()
        }
    }

    /** Câmera frontal (voltada para dentro do carro); sem ela, a primeira disponível. */
    private fun pickCamera(cm: CameraManager): Boolean {
        val ids = try { cm.cameraIdList.toList() } catch (_: Exception) { emptyList() }
        fun facing(id: String) = try {
            cm.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
        } catch (_: Exception) { null }
        val id = ids.firstOrNull { facing(it) == CameraCharacteristics.LENS_FACING_FRONT } ?: ids.firstOrNull() ?: return false
        val ch = cm.getCameraCharacteristics(id)
        frontFacing = ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        sensorOrientation = ch.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
        val sizes = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(MediaRecorder::class.java)?.toList().orEmpty()
        videoSize = chooseVideoSize(sizes)
        // À noite o carro é escuro: deixa a câmera baixar até ~15 quadros/s para clarear a imagem
        fpsRange = ch.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.filter { it.upper == 30 && it.lower < 30 }
            ?.minByOrNull { kotlin.math.abs(it.lower - 15) }
        cameraId = id
        return true
    }

    /** 1280×720 (ou o maior até isso, de preferência 16:9): dá para reconhecer as pessoas sem encher o aparelho. */
    private fun chooseVideoSize(sizes: List<Size>): Size {
        if (sizes.isEmpty()) return Size(1280, 720)
        val upTo720 = sizes.filter { it.width <= 1280 && it.height <= 720 }
        val wide = upTo720.filter { it.width * 9 == it.height * 16 }
        return wide.ifEmpty { upTo720 }.maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height }!!
    }

    private fun startSegment() {
        val cam = camera ?: return
        if (stopping) return
        if (!freeSpace()) return
        val out = newOutput() ?: run {
            fail("não consegui criar o arquivo do vídeo")
            return
        }
        val audio = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
        try {
            if (audio) rec.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setOutputFile(out.pfd.fileDescriptor)
            rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            rec.setVideoSize(videoSize.width, videoSize.height)
            rec.setVideoFrameRate(30)
            rec.setVideoEncodingBitRate(VIDEO_BITRATE)
            if (audio) {
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setAudioChannels(1)
                rec.setAudioSamplingRate(44_100)
                rec.setAudioEncodingBitRate(64_000)
            }
            rec.setOrientationHint(orientationHint())
            rec.setMaxDuration(SEGMENT_MS)
            rec.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) handler.post { nextSegment() }
            }
            rec.setOnErrorListener { _, what, extra ->
                handler.post {
                    DiagLog.log("CAMERA", "erro do gravador ($what/$extra)")
                    releaseAll(keep = true)
                    retryLater()
                }
            }
            rec.prepare()
        } catch (e: Exception) {
            try { rec.release() } catch (_: Exception) {}
            discard(out)
            DiagLog.log("CAMERA", "gravador não preparou: ${e.message}")
            releaseAll(keep = false)
            retryLater()
            return
        }
        recorder = rec
        output = out
        val surface = rec.surface
        try {
            @Suppress("DEPRECATION")
            cam.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    if (stopping || recorder !== rec) {
                        s.close()
                        return
                    }
                    session = s
                    try {
                        val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                            addTarget(surface)
                            fpsRange?.let { set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, it) }
                        }.build()
                        s.setRepeatingRequest(req, null, handler)
                        rec.start()
                        lastFile = out.name
                        DiagLog.log("CAMERA", "gravando ${out.name} (${videoSize.width}x${videoSize.height}, ${fpsRange ?: "30"} q/s, " +
                            "${if (frontFacing) "câmera frontal" else "câmera traseira"}, ${if (audio) "com" else "sem"} áudio)")
                    } catch (e: Exception) {
                        DiagLog.log("CAMERA", "não começou a gravar: ${e.message}")
                        releaseAll(keep = false)
                        retryLater()
                    }
                }

                override fun onConfigureFailed(s: CameraCaptureSession) {
                    DiagLog.log("CAMERA", "a câmera recusou a sessão de gravação")
                    releaseAll(keep = false)
                    retryLater()
                }
            }, handler)
        } catch (e: Exception) {
            DiagLog.log("CAMERA", "sessão da câmera falhou: ${e.message}")
            releaseAll(keep = false)
            retryLater()
        }
    }

    /** Fim dos 10 min: salva o trecho e emenda o próximo (a câmera continua aberta). */
    private fun nextSegment() {
        if (stopping) return
        stopRecording(keep = true)
        startSegment()
    }

    /** Encerra o trecho atual: [keep] salva o arquivo (se algo foi gravado); senão, apaga. */
    private fun stopRecording(keep: Boolean) {
        val rec = recorder
        recorder = null
        var recorded = false
        try { session?.stopRepeating() } catch (_: Exception) {}
        try { session?.close() } catch (_: Exception) {}
        session = null
        if (rec != null) {
            try {
                rec.stop()
                recorded = true
            } catch (_: Exception) {} // stop() falha quando nada chegou a ser gravado
            try { rec.reset() } catch (_: Exception) {}
            try { rec.release() } catch (_: Exception) {}
        }
        output?.let { if (keep && recorded) publish(it) else discard(it) }
        output = null
    }

    private fun releaseAll(keep: Boolean) {
        stopRecording(keep)
        try { camera?.close() } catch (_: Exception) {}
        camera = null
    }

    private fun retryLater() {
        if (stopping) return
        retries++
        val delay = minOf(60_000L, 5_000L * retries)
        if (retries == 1 || retries % 10 == 0) DiagLog.log("CAMERA", "nova tentativa em ${delay / 1000} s (tentativa $retries)")
        handler.postDelayed({ if (!stopping && camera == null) openCamera() }, delay)
    }

    private fun fail(msg: String) {
        lastError = msg
        DiagLog.log("CAMERA", "parou: $msg")
        stopSelf()
    }

    /** Front: (sensor + rotação da tela); traseira: (sensor − rotação). Assim o vídeo fica em pé como o aparelho. */
    private fun orientationHint(): Int {
        val rotation = try {
            getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        } catch (_: Exception) { Surface.ROTATION_0 }
        val deg = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return if (frontFacing) (sensorOrientation + deg) % 360 else (sensorOrientation - deg + 360) % 360
    }

    private fun newOutput(): Output? {
        val name = "interior_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, RELATIVE_DIR)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
                val pfd = contentResolver.openFileDescriptor(uri, "rw")
                if (pfd == null) {
                    contentResolver.delete(uri, null, null)
                    return null
                }
                Output(name, pfd, uri, null)
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), FOLDER).apply { mkdirs() }
                val f = File(dir, name)
                val mode = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
                Output(name, ParcelFileDescriptor.open(f, mode), null, f)
            }
        } catch (e: Exception) {
            DiagLog.log("CAMERA", "arquivo do vídeo: ${e.message}")
            null
        }
    }

    /** Trecho pronto: aparece na Galeria (sai do estado "pendente"). */
    private fun publish(o: Output) {
        try { o.pfd.close() } catch (_: Exception) {}
        if (o.uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                contentResolver.update(o.uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (_: Exception) {}
        }
        DiagLog.log("CAMERA", "trecho salvo: ${o.name}")
    }

    private fun discard(o: Output) {
        try { o.pfd.close() } catch (_: Exception) {}
        try {
            if (o.uri != null) contentResolver.delete(o.uri, null, null) else o.file?.delete()
        } catch (_: Exception) {}
    }

    /**
     * Apaga os trechos mais antigos até caber o próximo: total até [MAX_TOTAL_BYTES] e [MIN_FREE_BYTES] livres no
     * aparelho. Retorna false (e para) se nem apagando tudo sobra espaço.
     */
    private fun freeSpace(): Boolean {
        val next = VIDEO_BITRATE / 8L * (SEGMENT_MS / 1000) + 16L * 1024 * 1024
        return try {
            val segments = listSegments()
            var total = segments.sumOf { it.second }
            var free = StatFs(Environment.getExternalStorageDirectory().path).availableBytes
            var deleted = 0
            for ((target, size) in segments) {
                if (total + next <= MAX_TOTAL_BYTES && free - next >= MIN_FREE_BYTES) break
                val ok = try {
                    when (target) {
                        is Uri -> contentResolver.delete(target, null, null) > 0
                        is File -> target.delete()
                        else -> false
                    }
                } catch (_: Exception) { false }
                if (ok) {
                    total -= size
                    free += size
                    deleted++
                }
            }
            if (deleted > 0) DiagLog.log("CAMERA", "espaço: $deleted trecho(s) mais antigo(s) apagado(s)")
            if (free - next < 512L * 1024 * 1024) {
                fail("pouco espaço livre no aparelho")
                false
            } else true
        } catch (e: Exception) {
            DiagLog.log("CAMERA", "limpeza: ${e.message}")
            true
        }
    }

    /** Trechos já salvos (do mais antigo ao mais novo): Uri (MediaStore) ou File (Android 9 ou anterior) e tamanho. */
    private fun listSegments(): List<Pair<Any, Long>> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val out = mutableListOf<Pair<Any, Long>>()
            val proj = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.SIZE)
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj,
                "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?", arrayOf("$RELATIVE_DIR%"),
                "${MediaStore.Video.Media.DATE_ADDED} ASC",
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                while (c.moveToNext()) {
                    out += ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol)) to c.getLong(sizeCol)
                }
            }
            return out
        }
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), FOLDER)
        return dir.listFiles { f -> f.name.endsWith(".mp4") }.orEmpty()
            .sortedBy { it.lastModified() }
            .map { it as Any to it.length() }
    }
}
