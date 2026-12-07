package com.ytadfree.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle

/**
 * Dịch vụ chạy nền: giữ CPU/Wi-Fi thức để âm thanh phát tiếp khi tắt màn hình,
 * hiện điều khiển trên thông báo / màn hình khoá, và đếm ngược hẹn giờ tắt app.
 */
class PlaybackService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private lateinit var session: MediaSessionCompat
    private var fading = false

    private val tick = object : Runnable {
        override fun run() {
            onTick()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()

        session = MediaSessionCompat(this, "YTAdFree").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() = PlayerHub.command("play")
                override fun onPause() = PlayerHub.command("pause")
                override fun onStop() = exitNow()
            })
            isActive = true
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "YTAdFree:playback")
            .apply { setReferenceCounted(false); acquire() }
        @Suppress("DEPRECATION")
        val wifiMode = if (Build.VERSION.SDK_INT >= 29)
            WifiManager.WIFI_MODE_FULL_HIGH_PERF else WifiManager.WIFI_MODE_FULL
        wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(wifiMode, "YTAdFree:playback")
            .apply { setReferenceCounted(false); acquire() }

        PlayerHub.onStateChanged = { refresh() }
        PlayerHub.onVideoEnded = {
            if (stopAtVideoEnd) {
                stopAtVideoEnd = false
                exitNow()
            }
        }
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        )
        when (intent?.action) {
            ACTION_TOGGLE -> PlayerHub.command("toggle")
            ACTION_EXIT -> exitNow()
        }
        return START_NOT_STICKY
    }

    private fun onTick() {
        val end = timerEndAt
        if (end > 0) {
            val left = end - SystemClock.elapsedRealtime()
            when {
                left <= 0 -> { exitNow(); return }
                left <= FADE_MS -> {
                    // Giảm dần âm lượng trong 30 giây cuối
                    fading = true
                    PlayerHub.command("vol:%.2f".format(java.util.Locale.US, left.toFloat() / FADE_MS))
                }
            }
        } else if (fading) {
            fading = false
            PlayerHub.command("vol:1")
        }
        refresh()
    }

    private fun refresh() {
        val playing = PlayerHub.playing
        session.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                        PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_STOP
                )
                .setState(
                    if (playing) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED,
                    PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f
                )
                .build()
        )
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, PlayerHub.title.ifEmpty { "YT AdFree" })
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, timerText() ?: "YouTube")
                .build()
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try { nm.notify(NOTIF_ID, buildNotification()) } catch (_: SecurityException) {}
    }

    private fun buildNotification(): android.app.Notification {
        val playing = PlayerHub.playing
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(PlayerHub.title.ifEmpty { "YT AdFree" })
            .setContentText(timerText() ?: if (playing) "Đang phát" else "Đã tạm dừng")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                if (playing) "Tạm dừng" else "Phát",
                servicePending(ACTION_TOGGLE, 1)
            )
            .addAction(R.drawable.ic_close, "Thoát", servicePending(ACTION_EXIT, 2))
            .setStyle(
                MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1)
            )
            .build()
    }

    private fun servicePending(action: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, PlaybackService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL_ID, "Phát nền", NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) }
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(ch)
        }
    }

    private fun exitNow() {
        timerEndAt = 0
        stopAtVideoEnd = false
        PlayerHub.command("pause")
        PlayerHub.exitApp()
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        PlayerHub.onStateChanged = null
        PlayerHub.onVideoEnded = null
        session.isActive = false
        session.release()
        wakeLock?.let { if (it.isHeld) it.release() }
        wifiLock?.let { if (it.isHeld) it.release() }
        running = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 1
        private const val FADE_MS = 30_000L
        private const val ACTION_START = "start"
        private const val ACTION_TOGGLE = "toggle"
        private const val ACTION_EXIT = "exit"

        /** Thời điểm hết giờ (SystemClock.elapsedRealtime), 0 = không hẹn. */
        @Volatile var timerEndAt = 0L
            private set
        /** Tắt app khi video đang phát kết thúc. */
        @Volatile var stopAtVideoEnd = false
            private set
        @Volatile var running = false
            private set

        fun start(ctx: Context) {
            if (running) return
            running = true
            try {
                ContextCompat.startForegroundService(
                    ctx, Intent(ctx, PlaybackService::class.java).setAction(ACTION_START)
                )
            } catch (e: Exception) {
                running = false
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PlaybackService::class.java))
        }

        fun setTimer(ctx: Context, minutes: Int) {
            stopAtVideoEnd = false
            timerEndAt = SystemClock.elapsedRealtime() + minutes * 60_000L
            start(ctx)
        }

        fun setStopAtVideoEnd(ctx: Context) {
            timerEndAt = 0
            stopAtVideoEnd = true
            start(ctx)
        }

        fun cancelTimer() {
            timerEndAt = 0
            stopAtVideoEnd = false
        }

        fun hasTimer() = timerEndAt > 0 || stopAtVideoEnd

        /** Chuỗi hiển thị thời gian còn lại, hoặc null nếu không hẹn giờ. */
        fun timerText(): String? {
            if (stopAtVideoEnd) return "Tắt khi hết video"
            val end = timerEndAt
            if (end <= 0) return null
            val s = ((end - SystemClock.elapsedRealtime()).coerceAtLeast(0) + 999) / 1000
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            val clock = if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
            return "Tắt sau $clock"
        }
    }
}
