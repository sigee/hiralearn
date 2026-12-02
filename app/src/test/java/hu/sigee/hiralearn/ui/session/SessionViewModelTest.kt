package hu.sigee.hiralearn.ui.session

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import hu.sigee.hiralearn.core.Answer
import hu.sigee.hiralearn.core.AutoAdvance
import hu.sigee.hiralearn.core.CardId
import hu.sigee.hiralearn.core.Hiragana
import hu.sigee.hiralearn.core.QuestionType
import hu.sigee.hiralearn.core.QuestionTypes
import hu.sigee.hiralearn.core.SessionMode
import hu.sigee.hiralearn.core.SessionUpdate
import hu.sigee.hiralearn.core.Task
import hu.sigee.hiralearn.testing.TestApp
import hu.sigee.hiralearn.testing.isDrawing
import hu.sigee.hiralearn.testing.learnedCards
import hu.sigee.hiralearn.testing.rightAnswer
import hu.sigee.hiralearn.testing.wrongChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [SessionViewModel] on an in-memory database and virtual time: what the screen sees after each tap, what gets saved
 * and when, skipping drawing, and moving on automatically.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SessionViewModelTest {
    private val scope = TestScope()
    private lateinit var app: TestApp
    private val store = ViewModelStore()
    private val settings get() = app.container.settings

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scope.testScheduler))
        app = TestApp(scope)
        // Listening depends on the device's voice; leave it out so the steps don't.
        settings.setQuestionTypes(QuestionTypes(listening = false))
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        app.close()
    }

    private suspend fun start(mode: SessionMode): SessionViewModel {
        val vm = ViewModelProvider.create(store, SessionViewModel.factory(mode, app.container))[SessionViewModel::class]
        vm.state.first { it !is SessionUiState.Loading }
        return vm
    }

    private val SessionViewModel.active get() = state.value as SessionUiState.Active
    private val SessionViewModel.question get() = active.task as Task.Question

    /** Answers right and moves on until a question is up that isn't answered yet. */
    private fun SessionViewModel.toNextQuestion() {
        while (active.task !is Task.Question) onIntroductionSeen()
    }

    private suspend fun answersSaved(): Int {
        app.awaitSaves()
        return app.container.progress.answersSince(0).first()
    }

    private fun elapse(ms: Long) {
        scope.advanceTimeBy(ms)
        scope.runCurrent()
    }

    @Test
    fun learnIntroducesTheFirstKanaThenAsksIt() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        val intro = vm.active
        val first = Hiragana.all.first()
        assertEquals(Task.Introduce::class, intro.task::class)
        assertEquals(first, (intro.task as Task.Introduce).kana)
        assertNull(intro.evaluation)

        vm.onIntroductionSeen()

        assertEquals(intro.stepKey + 1, vm.active.stepKey)
        assertEquals(first, vm.question.kana)
        assertEquals(0, answersSaved())
    }

    @Test
    fun anAnswerShowsFeedbackAndIsSavedOnContinue() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        val step = vm.active.stepKey

        vm.onAnswer(vm.question.rightAnswer())

        assertEquals(true, vm.active.evaluation?.correct)
        assertEquals("the question stays up with its feedback", step, vm.active.stepKey)
        assertEquals("nothing saved before Continue", 0, answersSaved())

        vm.onContinue()

        assertNull(vm.active.evaluation)
        assertEquals(step + 1, vm.active.stepKey)
        assertEquals(1, answersSaved())
    }

    @Test
    fun aSecondAnswerToTheSameQuestionIsIgnored() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        val question = vm.question

        vm.onAnswer(Answer.DontKnow)
        vm.onAnswer(question.rightAnswer())

        assertEquals(false, vm.active.evaluation?.correct)
        assertEquals(Answer.DontKnow, vm.active.evaluation?.answer)
    }

    @Test
    fun continueWithoutAnAnswerDoesNothing() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        val before = vm.active

        vm.onContinue()

        assertEquals(before, vm.active)
        assertEquals(0, answersSaved())
    }

    @Test
    fun iWasRightSavesAWrongAnswerAsRight() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()

        vm.onAnswer(Answer.DontKnow)
        vm.onContinue(acceptAsCorrect = true)

        app.awaitSaves()
        assertEquals(listOf(true), app.loggedCorrectness())
    }

    /** Saves run in the app scope: leaving the session right after Continue keeps the answer. */
    @Test
    fun anAnswerIsSavedEvenWhenTheSessionIsLeftAtOnce() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        vm.onAnswer(vm.question.rightAnswer())
        vm.onContinue()

        store.clear()

        assertEquals(1, answersSaved())
    }

    @Test
    fun aRightAnswerMovesOnByItselfAfterTheDelayWhenAutoAdvanceIsOn() = scope.runTest {
        settings.setAutoAdvance(true)
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        val step = vm.active.stepKey

        vm.onAnswer(vm.question.rightAnswer())
        elapse(AutoAdvance.DELAY_MS - 1)
        assertNotNull("feedback stays up for the whole delay", vm.active.evaluation)

        elapse(1)
        assertNull(vm.active.evaluation)
        assertEquals(step + 1, vm.active.stepKey)
        assertEquals(1, answersSaved())
    }

    @Test
    fun aWrongAnswerAlwaysWaitsForContinue() = scope.runTest {
        settings.setAutoAdvance(true)
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()

        vm.onAnswer(Answer.DontKnow)
        elapse(10 * AutoAdvance.DELAY_MS)

        assertNotNull(vm.active.evaluation)
        assertEquals(0, answersSaved())
    }

    @Test
    fun withAutoAdvanceOffARightAnswerWaitsForContinue() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()

        vm.onAnswer(vm.question.rightAnswer())
        elapse(10 * AutoAdvance.DELAY_MS)

        assertNotNull(vm.active.evaluation)
    }

    /** Continue cancels the pending move, so it can't cut the next question's feedback short. */
    @Test
    fun continueCancelsThePendingMove() = scope.runTest {
        settings.setAutoAdvance(true)
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        vm.onAnswer(vm.question.rightAnswer())
        elapse(1_000)
        vm.onContinue()
        vm.toNextQuestion()
        vm.onAnswer(vm.question.rightAnswer())
        val step = vm.active.stepKey

        elapse(AutoAdvance.DELAY_MS - 500) // past the first timer's time, before the second's
        assertNotNull(vm.active.evaluation)
        assertEquals(step, vm.active.stepKey)

        elapse(500)
        assertNull(vm.active.evaluation)
        assertEquals(step + 1, vm.active.stepKey)
    }

    @Test
    fun skippingDrawingTurnsTheDrawingStepIntoChoice() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        for (i in 1..30) {
            vm.toNextQuestion()
            if (vm.question.isDrawing) break
            vm.onAnswer(vm.question.rightAnswer())
            vm.onContinue()
        }
        val drawing = vm.question
        assertTrue("Learn gets to a drawing step", drawing.isDrawing)
        assertTrue(vm.active.canSkipDrawing)
        val step = vm.active.stepKey

        vm.onSkipDrawing()

        assertEquals(drawing.kana, vm.question.kana)
        assertEquals(QuestionType.WRITING_CHOICE, vm.question.type)
        assertFalse(vm.active.canSkipDrawing)
        assertEquals(step + 1, vm.active.stepKey)
    }

    @Test
    fun drawingCannotBeSkippedWhileFeedbackIsUp() = scope.runTest {
        val vm = start(SessionMode.LEARN)
        vm.toNextQuestion()
        vm.onAnswer(Answer.DontKnow)
        val before = vm.active

        vm.onSkipDrawing()

        assertEquals(before, vm.active)
        assertTrue(vm.active.canSkipDrawing)
    }

    @Test
    fun reviewWithNothingDueIsEmpty() = scope.runTest {
        val vm = start(SessionMode.REVIEW)

        assertEquals(SessionUiState.Empty(SessionMode.REVIEW), vm.state.value)
    }

    @Test
    fun aMixUpInReviewIsSavedWithTheAnsweredCard() = scope.runTest {
        settings.setQuestionTypes(QuestionTypes(typing = false, drawing = false, listening = false))
        val kana = Hiragana.lessons.first().kana
        app.container.progress.save(SessionUpdate(cards = learnedCards(kana, dueAt = app.now - 1)))
        app.now += 60_000
        val vm = start(SessionMode.REVIEW)
        while (vm.active.task !is Task.Question) {
            val word = vm.active.task as Task.WordTask
            vm.onWordAnswer(word.question.rightAnswer())
            vm.onContinue()
        }
        val question = vm.question
        val picked = question.wrongChoice().kana

        vm.onAnswer(Answer.Choice(picked))
        assertEquals(picked, vm.active.evaluation?.confusedWith)
        vm.onContinue()
        app.awaitSaves()

        val pairs = app.container.progress.confusionsSnapshot(app.now)
        assertEquals(listOf(setOf(question.kana, picked)), pairs.map { it.kana.toSet() })
        val card = app.container.progress.snapshot().getValue(CardId(question.kana.id, question.type.skill))
        assertEquals(app.now, card.updatedAt)
        assertEquals(1, card.timesWrong)
    }
}
