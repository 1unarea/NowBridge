package com.nowbridge.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle

data class NowBarPostResult(
    val modeLabel: String,
    val apiLevel: Int,
    val canPostPromoted: Boolean?,
    val hasPromotableCharacteristics: Boolean?,
    val summary: String
)

/**
 * Samsung One UI Now Bar uyumlu bildirim yayınlayıcı:
 * - Android 16 / One UI 8+ (API 36+): Native Notification.ProgressStyle + setShortCriticalText + EXTRA_REQUEST_PROMOTED_ONGOING
 * - Android 15 / One UI 7 (API 34-35) veya Uyumluluk Modu: MediaSession + Notification.MediaStyle
 *   (One UI 7 Now Bar üçüncü parti canlı bildirimlere kapalıdır, ancak aktif MediaSession kartlarını
 *   kilit ekranı ve AOD Now Bar'ında yerel olarak gösterir.)
 */
object NowBarNotifier {

    const val LIVE_CHANNEL_ID = "nowbridge_live_updates_v3"
    const val MEDIA_CHANNEL_ID = "nowbridge_media_nowbar_v3"
    const val PREFS_NAME = "nowbridge_prefs"
    const val KEY_USE_MEDIA_FALLBACK = "use_media_session_mode"
    const val KEY_LAST_LOGS = "last_captured_logs"
    const val ACTIVE_NOTIFICATION_ID = 9001

    private var mediaSession: MediaSession? = null

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)

        // One UI 8/9: Kanal IMPORTANCE_DEFAULT veya IMPORTANCE_HIGH olmalı (Sessiz / IMPORTANCE_MIN olmamalı)
        val liveChannel = NotificationChannel(
            LIVE_CHANNEL_ID,
            "NowBridge Canlı Güncellemeler (One UI 8/9)",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Android 16/17 ve One UI 8/9 Now Bar Live Updates kanalı"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(false)
        }

        val mediaChannel = NotificationChannel(
            MEDIA_CHANNEL_ID,
            "NowBridge Now Bar Kartı (MediaSession Yedek)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "One UI Now Bar MediaSession yedek kanalı"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }

        nm.createNotificationChannel(liveChannel)
        nm.createNotificationChannel(mediaChannel)
    }

    fun shouldUseMediaFallback(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaultFallback = Build.VERSION.SDK_INT < 36
        return prefs.getBoolean(KEY_USE_MEDIA_FALLBACK, defaultFallback)
    }

    fun setUseMediaFallback(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_MEDIA_FALLBACK, enabled)
            .apply()
    }

    fun appendCapturedLog(context: Context, entry: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_LAST_LOGS, "").orEmpty()
        val lines = existing.split("\n").filter { it.isNotBlank() }.toMutableList()
        lines.add(0, entry)
        val trimmed = lines.take(6).joinToString("\n")
        prefs.edit().putString(KEY_LAST_LOGS, trimmed).apply()
    }

    fun getCapturedLogs(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_LOGS, "").orEmpty()
    }

    /**
     * Android 16 / Android 17 (API 36+) ve Samsung One UI 8 / 9 Native Live Updates (ProgressStyle).
     * Dikkat: setColorized(true) veya custom RemoteViews kullanılmaz (promosyonu engeller).
     */
    fun postAndroid16LiveUpdate(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        shortChip: String,
        progress: Int,
        accentHex: String,
        showInStatusBar: Boolean,
        showOnLockscreen: Boolean,
        contentIntent: PendingIntent? = null
    ): NowBarPostResult {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val accentColor = parseSafeColor(accentHex)
        val safeProgress = progress.coerceIn(0, 100)

        if (Build.VERSION.SDK_INT >= 36) {
            val canPost = nm.canPostPromotedNotifications()
            val progressStyle = Notification.ProgressStyle()
                .setProgress(safeProgress)
                .addProgressSegment(
                    Notification.ProgressStyle.Segment(100).setColor(accentColor)
                )

            val promotedExtras = Bundle().apply {
                putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
            }

            val builder = Notification.Builder(context, LIVE_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_directions)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setStyle(progressStyle)
                .setColor(accentColor)
                .setVisibility(
                    if (showOnLockscreen) Notification.VISIBILITY_PUBLIC
                    else Notification.VISIBILITY_PRIVATE
                )
                .addExtras(promotedExtras)

            if (showInStatusBar && shortChip.isNotBlank()) {
                builder.setShortCriticalText(shortChip.take(14))
            }
            if (contentIntent != null) {
                builder.setContentIntent(contentIntent)
            }

            val notification = builder.build()
            val isPromotable = notification.hasPromotableCharacteristics()
            nm.notify(notificationId, notification)

            val summary = buildString {
                append("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) Live Update gönderildi.\n")
                append("• canPostPromotedNotifications = $canPost\n")
                append("• hasPromotableCharacteristics = $isPromotable\n")
                if (!canPost) {
                    append("Çözüm: 3. düğmeden Canlı Güncelleme iznini açın ve 4. düğmeden Geliştirici Seçenekleri > 'Tüm uygulamalar için canlı bildirimler' ayarını kapatıp tekrar açın.")
                } else if (isPromotable) {
                    append("Bildirim tüm Android 16/17 Now Bar şartlarını karşılıyor. Yine görünmüyorsa Geliştirici Seçenekleri > 'Tüm uygulamalar için canlı bildirimler' anahtarını kapatıp açın ve Ayarlar > Now Bar > Canlı bildirimler altından NowBridge'i etkinleştirin.")
                } else {
                    append("Uyarı: Sistem bu bildirimi promosyon şartlarına uygun bulmadı.")
                }
            }

            return NowBarPostResult(
                modeLabel = "Android 16/17 Native Live Update (One UI 9)",
                apiLevel = Build.VERSION.SDK_INT,
                canPostPromoted = canPost,
                hasPromotableCharacteristics = isPromotable,
                summary = summary
            )
        }

        // Android 15 (API 35) ve altı: Live Updates API yok -> kullanıcıyı bilgilendirip standart ongoing gönder
        val legacyNotification = Notification.Builder(context, LIVE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, safeProgress, false)
            .setColor(accentColor)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .apply { if (contentIntent != null) setContentIntent(contentIntent) }
            .build()

        nm.notify(notificationId, legacyNotification)

        return NowBarPostResult(
            modeLabel = "Standart Ongoing (API ${Build.VERSION.SDK_INT})",
            apiLevel = Build.VERSION.SDK_INT,
            canPostPromoted = false,
            hasPromotableCharacteristics = false,
            summary = "Cihazınız Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) çalıştırıyor. Android 16 Live Updates (API 36) bu sürümde yok; Samsung One UI 7 Now Bar için aşağıdaki MediaSession modunu kullanın."
        )
    }

    /**
     * One UI 7 (Android 15) ve One UI 8 (Android 16) üzerinde root veya gizli ayar gerektirmeden
     * Now Bar'da anında görünen MediaSession canlı kartı.
     */
    fun postMediaSessionNowBar(
        context: Context,
        notificationId: Int,
        title: String,
        subtitle: String,
        progress: Int,
        accentHex: String,
        contentIntent: PendingIntent? = null
    ): NowBarPostResult {
        ensureChannels(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val safeProgress = progress.coerceIn(0, 100)

        val session = mediaSession ?: MediaSession(context.applicationContext, "NowBridgeSession").also {
            mediaSession = it
        }

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "NowBridge Canlı Takip")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, 100_000L)
            .build()

        val playbackState = PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP)
            .setState(PlaybackState.STATE_PLAYING, safeProgress * 1000L, 0f)
            .build()

        session.setMetadata(metadata)
        session.setPlaybackState(playbackState)
        session.isActive = true

        val builder = Notification.Builder(context, MEDIA_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(parseSafeColor(accentHex))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken))

        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }

        nm.notify(notificationId, builder.build())

        return NowBarPostResult(
            modeLabel = "One UI 7/8 MediaSession Now Bar",
            apiLevel = Build.VERSION.SDK_INT,
            canPostPromoted = null,
            hasPromotableCharacteristics = null,
            summary = "MediaSession Now Bar kartı yayınlandı. Kilit ekranını kilitleyip uyandırın; alt kısımdaki Now Bar'da '$title' görünecektir (Ayarlar > Now Bar > Medya oynatıcı açık olmalı)."
        )
    }

    fun clearAll(context: Context) {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.cancelAll()
    }

    private fun parseSafeColor(hex: String): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor("#2563EB"))
}
