package ai.gcodeflow

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diário de diagnóstico persistente (arquivo no armazenamento interno do app, com rotação em 4 arquivos de 2 MB).
 * Sobrevive ao buffer curto do logcat e a reinícios do serviço — permite investigar ofertas que não foram
 * registradas no histórico horas depois. Leitura: `adb shell run-as ai.gcodeflow.copilot cat files/diag.log`.
 */
object DiagLog {
    private const val MAX_BYTES = 2L * 1024 * 1024
    private const val KEEP_FILES = 4 // diag.log + diag.log.1..3: um dia inteiro (22/11 a manhã se perdia com 2 arquivos)
    private val lastSeen = HashMap<String, Long>()
    private val fmt = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yy HH:mm:ss.SSS", Locale("pt", "BR")) }
    @Volatile
    private var dir: File? = null
    @Volatile
    private var version: String = "?"

    fun init(context: Context) {
        dir = context.applicationContext.filesDir
        version = try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName}+${if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else 0}"
        } catch (_: Exception) { "?" }
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val d = dir ?: return
        try {
            // Mensagem repetida (ex.: topo da navegação lido a cada segundo, "não é parada") só uma vez a cada 30 s
            val now = System.currentTimeMillis()
            val key = if (tag == "PARADA" && message.endsWith("→ não é parada (embarque/destino/sem vaga)")) "PARADA-nao" else "$tag|$message"
            val last = lastSeen[key] ?: 0L
            if (now - last < 30_000L) return
            lastSeen[key] = now
            if (lastSeen.size > 500) lastSeen.entries.removeAll { now - it.value > 60_000L }
            val f = File(d, "diag.log")
            if (f.exists() && f.length() > MAX_BYTES) {
                File(d, "diag.log.${KEEP_FILES - 1}").delete()
                for (n in KEEP_FILES - 2 downTo 1) File(d, "diag.log.$n").takeIf { it.exists() }?.renameTo(File(d, "diag.log.${n + 1}"))
                f.renameTo(File(d, "diag.log.1"))
            }
            // Versão em cada linha: permite comparar a eficiência de leitura entre versões
            f.appendText("${fmt.get()!!.format(Date())} [v$version] [$tag] $message\n")
        } catch (_: Exception) {}
    }
}
