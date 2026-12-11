package hu.sigee.moji.testing

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import hu.sigee.moji.AppContainer
import hu.sigee.moji.AppFlavor
import hu.sigee.moji.MojiActivity
import hu.sigee.moji.reminder.MojiReminderWorker
import androidx.work.WorkerParameters
import hu.sigee.moji.core.Hiragana
import hu.sigee.moji.core.Answer
import hu.sigee.moji.core.CardId
import hu.sigee.moji.core.CardState
import hu.sigee.moji.core.Kana
import hu.sigee.moji.core.QuestionType
import hu.sigee.moji.core.Scheduler
import hu.sigee.moji.core.Skill
import hu.sigee.moji.core.Task
import hu.sigee.moji.core.WordAnswer
import hu.sigee.moji.core.WordQuestion
import hu.sigee.moji.data.MojiDatabase
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.TestScope

/**
 * An [AppContainer] on an in-memory database, with the test's virtual [now] and its [TestScope] as the app scope, so
 * saves start when the test advances the scheduler; [awaitSaves] waits until they are written.
 */
class TestApp(private val scope: TestScope) {
    private val context: Context = ApplicationProvider.getApplicationContext()

    val database: MojiDatabase = Room.inMemoryDatabaseBuilder(context, MojiDatabase::class.java)
        .allowMainThreadQueries()
        .build()

    var now: Long = START

    val container = AppContainer(context, HIRAGANA, appScope = scope.backgroundScope, clock = { now }, createDatabase = { database })

    /**
     * Runs everything due on the test scheduler and waits until every save started so far is written. Room writes on
     * a thread of its own, so advancing the scheduler alone may return before a save commits.
     */
    suspend fun awaitSaves() {
        while (true) {
            scope.advanceUntilIdle()
            val saves = container.unfinishedSaves()
            if (saves.isEmpty()) break
            saves.joinAll()
        }
    }

    /** The `correct` column of every logged answer, oldest first. */
    fun loggedCorrectness(): List<Boolean> =
        database.openHelper.readableDatabase.query("SELECT correct FROM review_events ORDER BY answeredAt").use { c ->
            buildList { while (c.moveToNext()) add(c.getInt(0) == 1) }
        }

    fun close() = database.close()

    companion object {
        const val START = 1_800_000_000_000L

        /** The tests run the shared app as HiraLearn; bundled word meanings live in the app module, so none here. */
        val HIRAGANA = AppFlavor(
            Hiragana,
            wordMeanings = emptyMap(),
            backupFormat = "hiralearn-progress",
            notificationIcon = 0,
            mainActivity = TestActivity::class.java,
            reminderWorker = TestReminderWorker::class.java,
            versionName = "test",
        )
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

/** Stand-ins for the classes each app declares; the tests never launch them. */
class TestActivity : MojiActivity()

class TestReminderWorker(context: Context, params: WorkerParameters) : MojiReminderWorker(context, params)
