package com.example.capsuleapp.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.capsuleapp.MainActivity
import com.example.capsuleapp.data.ChatRepository
import kotlinx.coroutines.*
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ChatPollingService : Service() {

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)

    private val repo = ChatRepository()

    private var lastCheckedTime = nowString()
    private var lastNotifiedCallKey: String? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(1, buildForegroundNotification())
        startPolling()
        return START_STICKY
    }

    private fun startPolling() {
        serviceScope.launch {
            while (isActive) {
                try {
                    val (hasNew, msgData) = repo.checkNewMessages(lastCheckedTime)

                    if (hasNew && msgData != null) {
                        val parts = msgData.split("|")
                        val roomName = parts.getOrNull(0) ?: ""
                        val type = parts.getOrNull(1) ?: ""

                        if (type == "CALL") {
                            val rowIndex = parts.getOrNull(2)?.toIntOrNull() ?: -1
                            val reqTime = parts.getOrNull(3) ?: ""
                            val callKey = "$roomName|$rowIndex|$reqTime"

                            // 같은 콜 중복 알림 방지
                            if (callKey != lastNotifiedCallKey) {
                                sendIncomingCallNotification(roomName, rowIndex)
                                lastNotifiedCallKey = callKey
                            }

                        } else if (type == "MSG") {
                            val message = parts.getOrNull(2) ?: ""
                            val msgTime = parts.getOrNull(3) ?: nowString()
                            sendAlertNotification(message)
                            lastCheckedTime = msgTime
                        }
                    }

                    // ✅ 관리자 폴링 10초
                    delay(10_000L)

                } catch (e: Exception) {
                    // 429 방어
                    if (e.message?.contains("429") == true) delay(60_000L)
                    else delay(10_000L)
                }
            }
        }
    }

    private fun sendIncomingCallNotification(roomName: String, rowIndex: Int) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("route", "call_accept")
            putExtra("roomName", roomName)
            putExtra("rowIndex", rowIndex)
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            999,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val noti = NotificationCompat.Builder(this, "CALL_CHANNEL")
            .setContentTitle("📞 전화 요청")
            .setContentText("$roomName 님이 통화를 요청했습니다.")
            .setSmallIcon(android.R.drawable.stat_sys_phone_call)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setSound(soundUri)
            .setVibrate(longArrayOf(0, 1000, 1000, 1000, 1000))
            .setFullScreenIntent(pendingIntent, true)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(9999, noti)
    }

    private fun sendAlertNotification(content: String) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("route", "chatList")
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val noti = NotificationCompat.Builder(this, "CHAT_CHANNEL")
            .setContentTitle("💬 새 메시지")
            .setContentText(content)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(System.currentTimeMillis().toInt(), noti)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)

            val chatChannel = NotificationChannel(
                "CHAT_CHANNEL",
                "채팅 알림",
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(chatChannel)

            val callChannel = NotificationChannel(
                "CALL_CHANNEL",
                "전화 알림",
                NotificationManager.IMPORTANCE_MAX
            ).apply {
                description = "전화 수신 알림"
                enableVibration(true)
                val att = AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .build()
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), att)
            }
            manager.createNotificationChannel(callChannel)
        }
    }

    private fun buildForegroundNotification() =
        NotificationCompat.Builder(this, "CHAT_CHANNEL")
            .setContentTitle("관리자 모드")
            .setContentText("대기 중...")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }

    companion object {
        fun nowString(): String =
            LocalDateTime.now(ZoneId.of("Asia/Seoul"))
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
    }
}
