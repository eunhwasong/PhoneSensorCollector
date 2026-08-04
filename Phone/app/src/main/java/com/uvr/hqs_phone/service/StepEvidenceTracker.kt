package com.uvr.hqs_phone.service

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import java.util.ArrayDeque

object StepEvidenceTracker : SensorEventListener {
    private const val TAG = "StepEvidenceTracker"
    private const val MAX_SAMPLE_AGE_MS = 15 * 60 * 1000L

    private data class StepSample(
        val timestampMs: Long,
        val totalSteps: Float,
    )

    private val lock = Any()
    private val samples = ArrayDeque<StepSample>()
    private var sensorManager: SensorManager? = null
    private var stepCounterSensor: Sensor? = null
    private var registered = false

    fun register(context: Context) {
        synchronized(lock) {
            if (registered) return

            val manager = context.applicationContext
                .getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val sensor = manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
            if (sensor == null) {
                Log.w(TAG, "TYPE_STEP_COUNTER is not available on this device")
                return
            }

            sensorManager = manager
            stepCounterSensor = sensor
            registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            Log.d(TAG, "Step counter registered=$registered")
        }
    }

    fun unregister() {
        synchronized(lock) {
            sensorManager?.unregisterListener(this)
            sensorManager = null
            stepCounterSensor = null
            registered = false
            samples.clear()
            Log.d(TAG, "Step counter unregistered")
        }
    }

    fun stepsBetween(startMs: Long, endMs: Long): Float? {
        if (endMs <= startMs) return null
        synchronized(lock) {
            val window = samples.filter { it.timestampMs in startMs..endMs }
            if (window.size < 2) return null
            return (window.last().totalSteps - window.first().totalSteps).coerceAtLeast(0f)
        }
    }

    fun hasWalkingEvidence(startMs: Long, endMs: Long, minSteps: Float): Boolean {
        val steps = stepsBetween(startMs, endMs) ?: return false
        return steps >= minSteps
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_STEP_COUNTER) return
        val now = System.currentTimeMillis()
        synchronized(lock) {
            samples.addLast(StepSample(timestampMs = now, totalSteps = event.values.firstOrNull() ?: return))
            val cutoff = now - MAX_SAMPLE_AGE_MS
            while (samples.isNotEmpty() && samples.first().timestampMs < cutoff) {
                samples.removeFirst()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
