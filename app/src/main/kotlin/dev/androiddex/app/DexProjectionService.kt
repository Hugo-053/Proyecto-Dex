package dev.androiddex.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import dev.androiddex.core.system.DexProjectionContract
import dev.androiddex.core.system.DexNetwork
import dev.androiddex.core.system.DexSettings
import dev.androiddex.core.system.DexStreamServer
import dev.androiddex.core.system.H264StreamEncoder

/**
 * Fallback M4: captura la pantalla que el usuario autoriza mediante
 * MediaProjection y la sirve con el mismo receptor WebCodecs de M1/M3.
 *
 * Sin Shizuku el vídeo funciona, pero la inyección de entrada se rechaza por
 * el sistema; no se intenta ocultar ni elevar ese límite de seguridad.
 */
class DexProjectionService : Service() {

    private var projection: MediaProjection? = null
    private var streamServer: DexStreamServer? = null
    private var projectionCallback: MediaProjection.Callback? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == DexProjectionContract.ACTION_STOP) {
            stopSession()
            return START_NOT_STICKY
        }

        startForegroundCompat(buildNotification())
        if (streamServer?.isRunning == true) return START_NOT_STICKY

        val resultCode = intent?.getIntExtra(DexProjectionContract.EXTRA_RESULT_CODE, -1) ?: -1
        val data = intent?.projectionData() ?: run {
            stopSession()
            return START_NOT_STICKY
        }
        val manager = getSystemService<MediaProjectionManager>() ?: run {
            stopSession()
            return START_NOT_STICKY
        }
        val settings = DexSettings.load(this)
        val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }
            .getOrNull() ?: run {
                stopSession()
                return START_NOT_STICKY
            }
        projection = mediaProjection
        projectionCallback = object : MediaProjection.Callback() {
            override fun onStop() {
                stopSession()
            }
        }.also { callback ->
            mediaProjection.registerCallback(callback, Handler(Looper.getMainLooper()))
        }

        val encoder = H264StreamEncoder(
            baseContext = this,
            width = settings.width,
            height = settings.height,
            densityDpi = settings.densityDpi,
            tag = "AndroidDexProjection",
            displayFactory = { surface ->
                mediaProjection.createVirtualDisplay(
                    "Android-Dex Mirror",
                    settings.width,
                    settings.height,
                    settings.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surface,
                    null,
                    Handler(Looper.getMainLooper()),
                ) ?: error("MediaProjection no creó el display virtual")
            },
        )
        streamServer = DexStreamServer(
            baseContext = this,
            page = assets.open("receiver.html").use { it.readBytes() },
            port = settings.port,
            width = settings.width,
            height = settings.height,
            densityDpi = settings.densityDpi,
            encoderOverride = encoder,
        )
        if (streamServer?.start() != true) {
            stopSession()
        } else {
            getSystemService<NotificationManager>()?.notify(NOTIFICATION_ID, buildNotification())
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopSession()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun stopSession() {
        streamServer?.stop()
        streamServer = null
        projectionCallback?.let { callback -> projection?.unregisterCallback(callback) }
        projectionCallback = null
        projection?.stop()
        projection = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            3,
            Intent(this, DexProjectionService::class.java)
                .setAction(DexProjectionContract.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val details = streamServer?.let { server ->
            val host = DexNetwork.localIpv4Addresses().firstOrNull() ?: "IP_DEL_MÓVIL"
            "https://$host:${server.listenPort}/#${server.accessPin}"
        } ?: "Preparando la captura autorizada…"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dex_notification)
            .setContentTitle("Android-Dex: espejo activo")
            .setContentText(details)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, "Detener", stopIntent)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Espejo de pantalla",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { setShowBadge(false) },
        )
    }

    private fun Intent.projectionData(): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(DexProjectionContract.EXTRA_DATA, Intent::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(DexProjectionContract.EXTRA_DATA)
    }

    private companion object {
        const val CHANNEL_ID = "dex_projection"
        const val NOTIFICATION_ID = 1002
    }
}
