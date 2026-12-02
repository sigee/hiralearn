package hu.sigee.hiralearn.data

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hu.sigee.hiralearn.core.Skill
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Learner progress must survive every schema change. Each test fills an old database with real rows, migrates it
 * to the current version (checked against the exported schema in `app/schemas/`), then opens it the way the app
 * does and reads the rows back through the DAOs.
 *
 * When the database version goes up, add a test from every older version to the new one.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file = context.getDatabasePath("migration-test.db")

    // The driver-based helper: the SupportSQLite one compares file names by '/' and so fails on Windows.
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        file,
        AndroidSQLiteDriver(),
        HiraLearnDatabase::class,
    )

    private var opened: HiraLearnDatabase? = null

    @After
    fun closeDatabase() {
        opened?.close()
    }

    @Test
    fun version1To3KeepsCardsAndEvents() {
        helper.createDatabase(1).use { db ->
            insertV1Progress(db)
        }

        helper.runMigrationsAndValidate(3).use { db ->
            // The new column of old events is empty: they weren't found in a word.
            db.prepare("SELECT wordId FROM review_events").use { st ->
                var rows = 0
                while (st.step()) {
                    rows++
                    assertTrue(st.isNull(0))
                }
                assertEquals(2, rows)
            }
        }

        val app = openAsApp()
        assertV1Progress(app)
        runBlocking {
            assertTrue(app.progressDao().wordCards().isEmpty())
            assertTrue(app.wordDao().words().isEmpty())
        }
    }

    @Test
    fun version2To3KeepsCardsEventsWordsAndMeanings() {
        helper.createDatabase(2).use { db ->
            insertV1Progress(db)
            db.insertRow("custom_words", "id" to "my-1", "text" to "ねこ", "createdAt" to 10L, "updatedAt" to 11L)
            db.insertRow(
                "custom_words",
                "id" to "my-2", "text" to "いぬ", "createdAt" to 20L, "updatedAt" to 22L, "deletedAt" to 22L, "syncedAt" to 21L,
            )
            db.insertRow("word_meanings", "wordId" to "my-1", "language" to "hu", "text" to "macska", "updatedAt" to 12L)
            // A cleared meaning is kept as an empty row so a future sync can pass the clearing on.
            db.insertRow("word_meanings", "wordId" to "neko", "language" to "en", "text" to "", "updatedAt" to 13L, "syncedAt" to 14L)
        }

        helper.runMigrationsAndValidate(3).close()

        val app = openAsApp()
        assertV1Progress(app)
        runBlocking {
            val words = app.wordDao()
            assertEquals(listOf(CustomWordEntity("my-1", "ねこ", createdAt = 10L, updatedAt = 11L)), words.words())
            assertEquals(
                CustomWordEntity("my-2", "いぬ", createdAt = 20L, updatedAt = 22L, deletedAt = 22L, syncedAt = 21L),
                words.word("my-2"),
            )
            assertEquals(listOf(WordMeaningEntity("my-1", "hu", "macska", updatedAt = 12L)), words.meaningsOf("my-1"))
            assertEquals(listOf(WordMeaningEntity("neko", "en", "", updatedAt = 13L, syncedAt = 14L)), words.meaningsOf("neko"))
            assertTrue(app.progressDao().wordCards().isEmpty())
        }
    }

    /** Opens the migrated file like [HiraLearnDatabase.create]: no fallback, so a missing migration fails here. */
    private fun openAsApp(): HiraLearnDatabase =
        Room.databaseBuilder(context, HiraLearnDatabase::class.java, file.name)
            .build()
            .also { opened = it }

    private fun insertV1Progress(db: SQLiteConnection) {
        db.insertRow(
            "cards",
            "kanaId" to "ka", "skill" to "READING", "level" to 3, "dueAt" to 5_000L, "introducedAt" to 1_000L,
            "lastReviewedAt" to 4_000L, "timesCorrect" to 7, "timesWrong" to 2, "lapses" to 1, "updatedAt" to 4_000L,
        )
        db.insertRow(
            "cards",
            "kanaId" to "shi", "skill" to "WRITING", "level" to 0, "dueAt" to 1_500L, "introducedAt" to 1_500L,
            "lastReviewedAt" to null, "timesCorrect" to 0, "timesWrong" to 0, "lapses" to 0, "updatedAt" to 1_500L,
        )
        db.insertRow(
            "review_events",
            "id" to "e1", "kanaId" to "ka", "skill" to "READING", "questionType" to "READING_CHOICE", "correct" to 0,
            "confusedWithKanaId" to "ta", "mode" to "REVIEW", "answeredAt" to 3_000L, "syncedAt" to null,
        )
        db.insertRow(
            "review_events",
            "id" to "e2", "kanaId" to "shi", "skill" to "WRITING", "questionType" to "WRITING_DRAWING", "correct" to 1,
            "confusedWithKanaId" to null, "mode" to "DRILL", "answeredAt" to 3_500L, "syncedAt" to 3_600L,
        )
    }

    private fun assertV1Progress(app: HiraLearnDatabase) = runBlocking {
        val dao = app.progressDao()
        assertEquals(
            listOf(
                CardEntity("ka", Skill.READING, 3, 5_000L, 1_000L, 4_000L, 7, 2, 1, 4_000L),
                CardEntity("shi", Skill.WRITING, 0, 1_500L, 1_500L, null, 0, 0, 0, 1_500L),
            ),
            dao.cards().sortedBy { it.kanaId },
        )
        assertEquals(listOf(MixUpRow("ka", "ta", 3_000L)), dao.mixUps())
        assertEquals(listOf(DrillAnswerRow("shi", Skill.WRITING, 3_500L)), dao.drillAnswers())
        // Both events were kept, the synced one with its syncedAt.
        app.openHelper.readableDatabase.query("SELECT id, syncedAt FROM review_events ORDER BY id").use { c ->
            assertTrue(c.moveToNext())
            assertEquals("e1", c.getString(0))
            assertTrue(c.isNull(1))
            assertTrue(c.moveToNext())
            assertEquals("e2", c.getString(0))
            assertEquals(3_600L, c.getLong(1))
            assertFalse(c.moveToNext())
        }
    }

    private fun SQLiteConnection.insertRow(table: String, vararg values: Pair<String, Any?>) {
        val columns = values.joinToString { "`${it.first}`" }
        val marks = values.joinToString { "?" }
        prepare("INSERT INTO `$table` ($columns) VALUES ($marks)").use { st ->
            values.forEachIndexed { i, (_, value) ->
                when (value) {
                    null -> st.bindNull(i + 1)
                    is String -> st.bindText(i + 1, value)
                    is Int -> st.bindLong(i + 1, value.toLong())
                    is Long -> st.bindLong(i + 1, value)
                    else -> error("unsupported value $value")
                }
            }
            st.step()
        }
    }
}
