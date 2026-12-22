package com.starmap.app.ai

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.common.GenAiException.ErrorCode
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

/**
 * Gemini Nano through Google's ML Kit, which talks to the AICore system app. Questions and
 * answers are processed on the phone. ML Kit itself sends Google usage metrics.
 */
class GeminiNano : LocalModel {
    private val client = lazy { Generation.getClient() }

    override suspend fun status(): LocalModel.Status = when (client.value.checkStatus()) {
        FeatureStatus.AVAILABLE -> LocalModel.Status.Ready
        FeatureStatus.DOWNLOADABLE -> LocalModel.Status.NeedsDownload
        FeatureStatus.DOWNLOADING -> LocalModel.Status.Downloading
        else -> LocalModel.Status.Unavailable
    }

    override fun download(): Flow<LocalModel.Download> = flow {
        var total = 0L
        client.value.download().collect { s ->
            when (s) {
                is DownloadStatus.DownloadStarted -> {
                    total = s.bytesToDownload
                    emit(LocalModel.Download(0, total))
                }
                is DownloadStatus.DownloadProgress -> emit(LocalModel.Download(s.totalBytesDownloaded, total))
                is DownloadStatus.DownloadFailed -> throw s.e
                else -> Unit // finished
            }
        }
    }.catch { throw readable(it) }

    override fun answer(prompt: String): Flow<String> = flow {
        val request = generateContentRequest(TextPart(prompt)) {
            temperature = 0.3f
            maxOutputTokens = MAX_OUTPUT_TOKENS
        }
        client.value.generateContentStream(request).collect { chunk ->
            val c = chunk.candidates.firstOrNull() ?: return@collect
            if (c.text.isNotEmpty()) emit(c.text)
            if (c.finishReason == Candidate.FinishReason.MAX_TOKENS) emit("…")
        }
    }.catch { throw readable(it) }

    override fun close() {
        if (client.isInitialized()) client.value.close()
    }

    private fun readable(e: Throwable): Throwable {
        if (e is CancellationException || e is LocalModelException) return e
        val code = (e as? GenAiException)?.errorCode
        return when (code) {
            ErrorCode.BUSY -> LocalModelException("The phone's AI is busy. Try again in a moment.", true, e)
            ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
                LocalModelException("Android limits how much an app can use the AI, and Starmap has reached that limit. Try again later.", cause = e)
            ErrorCode.BACKGROUND_USE_BLOCKED ->
                LocalModelException("The AI only runs while Starmap is on screen. Ask again.", cause = e)
            ErrorCode.NOT_ENOUGH_DISK_SPACE ->
                LocalModelException("There isn't enough free storage for the AI model.", cause = e)
            ErrorCode.NEEDS_SYSTEM_UPDATE, ErrorCode.AICORE_INCOMPATIBLE ->
                LocalModelException("The phone's AI needs a system update first.", cause = e)
            ErrorCode.FEATURE_NOT_FOUND, ErrorCode.NOT_AVAILABLE ->
                LocalModelException("The phone's AI isn't ready yet. It may still be setting itself up.", cause = e)
            ErrorCode.REQUEST_TOO_LARGE -> LocalModelException("That question is too long.", cause = e)
            ErrorCode.REQUEST_PROCESSING_ERROR, ErrorCode.RESPONSE_PROCESSING_ERROR, ErrorCode.RESPONSE_GENERATION_ERROR ->
                LocalModelException("The AI couldn't answer that one. Try asking it another way.", cause = e)
            else -> LocalModelException("The phone's AI stopped working (error ${code ?: e.javaClass.simpleName}).", cause = e)
        }
    }

    private companion object {
        const val MAX_OUTPUT_TOKENS = 256
    }
}
