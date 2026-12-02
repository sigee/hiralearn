package hu.sigee.hiralearn.ui.words

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import hu.sigee.hiralearn.core.AutoAdvance
import hu.sigee.hiralearn.core.CardId
import hu.sigee.hiralearn.core.Hiragana
import hu.sigee.hiralearn.core.QuestionTypes
import hu.sigee.hiralearn.core.Scheduler
import hu.sigee.hiralearn.core.SessionUpdate
import hu.sigee.hiralearn.core.WordAnswer
import hu.sigee.hiralearn.testing.TestApp
import hu.sigee.hiralearn.testing.learnedCards
import hu.sigee.hiralearn.testing.misreadChoice
import hu.sigee.hiralearn.testing.rightAnswer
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [WordSessionViewModel] on an in-memory database and virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WordSessionViewModelTest {
    private val scope = TestScope()
    private lateinit var app: TestApp
    private val store = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher(scope.testScheduler))
        app = TestApp(scope)
        // Choice only: every question can be answered right or with a misread.
        app.container.settings.setQuestionTypes(QuestionTypes(typing = false, drawing = false, listening = false))
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
        app.close()
    }

    private suspend fun learnAllKana() =
        app.container.progress.save(SessionUpdate(cards = learnedCards(Hiragana.all, dueAt = app.now + Scheduler.DAY)))

    private suspend fun start(vararg wordIds: String): WordSessionViewModel {
        val factory = WordSessionViewModel.factory(app.container, wordIds.toList())
        val vm = ViewModelProvider.create(store, factory)[WordSessionViewModel::class]
        vm.state.first { it !is WordUiState.Loading }
        return vm
    }

    private val WordSessionViewModel.active get() = state.value as WordUiState.Active

    @Test
    fun noReadableWordIsEmpty() = scope.runTest {
        assertEquals(WordUiState.Empty, start().state.value)
    }

    @Test
    fun pickedWordsAreTheOnesAsked() = scope.runTest {
        learnAllKana()
        val vm = start("neko", "inu")

        val asked = mutableSetOf<String>()
        while (vm.state.value is WordUiState.Active) {
            asked += vm.active.question.word.id
            vm.onAnswer(vm.active.question.rightAnswer())
            vm.onContinue()
        }

        assertEquals(setOf("neko", "inu"), asked)
        val summary = (vm.state.value as WordUiState.Finished).summary
        assertEquals(setOf("neko", "inu"), summary.read.map { it.id }.toSet())
    }

    @Test
    fun aMisreadSavesTheMixUpAndTheWordsCard() = scope.runTest {
        learnAllKana()
        val vm = start("neko")
        val question = vm.active.question

        vm.onAnswer(question.misreadChoice())
        val evaluation = vm.active.evaluation!!
        assertNotNull(evaluation.misread)
        vm.onContinue()
        app.awaitSaves()

        val pair = app.container.progress.confusionsSnapshot(app.now).single()
        assertEquals(setOf(evaluation.misreadKana, evaluation.misread!!.readAs), pair.kana.toSet())
        assertTrue(CardId("neko", question.type.skill) in app.container.progress.wordSnapshot())
    }

    @Test
    fun continueWithoutAnAnswerDoesNothing() = scope.runTest {
        learnAllKana()
        val vm = start("neko")
        val before = vm.active

        vm.onContinue()
        app.awaitSaves()

        assertEquals(before, vm.active)
        assertEquals(0, app.container.progress.answersSince(0).first())
    }

    @Test
    fun aSecondAnswerIsIgnored() = scope.runTest {
        learnAllKana()
        val vm = start("neko")

        vm.onAnswer(WordAnswer.DontKnow)
        vm.onAnswer(vm.active.question.rightAnswer())

        assertEquals(WordAnswer.DontKnow, vm.active.evaluation?.answer)
    }

    @Test
    fun aRightAnswerMovesOnByItselfWhenAutoAdvanceIsOn() = scope.runTest {
        app.container.settings.setAutoAdvance(true)
        learnAllKana()
        val vm = start("neko", "inu")
        val step = vm.active.stepKey

        vm.onAnswer(vm.active.question.rightAnswer())
        scope.advanceTimeBy(AutoAdvance.DELAY_MS - 1)
        scope.runCurrent()
        assertNotNull(vm.active.evaluation)

        scope.advanceTimeBy(1)
        scope.runCurrent()
        assertNull(vm.active.evaluation)
        assertEquals(step + 1, vm.active.stepKey)
    }
}
