package com.example.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.atan2

data class ParallaxTilt(
    val rollX: Float = 0f,
    val pitchY: Float = 0f
)

val LocalParallaxTilt = compositionLocalOf { ParallaxTilt() }

object GyroParallaxMath {
    fun remapRotationAxes(displayRotation: Int): Pair<Int, Int> {
        return when (displayRotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
    }

    fun normalizeTilt(rawRad: Float, maxRangeRad: Float = 0.45f): Float {
        return (rawRad / maxRangeRad).coerceIn(-1f, 1f)
    }
}

@Composable
fun rememberParallaxTilt(enabled: Boolean): ParallaxTilt {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    var tilt by remember { mutableStateOf(ParallaxTilt()) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isResumed = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> false
                else -> isResumed
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(enabled, isResumed) {
        if (!enabled || !isResumed) {
            tilt = ParallaxTilt()
            return@DisposableEffect onDispose {}
        }

        val appCtx = context.applicationContext
        val sensorManager = runCatching { appCtx.getSystemService(SensorManager::class.java) }.getOrNull()
        val displayManager = runCatching { appCtx.getSystemService(DisplayManager::class.java) }.getOrNull()
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            tilt = ParallaxTilt()
            return@DisposableEffect onDispose {}
        }

        val rotMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var baselinePitch: Float? = null
        var smoothX = 0f
        var smoothY = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
                var rawRoll = 0f
                var rawPitch = 0f

                if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                    val (axisX, axisY) = GyroParallaxMath.remapRotationAxes(rotation)
                    SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remappedMatrix)
                    SensorManager.getOrientation(remappedMatrix, orientation)
                    rawPitch = orientation[1]
                    rawRoll = orientation[2]
                } else {
                    val ax = event.values.getOrNull(0) ?: 0f
                    val ay = event.values.getOrNull(1) ?: 0f
                    val az = event.values.getOrNull(2) ?: 9.8f
                    rawRoll = atan2(-ax, az)
                    rawPitch = atan2(ay, az)
                }

                if (baselinePitch == null) {
                    baselinePitch = rawPitch
                }
                val relPitch = rawPitch - (baselinePitch ?: rawPitch)
                val targetX = GyroParallaxMath.normalizeTilt(rawRoll)
                val targetY = GyroParallaxMath.normalizeTilt(relPitch)

                smoothX += (targetX - smoothX) * 0.16f
                smoothY += (targetY - smoothY) * 0.16f
                tilt = ParallaxTilt(rollX = smoothX, pitchY = smoothY)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        runCatching {
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }

        onDispose {
            runCatching { sensorManager.unregisterListener(listener) }
        }
    }

    return tilt
}
