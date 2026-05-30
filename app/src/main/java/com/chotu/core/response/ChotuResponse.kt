package com.chotu.core.response

sealed class ChotuResponse {
    data class Answer(
        val text: String,
        val language: String = "en",
        val items: List<ResultItem> = emptyList()
    ) : ChotuResponse()

    data class ActionCompleted(
        val summary: String,
        val stepsCompleted: Int,
        val result: ResultItem? = null
    ) : ChotuResponse()

    data class ConfirmationRequired(
        val question: String,
        val context: String,
        val riskLevel: RiskLevel = RiskLevel.LOW
    ) : ChotuResponse()

    data class InProgress(
        val currentStep: String,
        val stepIndex: Int,
        val totalSteps: Int
    ) : ChotuResponse()

    data class Blocked(
        val reason: String,
        val isSensitiveScreen: Boolean = false
    ) : ChotuResponse()

    data class Error(
        val message: String,
        val recoverable: Boolean = true
    ) : ChotuResponse()
}

enum class RiskLevel { LOW, MEDIUM, HIGH }
