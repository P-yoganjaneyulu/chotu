package com.chotu.sensors

import android.content.Context
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SensorFabric @Inject constructor(
    private val screenSensor: ScreenSensor,
    private val voiceSensor: VoiceSensor,
    private val worldSensor: WorldSensor,
    private val signalSensor: SignalSensor
) {
    fun startAll(context: Context) {
        worldSensor.start(context)
        signalSensor.start(context)
    }

    fun stopAll(context: Context) {
        worldSensor.stop(context)
        signalSensor.stop(context)
        // Clean up voice sensor to prevent memory leaks
        voiceSensor.destroy()
        // Clean up screen sensor to prevent memory leaks
        screenSensor.stop()
    }
}
