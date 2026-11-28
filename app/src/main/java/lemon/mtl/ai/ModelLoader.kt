package lemon.mtl.ai

import android.content.Context
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.gpu.GpuDelegateFactory
import java.io.File
import java.io.FileInputStream
import java.nio.channels.FileChannel

/**
 * Opens the 528 TFLite RF-DETR graph, on the GPU when the device supports it.
 *
 * The GPU delegate is tried first with FP16 relaxed precision and a shader
 * cache keyed by the model file, then the graph falls back to CPU/XNNPACK. The
 * emulator is deliberately kept on CPU: its SwiftShader/ANGLE translation layer
 * is a driver quirk waiting to happen. A native crash during delegate creation
 * is caught by [Hardware]'s pending flag on the next launch.
 */
object ModelLoader {

    data class Opened(val interpreter: Interpreter, val delegate: GpuDelegate?)

    fun open(
        context: Context,
        file: File,
        threads: Int,
        allowGpu: Boolean,
        stage: String,
    ): Opened {
        val count = threads.coerceAtLeast(1)
        val mapped = FileInputStream(file).channel.use { channel ->
            channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
        }

        if (allowGpu && !Hardware.isEmulator() && Hardware.accelerated(stage)) {
            var delegate: GpuDelegate? = null
            try {
                val compatible = CompatibilityList()
                val options = if (compatible.isDelegateSupportedOnThisDevice) {
                    compatible.bestOptionsForThisDevice
                } else {
                    GpuDelegateFactory.Options()
                }.apply {
                    // Lets an FP32 graph run at FP16 on Adreno/Mali.
                    setPrecisionLossAllowed(true)
                    setInferencePreference(
                        GpuDelegateFactory.Options.INFERENCE_PREFERENCE_SUSTAINED_SPEED,
                    )
                    val cache = File(context.codeCacheDir, "litert_gpu_cache").apply { mkdirs() }
                    setSerializationParams(
                        cache.absolutePath,
                        "layout_${file.length()}_${file.lastModified()}",
                    )
                }
                Hardware.begin(stage)
                delegate = GpuDelegate(options)
                val interpreter = Interpreter(
                    mapped,
                    Interpreter.Options().apply {
                        addDelegate(delegate)
                        setNumThreads(count.coerceIn(1, 4))
                    },
                )
                interpreter.allocateTensors()
                PipelineLog.line("model ${file.name} on GPU")
                return Opened(interpreter, delegate)
            } catch (t: Throwable) {
                runCatching { delegate?.close() }
                Hardware.disable(stage, "TFLite GPU init: ${t.message}")
            }
        }

        val options = Interpreter.Options()
            .setNumThreads(count)
            .setUseXNNPACK(true)
        PipelineLog.line("model ${file.name} threads=$count (CPU)")
        return Opened(Interpreter(mapped, options), null)
    }
}
