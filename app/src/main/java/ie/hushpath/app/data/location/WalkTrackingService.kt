package ie.hushpath.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import ie.hushpath.app.MainActivity
import ie.hushpath.app.R
import ie.hushpath.app.core.RoutePoint

private const val CHANNEL_ID = "walk_tracking"
private const val NOTIFICATION_ID = 1
private const val FIX_INTERVAL_MS = 2_000L
private const val FIX_MIN_DISTANCE_M = 2f

/**
 * Keeps measuring the walk while the phone is locked or the app is in the background. Android only allows
 * that with a foreground service, which must show a notification for as long as it runs.
 */
class WalkTrackingService : Service() {

    private val tracker = WalkTracker.shared

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            tracker.onFix(
                RoutePoint(location.latitude, location.longitude),
                if (location.hasAccuracy()) location.accuracy else null
            )
        }

        // Android 10 and older have no default for these, so a missing one would crash when called.
        @Deprecated("Not called on newer versions")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    private val stepListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            tracker.onStepCounter(event.values[0].toLong())
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        startLocationUpdates()
        startStepCounting()
        // A killed service is not restarted: with no screen to end the walk it would track forever.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        getSystemService(LocationManager::class.java)?.removeUpdates(locationListener)
        getSystemService(SensorManager::class.java)?.unregisterListener(stepListener)
        super.onDestroy()
    }

    // ServiceCompat ignores the service type before Android 10, where it doesn't exist.
    @SuppressLint("InlinedApi")
    private fun startInForeground() {
        // Channels exist from Android 8. Older versions show the notification without one.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.walk_notification_channel), NotificationManager.IMPORTANCE_LOW)
            )
        }
        // Single top brings back the walk under way. Without it Android opens a second app on top, at Login.
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_directions_walk)
            .setContentTitle(getString(R.string.walk_notification_title))
            .setContentText(getString(R.string.walk_notification_text))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .build()
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        val manager = getSystemService(LocationManager::class.java) ?: return
        // Asked even while location is off, so fixes start once the user turns it on mid-walk. Only a phone
        // with no GPS at all is skipped, as asking it would throw.
        if (LocationManager.GPS_PROVIDER !in manager.allProviders) return
        try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, FIX_INTERVAL_MS, FIX_MIN_DISTANCE_M, locationListener, Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
            // Permission taken away meanwhile: the walk is then saved from its plan.
        }
    }

    // Counting steps needs its own permission. Without it, or without the sensor, steps are estimated.
    private fun startStepCounting() {
        // Before Android 10 the step sensor needs no permission.
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return
        val sensors = getSystemService(SensorManager::class.java) ?: return
        val counter = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        sensors.registerListener(stepListener, counter, SensorManager.SENSOR_DELAY_NORMAL)
    }

    companion object {
        /**
         * Does nothing without precise location: Android 14 refuses a location service without it, and a
         * service started this way that stops before going to the foreground crashes the app.
         */
        fun start(context: Context) {
            if (!hasPreciseLocationPermission(context)) return
            ContextCompat.startForegroundService(context, Intent(context, WalkTrackingService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WalkTrackingService::class.java))
        }
    }
}
