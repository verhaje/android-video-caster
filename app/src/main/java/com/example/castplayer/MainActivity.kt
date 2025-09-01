package com.example.castplayer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaTrack
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.material.button.MaterialButton
import com.google.android.material.textview.MaterialTextView
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var castContext: CastContext
    private lateinit var selectFileButton: MaterialButton
    private lateinit var statusText: MaterialTextView
    private lateinit var subtitleButton: MaterialButton
    private lateinit var castButton: MediaRouteButton
    private lateinit var streamButton: MaterialButton
    private lateinit var selectChromecastButton: MaterialButton
    
    private var selectedVideoUri: Uri? = null
    private var selectedVideoFile: File? = null
    private var availableSubtitles: List<SubtitleExtractor.SubtitleInfo> = emptyList()
    private var selectedSubtitleIndex: Int = -1
    private var extractedSubtitleFile: File? = null
    private var httpServer: LocalHttpServer? = null

    // File picker launcher
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { handleSelectedFile(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize Cast context
        castContext = CastContext.getSharedInstance(this.applicationContext)

        // Initialize UI components
        initializeViews()
        setupClickListeners()
    }

    private fun initializeViews() {
        selectFileButton = findViewById(R.id.selectFileButton)
        statusText = findViewById(R.id.statusText)
        subtitleButton = findViewById(R.id.subtitleButton)
        castButton = findViewById(R.id.castButton)
        streamButton = findViewById(R.id.streamButton)
        selectChromecastButton = findViewById(R.id.selectChromecastButton)

        // Setup Cast button
        CastButtonFactory.setUpMediaRouteButton(applicationContext, castButton)

        // Initial UI state
        updateUIState()
    }

    private fun setupClickListeners() {
        selectFileButton.setOnClickListener {
            filePickerLauncher.launch("video/*")
        }

        subtitleButton.setOnClickListener {
            showSubtitleSelectionDialog()
        }

        streamButton.setOnClickListener {
            startStreaming()
        }

        selectChromecastButton.setOnClickListener {
            // Show the Cast dialog
            castButton.performClick()
        }
    }

    private fun handleSelectedFile(uri: Uri) {
        selectedVideoUri = uri
        
        // Convert URI to File for MediaExtractor
        val filePath = FileUtils.getPath(this, uri)
        if (filePath != null) {
            selectedVideoFile = File(filePath)
            statusText.text = "Video selected: ${selectedVideoFile?.name}"
            
            // Extract available subtitles
            extractSubtitles()
        } else {
            Toast.makeText(this, "Failed to access selected file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractSubtitles() {
        selectedVideoUri?.let { videoUri ->
            availableSubtitles = SubtitleExtractor.listSubtitles(this, videoUri)
            if (availableSubtitles.isNotEmpty()) {
                statusText.text = "${statusText.text}\nFound ${availableSubtitles.size} subtitle track(s)"
                selectedSubtitleIndex = 0 // Default to first subtitle

                // Auto-extract first subtitle
                extractedSubtitleFile = SubtitleExtractor.extractSubtitleToVtt(
                    this, videoUri, availableSubtitles[selectedSubtitleIndex]
                )

                if (extractedSubtitleFile != null) {
                    statusText.text = "${statusText.text}\nSubtitle extracted: ${availableSubtitles[selectedSubtitleIndex].language ?: "Unknown"}"
                }
            } else {
                statusText.text = "${statusText.text}\nNo subtitles found"
            }
            updateUIState()
        }
    }

    private fun showSubtitleSelectionDialog() {
        if (availableSubtitles.isEmpty()) {
            Toast.makeText(this, "No subtitles available", Toast.LENGTH_SHORT).show()
            return
        }

        val subtitleNames = availableSubtitles.map { subtitle ->
            "${subtitle.language ?: "Unknown"} (${subtitle.mimeType})"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Select Subtitle")
            .setSingleChoiceItems(subtitleNames, selectedSubtitleIndex) { dialog, which ->
                selectedSubtitleIndex = which

                // Extract selected subtitle
                selectedVideoUri?.let { videoUri ->
                    extractedSubtitleFile = SubtitleExtractor.extractSubtitleToVtt(
                        this, videoUri, availableSubtitles[selectedSubtitleIndex]
                    )

                    if (extractedSubtitleFile != null) {
                        statusText.text = "Subtitle selected: ${availableSubtitles[selectedSubtitleIndex].language ?: "Unknown"}"
                        updateUIState()
                    }
                }

                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun isChromecastCompatible(videoFile: File): Boolean {
        val supportedVideoCodecs = setOf("h264", "vp8", "vp9")
        val supportedAudioCodecs = setOf("aac", "mp3", "vorbis", "opus")
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(videoFile.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    val codec = mime.removePrefix("video/").lowercase()
                    if (codec !in supportedVideoCodecs) return false
                }
                if (mime.startsWith("audio/")) {
                    val codec = mime.removePrefix("audio/").lowercase()
                    if (codec !in supportedAudioCodecs) return false
                }
            }
        } catch (e: Exception) {
            return true // If we can't detect, assume compatible
        } finally {
            extractor.release()
        }
        return true
    }

    private fun startStreaming() {
        val server = LocalHttpServerService.server
        if (server == null) {
            Toast.makeText(this, "HTTP Server not running!", Toast.LENGTH_SHORT).show()
            return
        }

        // Set video and subtitle files on the server
        server.setVideoFile(selectedVideoFile!!)
        if (extractedSubtitleFile != null) {
            server.setSubtitleFile(extractedSubtitleFile!!)
        }

        // Pass video and subtitle info to CastControlActivity
        val intent = Intent(this, CastControlActivity::class.java).apply {
            putExtra("videoFilePath", selectedVideoFile?.absolutePath)
            if (extractedSubtitleFile != null) {
                putExtra("subtitleFilePath", extractedSubtitleFile?.absolutePath)
                putExtra("subtitleLanguage", availableSubtitles[selectedSubtitleIndex].language)
            }
        }
        startActivity(intent)
    }


    private fun castToDevice(videoFile: File, subtitleFile: File?) {
        val session = castContext.sessionManager.currentCastSession
        if (session == null) {
            Toast.makeText(this, "No Chromecast device connected", Toast.LENGTH_SHORT).show()
            return
        }

        val localIpAddress = Utils.getLocalIpAddress() ?: "127.0.0.1"
        val videoUrl = "http://$localIpAddress:8080/video"
        val subtitleUrl = if (subtitleFile != null) "http://$localIpAddress:8080/subtitle" else null

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, videoFile.nameWithoutExtension)
        }

        val mediaInfoBuilder = MediaInfo.Builder(videoUrl)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .setContentType("video/mp4")

        // Only add subtitle track if available
        if (subtitleUrl != null && selectedSubtitleIndex >= 0) {
            val subtitleTrack = MediaTrack.Builder(1, MediaTrack.TYPE_TEXT)
                .setName(availableSubtitles[selectedSubtitleIndex].language ?: "Subtitle")
                .setSubtype(MediaTrack.SUBTYPE_SUBTITLES)
                .setContentId(subtitleUrl)
                .setContentType("text/vtt")
                .setLanguage(availableSubtitles[selectedSubtitleIndex].language ?: "en")
                .build()

            mediaInfoBuilder.setMediaTracks(listOf(subtitleTrack))
        }

        val mediaInfo = mediaInfoBuilder.build()

        val loadRequestBuilder = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)

        // Only set active track if subtitle is present
        if (subtitleUrl != null) {
            loadRequestBuilder.setActiveTrackIds(longArrayOf(1))
        }

        val loadRequest = loadRequestBuilder.build()

        session.remoteMediaClient?.load(loadRequest)

        statusText.text = "Streaming to Chromecast..."
        Toast.makeText(this, "Started streaming to Chromecast", Toast.LENGTH_SHORT).show()
    }

    private fun updateUIState() {
        val hasVideo = selectedVideoFile != null
        val hasSubtitles = availableSubtitles.isNotEmpty()
        val hasConnection = castContext.sessionManager.currentCastSession != null

        subtitleButton.isEnabled = hasVideo && hasSubtitles
        streamButton.isEnabled = hasVideo && hasConnection

        subtitleButton.text = if (hasSubtitles) {
            "Select Subtitle (${availableSubtitles.size} available)"
        } else {
            "No Subtitles"
        }
    }

    override fun onDestroy() {
        // Stop the HTTP server foreground service
        LocalHttpServerService.stop(this)
        super.onDestroy()
    }
}
