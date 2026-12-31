package com.taktik.app.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.taktik.app.model.AnalysisDraft
import java.io.File
import java.nio.ByteBuffer

class VideoExportEngine(private val context: Context) {

    fun exportSilentSequence(
        draft: AnalysisDraft,
        outputFile: File,
        tempDir: File,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = runCatching {
        require(draft.events.isNotEmpty()) { "Belum ada potongan kejadian di draf." }
        if (outputFile.exists()) outputFile.delete()
        if (!tempDir.exists()) tempDir.mkdirs()

        val sourceUri = Uri.parse(draft.sourceVideoUri)
        val extractor = MediaExtractor()
        extractor.setDataSource(context, sourceUri, null)

        val videoTrackIndex = findVideoTrack(extractor)
            ?: throw IllegalStateException("Jalur video tidak ditemukan pada file sumber.")

        extractor.selectTrack(videoTrackIndex)
        val inputFormat = extractor.getTrackFormat(videoTrackIndex)
        val maxInputSize = if (inputFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            inputFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        } else {
            1920 * 1080
        }

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val muxerTrackIndex = muxer.addTrack(inputFormat)
        muxer.start()

        val buffer = ByteBuffer.allocateDirect(maxInputSize.coerceAtLeast(256 * 1024))
        val bufferInfo = MediaCodec.BufferInfo()
        var runningOffsetUs = 0L

        try {
            draft.events.forEachIndexed { index, event ->
                val startUs = event.trimInMs.coerceAtLeast(0L) * 1000L
                val endUs = event.trimOutMs.coerceAtLeast(event.trimInMs + 5_000L) * 1000L
                var firstSampleUs = -1L
                var lastWrittenUs = 0L

                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                while (true) {
                    buffer.clear()
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break

                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs > endUs) break
                    if (sampleTimeUs >= startUs) {
                        if (firstSampleUs < 0L) firstSampleUs = sampleTimeUs
                        val relUs = (sampleTimeUs - firstSampleUs).coerceAtLeast(0L)
                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = runningOffsetUs + relUs
                        bufferInfo.flags = extractor.sampleFlags
                        muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                        lastWrittenUs = relUs
                    }
                    extractor.advance()
                }

                runningOffsetUs += lastWrittenUs + 33_333L
                val pct = (((index + 1).toFloat() / draft.events.size) * 100f).toInt()
                onProgress(pct.coerceIn(0, 100))
            }
        } finally {
            runCatching { muxer.stop() }
            runCatching { muxer.release() }
            runCatching { extractor.release() }
            tempDir.listFiles()?.forEach { it.deleteRecursively() }
        }

        outputFile
    }
    private fun findVideoTrack(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("video/")) return i
        }
        return null
    }
}
