package ai.gcodeflow

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Aviso de ruas novas que podem entrar no mapa de risco (pendentes de aprovação, [Store.proposeRisk]). Toque abre o app;
 * as ruas ficam em Semáforo → Áreas de risco.
 */
object RiskPendingNotifier {
    private const val CHANNEL = "risk_pending"
    private const val NOTIF_ID = 7312

    fun show(context: Context, pending: Int, newStreets: List<String>) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ruas novas para o mapa de risco", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP) ?: return
        val pi = PendingIntent.getActivity(context, NOTIF_ID, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = if (pending == 1) "1 rua para aprovar no mapa de risco" else "$pending ruas para aprovar no mapa de risco"
        val shown = newStreets.take(3).joinToString(", ") + if (newStreets.size > 3) " e mais ${newStreets.size - 3}" else ""
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText("$shown · Semáforo → Áreas de risco")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$shown\nAbra Semáforo → Áreas de risco para aprovar ou recusar."))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    fun cancel(context: Context) {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
    }
}
