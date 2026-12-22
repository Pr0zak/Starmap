package com.starmap.app.ai

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Ask about this": a short conversation about one object, answered by the phone's own AI.
 * Owned by the view model and driven on its scope. Nothing here is saved or logged.
 */
class AskController(
    private val model: LocalModel,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit = { Log.i("Starmap", it) },
) {

    sealed interface Phase {
        data object NeedsDownload : Phase
        data class Downloading(val progress: LocalModel.Download?) : Phase
        data class DownloadFailed(val message: String) : Phase
        data object Ready : Phase
    }

    data class Session(
        val subject: AskSubject,
        val phase: Phase,
        val turns: List<AskTurn> = emptyList(),
        /** True once an answer has drawn on the encyclopedia text, which needs a credit. */
        val usedBackground: Boolean = false,
    ) {
        val busy: Boolean get() = turns.lastOrNull()?.done == false
    }

    /** What the phone's AI can do right now, for the settings page. */
    sealed interface Setup {
        /** Not asked yet, or switched off. */
        data object Unknown : Setup
        data object Checking : Setup
        data object Unavailable : Setup
        data object CheckFailed : Setup
        data class NeedsDownload(val problem: String? = null) : Setup
        data class Downloading(val progress: LocalModel.Download?) : Setup
        data object Ready : Setup
    }

    private val _setup = MutableStateFlow<Setup>(Setup.Unknown)
    val setup: StateFlow<Setup> = _setup.asStateFlow()

    private val _supported = MutableStateFlow(false)

    /** Whether to offer the button at all. False until the phone has said yes, and while switched off. */
    val supported: StateFlow<Boolean> = _supported.asStateFlow()

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private var status: LocalModel.Status? = null
    private var checking: Job? = null
    private var work: Job? = null
    private var preparing: Job? = null
    private var enabled = false
    private var checkWanted = false

    /**
     * Follows the user's switch. Off until told otherwise, so that Google's AI software is not
     * touched before the saved choice is known. Switching off stops everything under way.
     */
    fun setEnabled(on: Boolean) {
        if (on == enabled) return
        enabled = on
        if (on) {
            if (checkWanted) checkSupport()
        } else {
            close()
            checking?.cancel()
            preparing?.cancel()
            status = null
            _supported.value = false
            _setup.value = Setup.Unknown
        }
    }

    /** Cheap to call often: it asks the phone once, and again only if that failed. */
    fun checkSupport() {
        checkWanted = true
        if (enabled && status == null) check()
    }

    /** Asks the phone again. The answer changes when a new phone finishes setting its AI up. */
    fun recheck() {
        checkWanted = true
        if (enabled && preparing?.isActive != true) check()
    }

    private fun check() {
        if (checking?.isActive == true) return
        if (!_supported.value) _setup.value = Setup.Checking
        checking = scope.launch { refreshStatus() }
    }

    /** Fetches the model from the settings page, with no question waiting for it. */
    fun prepare() {
        if (!enabled || preparing?.isActive == true) return
        status = LocalModel.Status.Downloading
        _setup.value = Setup.Downloading(null)
        preparing = scope.launch {
            try {
                fetchModel { _setup.value = Setup.Downloading(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                status = LocalModel.Status.NeedsDownload
                _setup.value = Setup.NeedsDownload(message(e))
            }
        }
    }

    private suspend fun fetchModel(onProgress: (LocalModel.Download) -> Unit) {
        model.download().collect { onProgress(it) }
        if (refreshStatus() != LocalModel.Status.Ready) {
            throw LocalModelException("The AI model isn't ready yet. Try again in a few minutes.")
        }
    }

    private suspend fun refreshStatus(): LocalModel.Status? {
        try {
            val now = model.status()
            currentCoroutineContext().ensureActive() // it may have been switched off meanwhile
            status = now
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Phones without the system AI can fail here in many ways. All of them mean "no".
            log("On-device AI not usable: ${e.javaClass.simpleName}: ${e.message}")
        }
        status?.let { log("On-device AI: $it") }
        _supported.value = status != null && status != LocalModel.Status.Unavailable
        _setup.value = when (status) {
            null -> Setup.CheckFailed
            LocalModel.Status.Unavailable -> Setup.Unavailable
            LocalModel.Status.NeedsDownload -> Setup.NeedsDownload()
            LocalModel.Status.Downloading -> Setup.Downloading(null)
            LocalModel.Status.Ready -> Setup.Ready
        }
        return status
    }

    fun open(subject: AskSubject) {
        work?.cancel()
        val now = status ?: return
        when (now) {
            LocalModel.Status.Unavailable -> return
            LocalModel.Status.Ready -> {
                _session.value = Session(subject, Phase.Ready)
                ask(subject.firstQuestion)
            }
            LocalModel.Status.NeedsDownload -> _session.value = Session(subject, Phase.NeedsDownload)
            LocalModel.Status.Downloading -> {
                _session.value = Session(subject, Phase.Downloading(null))
                download()
            }
        }
    }

    fun close() {
        work?.cancel()
        _session.value = null
    }

    fun download() {
        val s = _session.value ?: return
        work?.cancel()
        _session.value = s.copy(phase = Phase.Downloading(null))
        work = scope.launch {
            try {
                fetchModel { p -> edit { it.copy(phase = Phase.Downloading(p)) } }
                edit { it.copy(phase = Phase.Ready) }
                answer(s.subject.firstQuestion)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                edit { it.copy(phase = Phase.DownloadFailed(message(e))) }
            }
        }
    }

    fun ask(question: String) {
        val s = _session.value ?: return
        if (question.isBlank() || s.phase != Phase.Ready || s.busy) return
        work = scope.launch { answer(question.trim()) }
    }

    private suspend fun answer(question: String) {
        val s = _session.value ?: return
        edit { it.copy(turns = it.turns + AskTurn(question)) }
        // A slow network must not hold up an answer the phone can give without it.
        val background = withTimeoutOrNull(BACKGROUND_WAIT_MILLIS) {
            try { s.subject.background() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        }
        val prompt = AskPrompt.build(s.subject, background, s.turns, question)
        var tries = 0
        while (true) {
            val text = StringBuilder()
            try {
                model.answer(prompt).collect { piece ->
                    text.append(piece)
                    editLast { it.copy(answer = AskPrompt.clean(text.toString())) }
                }
                if (text.isBlank()) throw LocalModelException("The AI gave no answer. Try asking it another way.")
                editLast { it.copy(done = true) }
                if (background != null) edit { it.copy(usedBackground = true) }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e is LocalModelException && e.retryable && text.isEmpty() && tries < RETRIES) {
                    delay(RETRY_WAIT_MILLIS * ++tries)
                    continue
                }
                editLast { it.copy(done = true, error = message(e)) }
                return
            }
        }
    }

    private fun message(e: Throwable): String =
        (e as? LocalModelException)?.userMessage ?: "The phone's AI stopped working."

    private fun edit(change: (Session) -> Session) = _session.update { it?.let(change) }

    private fun editLast(change: (AskTurn) -> AskTurn) = edit { s ->
        if (s.turns.isEmpty()) s else s.copy(turns = s.turns.dropLast(1) + change(s.turns.last()))
    }

    fun dispose() {
        work?.cancel()
        preparing?.cancel()
        model.close()
    }

    private companion object {
        const val BACKGROUND_WAIT_MILLIS = 4_000L
        const val RETRY_WAIT_MILLIS = 1_500L
        const val RETRIES = 2
    }
}
