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
        /** Ofertas LIDAS: canal silencioso (sem som/heads-up a cada oferta). */
        const val CHANNEL_READ_ID = "copilot_offer_read_channel"
        const val NOTIFICATION_ID = 4099

        /** Uma notificação por plataforma e tipo: a mais recente substitui a anterior. */
        fun notificationId(source: String, accepted: Boolean): Int {
            val base = when (source.lowercase().trim()) {
                "uber" -> 4100
                "99", "app99" -> 4110
                "indrive" -> 4120
                else -> 4130
            }
            return base + if (accepted) 1 else 0
        }

        /** Notificações com mapa ligadas NESTE aparelho (ajuste do tablet ou do celular, compartilhado). */
        fun enabledHere(context: Context): Boolean {
            val s = Store(context.applicationContext).settings()
            return enabledFor(LinkManager.isTablet(context), s.mapNotifTablet, s.mapNotifPhone)
        }

        fun enabledFor(isTablet: Boolean, tablet: Boolean, phone: Boolean): Boolean = if (isTablet) tablet else phone

        /** Caixa da nota: "4,91", "4,91 • 438", "-- • +999" (sem nota), "--". */
        fun ratingText(rating: Double?, trips: String?): String {
            val r = if (rating != null) {
                (if (rating % 1.0 == 0.0) "%.1f".format(java.util.Locale.US, rating) else "%.2f".format(java.util.Locale.US, rating))
                    .replace('.', ',')
            } else "--"
            return if (trips.isNullOrBlank()) r else "$r • $trips"
        }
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
            val readChannel = NotificationChannel(
                CHANNEL_READ_ID,
                "Ofertas Lidas",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Última oferta lida de cada plataforma (Uber, 99, inDrive), sem som"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(readChannel)
        }
    }

    /**
     * [accepted] = true: corrida ACEITA (canal com som, mantida durante a corrida).
     * [accepted] = false: oferta LIDA (canal silencioso); fica só a última de cada plataforma.
     */
    fun show(offer: Offer, e: Evaluation, accepted: Boolean = true) {
        try {
            // Configurações → "Notificações com mapa": desligadas neste aparelho, nada aparece
            val settings = Store(context.applicationContext).settings()
            val isTablet = LinkManager.isTablet(context)
            if (!enabledFor(isTablet, settings.mapNotifTablet, settings.mapNotifPhone)) return
            val notifId = notificationId(offer.source, accepted)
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
            val status = if (accepted) "✓ Corrida Aceita" else "Oferta lida ${java.text.SimpleDateFormat("HH:mm", java.util.Locale("pt", "BR")).format(java.util.Date())}"
            val timePart = if (offer.tripMinUnknown) "embarque ${offer.pickupMin}min" else timeStr
            remoteViews.setTextViewText(R.id.notif_title, "$status • $priceStr • $timePart • $kmStr")

            // 3. Valores das Métricas e Cores do Semáforo
            // $/Km
            val kmValStr = "%.2f".format(e.perKm).replace('.', ',')
            remoteViews.setTextViewText(R.id.val_km, kmValStr)
            remoteViews.setInt(R.id.box_km, "setBackgroundColor", getStatusColor(e.kmStatus))

            // $/Hora
            val hourValStr = if (e.perHour > 0.0) "%.2f".format(e.perHour).replace('.', ',') else "--"
            remoteViews.setTextViewText(R.id.val_hour, hourValStr)
            remoteViews.setInt(R.id.box_hour, "setBackgroundColor", getStatusColor(e.hourStatus))

            // Nota do Passageiro (+ nº de corridas, se ligado neste aparelho)
            val trips = if (enabledFor(isTablet, settings.notifTripsTablet, settings.notifTripsPhone)) {
                OverlayFields.tripsShort(offer.passengerTrips, offer.passengerTripsPlus)
            } else null
            remoteViews.setTextViewText(R.id.label_rating, if (trips != null) "Nota • Corridas" else "Nota")
            remoteViews.setTextViewText(R.id.val_rating, ratingText(offer.rating, trips))
            remoteViews.setInt(R.id.box_rating, "setBackgroundColor", getStatusColor(e.ratingStatus))

            // 4. Endereços de Embarque e Destino + Botões do Google Maps
            val pickup = offer.pickupAddress
            if (!pickup.isNullOrBlank()) {
                remoteViews.setViewVisibility(R.id.layout_pickup, View.VISIBLE)
                remoteViews.setTextViewText(R.id.text_pickup, pickup)
                remoteViews.setViewVisibility(R.id.btn_mapa_emb, View.VISIBLE)

                val pIntent = mapPendingIntent(pickup, notifId * 10 + 1)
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

                val dIntent = mapPendingIntent(dropoff, notifId * 10 + 2)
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

            // Carteira do inDrive: com a corrida aceita, se o saldo vai ficar negativo, avisa e oferece informar a recarga
            val walletAfter = if (accepted && offer.source.equals("inDrive", true)) try {
                Store(context.applicationContext).inDriveProjected(offer.price * DecisionEngine.serviceFeePct(offer, settings) / 100.0)
            } catch (_: Exception) { null } else null

            val notification = NotificationCompat.Builder(context, if (accepted) CHANNEL_ID else CHANNEL_READ_ID)
                .setSmallIcon(R.drawable.ic_stat_amigao)
                .setCustomContentView(remoteViews)
                .setCustomBigContentView(remoteViews)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setPriority(if (accepted) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(!accepted)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setSilent(!accepted)
                .apply {
                    if (walletAfter != null && walletAfter < 0) {
                        setSubText("Saldo inDrive após a corrida: ${InDriveWallet.brl(walletAfter)}")
                        val pi = PendingIntent.getActivity(
                            context, notifId * 10 + 3, InDriveRechargeActivity.intent(context, -walletAfter),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )
                        addAction(0, "Informar recarga", pi)
                    }
                }
                .build()

            notificationManager.notify(notifId, notification)
            android.util.Log.i("amigão", "🔔 Notificação estilo Zeca exibida: ${offer.source} $priceStr | Emb: $pickup | Dest: $dropoff")
        } catch (e: Exception) {
            android.util.Log.w("amigão", "Erro ao exibir notificação estilo Zeca: ${e.message}", e)
        }
    }

    /** Apaga todas as notificações (aceitas e lidas) de todas as plataformas. */
    fun cancel() {
        try {
            notificationManager.cancel(NOTIFICATION_ID)
            for (src in listOf("uber", "99", "indrive", "outro")) {
                notificationManager.cancel(notificationId(src, true))
                notificationManager.cancel(notificationId(src, false))
            }
        } catch (_: Exception) {}
    }

    /** Apaga a notificação de corrida ACEITA desta plataforma (fim/cancelamento da corrida). */
    fun cancel(source: String) {
        try {
            notificationManager.cancel(notificationId(source, true))
        } catch (_: Exception) {}
    }

    /**
     * Botão de mapa: abre neste aparelho, ou — com "Mapas das notificações: outro aparelho" nas Settings —
     * envia o endereço pela ligação para abrir o mapa/Street View no celular/tablet ligado.
     */
    private fun mapPendingIntent(address: String, requestCode: Int): PendingIntent {
        // A MapOpenActivity decide onde abrir (celular ligado ou este aparelho) e se fecha
        val i = Intent(context, MapOpenActivity::class.java).apply {
            putExtra(MapOpenActivity.EXTRA_ADDRESS, address)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun getStatusColor(status: SemaforoStatus): Int {
        return when (status) {
            SemaforoStatus.GOOD -> Color.parseColor("#15803D")    // Verde escuro
            SemaforoStatus.REGULAR -> Color.parseColor("#B45309") // Laranja / Âmbar
            SemaforoStatus.BAD -> Color.parseColor("#B91C1C")     // Vermelho
            SemaforoStatus.PURPLE -> Color.parseColor("#7E22CE")  // Roxo (Área de Risco)
            SemaforoStatus.BROWN -> Color.parseColor("#78350F")   // Marrom (Embarque Longo)
        }
    }
}

