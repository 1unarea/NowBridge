package com.nowbridge.companion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.graphics.Color
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

data class BridgeRuleConfig(
    val appName: String,
    val keywords: List<String>,
    val extractRegex: String,
    val accentHex: String,
    val showInStatusBar: Boolean,
    val showOnLockscreen: Boolean
)

class NowBarBridgeService : NotificationListenerService() {

    companion object {
        const val CHANNEL_ID = "nowbridge_live_channel"
    }

    private val watchedPackages: Map<String, BridgeRuleConfig> = mapOf(
        "com.tranzmate" to BridgeRuleConfig(
            appName = "Moovit",
            keywords = listOf("durak", "dk", "otobüs", "metro", "metrobüs", "inin", "yaklaşıyor"),
            extractRegex = "(?<eta>\\d+\\s*dk)|(?<stops>\\d+\\s*durak)",
            accentHex = "#F97316",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.getir" to BridgeRuleConfig(
            appName = "GetirYemek",
            keywords = listOf("kurye", "yolda", "hazırlanıyor", "dakika", "teslim"),
            extractRegex = "(?<eta>\\d+[-–]?\\d*\\s*dk)",
            accentHex = "#5D3EBC",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.bitaksi.passenger" to BridgeRuleConfig(
            appName = "BiTaksi",
            keywords = listOf("sürücü", "yaklaşıyor", "plaka", "dakika", "geldi"),
            extractRegex = "(?<eta>\\d+\\s*dk)|(?<plate>\\d{2}\\s?[A-Z]{1,3}\\s?\\d{2,4})",
            accentHex = "#EAB308",
            showInStatusBar = true,
            showOnLockscreen = true
        )
    )

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID,
            "NowBridge Canlı Bildirimler",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Desteklenmeyen uygulamalar için One UI Now Bar köprüsü"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val config = watchedPackages[sbn.packageName] ?: return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val body = bigText.ifBlank { text }

        if (title.isBlank() && body.isBlank()) return

        val combined = "$title $body"
        if (config.keywords.isNotEmpty()) {
            val matchedKeyword = config.keywords.any { kw ->
                combined.contains(kw, ignoreCase = true)
            }
            if (!matchedKeyword && !sbn.isOngoing) return
        }

        val extractedMetric = runCatching {
            Regex(config.extractRegex, RegexOption.IGNORE_CASE).find(combined)?.value
        }.getOrNull()

        val shortChip = (extractedMetric ?: config.appName.take(10)).take(14)
        val estimatedProgress = estimateProgress(combined)

        val liveExtras = Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
            if (config.showInStatusBar) {
                putString("android.shortCriticalText", shortChip)
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(title.ifBlank { config.appName })
            .setContentText(body.ifBlank { "Canlı takip aktif" })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, estimatedProgress, false)
            .setColor(parseSafeColor(config.accentHex))
            .setVisibility(
                if (config.showOnLockscreen) {
                    NotificationCompat.VISIBILITY_PUBLIC
                } else {
                    NotificationCompat.VISIBILITY_PRIVATE
                }
            )
            .addExtras(liveExtras)

        val contentIntent = sbn.notification.contentIntent
        if (contentIntent != null) {
            builder.setContentIntent(contentIntent)
        }

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(sbn.packageName.hashCode(), builder.build())
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!watchedPackages.containsKey(sbn.packageName)) return
        getSystemService(NotificationManager::class.java).cancel(sbn.packageName.hashCode())
    }

    private fun estimateProgress(content: String): Int {
        val stopMatch = Regex("(\\d+)\\s*durak", RegexOption.IGNORE_CASE).find(content)
        if (stopMatch != null) {
            val remainingStops = stopMatch.groupValues[1].toIntOrNull() ?: 3
            return (100 - remainingStops * 18).coerceIn(15, 92)
        }
        val minMatch = Regex("(\\d+)\\s*(?:dk|dakika)", RegexOption.IGNORE_CASE).find(content)
        if (minMatch != null) {
            val mins = minMatch.groupValues[1].toIntOrNull() ?: 8
            return (100 - mins * 5).coerceIn(20, 92)
        }
        return 55
    }

    private fun parseSafeColor(hex: String): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(Color.parseColor("#2563EB"))
}
