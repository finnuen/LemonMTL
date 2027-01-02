package lemon.mtl.vm

import kotlinx.coroutines.Job
import lemon.mtl.ai.RunTiming
import lemon.mtl.domain.StageFailureTracker
import lemon.mtl.model.EffectiveRun
import lemon.mtl.model.Stage

/**
 * One project's share of a run: its pages, the layers a text-box run touches,
 * and the language pair and guidance that project runs with (1.210) - a batch
 * can translate into different languages, while the stage models are the
 * app's. The stage ticks are the session's: a batch runs what its sheet ticked.
 */
internal class RunPlan(
    val projectId: String,
    val projectName: String,
    val pageIds: List<String>,
    val textIds: Set<String>? = null,
    /** The project's own choices with Settings filling what it left unset. */
    val run: EffectiveRun? = null,
    /** Instruction profiles this plan reads; locked while the run is active (1.539). */
    val profileLocks: Set<String> = emptySet(),
)

/**
 * A run and everything needed to pause it or pick it up after Android killed
 * the process. One session may run; others stay paused.
 *
 * The page in flight is not tracked: a session is marked on the pages it
 * finished, once per stage, so a resume reruns only what is missing.
 */
internal class RunSession(
    val id: String,
    val plans: List<RunPlan>,
    val stages: Set<Stage>,
    /** True for a project-list batch run: record one pre-run undo entry per project. */
    val recordUndoOnRun: Boolean = false,
    /** Projects in this session whose pre-run undo entry has been saved. */
    val undoRecorded: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf()),
    @Volatile var paused: Boolean = false,
    @Volatile var stopped: Boolean = false,
    @Volatile var atGate: Boolean = false,
    /** Paused only because another run took the pipeline; resumes after it. */
    @Volatile var autoPaused: Boolean = false,
    var job: Job? = null,
    val finished: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf()),
    /**
     * Pages that did not finish in this run: an actual stage failure, a failed
     * save, or a page stopped at a given-up stage (1.568).
     */
    val failedPages: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf()),
    /**
     * Projects whose plan has finished its turn in this session without a
     * failed page or a stage given up before it (1.561, 1.566): their Running
     * label, locks and read-only view clear while the rest of the batch
     * continues.
     */
    val completedPlans: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf()),
    /**
     * The plan whose project is executing right now. A batch session is one
     * job, so this is what tells its current project (Running) from the later
     * plans waiting in the same session (In queue).
     */
    @Volatile var activePlanId: String? = null,
    /**
     * Consecutive failed pages per stage and the stages given up for this run
     * (1.566). A successful page resets that stage's streak; reaching the
     * tracker's limit gives the stage up for the rest of the run.
     */
    val stageFailures: StageFailureTracker = StageFailureTracker(),
    /** The first skipped page's reason, for the paused banner (1.249). */
    @Volatile var failureNote: String? = null,
    /** The mask dilation this run fills with, fixed when it starts. */
    val maskDilation: Int,
    /** True when that value came from the run sheet's one-run draft. */
    val oneRunDilation: Boolean = false,
    /** Active work counts and stage times for About → Run timing summary. */
    val timing: RunTiming = RunTiming(),
    /** Final text-box count per planned page, keyed project/page, across resumes. */
    val textBoxCounts: MutableMap<String, Int> = HashMap(),
) {
    val total: Int get() = plans.sumOf { it.pageIds.size }

    /** A textbox run is short and not worth a log entry to resume. */
    val loggable: Boolean get() = plans.all { it.textIds == null }

    /**
     * `project/page/stage`: a page is finished only once every selected
     * stage has run on it, so a run killed after detection resumes with
     * its OCR and inpainting still pending. A key with one slash is the
     * older page-level form, read by `restoreRuns` as all stages done.
     */
    fun key(projectId: String, pageId: String, stage: Stage): String =
        "$projectId/$pageId/${stage.name}"
}
