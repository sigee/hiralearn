package hu.sigee.moji.data

import hu.sigee.moji.core.CardId
import hu.sigee.moji.core.Hiragana
import hu.sigee.moji.core.QuestionType
import hu.sigee.moji.core.ReviewEvent
import hu.sigee.moji.core.Scheduler
import hu.sigee.moji.core.SessionMode
import hu.sigee.moji.core.SessionUpdate
import hu.sigee.moji.core.VoiceSample
import hu.sigee.moji.core.Skill
import hu.sigee.moji.testing.TestApp
import hu.sigee.moji.testing.learnedCard
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [ProgressRepository] against an in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class ProgressRepositoryTest {
    private val scope = TestScope()
    private lateinit var app: TestApp
    private val repo get() = app.container.progress
    private val now = TestApp.START

    @Before
    fun setUp() {
        app = TestApp(scope)
    }

    @After
    fun tearDown() = app.close()

    private fun event(
        kanaId: String,
        correct: Boolean,
        at: Long = now,
        confusedWith: String? = null,
        mode: SessionMode = SessionMode.REVIEW,
        skill: Skill = Skill.READING,
        id: String = "event-$kanaId-$at-$correct",
    ) = ReviewEvent(id, kanaId, skill, QuestionType.READING_CHOICE, correct, confusedWith, mode, at)

    @Test
    fun savedCardsComeBackAndWordCardsStayApart() = scope.runTest {
        val kana = learnedCard("ka", Skill.READING, dueAt = now + 5)
        val word = learnedCard("neko", Skill.READING, dueAt = now + 7)
        repo.save(SessionUpdate(cards = listOf(kana), wordCards = listOf(word)))

        assertEquals(mapOf(kana.id to kana), repo.snapshot())
        assertEquals(mapOf(word.id to word), repo.wordSnapshot())
        assertEquals(repo.snapshot(), repo.cards.first())
        assertEquals(repo.wordSnapshot(), repo.wordCards.first())
    }

    @Test
    fun savingACardAgainReplacesIt() = scope.runTest {
        val card = learnedCard("ka", Skill.WRITING, dueAt = now)
        repo.save(SessionUpdate(cards = listOf(card)))
        val answered = card.copy(level = 4, dueAt = now + Scheduler.DAY, timesCorrect = 3, updatedAt = now)
        repo.save(SessionUpdate(cards = listOf(answered)))

        assertEquals(mapOf(card.id to answered), repo.snapshot())
    }

    /** Events are append-only: the same event saved twice (a retried save, a future sync) is logged once. */
    @Test
    fun anEventIsLoggedOnce() = scope.runTest {
        val e = event("ka", correct = true)
        repo.save(SessionUpdate(events = listOf(e)))
        repo.save(SessionUpdate(events = listOf(e.copy(correct = false))))

        assertEquals(1, repo.answersSince(0).first())
        assertEquals(listOf(true), app.loggedCorrectness())
    }

    @Test
    fun answersSinceCountsOnlyLaterAnswers() = scope.runTest {
        repo.save(SessionUpdate(events = listOf(event("ka", true, at = now - 10), event("ki", true, at = now), event("ku", false, at = now + 1))))

        assertEquals(2, repo.answersSince(now).first())
        assertEquals(0, repo.answersSince(now + 2).first())
    }

    @Test
    fun aNewVoiceSaysOnlyWhatTheLearnerMixesUpWhenListening() = scope.runTest {
        assertEquals(VoiceSample.default(app.container.script), repo.voiceSample(now))

        repo.save(
            SessionUpdate(
                events = listOf(
                    event("re", false, confusedWith = "ne", skill = Skill.LISTENING),
                    event("nu", false, confusedWith = "me"),
                ),
            ),
        )

        assertEquals(listOf("ne", "re"), repo.voiceSample(now).map { it.id })
    }

    @Test
    fun mixUpsBecomeConfusionPairs() = scope.runTest {
        repo.save(SessionUpdate(events = listOf(event("nu", false, confusedWith = "me"), event("ka", true))))

        val pairs = repo.confusionsSnapshot(now)
        assertEquals(listOf(setOf("nu", "me")), pairs.map { p -> p.kana.map { it.id }.toSet() })
        assertEquals(pairs, repo.confusions(flowOf(now)).first())
    }

    @Test
    fun rightDrillAnswersForBothKanaClearTheirPair() = scope.runTest {
        repo.save(SessionUpdate(events = listOf(event("nu", false, at = now - 10, confusedWith = "me"))))
        val drilled = listOf("nu", "me").flatMap { id ->
            listOf(Skill.READING, Skill.WRITING).map { skill -> event(id, true, at = now - 5, mode = SessionMode.DRILL, skill = skill, id = "drill-$id-$skill") }
        }
        repo.save(SessionUpdate(events = drilled))

        assertEquals(emptyList<Any>(), repo.confusionsSnapshot(now))
    }

    @Test
    fun learnedKanaGetTheirMissingListeningCardWithoutTouchingExistingOnes() = scope.runTest {
        val heard = learnedCard("i", Skill.LISTENING, dueAt = now + 99, level = 7)
        val cards = listOf("a", "i").flatMap { id -> Skill.entries.filter { it != Skill.LISTENING }.map { learnedCard(id, it, now + 50, level = 5) } }
        repo.save(SessionUpdate(cards = cards + heard))

        val after = repo.addMissingListeningCards(now)

        assertEquals(heard, after[heard.id])
        val added = after.getValue(CardId("a", Skill.LISTENING))
        assertEquals(now, added.introducedAt)
        assertTrue("starts below its reading card", added.level < 5)
        assertEquals(after, repo.snapshot())
        assertEquals("nothing more to add", after, repo.addMissingListeningCards(now + 1))
    }

    @Test
    fun resetAllForgetsEverything() = scope.runTest {
        repo.save(
            SessionUpdate(
                cards = listOf(learnedCard("ka", Skill.READING, now)),
                wordCards = listOf(learnedCard("neko", Skill.READING, now)),
                events = listOf(event("nu", false, confusedWith = "me")),
            ),
        )
        repo.resetAll()

        assertEquals(emptyMap<CardId, Any>(), repo.snapshot())
        assertEquals(emptyMap<CardId, Any>(), repo.wordSnapshot())
        assertEquals(0, repo.answersSince(0).first())
    }

    @Test
    fun makeAllDueIncludesWordCards() = scope.runTest {
        repo.save(
            SessionUpdate(
                cards = listOf(learnedCard("ka", Skill.READING, now + Scheduler.DAY), learnedCard("ki", Skill.READING, now + 2 * Scheduler.DAY)),
                wordCards = listOf(learnedCard("neko", Skill.READING, now + Scheduler.DAY)),
            ),
        )

        assertEquals(3, repo.makeAllDue(now))
        assertTrue(repo.snapshot().values.all { it.dueAt == now && it.updatedAt == now })
        assertTrue(repo.wordSnapshot().values.all { it.dueAt == now && it.updatedAt == now })
    }

    @Test
    fun demoProgressReplacesTheOldOne() = scope.runTest {
        repo.save(SessionUpdate(cards = listOf(learnedCard("pyo", Skill.READING, now))))
        repo.seedDemo(now)

        val cards = repo.snapshot()
        assertTrue(CardId("pyo", Skill.READING) !in cards)
        assertTrue(cards.keys.containsAll(Skill.entries.map { CardId(Hiragana.all.first().id, it) }))
        assertTrue("some cards are due", cards.values.any { it.isDue(now) })
        assertTrue(repo.confusionsSnapshot(now).isNotEmpty())
    }
}
