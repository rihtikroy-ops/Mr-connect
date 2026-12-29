package com.example.core

/**
 * Scrubs sensitive credential patterns from diagnostic logs and AI analysis payloads
 * so passwords, auth tokens, OAuth secrets, and API keys are never persisted or transmitted.
 */
object DiagnosticSanitizer {
    private val secretPatterns = listOf(
        Regex("(?i)(password|passwd|pwd)\\s*[:=]\\s*\\S+") to "$1=[REDACTED]",
        Regex("(?i)(bearer|token|secret|client_secret|api[_-]?key)\\s*[:=]\\s*\\S+") to "$1=[REDACTED]",
        Regex("GOCSPX-[A-Za-z0-9_\\-]+") to "[REDACTED_OAUTH_SECRET]",
        Regex("AIza[0-9A-Za-z_\\-]{20,}") to "[REDACTED_API_KEY]",
        Regex("eyJ[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+\\.[A-Za-z0-9_\\-]+") to "[REDACTED_JWT]",
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") to "[REDACTED_EMAIL]"
    )

    fun sanitize(raw: String, maxLength: Int = 400): String {
        var result = raw
        for ((pattern, replacement) in secretPatterns) {
            result = pattern.replace(result, replacement)
        }
        return if (result.length > maxLength) {
            result.take(maxLength - 3) + "..."
        } else {
            result
        }
    }
}
