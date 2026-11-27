package lemon.mtl.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import java.io.File

/**
 * One answer to "may the app use phone storage?", so projects, fonts and the
 * settings mirror cannot disagree about it.
 *
 * Android 11+ gates it with "All files access"; on 8 and 9 the runtime write
 * permission is the gate. Getting this wrong is what made the settings mirror
 * silently skip those older versions while projects already lived outside.
 */
object PhoneStorage {

    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** `Koharu`'s replacement: the folder beside the phone's other documents. */
    fun root(context: Context): File =
        File(Environment.getExternalStorageDirectory(), "Lemon MTL")
}
