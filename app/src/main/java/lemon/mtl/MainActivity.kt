package lemon.mtl

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
        // A recreated activity gets its intent again; only a fresh launch
        // should act on the CSV it carries.
        if (savedInstanceState == null) handleCsvIntent(intent)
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

    /** singleTop: an "Open with" while the app is running arrives here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCsvIntent(intent)
    }

    /**
     * Hands a VIEWed CSV to the view model once: the data is cleared so a
     * recreation cannot import it twice.
     */
    private fun handleCsvIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        intent.data = null
        viewModel.openCsv(uri)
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
