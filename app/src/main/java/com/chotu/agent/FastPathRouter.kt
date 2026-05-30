package com.chotu.agent

import com.chotu.tools.IntentEngine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fast-path router for common voice commands.
 * Migrated from IntentEngine patterns for <8ms routing.
 */
@Singleton
class FastPathRouter @Inject constructor(
    private val intentEngine: IntentEngine
) {
    
    /**
     * Route result from fast-path router.
     */
    sealed class RouteResult {
        data class Matched(val action: String, val target: String?, val text: String?, val query: String) : RouteResult()
        data class Unmatched(val query: String) : RouteResult()
    }
    
    /**
     * Check if query matches fast-path patterns.
     * Returns within 8ms target.
     */
    fun check(query: String): RouteResult {
        val lower = query.lowercase().trim()

        return when {
            // App opening
            lower.startsWith("open ") || lower.startsWith("launch ") -> {
                RouteResult.Matched("open_app", query.substringAfter(" ").trim(), null, query)
            }

            // Tap/click
            lower.startsWith("click ") || lower.startsWith("tap ") -> {
                RouteResult.Matched("tap", query.substringAfter(" ").trim(), null, query)
            }

            // Navigation
            lower == "back" || lower == "go back" -> {
                RouteResult.Matched("back", null, null, query)
            }
            lower == "home" || lower == "go home" -> {
                RouteResult.Matched("home", null, null, query)
            }

            // Text input
            lower.startsWith("type ") || lower.startsWith("enter ") -> {
                RouteResult.Matched("type", null, query.substringAfter(" ").trim(), query)
            }

            // Screenshot
            lower == "screenshot" || lower == "take screenshot" -> {
                RouteResult.Matched("screenshot", null, null, query)
            }

            // Memory search
            lower.startsWith("search ") -> {
                RouteResult.Matched("search", query.substringAfter(" ").trim(), null, query)
            }

            // Memory remember
            lower.startsWith("remember ") -> {
                RouteResult.Matched("remember", null, query.substringAfter(" ").trim(), query)
            }

            // Status query
            lower == "status" -> {
                RouteResult.Matched("status", null, null, query)
            }

            // Profile query
            lower == "profile" -> {
                RouteResult.Matched("profile", null, null, query)
            }

            // No match - needs LLM
            else -> RouteResult.Unmatched(query)
        }
    }
    
    /**
     * Execute matched fast-path action by delegating to IntentEngine.
     */
    suspend fun executeMatch(result: RouteResult.Matched): com.chotu.core.response.ChotuResponse {
        return intentEngine.processIntent(result.query)
    }
}
