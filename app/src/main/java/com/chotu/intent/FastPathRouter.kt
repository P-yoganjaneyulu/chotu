package com.chotu.intent

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min

/**
 * Fast-path command router for common voice commands.
 * Provides O(1) lookup for ~200 pre-loaded commands without VLM involvement.
 *
 * Performance target: <5ms lookup, <50ms execution.
 * Per research §5: ~50ms vs ~675ms for common commands.
 *
 * Commands are organized by category:
 * - Navigation: go home, go back, etc.
 * - System: volume, brightness, etc.
 * - Media: play, pause, next, etc.
 * - Gestures: scroll, swipe, refresh
 */
class FastPathRouter {

    // Pre-compiled HashMap for O(1) lookup
    private val commandMap = ConcurrentHashMap<String, FastPathAction>()
    private val aliasMap = ConcurrentHashMap<String, String>()

    // Statistics
    private var hitCount = 0
    private var missCount = 0

    init {
        initializeCommands()
    }

    /**
     * Initialize all fast-path commands.
     * Commands are pre-loaded for instant access.
     */
    private fun initializeCommands() {
        // Navigation commands
        addCategory("navigation", listOf(
            "go home" to FastPathAction(FastPathType.GO_HOME),
            "go to home" to FastPathAction(FastPathType.GO_HOME),
            "home screen" to FastPathAction(FastPathType.GO_HOME),
            "go back" to FastPathAction(FastPathType.GO_BACK),
            "back" to FastPathAction(FastPathType.GO_BACK),
            "return" to FastPathAction(FastPathType.GO_BACK),
            "go to settings" to FastPathAction(FastPathType.OPEN_SETTINGS),
            "open settings" to FastPathAction(FastPathType.OPEN_SETTINGS),
            "settings" to FastPathAction(FastPathType.OPEN_SETTINGS),
            "open recent" to FastPathAction(FastPathType.OPEN_RECENTS),
            "recent apps" to FastPathAction(FastPathType.OPEN_RECENTS),
            "switch app" to FastPathAction(FastPathType.OPEN_RECENTS),
            "close" to FastPathAction(FastPathType.CLOSE),
            "close app" to FastPathAction(FastPathType.CLOSE),
            "minimize" to FastPathAction(FastPathType.MINIMIZE),
            "minimise" to FastPathAction(FastPathType.MINIMIZE),
            "maximize" to FastPathAction(FastPathType.MAXIMIZE),
            "maximise" to FastPathAction(FastPathType.MAXIMIZE),
            "open notifications" to FastPathAction(FastPathType.OPEN_NOTIFICATIONS),
            "show notifications" to FastPathAction(FastPathType.OPEN_NOTIFICATIONS),
            "clear notifications" to FastPathAction(FastPathType.CLEAR_NOTIFICATIONS)
        ))

        // System control commands
        addCategory("system", listOf(
            "volume up" to FastPathAction(FastPathType.VOLUME_UP),
            "increase volume" to FastPathAction(FastPathType.VOLUME_UP),
            "louder" to FastPathAction(FastPathType.VOLUME_UP),
            "volume down" to FastPathAction(FastPathType.VOLUME_DOWN),
            "decrease volume" to FastPathAction(FastPathType.VOLUME_DOWN),
            "quieter" to FastPathAction(FastPathType.VOLUME_DOWN),
            "mute" to FastPathAction(FastPathType.MUTE),
            "mute audio" to FastPathAction(FastPathType.MUTE),
            "silent" to FastPathAction(FastPathType.MUTE),
            "unmute" to FastPathAction(FastPathType.UNMUTE),
            "unmute audio" to FastPathAction(FastPathType.UNMUTE),
            "unmute me" to FastPathAction(FastPathType.UNMUTE),
            "brightness up" to FastPathAction(FastPathType.BRIGHTNESS_UP),
            "increase brightness" to FastPathAction(FastPathType.BRIGHTNESS_UP),
            "brightness down" to FastPathAction(FastPathType.BRIGHTNESS_DOWN),
            "decrease brightness" to FastPathAction(FastPathType.BRIGHTNESS_DOWN),
            "darken" to FastPathAction(FastPathType.BRIGHTNESS_DOWN),
            "brighten" to FastPathAction(FastPathType.BRIGHTNESS_UP),
            "screenshot" to FastPathAction(FastPathType.SCREENSHOT),
            "take screenshot" to FastPathAction(FastPathType.SCREENSHOT),
            "capture screen" to FastPathAction(FastPathType.SCREENSHOT),
            "turn on wifi" to FastPathAction(FastPathType.TOGGLE_WIFI_ON),
            "enable wifi" to FastPathAction(FastPathType.TOGGLE_WIFI_ON),
            "wifi on" to FastPathAction(FastPathType.TOGGLE_WIFI_ON),
            "turn off wifi" to FastPathAction(FastPathType.TOGGLE_WIFI_OFF),
            "disable wifi" to FastPathAction(FastPathType.TOGGLE_WIFI_OFF),
            "wifi off" to FastPathAction(FastPathType.TOGGLE_WIFI_OFF),
            "turn on bluetooth" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_ON),
            "enable bluetooth" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_ON),
            "bluetooth on" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_ON),
            "turn off bluetooth" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_OFF),
            "disable bluetooth" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_OFF),
            "bluetooth off" to FastPathAction(FastPathType.TOGGLE_BLUETOOTH_OFF),
            "flashlight on" to FastPathAction(FastPathType.FLASHLIGHT_ON),
            "torch on" to FastPathAction(FastPathType.FLASHLIGHT_ON),
            "turn on flashlight" to FastPathAction(FastPathType.FLASHLIGHT_ON),
            "flashlight off" to FastPathAction(FastPathType.FLASHLIGHT_OFF),
            "torch off" to FastPathAction(FastPathType.FLASHLIGHT_OFF),
            "turn off flashlight" to FastPathAction(FastPathType.FLASHLIGHT_OFF),
            "airplane mode on" to FastPathAction(FastPathType.AIRPLANE_ON),
            "flight mode on" to FastPathAction(FastPathType.AIRPLANE_ON),
            "airplane mode off" to FastPathAction(FastPathType.AIRPLANE_OFF),
            "flight mode off" to FastPathAction(FastPathType.AIRPLANE_OFF),
            "turn on airplane mode" to FastPathAction(FastPathType.AIRPLANE_ON),
            "turn off airplane mode" to FastPathAction(FastPathType.AIRPLANE_OFF),
            "do not disturb on" to FastPathAction(FastPathType.DND_ON),
            "enable dnd" to FastPathAction(FastPathType.DND_ON),
            "do not disturb off" to FastPathAction(FastPathType.DND_OFF),
            "disable dnd" to FastPathAction(FastPathType.DND_OFF),
            "lock screen" to FastPathAction(FastPathType.LOCK_SCREEN),
            "lock device" to FastPathAction(FastPathType.LOCK_SCREEN),
            "power menu" to FastPathAction(FastPathType.POWER_MENU)
        ))

        // Media control commands
        addCategory("media", listOf(
            "play" to FastPathAction(FastPathType.MEDIA_PLAY),
            "start" to FastPathAction(FastPathType.MEDIA_PLAY),
            "resume" to FastPathAction(FastPathType.MEDIA_PLAY),
            "pause" to FastPathAction(FastPathType.MEDIA_PAUSE),
            "hold" to FastPathAction(FastPathType.MEDIA_PAUSE),
            "stop" to FastPathAction(FastPathType.MEDIA_STOP),
            "stop playing" to FastPathAction(FastPathType.MEDIA_STOP),
            "next" to FastPathAction(FastPathType.MEDIA_NEXT),
            "skip" to FastPathAction(FastPathType.MEDIA_NEXT),
            "next song" to FastPathAction(FastPathType.MEDIA_NEXT),
            "next track" to FastPathAction(FastPathType.MEDIA_NEXT),
            "previous" to FastPathAction(FastPathType.MEDIA_PREVIOUS),
            "previous song" to FastPathAction(FastPathType.MEDIA_PREVIOUS),
            "previous track" to FastPathAction(FastPathType.MEDIA_PREVIOUS),
            "rewind" to FastPathAction(FastPathType.MEDIA_REWIND),
            "skip back" to FastPathAction(FastPathType.MEDIA_REWIND),
            "fast forward" to FastPathAction(FastPathType.MEDIA_FAST_FORWARD),
            "skip forward" to FastPathAction(FastPathType.MEDIA_FAST_FORWARD),
            "fullscreen" to FastPathAction(FastPathType.FULLSCREEN),
            "enter fullscreen" to FastPathAction(FastPathType.FULLSCREEN),
            "exit fullscreen" to FastPathAction(FastPathType.EXIT_FULLSCREEN),
            "full screen" to FastPathAction(FastPathType.FULLSCREEN),
            "media volume up" to FastPathAction(FastPathType.MEDIA_VOLUME_UP),
            "media volume down" to FastPathAction(FastPathType.MEDIA_VOLUME_DOWN)
        ))

        // Gesture commands
        addCategory("gestures", listOf(
            "scroll up" to FastPathAction(FastPathType.SCROLL_UP, 3),
            "scroll down" to FastPathAction(FastPathType.SCROLL_DOWN, 3),
            "scroll to top" to FastPathAction(FastPathType.SCROLL_TOP),
            "scroll to bottom" to FastPathAction(FastPathType.SCROLL_BOTTOM),
            "go to top" to FastPathAction(FastPathType.SCROLL_TOP),
            "go to bottom" to FastPathAction(FastPathType.SCROLL_BOTTOM),
            "scroll left" to FastPathAction(FastPathType.SCROLL_LEFT, 2),
            "scroll right" to FastPathAction(FastPathType.SCROLL_RIGHT, 2),
            "refresh" to FastPathAction(FastPathType.REFRESH),
            "reload" to FastPathAction(FastPathType.REFRESH),
            "swipe up" to FastPathAction(FastPathType.SWIPE_UP),
            "swipe down" to FastPathAction(FastPathType.SWIPE_DOWN),
            "swipe left" to FastPathAction(FastPathType.SWIPE_LEFT),
            "swipe right" to FastPathAction(FastPathType.SWIPE_RIGHT),
            "swipe up twice" to FastPathAction(FastPathType.SWIPE_UP, 2),
            "swipe down twice" to FastPathAction(FastPathType.SWIPE_DOWN, 2),
            "double tap" to FastPathAction(FastPathType.DOUBLE_TAP),
            "long press" to FastPathAction(FastPathType.LONG_PRESS)
        ))

        // Quick actions
        addCategory("quick", listOf(
            "stop listening" to FastPathAction(FastPathType.STOP_LISTENING),
            "stop" to FastPathAction(FastPathType.STOP_LISTENING),
            "cancel" to FastPathAction(FastPathType.CANCEL),
            "abort" to FastPathAction(FastPathType.CANCEL),
            "repeat" to FastPathAction(FastPathType.REPEAT),
            "undo" to FastPathAction(FastPathType.UNDO),
            "redo" to FastPathAction(FastPathType.REDO),
            "copy" to FastPathAction(FastPathType.COPY),
            "paste" to FastPathAction(FastPathType.PASTE),
            "cut" to FastPathAction(FastPathType.CUT),
            "select all" to FastPathAction(FastPathType.SELECT_ALL)
        ))

        // App launching shortcuts
        addCategory("apps", listOf(
            "open camera" to FastPathAction(FastPathType.LAUNCH_CAMERA),
            "open gallery" to FastPathAction(FastPathType.LAUNCH_GALLERY),
            "open photos" to FastPathAction(FastPathType.LAUNCH_GALLERY),
            "open calculator" to FastPathAction(FastPathType.LAUNCH_CALCULATOR),
            "open clock" to FastPathAction(FastPathType.LAUNCH_CLOCK),
            "open alarm" to FastPathAction(FastPathType.LAUNCH_ALARM),
            "open messages" to FastPathAction(FastPathType.LAUNCH_MESSAGES),
            "open dialer" to FastPathAction(FastPathType.LAUNCH_DIALER),
            "open phone" to FastPathAction(FastPathType.LAUNCH_DIALER),
            "open contacts" to FastPathAction(FastPathType.LAUNCH_CONTACTS)
        ))

        // Create common aliases
        createAliases()
    }

    private fun createAliases() {
        // Common variations
        aliasMap["open home"] = "go home"
        aliasMap["navigate home"] = "go home"
        aliasMap["return home"] = "go home"
        aliasMap["go to home screen"] = "go home"
        aliasMap["turn up volume"] = "volume up"
        aliasMap["turn down volume"] = "volume down"
        aliasMap["increase the volume"] = "volume up"
        aliasMap["decrease the volume"] = "volume down"
        aliasMap["open youtube"] = "play"
        aliasMap["play music"] = "play"
        aliasMap["play song"] = "play"
        aliasMap["pause music"] = "pause"
        aliasMap["pause song"] = "pause"
        aliasMap["take photo"] = "open camera"
        aliasMap["open maps"] = "open maps"
        aliasMap["open map"] = "open maps"
        aliasMap["navigate"] = "open maps"
    }

    private fun addCategory(category: String, commands: List<Pair<String, FastPathAction>>) {
        commands.forEach { (text, action) ->
            // Exact match
            commandMap[normalizeKey(text)] = action.copy(category = category)

            // Without "please"
            val withoutPlease = text.removeSuffix(" please")
                .removeSuffix(" can you")
                .removeSuffix(" could you")
            if (withoutPlease != text) {
                commandMap[normalizeKey(withoutPlease)] = action.copy(category = category)
            }
        }
    }

    /**
     * Fast-path lookup - O(1) HashMap lookup.
     * Target: <5ms execution time.
     *
     * @param input Raw voice input
     * @return Match result with confidence, or null
     */
    fun match(input: String): FastPathMatch? {
        val startTime = System.nanoTime()

        // Try exact match first
        val normalized = normalize(input)
        commandMap[normalized]?.let {
            hitCount++
            return FastPathMatch(it, confidence = 1.0f, lookupTimeNs = System.nanoTime() - startTime)
        }

        // Check aliases
        aliasMap[normalized]?.let { alias ->
            commandMap[alias]?.let {
                hitCount++
                return FastPathMatch(it, confidence = 0.95f, lookupTimeNs = System.nanoTime() - startTime)
            }
        }

        // Fuzzy match with Levenshtein distance
        val closest = findClosest(normalized)
        if (closest != null && closest.distance <= 2) {
            hitCount++
            return FastPathMatch(closest.action, confidence = 0.85f, lookupTimeNs = System.nanoTime() - startTime)
        }

        missCount++
        return null
    }

    /**
     * Normalize input for consistent matching
     */
    private fun normalize(input: String): String {
        return input.lowercase()
            .trim()
            .replace(Regex("\\s+"), " ")
            .replace("please ", "")
            .replace("can you ", " ")
            .replace("could you ", " ")
            .replace("would you ", " ")
            .replace("  ", " ")
    }

    private fun normalizeKey(input: String): String {
        return input.lowercase().trim()
    }

    /**
     * Find closest matching command using Levenshtein distance.
     * Only considers commands within distance threshold.
     */
    private fun findClosest(input: String): ClosestMatch? {
        var closest: ClosestMatch? = null

        commandMap.keys.forEach { command ->
            val distance = levenshteinDistance(input, command)
            if (distance <= 2 && (closest == null || distance < closest!!.distance)) {
                closest = ClosestMatch(commandMap[command]!!, distance)
            }
        }

        return closest
    }

    /**
     * Calculate Levenshtein distance between two strings.
     * Used for fuzzy matching of voice commands.
     */
    private fun levenshteinDistance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        val matrix = Array(a.length + 1) { IntArray(b.length + 1) }

        for (i in 0..a.length) matrix[i][0] = i
        for (j in 0..b.length) matrix[0][j] = j

        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                matrix[i][j] = minOf(
                    matrix[i - 1][j] + 1,
                    matrix[i][j - 1] + 1,
                    matrix[i - 1][j - 1] + cost
                )
            }
        }

        return matrix[a.length][b.length]
    }

    /**
     * Check if this router can handle the given input
     */
    fun canHandle(input: String): Boolean {
        val normalized = normalize(input)
        return commandMap.containsKey(normalized) || findClosest(normalized) != null
    }

    /**
     * Get routing statistics
     */
    fun getStats(): FastPathStats = FastPathStats(
        totalCommands = commandMap.size,
        hitCount = hitCount.toLong(),
        missCount = missCount.toLong(),
        hitRate = if (hitCount + missCount > 0)
            hitCount.toFloat() / (hitCount + missCount)
        else 0f
    )

    /**
     * Reset statistics
     */
    fun resetStats() {
        hitCount = 0
        missCount = 0
    }

    /**
     * Get all supported commands
     */
    fun getSupportedCommands(): Map<String, FastPathAction> = commandMap.toMap()

    /**
     * Add custom command dynamically
     */
    fun addCommand(command: String, action: FastPathAction) {
        commandMap[normalizeKey(command)] = action
    }

    /**
     * Remove command
     */
    fun removeCommand(command: String): Boolean {
        return commandMap.remove(normalizeKey(command)) != null
    }

    private data class ClosestMatch(
        val action: FastPathAction,
        val distance: Int
    )
}

/**
 * Fast path match result
 */
data class FastPathMatch(
    val action: FastPathAction,
    val confidence: Float,
    val lookupTimeNs: Long = 0
) {
    val lookupTimeMs: Float
        get() = lookupTimeNs / 1_000_000f
}

/**
 * Fast path action definition
 */
data class FastPathAction(
    val type: FastPathType,
    val repeatCount: Int = 1,
    val category: String = ""
)

/**
 * Fast path command types
 */
enum class FastPathType {
    // Navigation
    GO_HOME,
    GO_BACK,
    OPEN_SETTINGS,
    OPEN_RECENTS,
    OPEN_NOTIFICATIONS,
    CLEAR_NOTIFICATIONS,
    CLOSE,
    MINIMIZE,
    MAXIMIZE,

    // System
    VOLUME_UP,
    VOLUME_DOWN,
    MUTE,
    UNMUTE,
    BRIGHTNESS_UP,
    BRIGHTNESS_DOWN,
    SCREENSHOT,
    TOGGLE_WIFI_ON,
    TOGGLE_WIFI_OFF,
    TOGGLE_BLUETOOTH_ON,
    TOGGLE_BLUETOOTH_OFF,
    FLASHLIGHT_ON,
    FLASHLIGHT_OFF,
    AIRPLANE_ON,
    AIRPLANE_OFF,
    DND_ON,
    DND_OFF,
    LOCK_SCREEN,
    POWER_MENU,

    // Media
    MEDIA_PLAY,
    MEDIA_PAUSE,
    MEDIA_STOP,
    MEDIA_NEXT,
    MEDIA_PREVIOUS,
    MEDIA_REWIND,
    MEDIA_FAST_FORWARD,
    MEDIA_VOLUME_UP,
    MEDIA_VOLUME_DOWN,
    FULLSCREEN,
    EXIT_FULLSCREEN,

    // Gestures
    SCROLL_UP,
    SCROLL_DOWN,
    SCROLL_LEFT,
    SCROLL_RIGHT,
    SCROLL_TOP,
    SCROLL_BOTTOM,
    REFRESH,
    SWIPE_UP,
    SWIPE_DOWN,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    DOUBLE_TAP,
    LONG_PRESS,

    // Quick actions
    STOP_LISTENING,
    CANCEL,
    REPEAT,
    UNDO,
    REDO,
    COPY,
    PASTE,
    CUT,
    SELECT_ALL,

    // App launching
    LAUNCH_CAMERA,
    LAUNCH_GALLERY,
    LAUNCH_CALCULATOR,
    LAUNCH_CLOCK,
    LAUNCH_ALARM,
    LAUNCH_MESSAGES,
    LAUNCH_DIALER,
    LAUNCH_CONTACTS,
    LAUNCH_YOUTUBE,
    LAUNCH_MAPS
}

/**
 * Router statistics
 */
data class FastPathStats(
    val totalCommands: Int,
    val hitCount: Long,
    val missCount: Long,
    val hitRate: Float
)
