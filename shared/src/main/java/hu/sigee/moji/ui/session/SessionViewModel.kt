package hu.sigee.moji.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import hu.sigee.moji.AppContainer
import hu.sigee.moji.audio.KanaVoice
import hu.sigee.moji.core.Answer
import hu.sigee.moji.core.AutoAdvance
import hu.sigee.moji.core.Evaluation
import hu.sigee.moji.core.SessionMode
import hu.sigee.moji.core.SessionSummary
import hu.sigee.moji.core.SessionUpdate
import hu.sigee.moji.core.StudySession
import hu.sigee.moji.core.Task
import hu.sigee.moji.core.WordAnswer
import hu.sigee.moji.core.WordEvaluation
import kotlinx.coroutines.Dispatchers

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

sealed interface SessionUiState {
    data object Loading : SessionUiState

    /** Nothing to do (no due reviews / everything learned). */
    data class Empty(val mode: SessionMode) : SessionUiState

    /**
     * @param stepKey changes with every step, so per-question UI state (typed text, strokes) resets.
     * @param evaluation set once the learner answered a kana question and feedback is shown.
     * @param wordEvaluation the same for a word question ([Task.WordTask]).
     */
    data class Active(
        val mode: SessionMode,
        val task: Task,
        val stepKey: Int,
        val progress: Float,
        val evaluation: Evaluation?,
        val wordEvaluation: WordEvaluation?,
        val canSkipDrawing: Boolean,
    ) : SessionUiState

    data class Finished(val summary: SessionSummary) : SessionUiState
}

class SessionViewModel(private val mode: SessionMode, private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow<SessionUiState>(SessionUiState.Loading)
    val state: StateFlow<SessionUiState> = _state.asStateFlow()

    private var session: StudySession? = null
    private var stepKey = 0
    private var evaluation: Evaluation? = null
    private var wordEvaluation: WordEvaluation? = null
    private val autoAdvance = AutoAdvanceTimer(viewModelScope)
    private val saveLock = Mutex()

    init {
        viewModelScope.launch {
            // The text-to-speech engine takes a moment to start; wait for it briefly so listening isn't left out.
            withTimeoutOrNull(VOICE_WAIT_MS) { container.voice.status.first { it != KanaVoice.Status.CHECKING } }
            // Parse the stroke data off the main thread if the app hasn't yet.
            val script = withContext(Dispatchers.Default) { container.script.also { it.strokes } }
            val types = container.questionTypesNow()
            val states = if (types.listening) container.progress.addMissingListeningCards(container.clock()) else container.progress.snapshot()
            val wordCards = container.progress.wordSnapshot()
            val allWords = container.words.allSnapshot()
            session = when (mode) {
                SessionMode.LEARN -> StudySession.learn(
                    states,
                    script,
                    drawingEnabled = types.drawing,
                    listeningEnabled = types.listening,
                    words = allWords,
                )
                SessionMode.REVIEW ->
                    StudySession.review(states, script, now = container.clock(), types = types, wordStates = wordCards, words = allWords)
                SessionMode.PRACTICE ->
                    StudySession.practice(states, script, now = container.clock(), types = types, wordStates = wordCards, words = allWords)
                // Words have their own screen (WordSessionViewModel).
                SessionMode.WORDS -> null
                SessionMode.DRILL -> StudySession.drill(states, script, container.progress.confusionsSnapshot(container.clock()))
            }
            publish()
        }
    }

    fun onIntroductionSeen() {
        val s = session ?: return
        if (s.current !is Task.Introduce) return
        save(s.acknowledgeIntroduction(container.clock()))
        stepKey++
        publish()
    }

    fun onAnswer(answer: Answer) {
        val s = session ?: return
        if (evaluation != null || s.current !is Task.Question) return
        val result = s.evaluate(answer)
        evaluation = result
        publish()
        autoAdvance.schedule(AutoAdvance.delayAfter(result.correct, container.settings.autoAdvance.value)) { onContinue() }
    }

    fun onWordAnswer(answer: WordAnswer) {
        val s = session ?: return
        if (wordEvaluation != null || s.current !is Task.WordTask) return
        val result = s.evaluateWord(answer)
        wordEvaluation = result
        publish()
        autoAdvance.schedule(AutoAdvance.delayAfter(result.correct, container.settings.autoAdvance.value)) { onContinue() }
    }

    /** Moves on after feedback. [acceptAsCorrect] = "I was right" (typo or handwriting misread). */
    fun onContinue(acceptAsCorrect: Boolean = false) {
        autoAdvance.cancel()
        val s = session ?: return
        val update = evaluation?.let { s.commit(it, container.clock(), acceptAsCorrect) }
            ?: wordEvaluation?.let { s.commitWord(it, container.clock(), acceptAsCorrect) }
            ?: return
        evaluation = null
        wordEvaluation = null
        save(update)
        stepKey++
        publish()
    }

    fun onSkipDrawing() {
        val s = session ?: return
        if (evaluation != null || wordEvaluation != null) return
        s.disableDrawing()
        stepKey++
        publish()
    }

    private fun publish() {
        val s = session
        _state.value = when {
            s == null -> SessionUiState.Empty(mode)
            s.isFinished -> SessionUiState.Finished(s.summary)
            else -> SessionUiState.Active(mode, s.current!!, stepKey, s.progress, evaluation, wordEvaluation, s.canSkipDrawing)
        }
    }

    /** Saved in the app scope after every step, so quitting mid-session keeps all progress made so far. */
    private fun save(update: SessionUpdate) {
        container.appScope.launch { saveLock.withLock { container.progress.save(update) } }
    }

    companion object {
        private const val VOICE_WAIT_MS = 2_000L

        fun factory(mode: SessionMode, container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { SessionViewModel(mode, container) }
        }
    }
}
