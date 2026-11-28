package lemon.mtl.ai

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.providers.NNAPIFlags
import java.io.File
import java.util.EnumSet

/**
 * ONNX Runtime session creation with hardware acceleration and a per-stage
 * fallback chain.
 *
 * Every stage is an ONNX graph now, so one factory covers detection, the OCR
 * prefill (the dense vision tower) and inpainting. The OCR decoder stays on CPU
 * because an autoregressive token loop is launch-latency bound; putting it on a
 * GPU makes it slower.
 *
 * The chain is NNAPI (GPU/NPU) → XNNPACK (vectorised ARM CPU) → default CPU.
 * A failure is scoped to the stage: detection falling back does not disable the
 * inpainting. The emulator never tries NNAPI, because its SwiftShader/ANGLE
 * translation layer is a driver quirk waiting to happen.
 *
 * A native driver crash takes the process down before Kotlin can catch it. The
 * `pending_<stage>` flag is written just before a hardware session is created
 * and cleared after the first successful inference; if the app starts with the
 * flag still set, the previous process died there and that stage is blacklisted
 * on this device until the user switches acceleration back to Auto.
 */
object Hardware {

    private const val PREFS = "lemon_hardware"

    private var prefs: SharedPreferences? = null

    private val stages = listOf("layout_detection", "ocr_encoder", "lama_inpaint")

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            for (stage in stages) {
                if (p.getBoolean("pending_$stage", false)) {
                    // The process died between opening a hardware session and
                    // the first completed inference.
                    p.edit()
                        .putBoolean("disabled_$stage", true)
                        .putBoolean("pending_$stage", false)
                        .apply()
                    PipelineLog.line("hardware: $stage blacklisted after a previous crash")
                }
            }
            prefs = p
        }
    }

    fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.startsWith("unknown") ||
            Build.MODEL.contains("google_sdk") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("Android SDK built for x86") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu")

    fun accelerated(stage: String): Boolean = prefs?.getBoolean("disabled_$stage", false) != true

    /** Set just before a native accelerator is created; cleared by [runOk]. */
    fun begin(stage: String) {
        prefs?.edit()?.putBoolean("pending_$stage", true)?.apply()
    }

    fun disable(stage: String, reason: String) {
        PipelineLog.line("hardware: disabling NNAPI for $stage — $reason")
        prefs?.edit()?.putBoolean("disabled_$stage", true)?.apply()
        prefs?.edit()?.putBoolean("pending_$stage", false)?.apply()
    }

    /** The first inference on an accelerated session worked; stop the crash-loop guard. */
    fun runOk(stage: String) {
        if (prefs?.getBoolean("pending_$stage", false) == true) {
            prefs?.edit()?.putBoolean("pending_$stage", false)?.apply()
        }
    }

    /** The user switched back to Auto: forget the per-stage blacklist. */
    fun reset() {
        val editor = prefs?.edit() ?: return
        for (stage in stages) {
            editor.putBoolean("disabled_$stage", false)
            editor.putBoolean("pending_$stage", false)
        }
        editor.apply()
        PipelineLog.line("hardware: acceleration guard reset")
    }

    data class ManagedSession(
        val session: OrtSession,
        val backend: String,
        val accelerated: Boolean,
    ) : AutoCloseable {
        override fun close() {
            runCatching { session.close() }
        }
    }

    /**
     * Opens [model] for [stage]. [auto] is the Settings choice; an explicit
     * `CPU only` and the emulator both skip NNAPI. XNNPACK is always tried as
     * the first CPU tier.
     */
    fun create(
        context: Context,
        model: File,
        stage: String,
        threads: Int,
        auto: Boolean,
    ): ManagedSession {
        init(context)
        val count = threads.coerceAtLeast(1)
        val env = OrtEnvironment.getEnvironment()
        val tryNnapi = auto && !isEmulator() &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            accelerated(stage)

        if (tryNnapi) {
            // Set before the native call: a SIGSEGV here leaves this behind.
            prefs?.edit()?.putBoolean("pending_$stage", true)?.apply()
            var options: OrtSession.SessionOptions? = null
            try {
                options = OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    addNnapi(EnumSet.of(NNAPIFlags.USE_FP16))
                }
                val session = env.createSession(model.absolutePath, options)
                PipelineLog.line("hardware: $stage on NNAPI")
                return ManagedSession(session, "NNAPI", accelerated = true)
            } catch (t: Throwable) {
                prefs?.edit()?.putBoolean("pending_$stage", false)?.apply()
                disable(stage, "NNAPI init: ${t.message}")
            } finally {
                runCatching { options?.close() }
            }
        }

        // XNNPACK: vectorised CPU kernels; the safe first fallback.
        var xnnOptions: OrtSession.SessionOptions? = null
        try {
            xnnOptions = OrtSession.SessionOptions().apply {
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                setIntraOpNumThreads(count)
                addXnnpack(mapOf("intra_op_num_threads" to count.toString()))
            }
            val session = env.createSession(model.absolutePath, xnnOptions)
            PipelineLog.line("hardware: $stage on XNNPACK (threads=$count)")
            return ManagedSession(session, "XNNPACK", accelerated = false)
        } catch (t: Throwable) {
            PipelineLog.line("hardware: $stage XNNPACK failed: ${t.message}")
        } finally {
            runCatching { xnnOptions?.close() }
        }

        // Guaranteed baseline CPU.
        var cpuOptions: OrtSession.SessionOptions? = null
        try {
            cpuOptions = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(count)
            }
            val session = env.createSession(model.absolutePath, cpuOptions)
            PipelineLog.line("hardware: $stage on CPU (threads=$count)")
            return ManagedSession(session, "CPU", accelerated = false)
        } finally {
            runCatching { cpuOptions?.close() }
        }
    }

    /**
     * A session holder with a runtime fallback: if an accelerated session
     * throws or returns an invalid tensor, the stage is disabled and the same
     * block is retried once on a fresh CPU session.
     */
    class Holder(
        private val context: Context,
        private val model: File,
        val stage: String,
        private val threads: Int,
        private val auto: Boolean,
    ) {
        @Volatile
        private var current: ManagedSession? = null

        fun session(): ManagedSession {
            current?.let { return it }
            synchronized(this) {
                current?.let { return it }
                val opened = create(context, model, stage, threads, auto)
                current = opened
                return opened
            }
        }

        val backend: String get() = current?.backend ?: "not started"

        fun <T> run(validate: ((T) -> Boolean)? = null, block: (OrtSession) -> T): T {
            val opened = session()
            return try {
                val result = block(opened.session)
                if (opened.accelerated && validate != null && !validate(result)) {
                    throw IllegalStateException("$stage output failed its sanity check")
                }
                if (opened.accelerated) runOk(stage)
                result
            } catch (t: Throwable) {
                if (!opened.accelerated) throw t
                disable(stage, "runtime: ${t.message}")
                runCatching { opened.close() }
                current = null
                // Recreate on CPU and retry once; a CPU failure is a real error.
                val cpu = create(context, model, stage, threads, auto = false)
                current = cpu
                block(cpu.session)
            }
        }

        fun close() {
            runCatching { current?.close() }
            current = null
        }
    }
}
