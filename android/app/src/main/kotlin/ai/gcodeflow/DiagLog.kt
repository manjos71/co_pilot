package ai.gcodeflow

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diário de diagnóstico persistente (arquivo no armazenamento interno do app, com rotação em 2 MB).
 * Sobrevive ao buffer curto do logcat e a reinícios do serviço — permite investigar ofertas que não foram
 * registradas no histórico horas depois. Leitura: `adb shell run-as ai.gcodeflow.copilot cat files/diag.log`.
 */
object DiagLog {
    private const val MAX_BYTES = 2L * 1024 * 1024
    private val fmt = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yy HH:mm:ss.SSS", Locale("pt", "BR")) }
    @Volatile
    private var dir: File? = null

    fun init(context: Context) {
        dir = context.applicationContext.filesDir
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val d = dir ?: return
        try {
            val f = File(d, "diag.log")
            if (f.exists() && f.length() > MAX_BYTES) {
                val old = File(d, "diag.log.1")
                old.delete()
                f.renameTo(old)
            }
            f.appendText("${fmt.get()!!.format(Date())} [$tag] $message\n")
        } catch (_: Exception) {}
    }
}
