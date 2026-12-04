package lemon.mtl

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import lemon.mtl.service.AppVisibility
import lemon.mtl.ui.LemonApp
import lemon.mtl.vm.LemonViewModel

/**
 * Single activity. The view model owns everything that survives a rotation,
 * so nothing but the Compose tree is created here.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: LemonViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A mirrored screen stays useful while the API key is typed. The key is
        // censored by the field itself; no window in this app blocks screen
        // capture, and this clears a secure flag a device or library may have
        // added for a password field.
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        requestNotificationPermission()
        setContent {
            LemonApp(
                vm = viewModel,
                // Closing is a pause, not a stop: the run log is kept, the jobs
                // are cancelled, the notification is removed, and the process
                // ends so no worker survives it.
                onQuit = {
                    finishAffinity()
                    android.os.Process.killProcess(android.os.Process.myPid())
                },
            )
        }
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
    }

    /**
     * Hand touch samples to the view as they arrive instead of batching them to
     * the next frame. A drawing app wants every move of a held brush; the
     * default batching made the first part of a stroke wait for a frame, which
     * a mouse through screen mirroring does not show.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            window.decorView.requestUnbufferedDispatch(event)
        }
        return super.dispatchTouchEvent(event)
    }

    /**
     * Saving on stop, not on destroy: Android may kill a backgrounded process
     * without calling onDestroy, and the debounced save may still be pending.
     * The undo histories are written here for the same reason - the open
     * project's, and the closed projects' that only the session map holds - so
     * a kill after Home loses at most the last second of the stack.
     */
    override fun onStop() {
        AppVisibility.visible = false
        viewModel.flushForBackground()
        super.onStop()
    }

    /** A foreground service may not post its progress without this on 13+. */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
    }

    private companion object {
        const val REQUEST_NOTIFICATIONS = 41
    }
}
