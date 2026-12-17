package com.nowbridge.companion

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
    private val activeBridgedKeys = ConcurrentHashMap<String, String>()
    private val appIconCache = ConcurrentHashMap<String, Bitmap>()

    // Düğme veya gereksiz aksiyon etiketlerini temizlemek için kara liste
    private val ignoredActionLabels = setOf(
        "end trip", "stop trip", "end", "stop", "cancel", "dismiss", "close", "exit",
        "yolculuğu bitir", "yolculuğu sonlandır", "bitir", "sonlandır", "iptal", "kapat", "durdur"
    )

    private val watchedPackages: Map<String, BridgeRuleConfig> = mapOf(
        "com.tranzmate" to BridgeRuleConfig(
            appName = "Moovit",
            keywords = listOf(
                "durak", "dk", "dakika", "otobüs", "metro", "metrobüs",
                "tramvay", "marmaray", "vapur", "inin", "binin",
                "yürüyün", "yaklaşıyor", "varış", "hat", "min", "stop", "walk", "bus", "ride"
            ),
            extractRegex = "(?<eta>\\d+\\s*(?:dk|dakika|mins?|min))|(?<stops>\\d+\\s*(?:durak|stops?))|(?<dist>\\d+(?:[.,]\\d+)?\\s*(?:km|m)\\b)|(?<clock>\\b\\d{1,2}:\\d{2}\\b)",
            accentHex = "#F97316",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.getir" to BridgeRuleConfig(
            appName = "GetirYemek",
            keywords = listOf("kurye", "yolda", "hazırlanıyor", "dakika", "dk", "teslim", "min"),
            extractRegex = "(?<eta>\\d+[-–]?\\d*\\s*(?:dk|dakika|min))",
            accentHex = "#5D3EBC",
            showInStatusBar = true,
            showOnLockscreen = true
        ),
        "com.bitaksi.passenger" to BridgeRuleConfig(
            appName = "BiTaksi",
            keywords = listOf("sürücü", "yaklaşıyor", "plaka", "dakika", "dk", "geldi", "min"),
            extractRegex = "(?<eta>\\d+\\s*(?:dk|dakika|min))|(?<plate>\\d{2}\\s?[A-Z]{1,3}\\s?\\d{2,4})",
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
            "[$timeStr] ${config.appName} [$sourceTag]: $title | $body"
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
        val displayTitle = title.ifBlank {
            if (extractedMetric != null) "${config.appName} · $extractedMetric" else config.appName
        }
        val displaySubtitle = body.ifBlank { extractedMetric ?: "Canlı takip aktif" }
        val appLogo = loadAppIconBitmap(sbn.packageName)

        activeBridgedKeys[sbn.packageName] = sbn.key

        if (NowBarNotifier.shouldUseMediaFallback(this)) {
            NowBarNotifier.postMediaSessionNowBar(
                context = this,
                notificationId = NowBarNotifier.ACTIVE_NOTIFICATION_ID,
                title = displayTitle,
                subtitle = displaySubtitle,
                progress = estimatedProgress,
                accentHex = config.accentHex,
                contentIntent = sbn.notification.contentIntent,
                largeIcon = appLogo
            )
        } else {
            NowBarNotifier.postAndroid16LiveUpdate(
                context = this,
                notificationId = sbn.packageName.hashCode(),
                title = displayTitle,
                body = displaySubtitle,
                shortChip = shortChip,
                progress = estimatedProgress,
                accentHex = config.accentHex,
                showInStatusBar = config.showInStatusBar,
                showOnLockscreen = config.showOnLockscreen,
                contentIntent = sbn.notification.contentIntent,
                largeIcon = appLogo
            )
        }
    }

    /**
     * Hem standart extras hem de RemoteViews (bigContentView + contentView) metinlerini birleştirir;
     * düğme yazılarını ("END TRIP" vb.) ve tek başına duran nokta/ayırıcıları temizler.
     */
    private fun extractNotificationContent(sbn: StatusBarNotification): Triple<String, String, String> {
        val notification = sbn.notification
        val extras = notification.extras
        val parts = LinkedHashSet<String>()

        fun addIfUseful(raw: CharSequence?) {
            val cleaned = cleanPiece(raw?.toString().orEmpty())
            if (isUsefulText(cleaned)) {
                parts.add(cleaned)
            }
        }

        addIfUseful(extras.getCharSequence(Notification.EXTRA_TITLE))
        addIfUseful(extras.getCharSequence(Notification.EXTRA_TITLE_BIG))
        addIfUseful(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        addIfUseful(extras.getCharSequence(Notification.EXTRA_TEXT))
        addIfUseful(extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
        addIfUseful(extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT))
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { addIfUseful(it) }
        addIfUseful(notification.tickerText)

        val extrasCount = parts.size

        // Özel arayüzdeki (bigContentView / contentView) ek bilgileri (ETA, hat, süre vb.) de topla
        val rvTexts = extractRemoteViewsTexts(sbn)
        rvTexts.forEach { addIfUseful(it) }

        if (parts.isEmpty()) {
            return Triple("", "", "empty")
        }

        val list = parts.toList()
        val title = list.first()
        val body = list.drop(1).joinToString(" · ")
        val sourceTag = when {
            extrasCount > 0 && rvTexts.isNotEmpty() -> "extras+rv"
            rvTexts.isNotEmpty() -> "remoteViews"
            else -> "extras"
        }
        return Triple(title, body, sourceTag)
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
        // Gizli görünümleri ve aksiyon düğmelerini ("END TRIP" vb.) atla
        if (view.visibility != View.VISIBLE) return
        if (view is Button) return

        if (view is TextView) {
            val cleaned = cleanPiece(view.text?.toString().orEmpty())
            if (isUsefulText(cleaned)) {
                out.add(cleaned)
            }
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTextViews(view.getChildAt(i), out)
            }
        }
    }

    private fun cleanPiece(raw: String): String {
        return raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('·', '•', '|', '-', '–', '—')
            .trim()
    }

    private fun isUsefulText(text: String): Boolean {
        if (text.isBlank()) return false
        // İçinde en az bir harf veya rakam olmalı (tek başına "·" veya "..." elenir)
        if (text.none { it.isLetterOrDigit() }) return false
        val lower = text.lowercase(trLocale)
        if (lower in ignoredActionLabels) return false
        return true
    }

    private fun loadAppIconBitmap(targetPackage: String): Bitmap? {
        appIconCache[targetPackage]?.let { return it }
        return runCatching {
            val drawable = packageManager.getApplicationIcon(targetPackage)
            drawableToBitmap(drawable, 128).also { bmp ->
                appIconCache[targetPackage] = bmp
            }
        }.getOrNull()
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val copy = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        copy.setBounds(0, 0, canvas.width, canvas.height)
        copy.draw(canvas)
        return bitmap
    }

    private fun estimateProgress(normalizedContent: String): Int {
        val stopMatch = Regex("(\\d+)\\s*(?:durak|stops?)").find(normalizedContent)
        if (stopMatch != null) {
            val remainingStops = stopMatch.groupValues[1].toIntOrNull() ?: 3
            return (100 - remainingStops * 18).coerceIn(15, 92)
        }
        val minMatch = Regex("(\\d+)\\s*(?:dk|dakika|mins?|min)").find(normalizedContent)
        if (minMatch != null) {
            val mins = minMatch.groupValues[1].toIntOrNull() ?: 8
            return (100 - mins * 5).coerceIn(20, 92)
        }
        val meterMatch = Regex("(\\d+)\\s*m\\b").find(normalizedContent)
        if (meterMatch != null) {
            val meters = meterMatch.groupValues[1].toIntOrNull() ?: 500
            return (100 - (meters / 15)).coerceIn(15, 92)
        }
        return 55
    }
}
