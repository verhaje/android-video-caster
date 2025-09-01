package com.example.castplayer

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.FileWriter
import java.nio.ByteBuffer

object SubtitleExtractor {
    data class SubtitleInfo(
        val trackIndex: Int,
        val language: String?,
        val mimeType: String,
        val format: MediaFormat
    )

    /**
     * List all subtitle tracks in a video file using Uri
     */
    fun listSubtitles(context: Context, videoUri: Uri): List<SubtitleInfo> {
        val subtitles = mutableListOf<SubtitleInfo>()
        val extractor = MediaExtractor()
        Log.d("SubtitleExtractor", "Start extracting")
        try {
            val fd = context.contentResolver.openFileDescriptor(videoUri, "r")?.fileDescriptor
            if (fd != null) {
                extractor.setDataSource(fd)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME)
                    Log.d("SubtitleExtractor", "Tracks: $mime")
                    if (mime != null && (mime.startsWith("application/") || mime.startsWith("text/") || mime == "text/3gpp-tt")) {
                        val language = if (format.containsKey("language")) {
                            format.getString("language")
                        } else {
                            format.getString(MediaFormat.KEY_LANGUAGE)
                        }
                        subtitles.add(SubtitleInfo(i, language, mime, format))
                        Log.d("SubtitleExtractor", "Found subtitle track $i: $language ($mime)")
                    }
                }
            } else {
                Log.d("SubtitleExtractor", "No filedescriptor found")
            }
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error listing subtitles", e)
        } finally {
            extractor.release()
        }

        // Also check for external subtitle files in the same folder and in a subfolder named after the movie
        try {
            val videoPath = FileUtils.getPath(context, videoUri)
            if (videoPath != null) {
                val videoFile = File(videoPath)
                val parentDir = videoFile.parentFile
                val baseName = videoFile.nameWithoutExtension
                // 1. Search in parent folder for external subs
                if (parentDir != null && parentDir.exists()) {
                    val externalSubs = parentDir.listFiles { file ->
                        val name = file.name
                        (name.startsWith(baseName) && (name.endsWith(".srt") || name.endsWith(".vtt") || name.endsWith(".sub")))
                    }
                    if (externalSubs != null) {
                        for (subFile in externalSubs) {
                            subtitles.add(
                                SubtitleInfo(
                                    trackIndex = -1,
                                    language = null,
                                    mimeType = if (subFile.name.endsWith(".srt")) "application/x-subrip" else if (subFile.name.endsWith(".vtt")) "text/vtt" else "text/plain",
                                    format = MediaFormat()
                                )
                            )
                            Log.d("SubtitleExtractor", "Found external subtitle: ${subFile.name}")
                        }
                    }
                    // 2. Search in subfolder named after the movie for .srt files
                    val subFolder = File(parentDir, baseName)
                    if (subFolder.exists() && subFolder.isDirectory) {
                        val subFolderSubs = subFolder.listFiles { file -> file.name.endsWith(".srt") }
                        if (subFolderSubs != null) {
                            for (subFile in subFolderSubs) {
                                subtitles.add(
                                    SubtitleInfo(
                                        trackIndex = -1,
                                        language = null,
                                        mimeType = "application/x-subrip",
                                        format = MediaFormat()
                                    )
                                )
                                Log.d("SubtitleExtractor", "Found subtitle in subfolder: ${subFile.name}")
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error checking external subtitles", e)
        }

        return subtitles
    }

    /**
     * Extract a subtitle track and convert it to VTT format
     */
    fun extractSubtitleToVtt(context: Context, videoUri: Uri, subtitleInfo: SubtitleInfo): File? {
        return when (subtitleInfo.mimeType) {
            "application/x-subrip" -> {
                // SRT: plain text
                val srtFile = extractSrtSubtitle(context, videoUri, subtitleInfo.trackIndex)
                if (srtFile != null) convertSrtToVtt(context, srtFile, subtitleInfo.trackIndex) else null
            }
            "text/3gpp-tt" -> {
                // 3GPP-TT: XML-based
                val vttFile = extract3gppTtToVtt(context, videoUri, subtitleInfo.trackIndex)
                vttFile
            }
            else -> {
                Log.w("SubtitleExtractor", "Unsupported subtitle format: ${subtitleInfo.mimeType}")
                null
            }
        }
    }
    /**
     * Extract 3GPP-TT (XML) subtitle and convert to VTT
     */
    private fun extract3gppTtToVtt(context: Context, videoUri: Uri, trackIndex: Int): File? {
        val extractor = MediaExtractor()
        var vttFile: File? = null
        try {
            val fd = context.contentResolver.openFileDescriptor(videoUri, "r")?.fileDescriptor
            if (fd != null) {
                extractor.setDataSource(fd)
                extractor.selectTrack(trackIndex)
                vttFile = File(context.cacheDir, "subtitle_${trackIndex}.vtt")
                FileWriter(vttFile).use { writer ->
                    writer.write("WEBVTT\n\n")
                    val buffer = ByteBuffer.allocate(64 * 1024)
                    val xmlBuilder = StringBuilder()
                    while (true) {
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        val data = ByteArray(sampleSize)
                        buffer.get(data, 0, sampleSize)
                        buffer.clear()
                        xmlBuilder.append(String(data, Charsets.UTF_8))
                        extractor.advance()
                    }
                    val xmlText = xmlBuilder.toString().trim()
                    val cues = parse3gppTtXml(xmlText)
                    if (cues.isNotEmpty()) {
                        for (cue in cues) {
                            writer.write(cue + "\n\n")
                        }
                    } else {
                        // Fallback: treat each sample as a cue with default duration
                        extractor.unselectTrack(trackIndex)
                        extractor.selectTrack(trackIndex)
                        var cueIndex = 1
                        while (true) {
                            val sampleSize = extractor.readSampleData(buffer, 0)
                            if (sampleSize < 0) break
                            val data = ByteArray(sampleSize)
                            buffer.get(data, 0, sampleSize)
                            buffer.clear()
                            val text = String(data, Charsets.UTF_8).replace(Regex("[^\\x20-\\x7E]"), "").trim()
                            if (text.isNotEmpty()) {
                                val timeUs = extractor.sampleTime
                                val startMs = timeUs / 1000
                                val endMs = startMs + 3000 // Default 3 second duration
                                writer.write("${formatVttTime(startMs)} --> ${formatVttTime(endMs)}\n")
                                writer.write("$text\n\n")

                               // Log.d("SubtitleExtractor", "${formatVttTime(startMs)} --> ${formatVttTime(endMs)}\n");
                               // Log.d("SubtitleExtractor", "$text\n\n");

                                cueIndex++
                            }
                            extractor.advance()
                        }
                    }
                }
                Log.d("SubtitleExtractor", "Extracted 3GPP-TT to VTT: ${vttFile.absolutePath}")
            }
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error extracting 3GPP-TT subtitle", e)
            vttFile?.delete()
            return null
        } finally {
            extractor.release()
        }
        return vttFile
    }

    /**
     * Parse 3GPP-TT XML and return VTT cues
     */
    private fun parse3gppTtXml(xmlText: String): List<String> {
        val cues = mutableListOf<String>()
        try {
            val regex = Regex("<p[^>]*begin=\\\"([0-9:.]+)\\\"[^>]*end=\\\"([0-9:.]+)\\\"[^>]*>(.*?)</p>", RegexOption.DOT_MATCHES_ALL)
            for (match in regex.findAll(xmlText)) {
                val start = match.groupValues[1].replace('.', ',')
                val end = match.groupValues[2].replace('.', ',')
                val text = match.groupValues[3].replace("\n", " ").replace(Regex("<.*?>"), "").trim()
                val vttTime = "${convert3gppTtTime(start)} --> ${convert3gppTtTime(end)}"
                cues.add("$vttTime\n$text")
            }
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error parsing 3GPP-TT XML", e)
        }
        return cues
    }

    /**
     * Convert 3GPP-TT time format to VTT time format
     */
    private fun convert3gppTtTime(time: String): String {
        // 3GPP-TT uses HH:MM:SS.mmm or HH:MM:SS:FF
        val parts = time.split(':', ',')
        return if (parts.size >= 3) {
            val hours = parts[0].padStart(2, '0')
            val minutes = parts[1].padStart(2, '0')
            val seconds = parts[2].padStart(2, '0')
            val ms = if (parts.size > 3) parts[3].padEnd(3, '0') else "000"
            "$hours:$minutes:$seconds.$ms"
        } else {
            "00:00:00.000"
        }
    }

    /**
     * Extract SRT subtitle data from video file
     */
    private fun extractSrtSubtitle(context: Context, videoUri: Uri, trackIndex: Int): File? {
        val extractor = MediaExtractor()
        var srtFile: File? = null

        try {
            val fd = context.contentResolver.openFileDescriptor(videoUri, "r")?.fileDescriptor
            if (fd != null) {
                extractor.setDataSource(fd)
                extractor.selectTrack(trackIndex)

                srtFile = File(context.cacheDir, "subtitle_$trackIndex.srt")
                FileOutputStream(srtFile).use { fos ->
                    val buffer = ByteBuffer.allocate(64 * 1024)
                    var subtitleIndex = 1

                    while (true) {
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break

                        val data = ByteArray(sampleSize)
                        buffer.get(data, 0, sampleSize)
                        buffer.clear()

                        val text = String(data, Charsets.UTF_8).trim()
                        if (text.isNotEmpty()) {
                            val timeUs = extractor.sampleTime
                            val startMs = timeUs / 1000
                            val endMs = startMs + 3000 // Default 3 second duration

                            // Write SRT format
                            fos.write("$subtitleIndex\n".toByteArray())
                            fos.write(formatSrtTime(startMs, endMs).toByteArray())
                            fos.write("$text\n\n".toByteArray())
                            subtitleIndex++
                        }

                        extractor.advance()
                    }
                }

                Log.d("SubtitleExtractor", "Extracted SRT to: ${srtFile.absolutePath}")
            }
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error extracting SRT subtitle", e)
            srtFile?.delete()
            return null
        } finally {
            extractor.release()
        }

        return srtFile
    }

    /**
     * Convert SRT file to VTT format
     */
    private fun convertSrtToVtt(context: Context, srtFile: File, trackIndex: Int): File? {
        try {
            val vttFile = File(context.cacheDir, "subtitle_$trackIndex.vtt")
            
            FileWriter(vttFile).use { writer ->
                writer.write("WEBVTT\n\n")
                
                srtFile.readLines().forEach { line ->
                    when {
                        line.contains("-->") -> {
                            // Convert SRT time format (00:00:00,000) to VTT format (00:00:00.000)
                            writer.write(line.replace(",", ".") + "\n")
                        }
                        line.isNotEmpty() -> {
                            writer.write(line + "\n")
                        }
                        else -> {
                            writer.write("\n")
                        }
                    }
                }
            }
            
            Log.d("SubtitleExtractor", "Converted to VTT: ${vttFile.absolutePath}")
            return vttFile
            
        } catch (e: Exception) {
            Log.e("SubtitleExtractor", "Error converting SRT to VTT", e)
            return null
        }
    }

    /**
     * Format time for SRT subtitle
     */
    private fun formatSrtTime(startMs: Long, endMs: Long): String {
        return "${formatTimeMs(startMs)} --> ${formatTimeMs(endMs)}\n"
    }

    /**
     * Format milliseconds to SRT time format
     */
    private fun formatTimeMs(timeMs: Long): String {
        val hours = timeMs / 3600000
        val minutes = (timeMs % 3600000) / 60000
        val seconds = (timeMs % 60000) / 1000
        val milliseconds = timeMs % 1000
        
        return String.format("%02d:%02d:%02d,%03d", hours, minutes, seconds, milliseconds)
    }

    private fun formatVttTime(timeMs: Long): String {
        val hours = timeMs / 3600000
        val minutes = (timeMs % 3600000) / 60000
        val seconds = (timeMs % 60000) / 1000
        val milliseconds = timeMs % 1000
        return String.format("%02d:%02d:%02d.%03d", hours, minutes, seconds, milliseconds)
    }
}