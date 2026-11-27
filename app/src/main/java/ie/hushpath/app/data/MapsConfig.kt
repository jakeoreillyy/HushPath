package ie.hushpath.app.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import ie.hushpath.app.BuildConfig
import java.security.MessageDigest

/** True when a real Maps API key was configured in local.properties. Otherwise use mock routing. */
val hasMapsKey: Boolean get() = BuildConfig.MAPS_API_KEY.isNotEmpty()

/** The SHA-1 of the key this app is signed with, as Google's key restrictions expect it. Null if unreadable. */
fun appCertSha1(context: Context): String? = runCatching {
    val packageManager = context.packageManager
    val signature = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            .signatures?.firstOrNull()
    }
    signature?.let {
        MessageDigest.getInstance("SHA-1").digest(it.toByteArray()).joinToString("") { byte -> "%02X".format(byte) }
    }
}.getOrNull()
