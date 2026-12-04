package lemon.mtl.ai

import android.content.Context
import org.tensorflow.lite.Interpreter
import lemon.mtl.model.ModelLibrary
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.channels.FileChannel

/**
 * Opens the TFLite detection graph from the downloaded model folder.
 *
 * The APK carries no model: the layout graph is a download and is mapped from
 * `Lemon MTL/Models`. The asset fallback is kept for a build that bundles a
 * graph; this one has no `assets/models` file to find.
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

        // A downloaded model lives in Lemon MTL/Models and is mapped from
        // there; a build that bundles one falls through to assets/models below.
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
