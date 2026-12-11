package com.cueflow.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineZipformer2CtcModelConfig
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SherpaRecognizerInstrumentedTest {
    @Test
    fun recognizesChineseTestWav() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val appContext = instrumentation.targetContext
        val recognizer = OnlineRecognizer(
            appContext.assets,
            OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80, dither = 0f),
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
        try {
            val stream = recognizer.createStream("")
            val bytes = instrumentation.context.assets
                .open("test_wavs/1.wav")
                .use { it.readBytes() }
            val dataStart = findDataChunk(bytes)
            val pcm = ShortArray((bytes.size - dataStart) / 2)
            ByteBuffer.wrap(bytes, dataStart, pcm.size * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(pcm)
            val floats = FloatArray(pcm.size) { pcm[it] / 32768.0f }
            stream.acceptWaveform(floats, 16_000)
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            val text = recognizer.getResult(stream).text
            assertTrue("Expected Chinese ASR text, got '$text'", text.isNotBlank())
            stream.release()
        } finally {
            recognizer.release()
        }
    }

    private fun findDataChunk(bytes: ByteArray): Int {
        var index = 12
        while (index + 8 <= bytes.size) {
            val id = String(bytes, index, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(bytes, index + 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .int
            if (id == "data") return index + 8
            index += 8 + size + (size and 1)
        }
        return 44
    }
}
