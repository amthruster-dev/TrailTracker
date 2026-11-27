package com.trailtracker.app

import android.app.*
import android.content.Intent
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground service that logs GPS fixes at low frequency to conserve
 * battery. Uses the native GPS_PROVIDER directly (not Google's Fused
 * Location Provider) so fixes keep coming straight from the GNSS chip with
 * no dependency on Google Play Services or any network/cell connection —
 * this is what makes tracking actually work out on trail with no signal.
 */
class TrackingService : Service() {

    private lateinit var locationManager: LocationManager
    private var locationListener: LocationListener? = null

    companion object {
        const val CHANNEL_ID = "trail_tracking_channel"
        const val NOTIF_ID = 1001

        // Low-power defaults: update every 15s.
        const val INTERVAL_MS = 15_000L
        const val MIN_DISTANCE_METERS = 0f
    }

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotification("Tracking trail..."))
        startLocationUpdates()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onNewFix(location)
            }
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }
        locationListener = listener

        try {
            locationManager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER,
                INTERVAL_MS,
                MIN_DISTANCE_METERS,
                listener
            )
        } catch (e: SecurityException) {
            stopSelf()
        } catch (e: IllegalArgumentException) {
            // Device has no GPS_PROVIDER at all.
            stopSelf()
        }
    }

    private fun onNewFix(location: Location) {
        TrackLog.appendPoint(this, location)
        SetPointManager.current(this)?.let { setPoint ->
            val distance = location.distanceTo(setPoint)
            val bearing = location.bearingTo(setPoint)
            updateNotification("Dist to set point: ${distance.toInt()} m, bearing ${bearing.toInt()}°")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Trail Tracking", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Trail Tracker")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()

    private fun updateNotification(text: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(NOTIF_ID, buildNotification(text))
    }

    override fun onDestroy() {
        super.onDestroy()
        locationListener?.let { locationManager.removeUpdates(it) }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
