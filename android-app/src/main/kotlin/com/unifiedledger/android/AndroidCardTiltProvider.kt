package com.unifiedledger.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.ui.shell.CardTilt
import com.unifiedledger.ui.shell.CardTiltProvider
import com.unifiedledger.ui.shell.CardTiltRegistration
import com.unifiedledger.ui.shell.NoopCardTiltRegistration
import com.unifiedledger.ui.shell.cardTiltFromRotationMatrix
import com.unifiedledger.ui.shell.cardTiltFromUpVector
import com.unifiedledger.ui.shell.remapTiltForDisplay

/**
 * Lifecycle-aware Android tilt source.
 *
 * Availability is checked once against SensorManager (rotation vector preferred, accelerometer
 * fallback). Registration only happens while the shared tilt sampler allows it; leaving the card,
 * backgrounding the app, opening a sheet or enabling reduced motion unregisters immediately. The
 * provider keeps at most one sensor listener and remaps tilt into the current display rotation so a
 * portrait/landscape switch never reverses the highlight direction.
 */
internal class AndroidCardTiltProvider(
    context: Context,
) : CardTiltProvider {
    private val hostContext: Context = context
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val rotationVectorSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelerometerSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val activeSensor: Sensor? = rotationVectorSensor ?: accelerometerSensor

    override val available: Boolean = activeSensor != null

    private var foregroundState by mutableStateOf(false)

    override val foreground: Boolean get() = foregroundState

    private val foregroundListeners = mutableSetOf<(Boolean) -> Unit>()
    private var eventListener: SensorEventListener? = null
    private var registrationToken: Any? = null
    private var smoothedTilt: CardTilt = CardTilt.Neutral
    private val rotationMatrix = FloatArray(9)

    internal var activeListenerCount: Int = 0
        private set

    /** Called from the Activity lifecycle; immediately lifts the hardware listener on background. */
    fun setForeground(value: Boolean) {
        if (foregroundState == value) return
        foregroundState = value
        foregroundListeners.toList().forEach { listener -> listener(value) }
        if (!value) unregisterActive()
    }

    override fun observeForeground(listener: (Boolean) -> Unit): CardTiltRegistration {
        foregroundListeners += listener
        return CardTiltRegistration { foregroundListeners.remove(listener) }
    }

    override fun register(listener: (CardTilt) -> Unit): CardTiltRegistration {
        val sensor = activeSensor
        val manager = sensorManager
        if (sensor == null || manager == null || !foregroundState) return NoopCardTiltRegistration
        unregisterActive()
        val token = Any()
        smoothedTilt = CardTilt.Neutral
        val newListener =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    if (registrationToken !== token) return
                    val raw = readTilt(event) ?: return
                    val remapped = remapTiltForDisplay(raw, currentDisplayQuarterTurns())
                    smoothedTilt =
                        CardTilt.of(
                            smoothedTilt.x + (remapped.x - smoothedTilt.x) * SMOOTHING_FACTOR,
                            smoothedTilt.y + (remapped.y - smoothedTilt.y) * SMOOTHING_FACTOR,
                        )
                    listener(smoothedTilt)
                }

                override fun onAccuracyChanged(
                    sensor: Sensor?,
                    accuracy: Int,
                ) = Unit
            }
        val registered =
            runCatching {
                manager.registerListener(newListener, sensor, SensorManager.SENSOR_DELAY_GAME)
            }.getOrDefault(false)
        if (!registered) return NoopCardTiltRegistration
        eventListener = newListener
        registrationToken = token
        activeListenerCount += 1
        return CardTiltRegistration {
            if (registrationToken === token) unregisterActive()
        }
    }

    private fun unregisterActive() {
        val active = eventListener
        eventListener = null
        registrationToken = null
        if (active != null) {
            runCatching { sensorManager?.unregisterListener(active) }
            activeListenerCount = (activeListenerCount - 1).coerceAtLeast(0)
        }
    }

    private fun readTilt(event: SensorEvent): CardTilt? =
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR ->
                runCatching {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    cardTiltFromRotationMatrix(rotationMatrix)
                }.getOrNull()
            Sensor.TYPE_ACCELEROMETER -> {
                val values = event.values
                if (values.size < 3) null else cardTiltFromUpVector(values[0], values[1], values[2])
            }
            else -> null
        }

    private fun currentDisplayQuarterTurns(): Int =
        when (runCatching { hostContext.display?.rotation ?: Surface.ROTATION_0 }.getOrDefault(Surface.ROTATION_0)) {
            Surface.ROTATION_90 -> 1
            Surface.ROTATION_180 -> 2
            Surface.ROTATION_270 -> 3
            else -> 0
        }

    private companion object {
        const val SMOOTHING_FACTOR: Float = 0.28f
    }
}
