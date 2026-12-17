package com.nowbridge.companion

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BridgeRuleConfig(
    val appName: String,
    val keywords: List<String>,
    val extractRegex: String,
    val accentHex: String,
    val showInStatusBar: Boolean,
    val showOnLockscreen: Boolean
)

class NowBarBridgeService : NotificationListenerService() {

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
        NowBarNotifier.ensureChannels(this)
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

        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        NowBarNotifier.appendCapturedLog(this, "[$timeStr] ${config.appName}: $title | $body")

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
        val displayTitle = if (extractedMetric != null) {
            "${config.appName} · $extractedMetric"
        } else {
            title.ifBlank { config.appName }
        }
        val displaySubtitle = body.ifBlank { title.ifBlank { "Canlı takip aktif" } }

        if (NowBarNotifier.shouldUseMediaFallback(this)) {
            NowBarNotifier.postMediaSessionNowBar(
                context = this,
                notificationId = NowBarNotifier.ACTIVE_NOTIFICATION_ID,
                title = displayTitle,
                subtitle = displaySubtitle,
                progress = estimatedProgress,
                accentHex = config.accentHex,
                contentIntent = sbn.notification.contentIntent
            )
        } else {
            NowBarNotifier.postAndroid16LiveUpdate(
                context = this,
                notificationId = sbn.packageName.hashCode(),
                title = title.ifBlank { config.appName },
                body = displaySubtitle,
                shortChip = shortChip,
                progress = estimatedProgress,
                accentHex = config.accentHex,
                showInStatusBar = config.showInStatusBar,
                showOnLockscreen = config.showOnLockscreen,
                contentIntent = sbn.notification.contentIntent
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!watchedPackages.containsKey(sbn.packageName)) return
        NowBarNotifier.clearAll(this)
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
}
