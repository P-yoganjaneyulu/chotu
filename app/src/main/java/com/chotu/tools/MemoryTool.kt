package com.chotu.tools

import com.chotu.core.memory.EpisodicMemory
import com.chotu.core.memory.MemorySystem
import com.chotu.core.memory.SemanticMemory
import com.chotu.core.memory.SkillMemory
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.core.response.ChotuResponse
import com.chotu.core.response.ResultItem
import com.chotu.core.response.ResultType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

class MemoryTool(
    private val memorySystem: MemorySystem
) : ChotuTool {
    override val name = "memory"

    // FIX Issue #5: Use IO dispatcher explicitly for database operations
    override suspend fun execute(input: ToolInput): ChotuResponse = withContext(Dispatchers.IO) {
        val action = input.context["action"] as? String ?: return@withContext error("No action specified")

        try {
            when (action) {
                "search" -> {
                    val query = input.text ?: return@withContext error("Missing query")
                    val result = memorySystem.episodic.getRecentTasks()
                    val tasks = when (result) {
                        is com.chotu.core.memory.EpisodicDbResult.Success -> result.data
                        is com.chotu.core.memory.EpisodicDbResult.Error -> emptyList()
                    }
                    val matchingTasks = tasks.filter { 
                        it.goal.contains(query, ignoreCase = true) 
                    }.take(5)
                    if (matchingTasks.isEmpty()) {
                        ChotuResponse.Answer(
                            text = "No memories found for: $query",
                            items = emptyList()
                        )
                    } else {
                        ChotuResponse.Answer(
                            text = "Found ${matchingTasks.size} memories",
                            items = matchingTasks.map { task ->
                                ResultItem(
                                    type = ResultType.TEXT,
                                    title = task.goal.take(50),
                                    subtitle = if (task.success) "Success" else "Failed: ${task.failureReason}",
                                    value = task.goal
                                )
                            }
                        )
                    }
                }
                "remember" -> {
                    val content = input.text ?: return@withContext error("Missing content")
                    val task = TaskHistoryEntity(
                        taskId = "manual_${System.currentTimeMillis()}",
                        goal = content,
                        success = true,
                        stepsExecuted = 0,
                        durationMs = 0
                    )
                    memorySystem.episodic.insertTask(task)
                    actionCompleted("Stored: $content")
                }
                "skills" -> {
                    val locale = input.text ?: "en"
                    val pack = memorySystem.skill.getPackForLocale(locale)
                    if (pack == null) {
                        ChotuResponse.Answer(
                            text = "No skills found for locale: $locale",
                            items = emptyList()
                        )
                    } else {
                        ChotuResponse.Answer(
                            text = "Skill pack: ${pack.locale} v${pack.version}",
                            items = listOf(
                                ResultItem(
                                    type = ResultType.SKILL,
                                    title = pack.locale,
                                    subtitle = "Version ${pack.version}",
                                    value = pack.packedJson
                                )
                            )
                        )
                    }
                }
                "recent" -> {
                    val limit = (input.context["limit"] as? Number)?.toInt() ?: 10
                    val result = memorySystem.episodic.getRecentTasks()
                    val tasks = when (result) {
                        is com.chotu.core.memory.EpisodicDbResult.Success -> result.data
                        is com.chotu.core.memory.EpisodicDbResult.Error -> emptyList()
                    }
                    val recent = tasks.take(limit)
                    if (recent.isEmpty()) {
                        ChotuResponse.Answer(text = "No recent memories", items = emptyList())
                    } else {
                        ChotuResponse.Answer(
                            text = "Recent ${recent.size} memories",
                            items = recent.map { task ->
                                ResultItem(
                                    type = ResultType.TEXT,
                                    title = task.goal.take(50),
                                    subtitle = if (task.success) "Success" else "Failed",
                                    value = task.goal
                                )
                            }
                        )
                    }
                }
                "profile" -> {
                    val result = memorySystem.semantic.getProfile()
                    val profile = when (result) {
                        is com.chotu.core.memory.DbResult.Success -> result.data
                        is com.chotu.core.memory.DbResult.Error -> null
                    }
                    if (profile == null) {
                        ChotuResponse.Answer(text = "No profile found", items = emptyList())
                    } else {
                        ChotuResponse.Answer(
                            text = "User Profile",
                            items = listOfNotNull(
                                profile.displayName?.let { ResultItem(ResultType.TEXT, "Name", it) },
                                ResultItem(ResultType.TEXT, "Language", profile.language),
                                ResultItem(ResultType.TEXT, "LLM Model", profile.preferredGroqModel)
                            )
                        )
                    }
                }
                else -> error("Unknown action: $action")
            }
        } catch (e: Exception) {
            error(e.message ?: "Unknown error")
        }
    }

    private fun actionCompleted(summary: String) = ChotuResponse.ActionCompleted(
        summary = summary,
        stepsCompleted = 1
    )

    private fun error(message: String) = ChotuResponse.Error(message)
}
