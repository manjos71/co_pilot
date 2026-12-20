package ai.gcodeflow

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Avisos falados (TTS do Android, em português): oferta com parada; no início da corrida aceita com parada, o
 * lembrete de perguntar o endereço ao passageiro; e a corrida em andamento que a releitura achou em área de risco
 * ([RiskRecheck]). Fala pelo canal de navegação (abaixa a música e sai no som do carro
 * pelo Bluetooth/Android Auto). Cada aviso [key] é falado uma vez só (a tela é relida várias vezes).
 */
object VoiceAlerts {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayList<String>()
    private val spoken = HashMap<String, Long>()
    private var focus: Any? = null // AudioFocusRequest (API 26+)

    /** Texto do aviso da oferta: "Atenção: corrida com 1 parada". */
    fun offerText(stops: Int): String = "Atenção: corrida com $stops ${if (stops == 1) "parada" else "paradas"}"

    /** Texto do lembrete no início da corrida. */
    fun startText(stops: Int): String =
        "Lembrete: esta corrida tem ${if (stops == 1) "parada" else "$stops paradas"}. " +
            "Pergunte ao passageiro o endereço ${if (stops == 1) "da parada" else "das paradas"}."

    /** Já falado nos últimos 10 min? (marca como falado se não). */
    @Synchronized
    fun firstTime(key: String, now: Long = System.currentTimeMillis()): Boolean {
        spoken.entries.removeAll { now - it.value > 10 * 60_000L }
        if (spoken.containsKey(key)) return false
        spoken[key] = now
        return true
    }

    /** Fala [text] (uma vez por [key]; [key] null = sempre, ex.: "Ouvir exemplo"). */
    @Synchronized
    fun speak(context: Context, key: String?, text: String) {
        if (key != null && !firstTime(key)) return
        val app = context.applicationContext
        val t = tts
        if (t == null) {
            pending.add(text)
            tts = TextToSpeech(app) { status ->
                synchronized(this) {
                    ready = status == TextToSpeech.SUCCESS
                    if (!ready) {
                        DiagLog.log("VOZ", "TTS indisponível (status $status): aviso não falado")
                        pending.clear()
                        tts = null
                        return@synchronized
                    }
                    setup(app)
                    pending.forEach { say(app, it) }
                    pending.clear()
                }
            }
            return
        }
        if (!ready) { pending.add(text); return }
        say(app, text)
    }

    private fun setup(app: Context) {
        val t = tts ?: return
        val r = t.setLanguage(Locale("pt", "BR"))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) t.setLanguage(Locale("pt"))
        t.setAudioAttributes(attrs())
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = release(app)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = release(app)
        })
    }

    private fun attrs() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun say(app: Context, text: String) {
        val t = tts ?: return
        // Abaixa a música enquanto fala
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) try {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attrs()).build()
            focus = req
            am.requestAudioFocus(req)
        } catch (_: Exception) {}
        t.speak(text, TextToSpeech.QUEUE_ADD, null, "amigao-${System.nanoTime()}")
        DiagLog.log("VOZ", "falado: \"$text\"")
    }

    private fun release(app: Context) {
        val t = tts
        if (t != null && t.isSpeaking) return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) try {
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            (focus as? AudioFocusRequest)?.let { am.abandonAudioFocusRequest(it) }
        } catch (_: Exception) {}
    }
}
