package lemon.mtl.vm

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Work that outlives the activity, and the hand-off a reopened app reads.
 *
 * A run would otherwise be owned by the view model, and Android clears that
 * view model when the task is swiped from Recents: its scope cancels the run
 * with it. The run's job and the run-log writer live on [scope] instead, so the
 * foreground service can keep the process while the run finishes. [keepAlive]
 * is set when the task goes away while a run is executing. A new view model
 * then shows the finishing screen and starts nothing until [workFinished]
 * calls its watcher; [stopAll] is what that screen's Stop button uses.
 *
 * This is deliberately about runs and not the whole editor: the open project's
 * state still belongs to its view model. The finishing screen exists so a
 * reopened app never edits a project while the old run is writing its pages.
 */
internal object BackgroundRuns {

    /**
     * What the read-only banner shows of a detached run: the share of its stages
     * finished, the page it is on, and whether it is waiting behind another
     * session or a later plan in the same batch (1.280, 1.577).
     */
    internal data class RunProgress(
        val fraction: Float,
        val page: Int,
        val pages: Int,
        val queued: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun launch(
        context: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext,
        start: kotlinx.coroutines.CoroutineStart = kotlinx.coroutines.CoroutineStart.DEFAULT,
        block: suspend CoroutineScope.() -> Unit,
    ): Job = scope.launch(context, start, block = block)

    /** The view model that owns the work; only it publishes progress. */
    @Volatile
    private var owner: Any? = null

    /** A run is executing now: not paused at a gate and not queued. */
    @Volatile
    var executing = false
        private set

    /** A run was left behind by a swiped task and is still being worked on. */
    @Volatile
    var keepAlive = false
        private set

    /** e.g. "Processing aoi 3", for the finishing screen. */
    @Volatile
    var label = ""
        private set

    /** The session currently holding the pipeline, so a waiting one reads queued. */
    @Volatile
    private var activeId: String? = null

    /**
     * The projects the runs still executing have left to write. A reopened app
     * opens these read-only: the old run owns their pages until it finishes. A
     * plan whose turn has finished is left out (1.561).
     */
    fun projectIds(): Set<String> = synchronized(sessions) {
        sessions.asSequence()
            .filter { !it.stopped }
            .flatMap { session ->
                session.plans.asSequence()
                    .filter { it.projectId !in session.completedPlans }
                    .map { it.projectId }
            }
            .toSet()
    }

    /**
     * How far the run writing [projectId] has got, and which of its pages it is
     * on: the read-only banner shows both. The sessions are the detached run's
     * own, so a reopened app reads real progress without a second process or a
     * file (1.277). Returns null once that project's plan is completed (1.561).
     * The page is the first one with a stage left, since a run works its plan
     * in order (1.280).
     */
    fun progressFor(projectId: String): RunProgress? = synchronized(sessions) {
        val session = sessions.firstOrNull { live ->
            !live.stopped && live.plans.any {
                it.projectId == projectId && it.projectId !in live.completedPlans
            }
        } ?: return null
        var done = 0
        var total = 0
        var pagesDone = 0
        var pages = 0
        for (plan in session.plans) {
            if (plan.projectId != projectId || plan.projectId in session.completedPlans) continue
            for (pageId in plan.pageIds) {
                pages++
                total += session.stages.size
                // A page that failed and was skipped is done with for this pass:
                // the run moves on and reports it in the pause banner, so the
                // page number must move with it (1.281).
                if (pageId in session.failedPages) {
                    done += session.stages.size
                    pagesDone++
                    continue
                }
                val here = session.stages.count { stage ->
                    session.key(projectId, pageId, stage) in session.finished
                }
                done += here
                if (here == session.stages.size) pagesDone++
            }
        }
        if (total == 0) null
        else {
            val sessionActive = session.id == activeId &&
                session.job?.isActive == true &&
                !session.paused &&
                !session.atGate
            val currentPlanId = if (sessionActive) {
                val active = session.activePlanId
                val stillActive = active != null &&
                    session.plans.any { it.projectId == active } &&
                    active !in session.completedPlans
                if (stillActive) {
                    active
                } else {
                    session.plans.firstOrNull { it.projectId !in session.completedPlans }?.projectId
                }
            } else {
                null
            }
            val waiting = session.job?.isActive == true && !session.paused && !session.atGate
            RunProgress(
                fraction = done.toFloat() / total,
                page = (pagesDone + 1).coerceAtMost(pages),
                pages = pages,
                // A plan waiting behind the active plan of its own batch is
                // queued just like a whole session waiting behind another.
                queued = waiting && (!sessionActive || (currentPlanId != null && currentPlanId != projectId)),
            )
        }
    }

    /** What a Stop from the finishing screen cancels. */
    private val sessions = ArrayList<RunSession>()

    private var watcherToken: Any? = null
    private var watcher: (() -> Unit)? = null

    /** Records the live state and the sessions a Stop would stop. */
    fun publish(owner: Any, running: RunSession?, label: String, all: List<RunSession>) {
        // A detached run's owner keeps publishing; a new view model in the same
        // process must not blank "executing" with its empty session list.
        if (keepAlive && this.owner !== owner) return
        this.owner = owner
        executing = running != null
        activeId = running?.id
        this.label = label
        synchronized(sessions) {
            sessions.clear()
            sessions.addAll(all)
        }
    }

    /** The task is going away: keep the run if one is executing. */
    fun detach(owner: Any) {
        if (!executing) return
        if (this.owner == null) this.owner = owner
        keepAlive = true
    }

    /** The service's onTaskRemoved: the activity may be gone before onCleared. */
    fun markDetached() {
        if (executing) keepAlive = true
    }

    fun watch(token: Any, observer: (() -> Unit)?) {
        watcherToken = token
        watcher = observer
    }

    fun unwatch(token: Any) {
        if (watcherToken === token) {
            watcherToken = null
            watcher = null
        }
    }

    /** The owning view model's last run stopped: let a reopened app take over. */
    fun workFinished() {
        if (!keepAlive) return
        keepAlive = false
        executing = false
        activeId = null
        owner = null
        synchronized(sessions) { sessions.clear() }
        watcher?.invoke()
    }

    /**
     * Stops the runs left behind. Their own finish path removes the log, plays
     * the chime and stops the service; false means there was nothing to stop.
     */
    fun stopAll(): Boolean {
        val copy = synchronized(sessions) { sessions.toList() }
        if (copy.isEmpty()) return false
        for (session in copy) {
            session.stopped = true
            session.paused = false
            session.job?.cancel()
        }
        return true
    }

    /** Close Lemon MTL: the process kill is what ends the work; drop the hand-off. */
    fun abandon() {
        keepAlive = false
        executing = false
        activeId = null
        owner = null
        synchronized(sessions) { sessions.clear() }
        watcherToken = null
        watcher = null
    }
}
