package com.example.data.ai

import android.util.Log
import com.example.core.DiagnosticSanitizer
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "AiDiagnosticsAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 35_000L
private const val FALLBACK_TIMEOUT_MS = 25_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

/**
 * High-thinking diagnostic & security audit engine powered by Firebase AI Logic.
 * Uses `gemini-4-carbon` with `ThinkingLevel.HIGH` (no `maxOutputTokens` cap).
 */
class AiDiagnosticsAnalyzer {
    private val systemPrompt = content {
        text(
            "You are the principal Android networking, MediaProjection, WebRTC, and cybersecurity " +
                "diagnostics engineer for MR Connect. Analyze the sanitized device telemetry, permission states, " +
                "and recent 24-hour diagnostic events. Never ask for or output passwords/tokens. " +
                "Provide a crisp, structured assessment with sections: " +
                "1) Link & Health Verdict, 2) Security & Permission Findings, 3) Root Causes / Bottlenecks, " +
                "and 4) Concrete Next Steps."
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    fun streamAuditReport(sanitizedSummary: String): Flow<String> = flow {
        val prompt = DiagnosticSanitizer.sanitize(sanitizedSummary, maxLength = 8_000)
        var usedFallback = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val buffer = StringBuilder()
                primaryModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(buffer.toString())
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary gemini-4-carbon timed out; failing over to gemini-3.5-flash-lite", e)
            usedFallback = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) {
                Log.e(TAG, "Non-transient AI audit error", e)
                throw e
            }
            Log.w(TAG, "Transient primary AI error; failing over to gemini-3.5-flash-lite", e)
            usedFallback = true
        }

        if (usedFallback) {
            withTimeout(FALLBACK_TIMEOUT_MS) {
                val buffer = StringBuilder()
                fallbackModel.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        emit(buffer.toString())
                    }
                }
            }
        }
    }
}
