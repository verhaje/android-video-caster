package com.example.castplayer

import android.content.Intent
import android.os.Bundle
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaTrack
import java.io.File

class CastControlActivity : AppCompatActivity() {
    private lateinit var volumeSlider: Slider
    private lateinit var positionSlider: Slider
    private lateinit var startStopButton: MaterialButton
    private lateinit var backButton: MaterialButton
    private lateinit var statusText: TextView

    private var isCasting: Boolean = false
    private var castContext: CastContext? = null
    private var remoteMediaClient: RemoteMediaClient? = null
    private var mediaDuration: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_cast_control)

        volumeSlider = findViewById(R.id.volumeSlider)
        positionSlider = findViewById(R.id.positionSlider)
        startStopButton = findViewById(R.id.startStopButton)
        backButton = findViewById(R.id.backButton)
        statusText = findViewById(R.id.statusText)

        backButton.setOnClickListener {
            stopCasting()
            finish()
        }

        startStopButton.setOnClickListener {
            if (isCasting) {
                stopCasting()
            } else {
                startCasting()
            }
        }

        volumeSlider.addOnChangeListener { _, value, _ ->
            setVolume(value)
        }

        positionSlider.addOnChangeListener { _, value, _ ->
            seekToPosition(value)
        }

        castContext = CastContext.getSharedInstance(this.applicationContext)
        val session: CastSession? = castContext?.sessionManager?.currentCastSession
        remoteMediaClient = session?.remoteMediaClient

        // Get video/subtitle info from intent
        val videoFilePath = intent.getStringExtra("videoFilePath")
        val subtitleFilePath = intent.getStringExtra("subtitleFilePath")
        val subtitleLanguage = intent.getStringExtra("subtitleLanguage")
        val localIpAddress = Utils.getLocalIpAddress() ?: "127.0.0.1"
        val videoUrl = "http://$localIpAddress:8080/video"
        val subtitleUrl = if (subtitleFilePath != null) "http://$localIpAddress:8080/subtitle" else null

        // Automatically start casting when activity opens
        if (videoFilePath != null) {
            val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
                putString(MediaMetadata.KEY_TITLE, File(videoFilePath).nameWithoutExtension)
            }
            val mediaInfoBuilder = MediaInfo.Builder(videoUrl)
                .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                .setMetadata(metadata)
                .setContentType("video/mp4")
            if (subtitleUrl != null && subtitleLanguage != null) {
                val subtitleTrack = MediaTrack.Builder(1, MediaTrack.TYPE_TEXT)
                    .setName(subtitleLanguage)
                    .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                    .setContentId(subtitleUrl)
                    .setContentType("text/vtt")
                    .setLanguage(subtitleLanguage)
                    .build()
                mediaInfoBuilder.setMediaTracks(listOf(subtitleTrack))
            }
            val mediaInfo = mediaInfoBuilder.build()
            val loadRequestBuilder = MediaLoadRequestData.Builder()
                .setMediaInfo(mediaInfo)
            if (subtitleUrl != null) {
                loadRequestBuilder.setActiveTrackIds(longArrayOf(1))
            }
            val loadRequest = loadRequestBuilder.build()
            remoteMediaClient?.load(loadRequest)
            statusText.text = "Streaming to Chromecast..."
        }

        // Listen for media status updates to update position slider
        remoteMediaClient?.addListener(object : RemoteMediaClient.Listener {
            override fun onStatusUpdated() {
                val info = remoteMediaClient?.mediaInfo
                mediaDuration = info?.streamDuration ?: 0L
                val pos = remoteMediaClient?.approximateStreamPosition ?: 0L
                val duration = if (mediaDuration > 0) mediaDuration.toDouble() else 1.0
                positionSlider.valueTo = duration.toFloat()
                positionSlider.value = pos.toDouble().coerceIn(0.0, duration).toFloat()
                updateCastingButton()

                val idleReason = remoteMediaClient?.idleReason
                if (idleReason == com.google.android.gms.cast.MediaStatus.IDLE_REASON_ERROR) {
                    android.util.Log.e("CastControlActivity", "Chromecast media error: $idleReason")
                    statusText.text = "Chromecast error: $idleReason"
                }
            }
            // Other listener methods can be left empty
            override fun onMetadataUpdated() {}
            override fun onQueueStatusUpdated() {}
            override fun onPreloadStatusUpdated() {}
            override fun onSendingRemoteMediaRequest() {}
            override fun onAdBreakStatusUpdated() {}
        })

        // After casting logic
        updateCastingButton()
    }

    override fun onResume() {
        super.onResume()
        updateCastingButton()
    }

    private fun updateCastingButton() {
        if (remoteMediaClient?.isPlaying == true) {
            isCasting = true
            startStopButton.text = "Stop"
        } else {
            isCasting = false
            startStopButton.text = "Start"
        }
    }

    private fun startCasting() {
        isCasting = true
        statusText.text = "Casting started"
        startStopButton.text = "Stop"
        // Resume playback
        remoteMediaClient?.play()
    }

    private fun stopCasting() {
        isCasting = false
        statusText.text = "Casting stopped"
        startStopButton.text = "Start"
        // Pause playback
        remoteMediaClient?.pause()
    }

    private fun setVolume(value: Float) {
        // Set Chromecast volume (0.0 - 1.0)
        val session = castContext?.sessionManager?.currentCastSession
        session?.setVolume((value / 100f).toDouble())
    }

    private fun seekToPosition(value: Float) {
        val seekOptions = MediaSeekOptions.Builder()
            .setPosition(value.toLong())
            .build()
        remoteMediaClient?.seek(seekOptions)
    }
}
