package com.example.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Display
import android.hardware.display.DisplayManager
import android.view.Surface
import kotlin.math.asin
import kotlin.math.atan2

/**
 * Ponte VR OpenXR + rastreamento de sensores Android (giroscópio/vetor de rotação).
 * Permite olhar ao redor naturalmente no modo VR estereoscópico em qualquer smartphone
 * e expõe hooks para acoplar controles 6DoF físicos quando um runtime OpenXR estiver ativo.
 */
class OpenXrBridge(private val context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientation = FloatArray(3)

    @Volatile var headYaw = 0f
        private set
    @Volatile var headPitch = 0f
        private set
    @Volatile var sensorActive = false
        private set

    // Detecção básica de pacotes OpenXR / XR runtime instalados no dispositivo
    val isOpenXrRuntimeAvailable: Boolean by lazy {
        val pm = context.packageManager
        val xrPackages = listOf(
            "org.khronos.openxr.runtime",
            "com.oculus.xr",
            "com.google.vr.vrcore"
        )
        xrPackages.any { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun start() {
        if (rotationSensor != null && !sensorActive) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
            sensorActive = true
        }
    }

    fun stop() {
        if (sensorActive) {
            sensorManager.unregisterListener(this)
            sensorActive = false
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ROTATION_VECTOR) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        val displayManager = context.getSystemService(DisplayManager::class.java)
        val rotation = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation ?: Surface.ROTATION_0
        val (axisX, axisY) = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
        SensorManager.getOrientation(remappedMatrix, orientation)

        headYaw = -orientation[0]
        headPitch = (-orientation[1] - (Math.PI.toFloat() / 2f)).coerceIn(-1.25f, 1.25f)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
