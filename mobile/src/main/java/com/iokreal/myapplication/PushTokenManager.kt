package com.iokreal.myapplication

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object PushTokenManager {
    private const val TAG = "PushTokenManager"
    private const val PUSH_TOKENS_URL = "https://household.key.rt.ru/api/v3/app/sessions/current/push_tokens"

    fun registerTokenIfAuthorized(context: Context) {
        AppPreferences.init(context)
        if (AppPreferences.key.length < 10) {
            Log.d(TAG, "Skip push token registration: user is not authorized")
            return
        }

        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    Log.d(TAG, "FCM token obtained (len=${token.length})")
                    sendTokenToServer(context, token)
                }
            }
            .addOnFailureListener { error ->
                Log.e(TAG, "Failed to obtain FCM token (check microG/GMS)", error)
            }
    }

    fun sendTokenToServer(context: Context, token: String) {
        AppPreferences.init(context)
        val authKey = AppPreferences.key
        if (authKey.length < 10) {
            Log.d(TAG, "Skip sending push token: missing auth key")
            return
        }

        Thread {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(PUSH_TOKENS_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 5000
                    readTimeout = 5000
                    doOutput = true
                    setRequestProperty("Authorization", authKey)
                    setRequestProperty("Content-Type", "application/json")
                }

                val body = JSONObject().apply {
                    put("token", token)
                    put("messaging_system_type", "FCM")
                    put("os", "android")
                    put("app_version", "2.44")
                }.toString()

                connection.outputStream.bufferedWriter().use { it.write(body) }
                val code = connection.responseCode
                Log.d(TAG, "Push token registration response code: $code")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to send push token to server", e)
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun openDoor(deviceId: String, authKey: String): Pair<Boolean, String> {
        if (deviceId.isBlank()) {
            return false to "ID двери не задан"
        }
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("https://household.key.rt.ru/api/v2/app/devices/$deviceId/open").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4000
                readTimeout = 4000
                setRequestProperty("Authorization", authKey)
            }
            val code = connection.responseCode
            when (code) {
                200 -> true to "Открыто"
                401 -> {
                    AppPreferences.key = ""
                    false to "Ключ устарел, требуется повторный вход"
                }
                else -> false to "Ошибка: $code"
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open door", e)
            false to "Ошибка сети"
        } finally {
            connection?.disconnect()
        }
    }
}
