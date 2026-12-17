package lemon.mtl.service

/**
 * Bridges the foreground notification's Pause / Resume / Stop actions to the
 * view model that owns the work. The service stays alive across a swiped task
 * with the old owner's handler still registered; a new view model only
 * registers when it owns the work or nothing is left behind.
 */
object ProcessingControls {

    interface Handler {
        fun pauseRun(): Boolean
        fun resumeRun(): Boolean
        fun stopWork(): Boolean
    }

    @Volatile
    private var owner: Any? = null

    @Volatile
    private var handler: Handler? = null

    fun register(owner: Any, handler: Handler) {
        this.owner = owner
        this.handler = handler
    }

    fun unregister(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            handler = null
        }
    }

    fun pause(): Boolean = handler?.pauseRun() == true

    fun resume(): Boolean = handler?.resumeRun() == true

    fun stop(): Boolean = handler?.stopWork() == true
}
