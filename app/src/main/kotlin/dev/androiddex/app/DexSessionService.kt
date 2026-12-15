package dev.androiddex.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import dev.androiddex.core.system.DexDesktopContract
import dev.androiddex.core.system.DexSessionManager

/**
 * Mantiene vivo el helper mientras el usuario usa el escritorio externo.
 *
 * El helper de Shizuku vive en este proceso: si Android lo recoge al poner la
 * app en segundo plano, el escritorio deja de poder lanzar aplicaciones. El
 * servicio en primer plano evita ese reciclaje y ofrece una acción para
 * detener el escritorio desde la notificación.
 */
class DexSessionService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat(buildNotification())

        if (intent?.action == DexDesktopContract.ACTION_STOP_SESSION) {
            // La parada habla con el helper y puede tardar: nunca ejecutarla en
            // el hilo principal del servicio.
            Thread({
                DexSessionManager.shutdown()
                Handler(Looper.getMainLooper()).post {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }, "AndroidDex-ServiceStop").apply {
                isDaemon = true
                start()
            }
            return START_NOT_STICKY
        }

        // Android puede recrear un servicio sticky sin el Intent original
        // después de recuperar el proceso. La sesión solo se reconstruye si
        // el usuario la dejó marcada como activa en las preferencias.
        if (intent == null) {
            Thread({
                val restored = DexSessionManager.restorePersistedSession()
                if (!restored) Handler(Looper.getMainLooper()).post { stopSelf() }
            }, "AndroidDex-ServiceRestore").apply {
                isDaemon = true
                start()
            }
        }

        return START_STICKY
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DexSessionService::class.java)
                .setAction(DexDesktopContract.ACTION_STOP_SESSION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dex_notification)
            .setContentTitle("Android-Dex activo")
            .setContentText("El helper controla las apps del escritorio externo")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Detener", stopIntent)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Sesión de escritorio",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Mantiene activo el escritorio remoto de Android-Dex"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "dex_session"
        const val NOTIFICATION_ID = 1001
    }
}
