package com.iokreal.myapplication

import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

class IncomingCallActivity : AppCompatActivity() {

    private var ringtone: Ringtone? = null
    private var player: ExoPlayer? = null
    private var deviceId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppPreferences.init(this)
        setContentView(R.layout.activity_incoming_call)

        NotificationManagerCompat.from(this).cancel(IntercomFcmService.NOTIFICATION_ID)

        val title = intent.getStringExtra(IntercomFcmService.EXTRA_TITLE) ?: "Домофон"
        deviceId = intent.getStringExtra(IntercomFcmService.EXTRA_DEVICE_ID)
            ?.takeIf { it.isNotBlank() }
            ?: AppPreferences.idDoor
        val cameraId = intent.getStringExtra(IntercomFcmService.EXTRA_CAMERA_ID)
            ?.takeIf { it.isNotBlank() }
            ?: AppPreferences.idCam

        findViewById<TextView>(R.id.incomingCallTitle).text = title

        startRingtone()
        setupCameraPreview(cameraId)

        findViewById<Button>(R.id.incomingCallOpenButton).setOnClickListener {
            openDoorAndClose()
        }
        findViewById<Button>(R.id.incomingCallDismissButton).setOnClickListener {
            finish()
        }
    }

    private fun startRingtone() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(applicationContext, uri)?.apply {
                play()
            }
        } catch (_: Exception) {
        }
    }

    private fun setupCameraPreview(cameraId: String) {
        val cam = MainActivity.cams.firstOrNull { it.id == cameraId }
            ?: MainActivity.cams.firstOrNull()
            ?: return
        val playerView = findViewById<PlayerView>(R.id.incomingCallPlayerView)
        val url = "https://live-vdk4.camera.rt.ru/stream/${cam.id}/live.mp4?mp4-fragment-length=0.5&mp4-use-speed=0&mp4-afiller=1&token=${cam.token}"
        playerView.visibility = View.VISIBLE
        player = ExoPlayer.Builder(this).build().apply {
            playerView.player = this
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
            volume = 0f
        }
    }

    private fun openDoorAndClose() {
        Thread {
            val (ok, status) = PushTokenManager.openDoor(deviceId, AppPreferences.key)
            runOnUiThread {
                Toast.makeText(this, status, Toast.LENGTH_SHORT).show()
                if (ok) {
                    finish()
                }
            }
        }.start()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            ringtone?.stop()
        } catch (_: Exception) {
        }
        player?.release()
        player = null
    }
}
