package com.cueflow.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Streaming, fully offline Chinese ASR followed by lightweight sentence
 * alignment. The model and native runtime stay inside the APK.
 */
class SherpaSpeechEngine(
    private val context: Context,
    private val onPartialText: (String) -> Unit,
    private val onStatus: (Status) -> Unit,
) {
    enum class Status { LOADING, LISTENING, ERROR }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var recognizer: OnlineRecognizer? = null
    private var recorder: AudioRecord? = null

    fun start() {
        if (job?.isActive == true) return
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            onStatus(Status.ERROR)
            return
        }
        job = scope.launch { runRecognition() }
    }

    fun stop() {
        job?.cancel()
        job = null
        recorder?.let { runCatching { it.stop() } }
        recorder = null
    }

    fun release() {
        stop()
        scope.cancel()
    }

    @SuppressLint("MissingPermission")
    private suspend fun runRecognition() {
        withContext(Dispatchers.Main) { onStatus(Status.LOADING) }
        val engine = try {
            OnlineRecognizer(
                context.assets,
                OnlineRecognizerConfig(
                    featConfig = FeatureConfig(
                        sampleRate = SAMPLE_RATE,
                        featureDim = FEATURE_DIM,
                        dither = 0.0f,
                    ),
                    modelConfig = OnlineModelConfig(
                        zipformer2Ctc = OnlineZipformer2CtcModelConfig(
                            model = "speech/model.int8.onnx",
                        ),
                        tokens = "speech/tokens.txt",
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                        modelType = "zipformer2_ctc",
                        modelingUnit = "bbpe",
                        bpeVocab = "speech/bbpe.model",
                    ),
                    enableEndpoint = true,
                    decodingMethod = "greedy_search",
                ),
            )
        } catch (_: Throwable) {
            onStatus(Status.ERROR)
            return
        }
        recognizer = engine

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufferSize = if (minBuffer > 0) maxOf(minBuffer, 8_192) else 8_192
        val audioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
            )
        } catch (_: Throwable) {
            withContext(Dispatchers.Main) { onStatus(Status.ERROR) }
            return
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            withContext(Dispatchers.Main) { onStatus(Status.ERROR) }
            return
        }
        recorder = audioRecord
        val stream = engine.createStream("")
        val samples = ShortArray(1_600)
        val floats = FloatArray(1_600)
        var lastText = ""
        var lastCallbackAt = 0L
        try {
            audioRecord.startRecording()
            withContext(Dispatchers.Main) { onStatus(Status.LISTENING) }
            while (currentCoroutineContext().isActive) {
                val read = audioRecord.read(samples, 0, samples.size)
                if (read <= 0) continue
                for (index in 0 until read) {
                    floats[index] = samples[index] / 32768.0f
                }
                stream.acceptWaveform(floats.copyOf(read), SAMPLE_RATE)
                while (engine.isReady(stream)) {
                    engine.decode(stream)
                }
                val text = engine.getResult(stream).text
                val now = android.os.SystemClock.elapsedRealtime()
                if (text != lastText && now - lastCallbackAt >= 80) {
                    lastText = text
                    lastCallbackAt = now
                    withContext(Dispatchers.Main) { onPartialText(text) }
                }
                if (engine.isEndpoint(stream)) {
                    engine.reset(stream)
                    lastText = ""
                }
            }
        } catch (_: Throwable) {
            withContext(Dispatchers.Main) { onStatus(Status.ERROR) }
        } finally {
            runCatching { stream.release() }
            runCatching { audioRecord.stop() }
            runCatching { audioRecord.release() }
            if (recorder === audioRecord) recorder = null
            runCatching { engine.release() }
            if (recognizer === engine) recognizer = null
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val FEATURE_DIM = 80
    }
}
