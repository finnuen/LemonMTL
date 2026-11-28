package lemon.mtl.ai

import android.content.Context
import org.tensorflow.lite.Interpreter
import lemon.mtl.model.ModelLibrary
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel

/**
 * Opens a model from wherever this install keeps it.
 *
 * LaMa, the tokenizer and the patchifier are bundled and stored uncompressed
 * (`androidResources.noCompress`), so they are memory-mapped straight from the
 * APK — extracting them to filesDir would double the storage use and stall the
 * first run. Detection and OCR are downloaded instead, and are mapped from
 * `Lemon MTL/Models`.
 *
 * [threads] comes from the Threading setting; the interpreter splits its large
 * kernels across that many cores. The count is chosen by `Threading`, not here,
 * so one place owns the device limits.
 */
object ModelLoader {

    fun open(context: Context, name: String, threads: Int): Interpreter {
        val count = threads.coerceAtLeast(1)
        PipelineLog.line("model $name threads=$count")
        val options = Interpreter.Options()
            .setNumThreads(count)
            .setUseXNNPACK(true)

        // A model the app downloaded lives in Lemon MTL/Models and is mapped from
        // there; the ones still bundled come out of the APK below.
        ModelLibrary.fileFor(name)?.let { file ->
            val mapped = FileInputStream(file).channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
            return Interpreter(mapped, options)
        }

        runCatching {
            context.assets.openFd("models/$name").use { descriptor ->
                FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                    channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        descriptor.startOffset,
                        descriptor.declaredLength,
                    )
                }
            }
        }.getOrNull()?.let { buffer -> return Interpreter(buffer, options) }

        // Compressed asset (should not happen): extract once, then map the file.
        val target = File(context.filesDir, "models/$name")
        if (!target.exists() || target.length() == 0L) {
            target.parentFile?.mkdirs()
            context.assets.open("models/$name").use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }
        val mapped = FileInputStream(target).channel.use { channel ->
            channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
        }
        return Interpreter(mapped, options)
    }
}
