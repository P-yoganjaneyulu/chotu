package com.chotu.hotword.vad

/**
 * Configuration constants for WebRTC VAD (Voice Activity Detection).
 */
object VadConfig {
    /** WebRTC VAD requires 10ms, 20ms, or 30ms frames at 16kHz */
    const val FRAME_SIZE_MS = 20
    const val FRAME_SIZE_SAMPLES = 320  // 16000 * 20 / 1000
    
    /** VAD aggressiveness levels (0-3) */
    const val AGGRESSIVENESS = 3  // VERY_AGGRESSIVE
    
    /** Minimum consecutive speech frames to detect voice */
    const val SPEECH_FRAMES_REQUIRED = 2
    
    /** Minimum consecutive silence frames to detect end of speech */
    const val SILENCE_FRAMES_REQUIRED = 5
    
    /** Minimum speech frames to confirm an utterance */
    const val MIN_UTTERANCE_FRAMES = 5
    
    /** Energy threshold for energy-based VAD fallback (normalized 0-1) */
    const val ENERGY_THRESHOLD = 0.02f
    
    /** Frame count between VAD checks (process every Nth frame) */
    const val VAD_FRAME_SKIP = 1
    
    /**
     * VAD operating modes with different trade-offs between
     * false positives and false negatives.
     */
    enum class VadMode(val value: Int, val description: String) {
        /** Most aggressive - least false negatives, most false positives */
        QUALITY(0, "Quality - lowest probability of clipping, highest false positive rate"),
        
        /** Low bit rate - balanced */
        LOW_BITRATE(1, "Low bitrate - balanced"),
        
        /** Aggressive - more aggressive filtering */
        AGGRESSIVE(2, "Aggressive - higher probability of clipping, fewer false positives"),
        
        /** Very aggressive - least false positives, most false negatives */
        VERY_AGGRESSIVE(3, "Very aggressive - highest probability of clipping, lowest false positive rate")
    }
}
