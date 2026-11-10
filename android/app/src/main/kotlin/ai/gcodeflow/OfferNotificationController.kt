package ai.gcodeflow

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat

class OfferNotificationController(private val context: Context) {

    companion object {
        const val CHANNEL_ID = "copilot_offer_channel"
        const val NOTIFICATION_ID = 4099
    }

    private val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Corridas Aceitas",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificações de corridas aceitas com botões para Google Maps e Street View"
                enableLights(true)
                lightColor = Color.GREEN
                enableVibration(true)
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun show(offer: Offer, e: Evaluation) {
        try {
            val remoteViews = RemoteViews(context.packageName, R.layout.notification_offer)

            // 1. Logo do App
            val iconRes = when (offer.source.lowercase().trim()) {
                "uber" -> R.drawable.ic_uber
                "99", "app99" -> R.drawable.ic_99
                "indrive" -> R.drawable.ic_indrive
                else -> R.mipmap.ic_launcher
            }
            remoteViews.setImageViewResource(R.id.notif_app_icon, iconRes)

            // 2. Título: R$ 15,21 • 25min • 7.10km
            val priceStr = "R$ " + if (offer.price % 1.0 == 0.0) {
                "${offer.price.toInt()},00"
            } else {
                "%.2f".format(offer.price).replace('.', ',')
            }
            val timeStr = "${e.totalMin}min"
            val kmStr = "%.2fkm".format(e.totalKm).replace('.', ',')
            remoteViews.setTextViewText(R.id.notif_title, "✓ Corrida Aceita • $priceStr • $timeStr • $kmStr")

            // 3. Valores das Métricas e Cores do Semáforo
            // $/Km
            val kmValStr = "%.2f".format(e.perKm).replace('.', ',')
            remoteViews.setTextViewText(R.id.val_km, kmValStr)
            remoteViews.setInt(R.id.box_km, "setBackgroundColor", getStatusColor(e.kmStatus))

            // $/Hora
            val hourValStr = "%.2f".format(e.perHour).replace('.', ',')
            remoteViews.setTextViewText(R.id.val_hour, hourValStr)
            remoteViews.setInt(R.id.box_hour, "setBackgroundColor", getStatusColor(e.hourStatus))

            // Nota do Passageiro
            val ratingStr = if (offer.rating != null) {
                if (offer.rating % 1.0 == 0.0) "%.1f".format(offer.rating) else "%.2f".format(offer.rating)
            } else "--"
            remoteViews.setTextViewText(R.id.val_rating, ratingStr.replace('.', ','))
            remoteViews.setInt(R.id.box_rating, "setBackgroundColor", getStatusColor(e.ratingStatus))

            // 4. Endereços de Embarque e Destino + Botões do Google Maps
            val pickup = offer.pickupAddress
            if (!pickup.isNullOrBlank()) {
                remoteViews.setViewVisibility(R.id.layout_pickup, View.VISIBLE)
                remoteViews.setTextViewText(R.id.text_pickup, pickup)
                remoteViews.setViewVisibility(R.id.btn_mapa_emb, View.VISIBLE)

                val mapUri = Uri.parse("geo:0,0?q=" + Uri.encode(pickup))
                val mapIntent = Intent(Intent.ACTION_VIEW, mapUri).apply {
                    setPackage("com.google.android.apps.maps")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (mapIntent.resolveActivity(context.packageManager) == null) {
                    mapIntent.setPackage(null)
                }
                val pIntent = PendingIntent.getActivity(
                    context,
                    (System.currentTimeMillis() % 100000).toInt(),
                    mapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                remoteViews.setOnClickPendingIntent(R.id.btn_mapa_emb, pIntent)
            } else {
                remoteViews.setViewVisibility(R.id.layout_pickup, View.GONE)
                remoteViews.setViewVisibility(R.id.btn_mapa_emb, View.GONE)
            }

            val dropoff = offer.dropoffAddress
            if (!dropoff.isNullOrBlank()) {
                remoteViews.setViewVisibility(R.id.layout_dropoff, View.VISIBLE)
                remoteViews.setTextViewText(R.id.text_dropoff, dropoff)
                remoteViews.setViewVisibility(R.id.btn_mapa_dest, View.VISIBLE)

                val mapUri = Uri.parse("geo:0,0?q=" + Uri.encode(dropoff))
                val mapIntent = Intent(Intent.ACTION_VIEW, mapUri).apply {
                    setPackage("com.google.android.apps.maps")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (mapIntent.resolveActivity(context.packageManager) == null) {
                    mapIntent.setPackage(null)
                }
                val dIntent = PendingIntent.getActivity(
                    context,
                    ((System.currentTimeMillis() + 1) % 100000).toInt(),
                    mapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                remoteViews.setOnClickPendingIntent(R.id.btn_mapa_dest, dIntent)
            } else {
                remoteViews.setViewVisibility(R.id.layout_dropoff, View.GONE)
                remoteViews.setViewVisibility(R.id.btn_mapa_dest, View.GONE)
            }

            // Se ambos os endereços estiverem ausentes, oculta a barra de ações
            if (pickup.isNullOrBlank() && dropoff.isNullOrBlank()) {
                remoteViews.setViewVisibility(R.id.layout_actions, View.GONE)
            } else {
                remoteViews.setViewVisibility(R.id.layout_actions, View.VISIBLE)
            }

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setCustomContentView(remoteViews)
                .setCustomBigContentView(remoteViews)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setSilent(false)
                .build()

            notificationManager.notify(NOTIFICATION_ID, notification)
            shownSource = offer.source
            android.util.Log.i("CoPilot", "🔔 Notificação estilo Zeca exibida: ${offer.source} $priceStr | Emb: $pickup | Dest: $dropoff")
        } catch (e: Exception) {
            android.util.Log.w("CoPilot", "Erro ao exibir notificação estilo Zeca: ${e.message}", e)
        }
    }

    /** Plataforma da corrida cuja notificação está na tela. */
    @Volatile
    private var shownSource: String? = null

    fun cancel() {
        try {
            notificationManager.cancel(NOTIFICATION_ID)
            shownSource = null
        } catch (_: Exception) {}
    }

    /** Apaga só se a notificação exibida for desta plataforma. */
    fun cancel(source: String) {
        if (shownSource == null || shownSource.equals(source, ignoreCase = true)) cancel()
    }

    private fun getStatusColor(status: SemaforoStatus): Int {
        return when (status) {
            SemaforoStatus.GOOD -> Color.parseColor("#15803D")    // Verde escuro
            SemaforoStatus.REGULAR -> Color.parseColor("#B45309") // Laranja / Âmbar
            SemaforoStatus.BAD -> Color.parseColor("#B91C1C")     // Vermelho
            SemaforoStatus.PURPLE -> Color.parseColor("#7E22CE")  // Roxo (Local Indesejado)
            SemaforoStatus.BROWN -> Color.parseColor("#78350F")   // Marrom (Embarque Longo)
        }
    }
}

