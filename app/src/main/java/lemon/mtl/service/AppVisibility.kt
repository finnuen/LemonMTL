package lemon.mtl.service

/**
 * Whether an activity is on screen. Set by [lemon.mtl.MainActivity]'s
 * onStart/onStop and read when a run finishes, so a background completion can
 * post a silent notification while a foreground one only plays the chime.
 */
object AppVisibility {
    @Volatile
    var visible: Boolean = false
}
