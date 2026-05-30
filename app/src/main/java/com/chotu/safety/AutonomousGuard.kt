package com.chotu.safety

import android.util.Log
import com.chotu.voice.TtsEngine
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AutonomousGuard @Inject constructor(
    private val ttsEngine: TtsEngine
) {
    private val redZonePackages = setOf(
        "com.phonepe.app",
        "com.google.android.apps.nbu.paisa.user",
        "com.paytm",
        "com.android.settings"
    )

    fun isRedZone(packageName: String): Boolean {
        return packageName in redZonePackages
    }

    fun shouldNarrate(packageName: String): Boolean {
        return isRedZone(packageName)
    }

    suspend fun narrateAndWait(
        action: String,
        amount: String?,
        onInterrupt: () -> Unit
    ) {
        delay(3000)

        val narrationText = buildString {
            append("Authorizing $action")
            if (amount != null) {
                append(" for $amount")
            }
            append(". Speak STOP to cancel.")
        }

        Log.d(TAG, "Red Zone narration: $narrationText")

        try {
            ttsEngine.speak(narrationText, "en")
        } catch (e: Exception) {
            Log.e(TAG, "TTS failed during narration: ${e.message}")
        }

        delay(5000)
    }

    companion object {
        private const val TAG = "AutonomousGuard"
    }
}
