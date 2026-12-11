package com.wfsproject.wetubestream.downloads

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.wfsproject.wetubestream.core.WeTubeRepository
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object MediaStorageExporter {
    const val SUBDIR_NAME = "WeTube Stream"

    fun sanitizeFilename(raw: String, maxLen: Int = 64): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.', ' ')
            .take(maxLen)
            .trim()
            .trim('.', ' ')
        return cleaned.ifBlank { "wetube_media" }
    }

    fun buildPublicDisplayName(title: String, videoId: String, ext: String, audioOnly: Boolean, quality: Int): String {
        val safeTitle = sanitizeFilename(title, 56)
        val safeVid = videoId.replace(Regex("[^A-Za-z0-9_-]"), "").take(16)
        val tag = if (audioOnly) {
            if (safeVid.isNotBlank()) "[$safeVid]" else ""
        } else {
            val qTag = if (quality > 0) "${quality}p" else "video"
            if (safeVid.isNotBlank()) "[${safeVid}_${qTag}]" else "[$qTag]"
        }
        val suffix = if (tag.isNotBlank()) " $tag" else ""
        return "${safeTitle}${suffix}.${ext.lowercase()}"
    }

    fun existsUriOrFile(context: Context, pathOrUri: String): Boolean {
        if (pathOrUri.isBlank()) return false
        return if (pathOrUri.startsWith("content://")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(pathOrUri), "r")?.use { true } ?: false
            }.getOrDefault(false)
        } else if (pathOrUri.startsWith("file://")) {
            runCatching { File(Uri.parse(pathOrUri).path ?: "").exists() }.getOrDefault(false)
        } else {
            File(pathOrUri).exists()
        }
    }

    fun querySizeUriOrFile(context: Context, pathOrUri: String): Long {
        if (pathOrUri.isBlank()) return 0L
        return if (pathOrUri.startsWith("content://")) {
            runCatching {
                val uri = Uri.parse(pathOrUri)
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0).coerceAtLeast(0L) else 0L
                } ?: context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.coerceAtLeast(0L) } ?: 0L
            }.getOrDefault(0L)
        } else if (pathOrUri.startsWith("file://")) {
            runCatching { File(Uri.parse(pathOrUri).path ?: "").length() }.getOrDefault(0L)
        } else {
            runCatching { File(pathOrUri).length() }.getOrDefault(0L)
        }
    }

    fun deletePublicUri(context: Context, pathOrUri: String): Boolean {
        if (pathOrUri.isBlank()) return false
        return runCatching {
            when {
                pathOrUri.startsWith("content://") ->
                    context.contentResolver.delete(Uri.parse(pathOrUri), null, null) > 0
                pathOrUri.startsWith("file://") ->
                    File(Uri.parse(pathOrUri).path ?: "").delete()
                else -> File(pathOrUri).delete()
            }
        }.getOrDefault(false)
    }

    private fun readSampleSafe(
        extractor: MediaExtractor,
        bufHolder: Array<ByteBuffer>,
        maxCap: Int = 8 * 1024 * 1024
    ): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val need = extractor.sampleSize
            if (need > bufHolder[0].capacity().toLong() && need <= maxCap.toLong()) {
                bufHolder[0] = ByteBuffer.allocateDirect((need + 65_536L).coerceAtMost(maxCap.toLong()).toInt())
            }
        }
        while (true) {
            val buf = bufHolder[0]
            buf.clear()
            return try {
                extractor.readSampleData(buf, 0)
            } catch (iae: IllegalArgumentException) {
                val cur = buf.capacity()
                if (cur >= maxCap) throw iae
                val next = (cur * 2).coerceAtMost(maxCap)
                bufHolder[0] = ByteBuffer.allocateDirect(next)
                continue
            }
        }
    }

    /**
     * Remuxes separate DASH/ISO-BMFF video + audio (or single-source multi-track TS/MP4) into a clean `.mp4`.
     * via [MediaExtractor] + [MediaMuxer]. Returns true if at least one track was written.
     */
    fun remuxToMp4(videoFile: File, audioFile: File?, outMp4: File): Boolean {
        if (!videoFile.exists() || videoFile.length() == 0L) return false
        val videoExt = MediaExtractor()
        val audioExt = if (audioFile != null && audioFile.exists() && audioFile.length() > 0L) MediaExtractor() else null
        var muxer: MediaMuxer? = null
        var started = false
        try {
            videoExt.setDataSource(videoFile.absolutePath)
            val vTrackIdx = (0 until videoExt.trackCount).firstOrNull { idx ->
                videoExt.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return false
            val vFormat = videoExt.getTrackFormat(vTrackIdx)

            var aExtRef: MediaExtractor? = null
            var aTrackIdx = -1
            var aFormat: MediaFormat? = null
            if (audioExt != null) {
                audioExt.setDataSource(audioFile!!.absolutePath)
                aTrackIdx = (0 until audioExt.trackCount).firstOrNull { idx ->
                    audioExt.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: -1
                if (aTrackIdx >= 0) {
                    aExtRef = audioExt
                    aFormat = audioExt.getTrackFormat(aTrackIdx)
                }
            } else {
                val embeddedAudio = (0 until videoExt.trackCount).firstOrNull { idx ->
                    videoExt.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
                if (embeddedAudio != null) {
                    aExtRef = videoExt
                    aTrackIdx = embeddedAudio
                    aFormat = videoExt.getTrackFormat(embeddedAudio)
                }
            }

            if (outMp4.exists()) outMp4.delete()
            val m = MediaMuxer(outMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m

            val outVideoTrack = m.addTrack(vFormat)
            val outAudioTrack = if (aFormat != null) {
                // Never drop an explicit audio track silently into a mute MP4
                m.addTrack(aFormat)
            } else {
                null
            }
            m.start()
            started = true

            if (aExtRef === videoExt && outAudioTrack != null && aTrackIdx >= 0) {
                // Single-source multi-track copy
                videoExt.selectTrack(vTrackIdx)
                videoExt.selectTrack(aTrackIdx)
                val maxSize = maxOf(
                    getMaxInputSize(vFormat, 1024 * 1024),
                    getMaxInputSize(aFormat, 512 * 1024)
                )
                val bufHolder = arrayOf(ByteBuffer.allocateDirect(maxSize))
                val info = MediaCodec.BufferInfo()
                var lastVideoPtsUs = Long.MIN_VALUE
                var lastAudioPtsUs = Long.MIN_VALUE
                while (true) {
                    val sampleSize = readSampleSafe(videoExt, bufHolder)
                    if (sampleSize < 0) break
                    val trackIdx = videoExt.sampleTrackIndex
                    val isVideoSample = trackIdx == vTrackIdx
                    val rawPts = videoExt.sampleTime.coerceAtLeast(0L)
                    val monoPts = if (isVideoSample) {
                        clampMonotonicPts(rawPts, lastVideoPtsUs).also { lastVideoPtsUs = it }
                    } else {
                        clampMonotonicPts(rawPts, lastAudioPtsUs).also { lastAudioPtsUs = it }
                    }
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = monoPts
                    info.flags = mapSampleFlags(videoExt.sampleFlags)
                    val dstTrack = if (isVideoSample) outVideoTrack else outAudioTrack
                    m.writeSampleData(dstTrack, bufHolder[0], info)
                    videoExt.advance()
                }
            } else {
                videoExt.selectTrack(vTrackIdx)
                copySingleTrack(videoExt, m, outVideoTrack, getMaxInputSize(vFormat, 1024 * 1024))
                if (audioExt != null && outAudioTrack != null && aTrackIdx >= 0) {
                    audioExt.selectTrack(aTrackIdx)
                    copySingleTrack(audioExt, m, outAudioTrack, getMaxInputSize(aFormat, 512 * 1024))
                }
            }
            return outMp4.exists() && outMp4.length() > 0L
        } catch (_: Throwable) {
            runCatching { outMp4.delete() }
            return false
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExt.release() }
            runCatching { audioExt?.release() }
        }
    }

    /**
     * Extracts or remuxes audio track into a standard `.m4a` container when source was muxed MP4.
     */
    fun remuxToM4a(sourceFile: File, outM4a: File): Boolean {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return false
        val ext = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        try {
            ext.setDataSource(sourceFile.absolutePath)
            val aTrack = (0 until ext.trackCount).firstOrNull { idx ->
                ext.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            val fmt = ext.getTrackFormat(aTrack)
            if (outM4a.exists()) outM4a.delete()
            val m = MediaMuxer(outM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            val outTrack = m.addTrack(fmt)
            m.start()
            started = true
            ext.selectTrack(aTrack)
            copySingleTrack(ext, m, outTrack, getMaxInputSize(fmt, 512 * 1024))
            return outM4a.exists() && outM4a.length() > 0L
        } catch (_: Throwable) {
            runCatching { outM4a.delete() }
            return false
        } finally {
            runCatching { if (started) muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { ext.release() }
        }
    }

    data class HlsSegmentEntry(
        val segmentFile: String,
        val initFile: String?
    )

    internal fun parseHlsSegments(localPlaylistLines: List<String>): List<HlsSegmentEntry> {
        val entries = ArrayList<HlsSegmentEntry>()
        var currentInit: String? = null
        val mapRegex = Regex("""URI="([^"]+)"""")
        for (raw in localPlaylistLines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP") && line.contains("URI=\"")) {
                val uri = mapRegex.find(line)?.groupValues?.getOrNull(1)
                if (!uri.isNullOrBlank()) {
                    currentInit = uri
                }
            } else if (!line.startsWith("#")) {
                entries.add(HlsSegmentEntry(segmentFile = line, initFile = currentInit))
            }
        }
        return entries
    }

    /**
     * Remuxes HLS fMP4/TS segments one segment at a time so Android MediaExtractor parses every
     * `moof+mdat` fragment across the entire playlist instead of stopping after the first ~3s fragment.
     */
    fun remuxHlsSegmentsToM4a(
        dir: File,
        localPlaylistLines: List<String>,
        outM4a: File,
        shouldCancel: () -> Boolean = { false }
    ): Boolean =
        remuxSingleHlsTrack(dir, localPlaylistLines, "audio/", outM4a, shouldCancel)

    fun remuxHlsTracksToMp4(
        dir: File,
        localVideoLines: List<String>,
        localAudioLines: List<String>?,
        outMp4: File,
        shouldCancel: () -> Boolean = { false }
    ): Boolean {
        val vTmp = File(dir, ".remux_video_tmp.mp4")
        val aTmp = File(dir, ".remux_audio_tmp.m4a")
        return try {
            val okV = remuxSingleHlsTrack(dir, localVideoLines, "video/", vTmp, shouldCancel)
            if (!okV || shouldCancel()) return false
            val hasAudio = if (localAudioLines != null) {
                val okA = remuxSingleHlsTrack(dir, localAudioLines, "audio/", aTmp, shouldCancel)
                if (!okA) return false
                true
            } else {
                // Embedded audio track inside muxed HLS segments (if any)
                remuxSingleHlsTrack(dir, localVideoLines, "audio/", aTmp, shouldCancel)
            }
            if (shouldCancel()) return false
            val ok = remuxToMp4(vTmp, if (hasAudio) aTmp else null, outMp4)
            ok
        } finally {
            runCatching { vTmp.delete() }
            runCatching { aTmp.delete() }
        }
    }

    private fun remuxSingleHlsTrack(
        dir: File,
        localPlaylistLines: List<String>,
        mimePrefix: String,
        outFile: File,
        shouldCancel: () -> Boolean = { false }
    ): Boolean {
        val entries = parseHlsSegments(localPlaylistLines)
        if (entries.isEmpty()) return false
        if (outFile.exists()) outFile.delete()
        val chunkTemp = File(dir, ".hls_seg_chunk_${mimePrefix.trimEnd('/')}.tmp")
        val initCache = HashMap<String, ByteArray>()
        val ioBuf = ByteArray(64 * 1024)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var outTrack = -1
        val bufHolder = arrayOf(ByteBuffer.allocateDirect(512 * 1024))
        val info = MediaCodec.BufferInfo()
        val isAudio = mimePrefix == "audio/"
        var maxWrittenPtsUs = -1L
        var lastFrameDeltaUs = if (isAudio) 23_220L else 33_333L
        var totalSamples = 0L

        try {
            for (entry in entries) {
                if (shouldCancel()) return false
                val segFile = File(dir, entry.segmentFile)
                if (!segFile.exists() || segFile.length() == 0L) return false

                val sourcePath: String = if (!entry.initFile.isNullOrBlank()) {
                    val initFile = File(dir, entry.initFile)
                    if (!initFile.exists() || initFile.length() == 0L) return false
                    val initBytes = initCache.getOrPut(entry.initFile) { initFile.readBytes() }
                    FileOutputStream(chunkTemp).use { fos ->
                        fos.write(initBytes)
                        segFile.inputStream().use { inp ->
                            while (true) {
                                val n = inp.read(ioBuf)
                                if (n <= 0) break
                                fos.write(ioBuf, 0, n)
                            }
                        }
                    }
                    chunkTemp.absolutePath
                } else {
                    segFile.absolutePath
                }

                val ext = MediaExtractor()
                try {
                    ext.setDataSource(sourcePath)
                    val trackIdx = (0 until ext.trackCount).firstOrNull { idx ->
                        ext.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith(mimePrefix) == true
                    } ?: return false
                    val fmt = ext.getTrackFormat(trackIdx)
                    if (muxer == null) {
                        val maxNeeded = getMaxInputSize(fmt, if (isAudio) 512 * 1024 else 1024 * 1024)
                        if (maxNeeded > bufHolder[0].capacity()) {
                            bufHolder[0] = ByteBuffer.allocateDirect(maxNeeded)
                        }
                        val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                        muxer = m
                        outTrack = m.addTrack(fmt)
                        m.start()
                        muxerStarted = true
                    }

                    ext.selectTrack(trackIdx)
                    var firstSampleInSeg = true
                    var segOffsetUs = 0L
                    var segMinRawPts = Long.MAX_VALUE
                    var segMaxRawPts = -1L
                    var sampleCountInSeg = 0
                    while (true) {
                        if (shouldCancel()) return false
                        val sampleSize = readSampleSafe(ext, bufHolder)
                        if (sampleSize < 0) break
                        val rawPts = ext.sampleTime.coerceAtLeast(0L)
                        if (firstSampleInSeg) {
                            firstSampleInSeg = false
                            segOffsetUs = if (maxWrittenPtsUs < 0L) {
                                0L
                            } else if (rawPts > maxWrittenPtsUs - 250_000L && rawPts < maxWrittenPtsUs + 5_000_000L) {
                                0L
                            } else {
                                (maxWrittenPtsUs + lastFrameDeltaUs) - rawPts
                            }
                        }
                        var ptsUs = rawPts + segOffsetUs
                        if (isAudio && maxWrittenPtsUs >= 0L && ptsUs <= maxWrittenPtsUs) {
                            ptsUs = maxWrittenPtsUs + 1L
                        }
                        if (rawPts < segMinRawPts) segMinRawPts = rawPts
                        if (rawPts > segMaxRawPts) segMaxRawPts = rawPts
                        sampleCountInSeg++

                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = ptsUs
                        info.flags = mapSampleFlags(ext.sampleFlags)
                        muxer?.writeSampleData(outTrack, bufHolder[0], info)
                        totalSamples++
                        if (ptsUs > maxWrittenPtsUs) maxWrittenPtsUs = ptsUs
                        ext.advance()
                    }
                    if (sampleCountInSeg > 1) {
                        val span = (segMaxRawPts - segMinRawPts).coerceAtLeast(1_000L)
                        lastFrameDeltaUs = (span / (sampleCountInSeg - 1).coerceAtLeast(1)).coerceIn(5_000L, 120_000L)
                    }
                } finally {
                    runCatching { ext.release() }
                }
            }
            return totalSamples > 0L && outFile.exists() && outFile.length() > 0L
        } catch (_: Throwable) {
            runCatching { outFile.delete() }
            return false
        } finally {
            runCatching { chunkTemp.delete() }
            runCatching { if (muxerStarted) muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    fun concatSegmentsToFile(dir: File, localPlaylistLines: List<String>, outFile: File): Boolean {
        return runCatching {
            if (outFile.exists()) outFile.delete()
            FileOutputStream(outFile).use { fos ->
                val buf = ByteArray(32 * 1024)
                for (raw in localPlaylistLines) {
                    val line = raw.trim()
                    val fileName = when {
                        line.startsWith("#EXT-X-MAP") && line.contains("URI=\"") ->
                            Regex("""URI="([^"]+)"""").find(line)?.groupValues?.getOrNull(1)
                        !line.startsWith("#") && line.isNotEmpty() -> line
                        else -> null
                    } ?: continue
                    val segFile = File(dir, fileName)
                    if (segFile.exists() && segFile.length() > 0L) {
                        segFile.inputStream().use { inp ->
                            while (true) {
                                val n = inp.read(buf)
                                if (n <= 0) break
                                fos.write(buf, 0, n)
                            }
                        }
                    }
                }
            }
            outFile.exists() && outFile.length() > 0L
        }.getOrDefault(false)
    }

    /**
     * Decodes any Android-supported audio container (`m4a`, `mp4`, `webm`, `aac`, `ts`, ...)
     * via [MediaExtractor] + [MediaCodec] to raw S16LE PCM and encodes to tagged `.mp3` via Rust FFI.
     */
    suspend fun transcodeAudioToMp3(
        sourceFile: File,
        outMp3: File,
        title: String,
        artist: String,
        album: String = SUBDIR_NAME,
        shouldCancel: () -> Boolean = { false }
    ): Boolean {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return false
        val pcmTemp = File(sourceFile.parentFile ?: outMp3.parentFile, "tmp_decode_${System.nanoTime()}.pcm")
        var sampleRate = 44_100
        var channels = 2
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(sourceFile.absolutePath)
            val audioTrackIdx = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            val inputFormat = extractor.getTrackFormat(audioTrackIdx)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: return false
            if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            }
            if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }

            inputFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)

            extractor.selectTrack(audioTrackIdx)
            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(inputFormat, null, null, 0)
            dec.start()

            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            var wrotePcmBytes = 0L
            var idleEosLoops = 0

            BufferedOutputStream(FileOutputStream(pcmTemp), 64 * 1024).use { pcmOut ->
                var tmpBytes = ByteArray(16 * 1024)
                while (!sawOutputEos) {
                    if (shouldCancel()) return false
                    if (!sawInputEos) {
                        val inIdx = dec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = dec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                    dec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    var progressed = false
                    while (!sawOutputEos) {
                        val outIdx = dec.dequeueOutputBuffer(info, if (sawInputEos) 10_000L else 0L)
                        when {
                            outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                progressed = true
                                val outFmt = dec.outputFormat
                                if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                    sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                    pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                }
                            }
                            outIdx >= 0 -> {
                                progressed = true
                                val outBuf = dec.getOutputBuffer(outIdx)
                                if (outBuf != null && info.size > 0) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    if (tmpBytes.size < info.size) tmpBytes = ByteArray(info.size)
                                    outBuf.get(tmpBytes, 0, info.size)
                                    val converted = convertPcmToS16Le(tmpBytes, info.size, pcmEncoding)
                                    pcmOut.write(converted)
                                    wrotePcmBytes += converted.size
                                }
                                dec.releaseOutputBuffer(outIdx, false)
                                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    sawOutputEos = true
                                }
                            }
                            else -> break
                        }
                    }
                    if (sawInputEos && !sawOutputEos) {
                        if (progressed) {
                            idleEosLoops = 0
                        } else {
                            idleEosLoops++
                            if (idleEosLoops > 200) break
                        }
                    }
                }
                pcmOut.flush()
            }

            if (wrotePcmBytes == 0L || !pcmTemp.exists()) return false
            val res = WeTubeRepository.encodePcmFileToMp3(
                pcmPath = pcmTemp.absolutePath,
                mp3Path = outMp3.absolutePath,
                sampleRate = sampleRate,
                channels = channels,
                bitrateKbps = 192,
                title = title,
                artist = artist,
                album = album
            )
            return res.isSuccess && outMp3.exists() && outMp3.length() > 0L
        } catch (_: Throwable) {
            runCatching { outMp3.delete() }
            return false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
            runCatching { pcmTemp.delete() }
        }
    }

    /**
     * Exports a completed MP4/MP3/M4A file into Android shared public storage (`Movies/WeTube Stream`
     * or `Music/WeTube Stream`) so downloaded media stays on the device even if the app is uninstalled.
     * Returns `(publicUriString, publicDisplayPath)` or null on failure.
     */
    fun exportToPublicStorage(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isAudio: Boolean,
        title: String,
        artist: String,
        durationMs: Long
    ): Pair<String, String>? {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return null
        val topFolder = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val relativePath = "$topFolder/$SUBDIR_NAME/"
        val publicDisplayPath = "$topFolder/$SUBDIR_NAME/$displayName"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return runCatching {
                val resolver = context.contentResolver
                val collection = if (isAudio) {
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                } else {
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                }
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.TITLE, title.ifBlank { displayName })
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                    if (durationMs > 0L) {
                        put(MediaStore.MediaColumns.DURATION, durationMs)
                    }
                    if (isAudio) {
                        put(MediaStore.Audio.Media.ARTIST, artist.ifBlank { "WeTube Stream" })
                        put(MediaStore.Audio.Media.ALBUM, SUBDIR_NAME)
                        put(MediaStore.Audio.Media.IS_MUSIC, 1)
                    }
                }
                val uri = resolver.insert(collection, cv) ?: return@runCatching null
                val copied = runCatching {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { inp ->
                            inp.copyTo(out, 64 * 1024)
                        }
                    } ?: error("Null MediaStore OutputStream")
                }.isSuccess
                if (!copied) {
                    runCatching { resolver.delete(uri, null, null) }
                    return@runCatching null
                }
                val finishCv = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, finishCv, null, null)
                val actualName = runCatching {
                    resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: displayName
                uri.toString() to "$topFolder/$SUBDIR_NAME/$actualName"
            }.getOrNull()
        } else {
            return runCatching {
                @Suppress("DEPRECATION")
                val baseDir = Environment.getExternalStoragePublicDirectory(topFolder)
                val targetDir = File(baseDir, SUBDIR_NAME).apply { mkdirs() }
                var dst = File(targetDir, displayName)
                if (dst.exists()) {
                    val base = displayName.substringBeforeLast('.')
                    val ext = displayName.substringAfterLast('.', "")
                    var counter = 2
                    while (dst.exists() && counter < 100) {
                        val candidate = if (ext.isNotEmpty()) "${base}_${counter}.$ext" else "${base}_${counter}"
                        dst = File(targetDir, candidate)
                        counter++
                    }
                }
                sourceFile.inputStream().use { inp ->
                    FileOutputStream(dst).use { out ->
                        inp.copyTo(out, 64 * 1024)
                    }
                }
                MediaScannerConnection.scanFile(context, arrayOf(dst.absolutePath), arrayOf(mimeType), null)
                dst.absolutePath to "$topFolder/$SUBDIR_NAME/${dst.name}"
            }.getOrNull()
        }
    }

    /**
     * Discovers files already saved under `Movies/WeTube Stream` and `Music/WeTube Stream` so
     * media saved before an uninstall/reinstall appears automatically in Downloads.
     */
    fun discoverPublicWeTubeMedia(context: Context): List<DownloadItem> {
        val found = ArrayList<DownloadItem>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreFolder(context, isAudio = false, found)
            queryMediaStoreFolder(context, isAudio = true, found)
        } else {
            scanLegacyFolder(isAudio = false, found)
            scanLegacyFolder(isAudio = true, found)
        }
        return found
    }

    private fun queryMediaStoreFolder(context: Context, isAudio: Boolean, out: MutableList<DownloadItem>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val collection = if (isAudio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val folderPrefix = (if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES) + "/$SUBDIR_NAME%"
        val proj = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.TITLE)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DURATION)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.RELATIVE_PATH)
            if (isAudio) add(MediaStore.Audio.Media.ARTIST)
        }.toTypedArray()
        val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.SIZE} > 0"
        runCatching {
            resolver.query(collection, proj, sel, arrayOf(folderPrefix), "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val titleIdx = c.getColumnIndex(MediaStore.MediaColumns.TITLE)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val durIdx = c.getColumnIndex(MediaStore.MediaColumns.DURATION)
                val dateIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val relIdx = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val artistIdx = if (isAudio) c.getColumnIndex(MediaStore.Audio.Media.ARTIST) else -1

                while (c.moveToNext()) {
                    val rowId = c.getLong(idIdx)
                    val uriStr = ContentUris.withAppendedId(collection, rowId).toString()
                    val name = c.getString(nameIdx).orEmpty()
                    val rawTitle = if (titleIdx >= 0) c.getString(titleIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0) c.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val durMs = if (durIdx >= 0) c.getLong(durIdx).coerceAtLeast(0L) else 0L
                    val dateSec = if (dateIdx >= 0) c.getLong(dateIdx).coerceAtLeast(0L) else 0L
                    val rel = if (relIdx >= 0) c.getString(relIdx).orEmpty().trimEnd('/') else ""
                    val artist = if (artistIdx >= 0) c.getString(artistIdx).orEmpty().takeIf { it != "<unknown>" }.orEmpty() else ""
                    out.add(
                        buildDiscoveredItem(
                            uniqueKey = "${if (isAudio) "pub_a" else "pub_v"}_$rowId",
                            playPath = uriStr,
                            displayPath = if (rel.isNotBlank()) "$rel/$name" else name,
                            fileName = name,
                            title = rawTitle,
                            artist = artist,
                            size = size,
                            durMs = durMs,
                            createdAtMs = dateSec * 1000L,
                            isAudio = isAudio
                        )
                    )
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun scanLegacyFolder(isAudio: Boolean, out: MutableList<DownloadItem>) {
        val top = if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_MOVIES
        val dir = File(Environment.getExternalStoragePublicDirectory(top), SUBDIR_NAME)
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (!f.isFile || f.length() <= 0L) return@forEach
            val ext = f.extension.lowercase()
            val valid = if (isAudio) ext in listOf("mp3", "m4a", "aac") else ext in listOf("mp4", "mkv", "webm")
            if (!valid) return@forEach
            out.add(
                buildDiscoveredItem(
                    uniqueKey = "${if (isAudio) "pub_a" else "pub_v"}_${f.name.hashCode()}",
                    playPath = f.absolutePath,
                    displayPath = "$top/$SUBDIR_NAME/${f.name}",
                    fileName = f.name,
                    title = f.nameWithoutExtension,
                    artist = "",
                    size = f.length(),
                    durMs = 0L,
                    createdAtMs = f.lastModified(),
                    isAudio = isAudio
                )
            )
        }
    }

    internal fun buildDiscoveredItem(
        uniqueKey: String,
        playPath: String,
        displayPath: String,
        fileName: String,
        title: String,
        artist: String,
        size: Long,
        durMs: Long,
        createdAtMs: Long,
        isAudio: Boolean
    ): DownloadItem {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val idMatch = Regex("""\[([A-Za-z0-9_-]{6,16}?)(?:_(\d{3,4}p|video))?\]""").find(fileName)
        val extractedVid = idMatch?.groupValues?.getOrNull(1).orEmpty().ifBlank { "local_${uniqueKey}" }
        val extractedQ = idMatch?.groupValues?.getOrNull(2)?.removeSuffix("p")?.toIntOrNull() ?: if (isAudio) 0 else 720
        val cleanTitle = title.ifBlank { fileName.substringBeforeLast('.') }
            .replace(Regex("""\s*\[[A-Za-z0-9_-]+(?:_[^\]]+)?\]\s*$"""), "")
            .trim()
            .ifBlank { fileName.substringBeforeLast('.') }
        val label = when {
            isAudio && ext == "mp3" -> "MP3"
            isAudio -> ext.uppercase().ifBlank { "Audio" }
            else -> "${extractedQ}p MP4"
        }
        return DownloadItem(
            id = uniqueKey,
            videoId = extractedVid,
            title = cleanTitle,
            channelName = artist.ifBlank { SUBDIR_NAME },
            durationSecs = durMs / 1000L,
            quality = extractedQ,
            qualityLabel = label,
            audioOnly = isAudio,
            audioFormat = if (isAudio) (if (ext == "mp3") "mp3" else "m4a") else ext.ifBlank { "mp4" },
            status = DownloadStatus.COMPLETED,
            progress = 1f,
            downloadedBytes = size,
            localPlayPath = playPath,
            publicUri = playPath,
            publicDisplayPath = displayPath,
            isHlsLocal = false,
            createdAt = createdAtMs
        )
    }

    private fun copySingleTrack(extractor: MediaExtractor, muxer: MediaMuxer, dstTrack: Int, initialBufSize: Int) {
        val bufHolder = arrayOf(ByteBuffer.allocateDirect(initialBufSize))
        val info = MediaCodec.BufferInfo()
        var lastPtsUs = Long.MIN_VALUE
        while (true) {
            val sampleSize = readSampleSafe(extractor, bufHolder)
            if (sampleSize < 0) break
            val monoPts = clampMonotonicPts(extractor.sampleTime.coerceAtLeast(0L), lastPtsUs)
            lastPtsUs = monoPts
            info.offset = 0
            info.size = sampleSize
            info.presentationTimeUs = monoPts
            info.flags = mapSampleFlags(extractor.sampleFlags)
            muxer.writeSampleData(dstTrack, bufHolder[0], info)
            extractor.advance()
        }
    }

    internal fun clampMonotonicPts(rawPtsUs: Long, lastPtsUs: Long): Long {
        val safeRaw = rawPtsUs.coerceAtLeast(0L)
        return if (lastPtsUs != Long.MIN_VALUE && safeRaw <= lastPtsUs) lastPtsUs + 1L else safeRaw
    }

    internal fun convertPcmToS16Le(raw: ByteArray, length: Int, pcmEncoding: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> {
                val out = ByteArray(length * 2)
                for (i in 0 until length) {
                    val unsigned = raw[i].toInt() and 0xFF
                    val sample = ((unsigned - 128) shl 8).toShort()
                    out[i * 2] = (sample.toInt() and 0xFF).toByte()
                    out[i * 2 + 1] = ((sample.toInt() ushr 8) and 0xFF).toByte()
                }
                out
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val count = length / 3
                val out = ByteArray(count * 2)
                for (i in 0 until count) {
                    val b1 = raw[i * 3 + 1].toInt() and 0xFF
                    val b2 = raw[i * 3 + 2].toInt() and 0xFF
                    out[i * 2] = b1.toByte()
                    out[i * 2 + 1] = b2.toByte()
                }
                out
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                val count = length / 4
                val out = ByteArray(count * 2)
                for (i in 0 until count) {
                    val b2 = raw[i * 4 + 2].toInt() and 0xFF
                    val b3 = raw[i * 4 + 3].toInt() and 0xFF
                    out[i * 2] = b2.toByte()
                    out[i * 2 + 1] = b3.toByte()
                }
                out
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val count = length / 4
                val out = ByteArray(count * 2)
                val bb = ByteBuffer.wrap(raw, 0, count * 4).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until count) {
                    val f = bb.float
                    val s = (f.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    out[i * 2] = (s.toInt() and 0xFF).toByte()
                    out[i * 2 + 1] = ((s.toInt() ushr 8) and 0xFF).toByte()
                }
                out
            }
            else -> if (length == raw.size) raw else raw.copyOf(length)
        }
    }

    private fun getMaxInputSize(format: MediaFormat?, fallback: Int): Int {
        if (format == null) return fallback
        return if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
        } else {
            fallback
        }
    }

    private fun mapSampleFlags(extractorFlags: Int): Int {
        var out = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            out = out or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        @Suppress("DEPRECATION")
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            out = out or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return out
    }
}
