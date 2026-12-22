package com.starmap.app.ai

import kotlinx.coroutines.flow.Flow

/** A language model that runs on this phone. Kept small so everything above it can be tested without one. */
interface LocalModel {
    enum class Status { Unavailable, NeedsDownload, Downloading, Ready }

    /** [totalBytes] is 0 until the phone reports a size. */
    data class Download(val doneBytes: Long, val totalBytes: Long)

    suspend fun status(): Status

    /** Fetches the model, or joins a download already running. Ends when it is ready to use. */
    fun download(): Flow<Download>

    /** The answer, in pieces to be joined together. */
    fun answer(prompt: String): Flow<String>

    fun close()
}

/** A failure with wording fit to show. [retryable] means trying again in a moment may work. */
class LocalModelException(
    val userMessage: String,
    val retryable: Boolean = false,
    cause: Throwable? = null,
) : Exception(userMessage, cause)
