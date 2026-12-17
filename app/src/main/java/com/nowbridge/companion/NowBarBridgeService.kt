package com.nowbridge.companion

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class BridgeRuleConfig(
    val appName: String,
    val keywords: List<String>,
    val extractRegex: String,
    val accentHex: String,
    val showInStatusBar: Boolean,
    val showOnLockscreen: Boolean
)

class NowBarBridgeService : NotificationListenerService() {

    private val trLocale: Locale = Locale.forLanguageTag("tr-TR")

    // Hangi paketin hangi aktif bildirim anahtarının (sbn.key) Now Bar'a aktarıldığını tutar
    private val activeBridgedKeys = ConcurrentHashMap<String, String>()

    private val watchedPackages: Map<String, BridgeRuleConfig> = mapOf(
        "com.tranzmate" to BridgeRuleConfig(
            appName = "Moovit",
            keywords = listOf(
                "durak", "dk", "dakika", "otobüs", "metro", "metrobüs",
                "tramvay", "marmaray", "vapur", "inin", "binin",
                "yürüyün", "yaklaşıyor", "varış", "hat", "min", "stop"
            ),
            extractRegex = "(?<eta>\\d+\\s*(?:dk|dakika|min))|(?<stops>\\d+\\s*(?:durak|stop))|(?<clock>\\b\\d{1,2}:\\d{2}\\b)",
            accentHex = "#F97316",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.getir" to BridgeRuleConfig(
            appName = "GetirYemek",
            keywords = listOf("kurye", "yolda", "hazırlanıyor", "dakika", "dk", "teslim"),
            extractRegex = "(?<eta>\\d+[-–]?\\d*\\s*(?:dk|dakika))",
            accentHex = "#5D3EBC",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.bitaksi.passenger" to BridgeRuleConfig(
            appName = "BiTaksi",
            keywords = listOf("sürücü", "yaklaşıyor", "plaka", "dakika", "dk", "geldi"),
            extractRegex = "(?<eta>\\d+\\s*(?:dk|dakika))|(?<plate>\\d{2}\\s?[A-Z]{1,3}\\s?\\d{2,4})",
            accentHex = "#EAB308",
            showInStatusBar = true,
            showOnLockscreen = true
        )
    )

    override fun onCreate() {
        super.onCreate()
        NowBarNotifier.ensureChannels(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NowBarNotifier.ensureChannels(this)
        // Servis bağlandığında zaten açık olan Moovit/takip bildirimlerini hemen tara
        runCatching {
            activeNotifications?.forEach { sbn ->
                if (watchedPackages.containsKey(sbn.packageName)) {
                    processNotification(sbn)
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        processNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (!watchedPackages.containsKey(sbn.packageName)) return
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        // Yalnızca Now Bar'a aktardığımız asıl bildirim kapandıysa temizle
        val trackedKey = activeBridgedKeys[sbn.packageName]
        if (trackedKey != sbn.key) return

        activeBridgedKeys.remove(sbn.packageName)

        if (activeBridgedKeys.isEmpty()) {
            NowBarNotifier.clearAll(this)
        } else {
            val nm = getSystemService(NotificationManager::class.java)
            nm.cancel(sbn.packageName.hashCode())
        }
    }

    private fun processNotification(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val config = watchedPackages[sbn.packageName] ?: return

        // Grup özeti bildirimlerini yoksay (asıl canlı bildirimi ezmesini önler)
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val (title, body, sourceTag) = extractNotificationContent(sbn)
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

        if (title.isBlank() && body.isBlank()) {
            val keysPreview = sbn.notification.extras?.keySet()?.take(5)?.joinToString(",") ?: "yok"
            NowBarNotifier.appendCapturedLog(
                this,
                "[$timeStr] ${config.appName} (boş/$sourceTag, ongoing=${sbn.isOngoing}, keys=$keysPreview)"
            )
            return
        }

        NowBarNotifier.appendCapturedLog(
            this,
            "[$timeStr] ${config.appName} [$sourceTag, ongoing=${sbn.isOngoing}]: $title | $body"
        )

        val combined = "$title $body".trim()
        val normalized = combined.lowercase(trLocale)

        if (config.keywords.isNotEmpty()) {
            val matchedKeyword = config.keywords.any { kw ->
                normalized.contains(kw.lowercase(trLocale))
            }
            if (!matchedKeyword && !sbn.isOngoing) return
        }

        val extractedMetric = runCatching {
            Regex(config.extractRegex, RegexOption.IGNORE_CASE).find(combined)?.value
        }.getOrNull()

        val shortChip = (extractedMetric ?: config.appName.take(10)).take(14)
        val estimatedProgress = estimateProgress(normalized)
        val displayTitle = if (extractedMetric != null) {
            "${config.appName} · $extractedMetric"
        } else {
            title.ifBlank { config.appName }
        }
        val displaySubtitle = body.ifBlank { title.ifBlank { "Canlı takip aktif" } }

        activeBridgedKeys[sbn.packageName] = sbn.key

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

    /**
     * Önce standart Notification extras alanlarını okur; boşsa Moovit gibi özel arayüz
     * (RemoteViews) kullanan uygulamaların contentView / bigContentView metinlerini çıkarır.
     */
    private fun extractNotificationContent(sbn: StatusBarNotification): Triple<String, String, String> {
        val notification = sbn.notification
        val extras = notification.extras

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            .ifBlank { extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString().orEmpty().trim() }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val summaryText = extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString().orEmpty().trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.joinToString(" · ")
            .orEmpty()
        val ticker = notification.tickerText?.toString().orEmpty().trim()

        val body = listOf(bigText, text, textLines, subText, summaryText, ticker)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        if (title.isNotBlank() || body.isNotBlank()) {
            return Triple(title, body, "extras")
        }

        // Standart alanlar boşsa özel RemoteViews arayüzünden metinleri oku
        val rvTexts = extractRemoteViewsTexts(sbn)
        if (rvTexts.isNotEmpty()) {
            val rvTitle = rvTexts.first()
            val rvBody = rvTexts.drop(1).joinToString(" · ")
            return Triple(rvTitle, rvBody, "remoteViews")
        }

        return Triple("", "", "empty")
    }

    @Suppress("DEPRECATION")
    private fun extractRemoteViewsTexts(sbn: StatusBarNotification): List<String> {
        val notification = sbn.notification
        val viewsToInspect = listOfNotNull(
            notification.bigContentView,
            notification.contentView,
            notification.headsUpContentView
        )
        if (viewsToInspect.isEmpty()) return emptyList()

        val collected = LinkedHashSet<String>()
        runCatching {
            val pkgContext = createPackageContext(sbn.packageName, Context.CONTEXT_IGNORE_SECURITY)
            for (rv in viewsToInspect) {
                inflateAndCollect(rv, pkgContext, collected)
            }
        }
        return collected.toList()
    }

    private fun inflateAndCollect(
        remoteViews: RemoteViews,
        pkgContext: Context,
        out: MutableSet<String>
    ) {
        runCatching {
            val root = remoteViews.apply(pkgContext, FrameLayout(pkgContext))
            collectTextViews(root, out)
        }
    }

    private fun collectTextViews(view: View, out: MutableSet<String>) {
        if (view is TextView) {
            val value = view.text?.toString()?.trim().orEmpty()
            if (value.isNotBlank()) {
                out.add(value)
            }
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTextViews(view.getChildAt(i), out)
            }
        }
    }

    private fun estimateProgress(normalizedContent: String): Int {
        val stopMatch = Regex("(\\d+)\\s*(?:durak|stop)").find(normalizedContent)
        if (stopMatch != null) {
            val remainingStops = stopMatch.groupValues[1].toIntOrNull() ?: 3
            return (100 - remainingStops * 18).coerceIn(15, 92)
        }
        val minMatch = Regex("(\\d+)\\s*(?:dk|dakika|min)").find(normalizedContent)
        if (minMatch != null) {
            val mins = minMatch.groupValues[1].toIntOrNull() ?: 8
            return (100 - mins * 5).coerceIn(20, 92)
        }
        return 55
    }
}
