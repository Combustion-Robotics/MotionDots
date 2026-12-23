package com.combustionrobotics.motiondots

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings.canDrawOverlays
import android.util.Log
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

/** Keeps the dots on top of every app. In Automatic mode they only show while riding in a vehicle. */
class OverlayService : Service(), SensorEventListener, SharedPreferences.OnSharedPreferenceChangeListener {

    private lateinit var settings: Settings
    private lateinit var sensors: SensorManager
    private lateinit var windows: WindowManager
    private lateinit var display: Display

    private var engine = MotionEngine()
    private var view: DotsView? = null
    private var inVehicle = false
    private var detecting = false
    private val accel = FloatArray(3)
    private val gravity = FloatArray(3)
    private var lastSample = 0L
    private var fused = false

    private val events = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == VEHICLE_ACTION) {
                val last = ActivityTransitionResult.extractResult(intent)?.transitionEvents?.lastOrNull() ?: return
                inVehicle = last.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER
            }
            refresh()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        sensors = getSystemService(SensorManager::class.java)
        windows = getSystemService(WindowManager::class.java)
        display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val filter = IntentFilter(VEHICLE_ACTION).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(events, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @SuppressLint("UnspecifiedRegisterReceiverFlag")
            registerReceiver(events, filter)
        }
        settings.prefs.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification())
        }
        refresh()
        return START_STICKY
    }

    override fun onDestroy() {
        settings.prefs.unregisterOnSharedPreferenceChangeListener(this)
        unregisterReceiver(events)
        stopDetecting()
        hide()
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        if (key == "mode") refresh() else view?.reload()
    }

    private fun refresh() {
        val mode = settings.mode
        if (mode == Mode.OFF || !canDrawOverlays(this)) {
            stopSelf()
            return
        }
        if (mode == Mode.AUTOMATIC) startDetecting() else stopDetecting()
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (screenOn && (mode == Mode.ON || inVehicle)) show() else hide()
    }

    // region Dots

    private fun show() {
        if (view != null) return
        val v = DotsView(this, settings) { engine.vx to engine.vy }
        val params = LayoutParams(
            LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCHABLE or
                LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        params.title = "MotionDots"
        if (Build.VERSION.SDK_INT >= 31) {
            // Above this opacity Android blocks touches to the app underneath.
            params.alpha = getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        }
        if (Build.VERSION.SDK_INT >= 30) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            params.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        windows.addView(v, params)
        view = v

        engine = MotionEngine()
        lastSample = 0L
        gravity.fill(0f)
        val linear = sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val up = sensors.getDefaultSensor(Sensor.TYPE_GRAVITY)
        fused = linear != null && up != null
        if (fused) {
            sensors.registerListener(this, up, SAMPLE_US)
            sensors.registerListener(this, linear, SAMPLE_US)
        } else {
            sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SAMPLE_US)
        }
    }

    private fun hide() {
        val v = view ?: return
        sensors.unregisterListener(this)
        windows.removeView(v)
        view = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_GRAVITY) {
            toScreenAxes(e.values, gravity)
            return
        }
        val dt = if (lastSample == 0L) 0f else (e.timestamp - lastSample) / 1e9f
        lastSample = e.timestamp
        toScreenAxes(e.values, accel)
        if (!fused) {
            // No gyroscope: treat the slow part of the accelerometer signal as gravity.
            val k = if (dt == 0f) 1f else (dt / 4f).coerceAtMost(1f)
            for (i in 0..2) {
                gravity[i] += k * (accel[i] - gravity[i])
                accel[i] -= gravity[i]
            }
        }
        engine.update(accel, gravity, dt)
        if (engine.moving) view?.wake()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    /** Sensors use the phone's natural axes, so rotate them to match how the screen is held. */
    private fun toScreenAxes(v: FloatArray, out: FloatArray) {
        val x = v[0]
        val y = v[1]
        when (display.rotation) {
            Surface.ROTATION_90 -> { out[0] = -y; out[1] = x }
            Surface.ROTATION_180 -> { out[0] = -x; out[1] = -y }
            Surface.ROTATION_270 -> { out[0] = y; out[1] = -x }
            else -> { out[0] = x; out[1] = y }
        }
        out[2] = v[2]
    }

    // endregion
    // region Vehicle detection

    private fun vehicleIntent() = PendingIntent.getBroadcast(
        this,
        0,
        Intent(VEHICLE_ACTION).setPackage(packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    )

    @SuppressLint("MissingPermission")
    private fun startDetecting() {
        if (detecting) return
        detecting = true
        val transitions = listOf(
            ActivityTransition.ACTIVITY_TRANSITION_ENTER,
            ActivityTransition.ACTIVITY_TRANSITION_EXIT,
        ).map {
            ActivityTransition.Builder()
                .setActivityType(DetectedActivity.IN_VEHICLE)
                .setActivityTransition(it)
                .build()
        }
        ActivityRecognition.getClient(this)
            .requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), vehicleIntent())
            .addOnFailureListener {
                Log.w("MotionDots", "Vehicle detection unavailable", it)
                detecting = false
            }
    }

    @SuppressLint("MissingPermission")
    private fun stopDetecting() {
        if (!detecting) return
        detecting = false
        inVehicle = false
        ActivityRecognition.getClient(this).removeActivityTransitionUpdates(vehicleIntent())
    }

    // endregion

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("overlay", getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, "overlay")
            .setSmallIcon(R.drawable.ic_motion_dots)
            .setContentTitle(getString(R.string.app_name))
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val VEHICLE_ACTION = "com.combustionrobotics.motiondots.VEHICLE"
        private const val SAMPLE_US = 16_667

        /** Saves the mode. The service must be started from a visible screen or after boot. */
        fun apply(context: Context, mode: Mode) {
            Settings(context).mode = mode
            if (mode != Mode.OFF && canDrawOverlays(context)) {
                context.startForegroundService(Intent(context, OverlayService::class.java))
            }
            ModeTile.update(context)
        }
    }
}
