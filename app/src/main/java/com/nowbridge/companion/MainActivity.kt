package com.nowbridge.companion

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var diagnosticsText: TextView
    private lateinit var lastResultText: TextView
    private lateinit var logsText: TextView
    private lateinit var mediaModeSwitch: Switch

    private val configuredApps = listOf(
        "Moovit (com.tranzmate)",
        "GetirYemek (com.getir)",
        "BiTaksi (com.bitaksi.passenger)"
    )

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshDiagnostics()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        NowBarNotifier.ensureChannels(this)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F6F7F9"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 56, 48, 72)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val title = TextView(this).apply {
            text = "NowBridge · Now Bar Köprüsü"
            textSize = 22f
            setTextColor(Color.parseColor("#0F172A"))
        }

        val subtitle = TextView(this).apply {
            text = "Cihaz: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
            textSize = 13f
            setTextColor(Color.parseColor("#2563EB"))
            setPadding(0, 8, 0, 20)
        }

        diagnosticsText = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#1E293B"))
            setBackgroundColor(Color.WHITE)
            setPadding(32, 28, 32, 28)
            setLineSpacing(8f, 1f)
        }

        val notifPermBtn = Button(this).apply {
            text = "1. Bildirim İzni Ver"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        val listenerPermBtn = Button(this).apply {
            text = "2. Bildirim Erişimini Aç (NowBridge)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val promotedPermBtn = Button(this).apply {
            text = "3. Canlı Güncelleme İznini Aç (One UI 8/9)"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= 36) {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                    runCatching { startActivity(intent) }.onFailure {
                        openAppNotificationSettings()
                    }
                } else {
                    openAppNotificationSettings()
                }
            }
        }

        val devOptionsBtn = Button(this).apply {
            text = "4. Geliştirici Seçenekleri (Tüm Uygulamalar Canlı Bildirim)"
            setOnClickListener {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                }.onFailure {
                    openAppNotificationSettings()
                }
            }
        }

        mediaModeSwitch = Switch(this).apply {
            text = "Yedek Mod: MediaSession Now Bar (Geliştirici Ayarı Gerekmez)"
            isChecked = NowBarNotifier.shouldUseMediaFallback(this@MainActivity)
            setPadding(0, 24, 0, 24)
            setOnCheckedChangeListener { _, checked ->
                NowBarNotifier.setUseMediaFallback(this@MainActivity, checked)
                refreshDiagnostics()
            }
        }

        val testLiveUpdateBtn = Button(this).apply {
            text = "Test A: Android 16/17 ProgressStyle (One UI 9 Yerel)"
            setOnClickListener {
                val res = NowBarNotifier.postAndroid16LiveUpdate(
                    context = this@MainActivity,
                    notificationId = 9002,
                    title = "Moovit · 500T Canlı Yolculuk",
                    body = "Otobüs 4 dk içinde durağa geliyor. 3 durak sonra inin.",
                    shortChip = "500T · 4 dk",
                    progress = 64,
                    accentHex = "#F97316",
                    showInStatusBar = true,
                    showOnLockscreen = true
                )
                lastResultText.text = "[${res.modeLabel}]\n${res.summary}"
                refreshDiagnostics()
            }
        }

        val testMediaBtn = Button(this).apply {
            text = "Test B: MediaSession Now Bar Kartı (Yedek Mod)"
            setOnClickListener {
                val res = NowBarNotifier.postMediaSessionNowBar(
                    context = this@MainActivity,
                    notificationId = NowBarNotifier.ACTIVE_NOTIFICATION_ID,
                    title = "Moovit · 500T (4 dk)",
                    subtitle = "Otobüs yaklaşıyor · 3 durak sonra inin",
                    progress = 64,
                    accentHex = "#F97316"
                )
                lastResultText.text = "[${res.modeLabel}]\n${res.summary}"
                refreshDiagnostics()
            }
        }

        val clearBtn = Button(this).apply {
            text = "Aktif Now Bar Kartını Temizle"
            setOnClickListener {
                NowBarNotifier.clearAll(this@MainActivity)
                lastResultText.text = "Aktif kartlar temizlendi."
            }
        }

        lastResultText = TextView(this).apply {
            text = "Test sonucunu görmek için yukarıdaki düğmelerden birine dokunun."
            textSize = 13f
            setTextColor(Color.parseColor("#0F172A"))
            setBackgroundColor(Color.parseColor("#E2E8F0"))
            setPadding(28, 24, 28, 24)
            setLineSpacing(6f, 1f)
        }

        val appsHeader = TextView(this).apply {
            text = "İzlenen Uygulamalar (${configuredApps.size})"
            textSize = 15f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 32, 0, 8)
        }

        val appsList = TextView(this).apply {
            text = configuredApps.joinToString("\n") { "• $it" }
            textSize = 13f
            setTextColor(Color.parseColor("#334155"))
            setLineSpacing(6f, 1f)
        }

        val logsHeader = TextView(this).apply {
            text = "Son Yakalanan Bildirimler"
            textSize = 15f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 28, 0, 8)
        }

        logsText = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.parseColor("#475569"))
            setLineSpacing(6f, 1f)
        }

        container.addView(title)
        container.addView(subtitle)
        container.addView(diagnosticsText)
        container.addView(notifPermBtn)
        container.addView(listenerPermBtn)
        container.addView(promotedPermBtn)
        container.addView(devOptionsBtn)
        container.addView(mediaModeSwitch)
        container.addView(testLiveUpdateBtn)
        container.addView(testMediaBtn)
        container.addView(clearBtn)
        container.addView(lastResultText)
        container.addView(appsHeader)
        container.addView(appsList)
        container.addView(logsHeader)
        container.addView(logsText)

        root.addView(container)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshDiagnostics()
    }

    private fun openAppNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        startActivity(intent)
    }

    private fun refreshDiagnostics() {
        val hasNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasListenerPerm = isNotificationListenerEnabled()
        val nm = getSystemService(NotificationManager::class.java)
        val canPostPromoted = if (Build.VERSION.SDK_INT >= 36) {
            nm.canPostPromotedNotifications().toString()
        } else {
            "Desteklenmiyor (Android 16+ gerekli)"
        }

        val activeMode = if (NowBarNotifier.shouldUseMediaFallback(this)) {
            "MediaSession Now Bar (Yedek Mod)"
        } else {
            "Android 16/17 ProgressStyle Live Updates (One UI 8/9)"
        }

        diagnosticsText.text = buildString {
            appendLine("• Bildirim İzni: ${if (hasNotifPerm) "AKTİF" else "KAPALI"}")
            appendLine("• Bildirim Dinleyici: ${if (hasListenerPerm) "AKTİF" else "KAPALI"}")
            appendLine("• Canlı Güncelleme İzni (canPostPromoted): $canPostPromoted")
            appendLine("• Aktif Köprü Modu: $activeMode")
            if (Build.VERSION.SDK_INT >= 36) {
                append("• One UI 8/9: Debug APK kurduktan sonra Geliştirici Seçenekleri > 'Tüm uygulamalar için canlı bildirimler' anahtarını kapatıp tekrar açın ve Ayarlar > Now Bar > Canlı bildirimler altından NowBridge'i etkinleştirin.")
            } else {
                append("• One UI 7: Ayarlar > Kilit ekranı > Now Bar > 'Medya oynatıcı' açık olmalıdır.")
            }
        }

        val logs = NowBarNotifier.getCapturedLogs(this)
        logsText.text = if (logs.isBlank()) {
            "Henüz izlenen uygulamalardan bildirim yakalanmadı."
        } else {
            logs
        }
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val cn = ComponentName(this, NowBarBridgeService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat?.contains(cn.flattenToString()) == true
    }
}
