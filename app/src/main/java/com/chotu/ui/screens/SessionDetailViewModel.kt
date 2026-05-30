package com.chotu.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chotu.core.memory.EpisodicMemory
import com.chotu.core.memory.ExecutionLogEntity
import com.chotu.core.memory.TaskHistoryEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SessionDetailUiState(
    val isLoading: Boolean = true,
    val task: TaskHistoryEntity? = null,
    val logs: List<ExecutionLogEntity> = emptyList(),
    val isActive: Boolean = false,
    val error: String? = null
)

@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    private val episodicMemory: EpisodicMemory
) : ViewModel() {

    private val _uiState = MutableStateFlow(SessionDetailUiState())
    val uiState: StateFlow<SessionDetailUiState> = _uiState.asStateFlow()

    fun loadSession(sessionId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            try {
                // Validate sessionId format
                if (sessionId.isBlank() || !sessionId.matches(Regex("^\\d+-\\d+$"))) {
                    _uiState.value = SessionDetailUiState(
                        isLoading = false,
                        error = "Invalid session ID"
                    )
                    return@launch
                }
                
                val taskResult = episodicMemory.getTaskById(sessionId)
                val logsResult = episodicMemory.getLogsForSession(sessionId)
                
                val task = when (taskResult) {
                    is com.chotu.core.memory.EpisodicDbResult.Success -> taskResult.data
                    is com.chotu.core.memory.EpisodicDbResult.Error -> null
                }
                val logs = when (logsResult) {
                    is com.chotu.core.memory.EpisodicDbResult.Success -> logsResult.data
                    is com.chotu.core.memory.EpisodicDbResult.Error -> emptyList()
                }
                
                _uiState.value = SessionDetailUiState(
                    isLoading = false,
                    task = task,
                    logs = logs,
                    isActive = task?.isActive ?: false
                )
            } catch (e: Exception) {
                _uiState.value = SessionDetailUiState(
                    isLoading = false,
                    error = "Failed to load session: ${e.message}"
                )
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            try {
                episodicMemory.deleteTask(sessionId)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to delete session: ${e.message}"
                )
            }
        }
    }
}
