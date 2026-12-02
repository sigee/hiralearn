package hu.sigee.hiralearn.testing

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import hu.sigee.hiralearn.AppContainer
import hu.sigee.hiralearn.core.Answer
import hu.sigee.hiralearn.core.CardId
import hu.sigee.hiralearn.core.CardState
import hu.sigee.hiralearn.core.Kana
import hu.sigee.hiralearn.core.QuestionType
import hu.sigee.hiralearn.core.Scheduler
import hu.sigee.hiralearn.core.Skill
import hu.sigee.hiralearn.core.Task
import hu.sigee.hiralearn.core.WordAnswer
import hu.sigee.hiralearn.core.WordQuestion
import hu.sigee.hiralearn.data.HiraLearnDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestScope

/**
 * An [AppContainer] on an in-memory database, with the test's virtual [now] and its [TestScope] as the app scope, so
 * saves start when the test advances the scheduler; [awaitSaves] waits until they are written.
 */
class TestApp(private val scope: TestScope) {
    private val context: Context = ApplicationProvider.getApplicationContext()

    val database: HiraLearnDatabase = Room.inMemoryDatabaseBuilder(context, HiraLearnDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    var now: Long = START

    val container = AppContainer(context, appScope = scope.backgroundScope, clock = { now }, createDatabase = { database })

    /**
     * Runs everything due on the test scheduler and waits until the saves it started are written. Room writes on a thread
     * of its own, so advancing the scheduler alone may return before the transaction commits; an empty transaction
     * queues behind it.
     */
    suspend fun awaitSaves() {
        scope.advanceUntilIdle()
        database.withTransaction { }
        scope.advanceUntilIdle()
    }

    /** The `correct` column of every logged answer, oldest first. */
    fun loggedCorrectness(): List<Boolean> =
        database.openHelper.readableDatabase.query("SELECT correct FROM review_events ORDER BY answeredAt").use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0) == 1) }
        }

    fun close() = database.close()

    companion object {
        const val START = 1_800_000_000_000L
    }
}

/** A card learned a day ago, at [level], due at [dueAt]. */
fun learnedCard(id: String, skill: Skill, dueAt: Long, level: Int = 3, now: Long = TestApp.START): CardState =
    CardState(CardId(id, skill), level, dueAt, now - Scheduler.DAY, now - Scheduler.DAY, 2, 0, 0, now - Scheduler.DAY)

/** Reading and writing cards for each of [kana]. */
fun learnedCards(kana: List<Kana>, dueAt: Long, level: Int = 3): List<CardState> =
    kana.flatMap { k -> listOf(Skill.READING, Skill.WRITING).map { learnedCard(k.id, it, dueAt, level) } }

val Task.Question.isDrawing: Boolean
    get() = type == QuestionType.WRITING_DRAWING || type == QuestionType.LISTENING_DRAWING

/** The right answer to a choice or typing question. */
fun Task.Question.rightAnswer(): Answer = when {
    type == QuestionType.READING_TYPING -> Answer.Typed(kana.romaji)
    isDrawing -> error("No drawn answers in these tests: $type")
    else -> Answer.Choice(kana)
}

/** Another kana picked from the options: a mix-up. */
fun Task.Question.wrongChoice(): Answer.Choice = Answer.Choice(options.first { it.id != kana.id })

fun WordQuestion.rightAnswer(): WordAnswer = when {
    options.isNotEmpty() -> WordAnswer.Choice(options.first { it.misread == null })
    type == QuestionType.READING_TYPING -> WordAnswer.Typed(word.romaji)
    else -> error("No drawn answers in these tests: $type")
}

/** A spelling with one kana swapped, so the answer names a mix-up. */
fun WordQuestion.misreadChoice(): WordAnswer.Choice = WordAnswer.Choice(options.first { it.misread != null })
