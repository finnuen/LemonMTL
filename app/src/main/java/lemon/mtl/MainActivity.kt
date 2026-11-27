package lemon.mtl

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
        requestNotificationPermission()
        setContent {
            LemonApp(
                vm = viewModel,
                onQuit = {
                    // The quit button is an explicit "leave and stop
                    // everything": the service is stopped, the activity put
                    // away, and the process ended so no worker survives.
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
     * Saving on stop, not on destroy: Android may kill a backgrounded process
     * without calling onDestroy, and the debounced save may still be pending.
     */
    override fun onStop() {
        AppVisibility.visible = false
        viewModel.saveNow()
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
