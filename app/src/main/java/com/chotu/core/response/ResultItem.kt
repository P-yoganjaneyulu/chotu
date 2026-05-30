package com.chotu.core.response

data class ResultItem(
    val type: ResultType,
    val title: String,
    val subtitle: String? = null,
    val value: String? = null
)

enum class ResultType {
    TEXT, FILE, CONTACT, APP, URL, SKILL
}
