package com.example.castplayer

import android.content.Context
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

class LocalHttpServer(port: Int, private val context: Context) : NanoHTTPD(port) {
    
    private var videoFile: File? = null
    private var subtitleFile: File? = null
    private var restartAttempts = 0
    private val maxRestartAttempts = 5
    private val restartDelayMs = 2000L

    fun setVideoFile(file: File) {
        videoFile = file
        Log.d("LocalHttpServer", "Video file set: ${file.absolutePath}")
    }

    fun setSubtitleFile(file: File) {
        subtitleFile = file
        Log.d("LocalHttpServer", "Subtitle file set: ${file.absolutePath}")
    }
    
    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri
        Log.d("LocalHttpServer", "Serving request: $uri")

        return try {
            when (uri) {
                "/video" -> {
                    val file = videoFile
                    if (file != null && file.exists()) {
                        val mimeType = getMimeType(file)
                        val fileLength = file.length()
                        val headers = mutableMapOf<String, String>()
                        headers["Accept-Ranges"] = "bytes"
                        headers["Content-Type"] = mimeType
                        headers["Content-Length"] = fileLength.toString()

                        val rangeHeader = session.headers["range"]
                        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                            val range = rangeHeader.removePrefix("bytes=").split("-")
                            val start = range[0].toLongOrNull() ?: 0L
                            val end = if (range.size > 1 && range[1].isNotEmpty()) range[1].toLongOrNull() ?: (fileLength - 1) else (fileLength - 1)
                            val contentLength = end - start + 1

                            val inputStream = java.io.BufferedInputStream(FileInputStream(file))
                            inputStream.skip(start)

                            Log.d("LocalHttpServer", "Serving video range: $start-$end/${fileLength} (${mimeType})")
                            val response = newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mimeType, inputStream, contentLength)
                            response.addHeader("Accept-Ranges", "bytes")
                            response.addHeader("Content-Range", "bytes $start-$end/$fileLength")
                            response.addHeader("Content-Length", contentLength.toString())
                            return response
                        } else {
                            val inputStream = java.io.BufferedInputStream(FileInputStream(file))
                            Log.d("LocalHttpServer", "Serving video: ${file.name} ($mimeType)")
                            val response = newFixedLengthResponse(Response.Status.OK, mimeType, inputStream, fileLength)
                            response.addHeader("Accept-Ranges", "bytes")
                            response.addHeader("Content-Length", fileLength.toString())
                            return response
                        }
                    } else {
                        Log.e("LocalHttpServer", "Video file not found")
                        newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Video file not found")
                    }
                }

                "/subtitle" -> {
                    val file = subtitleFile
                    if (file != null && file.exists()) {
                        val inputStream = java.io.BufferedInputStream(FileInputStream(file))
                        Log.d("LocalHttpServer", "Serving subtitle: ${file.name}")
                        val response = newFixedLengthResponse(Response.Status.OK, "text/vtt", inputStream, file.length())
                        return applyCorsHeaders(response)
                    } else {
                        Log.e("LocalHttpServer", "Subtitle file not found")
                        return applyCorsHeaders(newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Subtitle file not found"))
                    }
                }

                else -> {
                    Log.w("LocalHttpServer", "Unknown request: $uri")
                    newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
                }
            }
        } catch (e: Exception) {
            Log.e("LocalHttpServer", "Error serving request", e)
            return applyCorsHeaders(newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "Internal server error"))
        }
    }

    private fun applyCorsHeaders(response: Response): Response {
        response.addHeader("Access-Control-Allow-Origin", "*")
        response.addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        response.addHeader("Access-Control-Allow-Headers", "Range, Content-Type")
        response.addHeader("Accept-Ranges", "bytes")
        return response
    }
    
    private fun getMimeType(file: File): String {
        return when (file.extension.lowercase()) {
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "wmv" -> "video/x-ms-wmv"
            "flv" -> "video/x-flv"
            "webm" -> "video/webm"
            "vtt" -> "text/vtt"
            "srt" -> "text/plain"
            else -> "application/octet-stream"
        }
    }
    
    override fun start() {
        try {
            super.start()
            restartAttempts = 0
            Log.d("LocalHttpServer", "HTTP server started on port $listeningPort")
            Log.d("LocalHttpServer", "Currently hosted video: ${videoFile?.absolutePath ?: "none"}")
            Log.d("LocalHttpServer", "Currently hosted subtitle: ${subtitleFile?.absolutePath ?: "none"}")
        } catch (e: Exception) {
            Log.e("LocalHttpServer", "Failed to start HTTP server", e)
            attemptRestart()
            throw e
        }
    }
    
    override fun stop() {
        try {
            super.stop()
            Log.d("LocalHttpServer", "HTTP server stopped")
        } catch (e: Exception) {
            Log.e("LocalHttpServer", "Error stopping HTTP server", e)
            attemptRestart()
        }
    }
    
    private fun attemptRestart() {
        if (restartAttempts < maxRestartAttempts) {
            restartAttempts++
            Log.w("LocalHttpServer", "Attempting to restart HTTP server (attempt $restartAttempts)")
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try {
                    super.start()
                    Log.d("LocalHttpServer", "HTTP server restarted on port $listeningPort")
                } catch (e: Exception) {
                    Log.e("LocalHttpServer", "Failed to restart HTTP server", e)
                    attemptRestart()
                }
            }, restartDelayMs)
        } else {
            Log.e("LocalHttpServer", "Max restart attempts reached. Server will not restart.")
        }
    }
}
