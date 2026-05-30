package com.chotu.macro.voice

/**
 * Voice intents for macro-related voice commands.
 * These are parsed from spoken commands and translated to actions.
 */
sealed class MacroVoiceIntent {
    /** Start recording a new macro */
    data class StartRecording(val name: String? = null) : MacroVoiceIntent()
    
    /** Stop the current recording */
    data object StopRecording : MacroVoiceIntent()
    
    /** Save the current recording with a name */
    data class SaveRecording(val name: String) : MacroVoiceIntent()
    
    /** Discard the current recording */
    data object DiscardRecording : MacroVoiceIntent()
    
    /** Play a macro by name */
    data class PlayMacro(
        val macroName: String,
        val speed: Float = 1.0f
    ) : MacroVoiceIntent()
    
    /** Pause current playback */
    data object PausePlayback : MacroVoiceIntent()
    
    /** Resume paused playback */
    data object ResumePlayback : MacroVoiceIntent()
    
    /** Stop current playback */
    data object StopPlayback : MacroVoiceIntent()
    
    /** List all macros */
    data object ListMacros : MacroVoiceIntent()
    
    /** Delete a macro by name */
    data class DeleteMacro(val macroName: String) : MacroVoiceIntent()
    
    /** Rename a macro */
    data class RenameMacro(
        val oldName: String,
        val newName: String
    ) : MacroVoiceIntent()
    
    /** Unknown or unrecognized command */
    data class Unknown(val text: String) : MacroVoiceIntent()
    
    companion object {
        /**
         * Creates an intent from a spoken command string.
         */
        fun parse(command: String): MacroVoiceIntent {
            val normalized = command.lowercase().trim()
            
            return when {
                // Record commands
                normalized.matches(Regex(".*record.*")) && 
                    !normalized.contains("stop") &&
                    !normalized.contains("save") -> {
                    val name = extractName(normalized, listOf("record", "record this", "start recording", "start record"))
                    MacroVoiceIntent.StartRecording(name)
                }
                
                normalized.contains("stop recording") ||
                normalized.contains("stop record") -> {
                    MacroVoiceIntent.StopRecording
                }
                
                normalized.matches(Regex(".*save.*recording.*")) ||
                normalized.matches(Regex("save (this )?as.*")) ||
                normalized.matches(Regex("(save|keep) macro.*")) -> {
                    val name = extractName(normalized, listOf("save", "save as", "save this as", "keep"))
                    MacroVoiceIntent.SaveRecording(name ?: "Untitled Macro")
                }
                
                normalized.contains("discard") && normalized.contains("recording") -> {
                    MacroVoiceIntent.DiscardRecording
                }
                
                // Play commands
                normalized.matches(Regex(".*play.*")) &&
                    !normalized.contains("pause") &&
                    !normalized.contains("stop") -> {
                    val (name, speed) = extractPlayCommand(normalized)
                    MacroVoiceIntent.PlayMacro(name, speed)
                }
                
                normalized.contains("pause") && normalized.contains("playback") -> {
                    MacroVoiceIntent.PausePlayback
                }
                
                normalized.contains("resume") || 
                (normalized.contains("continue") && normalized.contains("playback")) -> {
                    MacroVoiceIntent.ResumePlayback
                }
                
                (normalized.contains("stop") || normalized.contains("cancel")) && 
                    normalized.contains("playback") -> {
                    MacroVoiceIntent.StopPlayback
                }
                
                // List commands
                normalized.matches(Regex(".*(show|list|view).*(macro|recording).*")) ||
                normalized.matches(Regex("(show|list|view) my macros?")) -> {
                    MacroVoiceIntent.ListMacros
                }
                
                // Delete commands
                normalized.matches(Regex(".*delete.*macro.*")) ||
                normalized.matches(Regex("(delete|remove) .* macro.*")) -> {
                    val name = extractName(normalized, listOf("delete", "delete macro", "remove", "remove macro"))
                    name?.let { MacroVoiceIntent.DeleteMacro(it) } 
                        ?: MacroVoiceIntent.Unknown(command)
                }
                
                // Rename commands
                normalized.matches(Regex(".*rename.*macro.*")) ||
                normalized.matches(Regex("(rename|call).* macro.*")) -> {
                    val (oldName, newName) = extractRename(normalized)
                    if (oldName != null && newName != null) {
                        MacroVoiceIntent.RenameMacro(oldName, newName)
                    } else {
                        MacroVoiceIntent.Unknown(command)
                    }
                }
                
                else -> MacroVoiceIntent.Unknown(command)
            }
        }
        
        private fun extractName(text: String, prefixes: List<String>): String? {
            for (prefix in prefixes) {
                if (text.contains(prefix)) {
                    val afterPrefix = text.substringAfter(prefix).trim()
                    // Remove common trailing words
                    val cleaned = afterPrefix
                        .replace(Regex("^(as|this|with name|called)\\s+"), "")
                        .replace(Regex("\\s*(macro|recording|now)?$"), "")
                        .trim()
                    if (cleaned.isNotEmpty()) {
                        return cleaned
                    }
                }
            }
            return null
        }
        
        private fun extractPlayCommand(text: String): Pair<String, Float> {
            var speed = 1.0f
            
            // Check for speed modifiers
            when {
                text.contains("fast") || text.contains("quick") -> speed = 2.0f
                text.contains("slow") -> speed = 0.5f
                text.contains("double") -> speed = 2.0f
                text.contains("half") -> speed = 0.5f
                Regex("\\d+[\\.x]?\\d*x?").find(text) != null -> {
                    Regex("\\d+[\\.x]?\\d*x?").find(text)?.let { match ->
                        val speedStr = match.value.replace("x", "")
                        speed = speedStr.toFloatOrNull() ?: 1.0f
                    }
                }
            }
            
            // Extract macro name
            val name = extractName(text, listOf("play", "run", "start", "execute"))
                ?: extractName(text, listOf("play", "run", "start", "execute"))
            
            return Pair(name ?: "default", speed)
        }
        
        private fun extractRename(text: String): Pair<String?, String?> {
            // Pattern: "rename macro X to Y" or "call macro X Y"
            val renamePattern = Regex("(rename|call)\\s+macro\\s+(.+?)\\s+(to|as)\\s+(.+)")
            val match = renamePattern.find(text)
            
            return if (match != null) {
                Pair(match.groupValues[2].trim(), match.groupValues[4].trim())
            } else {
                Pair(null, null)
            }
        }
    }
}
