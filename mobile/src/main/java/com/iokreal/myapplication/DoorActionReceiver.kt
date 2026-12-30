package com.iokreal.myapplication

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

class DoorActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_OPEN_DOOR = "com.iokreal.myapplication.ACTION_OPEN_DOOR"
        const val ACTION_DISMISS_CALL = "com.iokreal.myapplication.ACTION_DISMISS_CALL"
    }

    override fun onReceive(context: Context, intent: Intent) {
        NotificationManagerCompat.from(context).cancel(IntercomFcmService.NOTIFICATION_ID)

        if (intent.action != ACTION_OPEN_DOOR) {
            return
        }

        AppPreferences.init(context)
        val deviceId = intent.getStringExtra(IntercomFcmService.EXTRA_DEVICE_ID)
            ?.takeIf { it.isNotBlank() }
            ?: AppPreferences.idDoor
        val authKey = AppPreferences.key
        val pendingResult = goAsync()

        Thread {
            val (_, message) = PushTokenManager.openDoor(deviceId, authKey)
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
            }
            pendingResult.finish()
        }.start()
    }
}
