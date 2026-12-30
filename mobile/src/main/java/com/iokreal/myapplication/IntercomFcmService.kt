package com.iokreal.myapplication

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

class IntercomFcmService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "IntercomFcmService"
        const val CHANNEL_ID = "intercom_incoming_calls"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_DEVICE_ID = "extra_device_id"
        const val EXTRA_CAMERA_ID = "extra_camera_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SIP_TOKEN = "extra_sip_token"
        const val EXTRA_SIP_DOMAIN = "extra_sip_domain"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "onNewToken received")
        PushTokenManager.sendTokenToServer(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        AppPreferences.init(applicationContext)

        val data = message.data
        Log.d(TAG, "onMessageReceived: $data")

        if (data["push_type"] != "sip-call") {
            return
        }

        val sipToken = data["sip_token"].orEmpty()
        val deviceId = data["device_id"].orEmpty().ifBlank { AppPreferences.idDoor }
        val cameraId = data["camera_id"].orEmpty().ifBlank { AppPreferences.idCam }
        val title = data["title"] ?: data["name_by_company"] ?: "Домофон"
        val requestId = data["request_id"] ?: UUID.randomUUID().toString()

        val sipDomain = if (sipToken.isNotBlank() && AppPreferences.key.length >= 10) {
            fetchSipDomain(sipToken, requestId, AppPreferences.key)
        } else {
            ""
        }

        showIncomingCallNotification(
            title = title,
            deviceId = deviceId,
            cameraId = cameraId,
            sipToken = sipToken,
            sipDomain = sipDomain
        )
    }

    private fun fetchSipDomain(sipToken: String, requestId: String, authKey: String): String {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("https://household.key.rt.ru/api/v2/app/sip-session/$sipToken").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("Authorization", authKey)
                setRequestProperty("request_id", requestId)
            }
            val code = connection.responseCode
            Log.d(TAG, "SIP session response code: $code")
            if (code == 200) {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(body)
                root.optJSONObject("sip_session")
                    ?.optJSONObject("sip_credential")
                    ?.optString("domain")
                    .orEmpty()
            } else {
                ""
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to fetch SIP session", e)
            ""
        } finally {
            connection?.disconnect()
        }
    }

    private fun showIncomingCallNotification(
        title: String,
        deviceId: String,
        cameraId: String,
        sipToken: String,
        sipDomain: String
    ) {
        createCallNotificationChannel()

        val fullScreenIntent = Intent(this, IncomingCallActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_DEVICE_ID, deviceId)
            putExtra(EXTRA_CAMERA_ID, cameraId)
            putExtra(EXTRA_SIP_TOKEN, sipToken)
            putExtra(EXTRA_SIP_DOMAIN, sipDomain)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            0,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, DoorActionReceiver::class.java).apply {
            action = DoorActionReceiver.ACTION_OPEN_DOOR
            putExtra(EXTRA_DEVICE_ID, deviceId)
        }
        val openPendingIntent = PendingIntent.getBroadcast(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val rejectIntent = Intent(this, DoorActionReceiver::class.java).apply {
            action = DoorActionReceiver.ACTION_DISMISS_CALL
        }
        val rejectPendingIntent = PendingIntent.getBroadcast(
            this,
            2,
            rejectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Входящий звонок с домофона")
            .setContentText(title)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setAutoCancel(true)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .addAction(0, "Открыть дверь", openPendingIntent)
            .addAction(0, "Отклонить", rejectPendingIntent)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, builder.build())
        } else {
            Log.w(TAG, "POST_NOTIFICATIONS permission not granted; launching activity directly")
            startActivity(fullScreenIntent)
        }
    }

    private fun createCallNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return

            val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val channel = NotificationChannel(
                CHANNEL_ID,
                "Входящие звонки домофона",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Уведомления о входящих звонках с домофона"
                enableVibration(true)
                setSound(ringtoneUri, audioAttributes)
            }
            manager.createNotificationChannel(channel)
        }
    }
}
