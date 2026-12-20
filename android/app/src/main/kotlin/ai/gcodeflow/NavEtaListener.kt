package ai.gcodeflow

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Lê a notificação de navegação do Waze (e do Google Maps) para a hora de chegada da corrida em andamento ([NavEta]).
 * O Android entrega as notificações de todos os apps: as que não são desses dois são ignoradas na hora, sem ler nada.
 * Precisa do "Acesso a notificações" liberado para o Amigão (Ajustes → Corridas → "Hora de chegada do Waze").
 */
class NavEtaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        DiagLog.log("NAV", "leitura da hora de chegada (Waze/Maps) ligada")
        try {
            activeNotifications?.forEach { if (it.packageName in NavEta.PACKAGES) handle(it) }
        } catch (_: Exception) {}
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName !in NavEta.PACKAGES) return
        handle(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName !in NavEta.PACKAGES) return
        NavEta.onRemoved(this, sbn.packageName, sbn.key)
    }

    private fun handle(sbn: StatusBarNotification) {
        try {
            val n = sbn.notification ?: return
            val ex = n.extras
            val texts = ArrayList<String>()
            for (k in listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG, Notification.EXTRA_TEXT,
                    Notification.EXTRA_BIG_TEXT, Notification.EXTRA_SUB_TEXT, Notification.EXTRA_INFO_TEXT,
                    Notification.EXTRA_SUMMARY_TEXT, "android.shortCriticalText")) {
                ex.getCharSequence(k)?.toString()?.takeIf { it.isNotBlank() && it !in texts }?.let { texts.add(it) }
            }
            ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { l ->
                l?.toString()?.takeIf { it.isNotBlank() && it !in texts }?.let { texts.add(it) }
            }
            val countDown = ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false) &&
                ex.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
            val ongoing = (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0
            NavEta.onPosted(this, sbn.packageName, sbn.key, texts, n.`when`, countDown, ongoing)
        } catch (e: Exception) {
            DiagLog.log("NAV", "notificação de ${sbn.packageName} não lida: ${e.message}")
        }
    }
}
