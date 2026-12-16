package com.nowbridge.companion

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var listenerStatusText: TextView
    private lateinit var notificationStatusText: TextView

    private val configuredApps = listOf(
        "Moovit (com.tranzmate)",
        "GetirYemek (com.getir)",
        "BiTaksi (com.bitaksi.passenger)"
    )

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureNotificationChannel()

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F6F7F9"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 64)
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
            text = "Moovit ve desteklenmeyen uygulamaların bildirimlerini Samsung One UI Now Bar canlı bildirimlerine aktarır."
            textSize = 14f
            setTextColor(Color.parseColor("#475569"))
            setPadding(0, 16, 0, 32)
        }

        notificationStatusText = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 8, 0, 12)
        }

        val notifPermBtn = Button(this).apply {
            text = "1. Bildirim İzni Ver"
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }

        listenerStatusText = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 28, 0, 12)
        }

        val listenerPermBtn = Button(this).apply {
            text = "2. Bildirim Erişimini Aç (NowBridge)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }

        val testBtn = Button(this).apply {
            text = "3. Now Bar Test Bildirimi Gönder"
            setOnClickListener { sendTestNowBarCard() }
        }

        val appsHeader = TextView(this).apply {
            text = "İzlenen Uygulamalar (${configuredApps.size})"
            textSize = 16f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(0, 40, 0, 12)
        }

        val appsList = TextView(this).apply {
            text = configuredApps.joinToString("\n") { "• $it" }
            textSize = 13f
            setTextColor(Color.parseColor("#334155"))
            setLineSpacing(8f, 1f)
        }

        container.addView(title)
        container.addView(subtitle)
        container.addView(notificationStatusText)
        container.addView(notifPermBtn)
        container.addView(listenerStatusText)
        container.addView(listenerPermBtn)
        container.addView(testBtn)
        container.addView(appsHeader)
        container.addView(appsList)

        root.addView(container)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    private fun refreshPermissionStatus() {
        val hasNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val hasListenerPerm = isNotificationListenerEnabled()

        notificationStatusText.text =
            if (hasNotifPerm) "Bildirim İzni: Aktif" else "Bildirim İzni: Gerekli"
        listenerStatusText.text =
            if (hasListenerPerm) "Bildirim Dinleyici Servisi: Aktif" else "Bildirim Dinleyici Servisi: Kapalı"
    }

    private fun isNotificationListenerEnabled(): Boolean {
        val cn = ComponentName(this, NowBarBridgeService::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat?.contains(cn.flattenToString()) == true
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            NowBarBridgeService.CHANNEL_ID,
            "NowBridge Canlı Bildirimler",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Moovit ve köprü uygulamaları için Now Bar canlı kart kanalı"
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(channel)
    }

    private fun sendTestNowBarCard() {
        val liveExtras = Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
            putString("android.shortCriticalText", "500T · 4 dk")
        }

        val notification = NotificationCompat.Builder(this, NowBarBridgeService.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle("Moovit · 500T Canlı Yolculuk")
            .setContentText("Otobüs 4 dk içinde durağa geliyor. 3 durak sonra inin.")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, 64, false)
            .setColor(Color.parseColor("#F97316"))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addExtras(liveExtras)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(9001, notification)
    }
}
