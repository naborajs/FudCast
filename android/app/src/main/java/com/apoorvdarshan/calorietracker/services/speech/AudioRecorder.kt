package com.apoorvdarshan.calorietracker.services.speech

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Records 16 kHz mono PCM WAV, accepted by both local Whisper and every remote STT route. */
class AudioRecorder(private val context: Context) {
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var writer: Thread? = null
    @Volatile private var output: File? = null
    @Volatile private var recording: AtomicBoolean? = null
    @Volatile private var writerFailed: AtomicBoolean? = null
    private val discardFiles = ConcurrentHashMap.newKeySet<File>()

    fun start(): File? = runCatching {
        val dir = File(context.cacheDir, "fudai-stt").apply { mkdirs() }
        val file = File(dir, "rec-${System.currentTimeMillis()}.wav")
        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        check(minimum > 0) { "The microphone does not support 16 kHz PCM recording." }
        val bufferSize = maxOf(minimum, SAMPLE_RATE / 2)
        @Suppress("MissingPermission")
        val audioRecord = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
        check(audioRecord.state == AudioRecord.STATE_INITIALIZED) { "The microphone could not be initialized." }

        FileOutputStream(file).use { it.write(ByteArray(WAV_HEADER_BYTES)) }
        recorder = audioRecord
        output = file
        audioRecord.startRecording()
        val active = AtomicBoolean(true)
        val failed = AtomicBoolean(false)
        recording = active
        writerFailed = failed
        writer = Thread(
            { writePcm(audioRecord, file, bufferSize, active, failed) },
            "fudai-wav-recorder"
        ).also(Thread::start)
        file
    }.onFailure { cancel() }.getOrNull()

    /** Stop + release. Returns a complete WAV file or null on failure. */
    fun stop(): File? {
        val audioRecord = recorder ?: return null
        val activeRecording = recording
        val activeWriter = writer
        val file = output
        val failedFlag = writerFailed
        clearSession()
        activeRecording?.set(false)
        runCatching { audioRecord.stop() }
        val onMain = isMainThread()
        val joinMs = if (onMain) MAIN_THREAD_STOP_JOIN_MS else WRITER_JOIN_MS
        runCatching { activeWriter?.join(joinMs) }
        if (activeWriter?.isAlive == true) {
            file?.let(discardFiles::add)
            if (onMain) {
                Thread({
                    activeWriter.interrupt()
                    runCatching { activeWriter.join(WRITER_INTERRUPT_JOIN_MS) }
                    if (!activeWriter.isAlive) {
                        file?.let {
                            discardFiles.remove(it)
                            it.delete()
                        }
                    }
                }, "fudai-wav-stop-cleanup").apply { isDaemon = true }.start()
                return null
            }
            activeWriter.interrupt()
            runCatching { activeWriter.join(WRITER_INTERRUPT_JOIN_MS) }
            if (!activeWriter.isAlive) {
                file?.let {
                    discardFiles.remove(it)
                    it.delete()
                }
            }
            return null
        }
        // The writer owns AudioRecord.release(), guaranteeing native reads and file writes have
        // ended before the WAV header is patched. A missing writer means start failed early.
        if (activeWriter == null) runCatching { audioRecord.release() }
        val failed = failedFlag?.get() == true
        if (failed || file == null || file.length() <= WAV_HEADER_BYTES) {
            file?.delete()
            return null
        }
        return runCatching {
            writeWavHeader(file)
            file
        }.getOrElse {
            file.delete()
            null
        }
    }

    fun cancel() {
        val activeRecording = recording
        val audioRecord = recorder
        val activeWriter = writer
        val file = output
        clearSession()
        activeRecording?.set(false)
        file?.let(discardFiles::add)
        val cleanup = {
            audioRecord?.let { activeRecorder ->
                runCatching { activeRecorder.stop() }
            }
            runCatching { activeWriter?.join(WRITER_JOIN_MS) }
            if (activeWriter?.isAlive == true) {
                activeWriter.interrupt()
                runCatching { activeWriter.join(WRITER_INTERRUPT_JOIN_MS) }
            }
            if (activeWriter == null) runCatching { audioRecord?.release() }
            if (activeWriter?.isAlive != true) {
                file?.let {
                    discardFiles.remove(it)
                    it.delete()
                }
            }
        }
        if (isMainThread() && (audioRecord != null || activeWriter != null)) {
            Thread(cleanup, "fudai-wav-cancel").apply { isDaemon = true }.start()
        } else {
            cleanup()
        }
    }

    private fun isMainThread(): Boolean =
        runCatching { Looper.myLooper() == Looper.getMainLooper() }.getOrDefault(false)

    private fun writePcm(
        audioRecord: AudioRecord,
        file: File,
        bufferSize: Int,
        active: AtomicBoolean,
        failed: AtomicBoolean
    ) {
        try {
            FileOutputStream(file, true).use { stream ->
                val buffer = ByteArray(bufferSize)
                while (active.get()) {
                    when (val count = audioRecord.read(
                        buffer,
                        0,
                        buffer.size,
                        AudioRecord.READ_NON_BLOCKING
                    )) {
                        AudioRecord.ERROR_DEAD_OBJECT,
                        AudioRecord.ERROR_INVALID_OPERATION -> break
                        AudioRecord.ERROR_BAD_VALUE,
                        AudioRecord.ERROR -> {
                            failed.set(true)
                            break
                        }
                        0 -> Thread.sleep(5)
                        else -> if (count > 0) stream.write(buffer, 0, count)
                    }
                }
                stream.fd.sync()
            }
        } catch (_: Throwable) {
            failed.set(true)
        } finally {
            runCatching { audioRecord.release() }
            if (failed.get() || discardFiles.remove(file)) file.delete()
        }
    }

    private fun clearSession() {
        recorder = null
        writer = null
        output = null
        recording = null
        writerFailed = null
    }

    private fun writeWavHeader(file: File) {
        val dataBytes = file.length() - WAV_HEADER_BYTES
        RandomAccessFile(file, "rw").use { wav ->
            wav.seek(0)
            wav.writeBytes("RIFF")
            wav.writeLittleEndianInt((dataBytes + 36).toInt())
            wav.writeBytes("WAVEfmt ")
            wav.writeLittleEndianInt(16)
            wav.writeLittleEndianShort(1)
            wav.writeLittleEndianShort(1)
            wav.writeLittleEndianInt(SAMPLE_RATE)
            wav.writeLittleEndianInt(SAMPLE_RATE * BYTES_PER_SAMPLE)
            wav.writeLittleEndianShort(BYTES_PER_SAMPLE)
            wav.writeLittleEndianShort(BITS_PER_SAMPLE)
            wav.writeBytes("data")
            wav.writeLittleEndianInt(dataBytes.toInt())
        }
    }

    private fun RandomAccessFile.writeLittleEndianInt(value: Int) {
        write(byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()))
    }

    private fun RandomAccessFile.writeLittleEndianShort(value: Int) {
        write(byteArrayOf(value.toByte(), (value shr 8).toByte()))
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val BITS_PER_SAMPLE = 16
        const val BYTES_PER_SAMPLE = BITS_PER_SAMPLE / 8
        const val WAV_HEADER_BYTES = 44
        const val WRITER_JOIN_MS = 2_000L
        const val WRITER_INTERRUPT_JOIN_MS = 250L
        const val MAIN_THREAD_STOP_JOIN_MS = 150L
    }
}
