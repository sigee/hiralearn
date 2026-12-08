package hu.sigee.moji.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import hu.sigee.moji.core.Hiragana
import hu.sigee.moji.core.QuestionType
import hu.sigee.moji.core.SessionMode
import hu.sigee.moji.core.Skill
import java.io.StringReader
import java.io.StringWriter
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class BackupTest {
    private val bundledWord = Hiragana.words.first().id

    private fun card(kanaId: String, updatedAt: Long, level: Int = 3, skill: Skill = Skill.READING) =
        CardEntity(kanaId, skill, level, dueAt = 5_000, introducedAt = 1_000, lastReviewedAt = 2_000, 4, 1, 1, updatedAt)

    private fun wordCard(wordId: String, updatedAt: Long, level: Int = 2) =
        WordCardEntity(wordId, Skill.READING, level, dueAt = 6_000, introducedAt = 1_000, lastReviewedAt = null, 2, 0, 0, updatedAt)

    private fun event(id: String, kanaId: String = "ka", confused: String? = null, wordId: String? = null) = ReviewEventEntity(
        id, kanaId, Skill.READING, QuestionType.READING_CHOICE, confused == null, confused, SessionMode.REVIEW, 3_000, wordId = wordId,
    )

    private val full = ProgressBackup(
        cards = listOf(card("ka", 10), card("shi", 11, skill = Skill.WRITING).copy(lastReviewedAt = null)),
        wordCards = listOf(wordCard(bundledWord, 12), wordCard("my-1", 13)),
        events = listOf(event("e1"), event("e2", confused = "sa", wordId = "my-1")),
        words = listOf(CustomWordEntity("my-1", "ねこ", 100, 200), CustomWordEntity("my-2", "いぬ", 100, 300, deletedAt = 300)),
        meanings = listOf(WordMeaningEntity("my-1", "en", "cat", 200), WordMeaningEntity(bundledWord, "hu", "", 210)),
    )

    private val hiraganaFile = BackupFile("hiralearn-progress")

    private fun write(backup: ProgressBackup) = StringWriter().also { hiraganaFile.write(backup, 999, it) }.toString()

    private fun read(json: String) = hiraganaFile.read(StringReader(json))

    private fun readFails(json: String): BackupException.Reason {
        try {
            read(json)
        } catch (e: BackupException) {
            return e.reason
        }
        fail("read should fail: $json")
        error("unreachable")
    }

    @Test
    fun aWrittenBackupReadsBackTheSame() {
        assertEquals(full, read(write(full)))
    }

    @Test
    fun syncStateIsNotExported() {
        val synced = full.copy(events = listOf(event("e1").copy(syncedAt = 5)), words = listOf(full.words[0].copy(syncedAt = 5)))
        val back = read(write(synced))
        assertNull(back.events.single().syncedAt)
        assertNull(back.words.single().syncedAt)
    }

    @Test
    fun otherFilesAreRefused() {
        assertEquals(BackupException.Reason.NOT_A_BACKUP, readFails("[]"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, readFails("""{"name": "something else", "cards": []}"""))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, readFails("""{"format": "hiralearn-progress"}"""))
        assertEquals(BackupException.Reason.DAMAGED, readFails("\u0089PNG"))
    }

    /** Kana ids are the same in every app (か and カ are both `ka`), so only the format keeps progress in its own app. */
    @Test
    fun anotherAppsBackupIsRefused() {
        val katakanaFile = BackupFile("katalearn-progress")
        val fromHiraLearn = write(full)
        val e = runCatching { katakanaFile.read(StringReader(fromHiraLearn)) }.exceptionOrNull()
        assertEquals(BackupException.Reason.NOT_A_BACKUP, (e as BackupException).reason)
        val fromKataLearn = StringWriter().also { katakanaFile.write(full, 999, it) }.toString()
        assertEquals(BackupException.Reason.NOT_A_BACKUP, readFails(fromKataLearn))
        assertEquals(full, katakanaFile.read(StringReader(fromKataLearn)))
    }

    @Test
    fun aNewerFormatIsRefusedBeforeItsRowsAreRead() {
        assertEquals(
            BackupException.Reason.NEWER_VERSION,
            readFails("""{"format": "hiralearn-progress", "version": 2, "cards": [{"totally": "different"}]}"""),
        )
    }

    @Test
    fun aCutOffOrBrokenFileIsDamaged() {
        val json = write(full)
        assertEquals(BackupException.Reason.DAMAGED, readFails(json.substring(0, json.length / 2)))
        assertEquals(BackupException.Reason.DAMAGED, readFails(json.replace("\"level\"", "\"lvl\"")))
        assertEquals(BackupException.Reason.DAMAGED, readFails(json.replace("\"timesCorrect\": 4", "\"timesCorrect\": \"four\"")))
    }

    @Test
    fun unknownFieldsAndValuesFromANewerAppAreSkipped() {
        val json = """
            {"format": "hiralearn-progress", "version": 1, "theme": {"a": [1, 2]},
             "cards": [
               {"kanaId": "ka", "skill": "SPEAKING", "level": 1, "dueAt": 1, "introducedAt": 1, "timesCorrect": 0,
                "timesWrong": 0, "lapses": 0, "updatedAt": 1},
               {"kanaId": "ka", "skill": "READING", "level": 1, "dueAt": 1, "introducedAt": 1, "timesCorrect": 0,
                "timesWrong": 0, "lapses": 0, "updatedAt": 1, "stability": 2.5}
             ],
             "events": [{"id": "x", "kanaId": "ka", "skill": "READING", "questionType": "READING_VOICE", "correct": true,
                         "mode": "REVIEW", "answeredAt": 1}]}
        """.trimIndent()
        val backup = read(json)
        assertEquals(listOf(Skill.READING), backup.cards.map { it.skill })
        assertTrue(backup.events.isEmpty())
    }

    @Test
    fun theNewerRowWinsAndNothingIsDeleted() {
        val local = ProgressBackup(
            cards = listOf(card("ka", updatedAt = 50, level = 5), card("shi", updatedAt = 5, level = 1), card("su", 7)),
            words = listOf(CustomWordEntity("my-1", "ねこ", 100, updatedAt = 400, deletedAt = 400)),
            meanings = listOf(WordMeaningEntity("my-1", "en", "kitty", 150)),
        )
        val changes = BackupMerge.changes(local, full, Hiragana)
        // ka is newer here, shi newer in the file; su isn't in the file and stays as it is.
        assertEquals(listOf(card("shi", 11, skill = Skill.WRITING).copy(lastReviewedAt = null)), changes.cards.filter { it.kanaId == "shi" })
        assertEquals(listOf("shi"), changes.cards.map { it.kanaId })
        // The word was deleted here after the file was written: it stays deleted. Its newer meaning still comes in.
        assertEquals(listOf("my-2"), changes.words.map { it.id })
        assertEquals(listOf("cat", ""), changes.meanings.map { it.text })
        assertEquals(2, changes.events.size)
    }

    @Test
    fun anEqualTimestampKeepsTheLocalRow() {
        val local = ProgressBackup(cards = listOf(card("ka", updatedAt = 10, level = 7)))
        assertTrue(BackupMerge.changes(local, ProgressBackup(cards = listOf(card("ka", 10))), Hiragana).cards.isEmpty())
    }

    @Test
    fun rowsForUnknownKanaOrWordsAreLeftOut() {
        val incoming = ProgressBackup(
            cards = listOf(card("ka", 1), card("xyz", 1)),
            wordCards = listOf(wordCard("my-unknown", 1), wordCard("not-a-word", 1), wordCard(bundledWord, 1)),
            events = listOf(event("a", kanaId = "xyz"), event("b", confused = "xyz"), event("c", wordId = "my-unknown"), event("d")),
            // A custom word can't take a bundled word's id.
            words = listOf(CustomWordEntity(bundledWord, "ねこ", 1, 1), CustomWordEntity("plain", "ねこ", 1, 1)),
            meanings = listOf(WordMeaningEntity("my-unknown", "en", "?", 1)),
        )
        val changes = BackupMerge.changes(ProgressBackup(), incoming, Hiragana)
        assertEquals(listOf("ka"), changes.cards.map { it.kanaId })
        assertEquals(listOf(bundledWord), changes.wordCards.map { it.wordId })
        assertEquals(listOf("d"), changes.events.map { it.id })
        assertTrue(changes.words.isEmpty())
        assertTrue(changes.meanings.isEmpty())
    }

    @Test
    fun importedRowsAreUnsyncedChanges() {
        val synced = full.copy(meanings = full.meanings.map { it.copy(syncedAt = 9) }, words = full.words.map { it.copy(syncedAt = 9) })
        val changes = BackupMerge.changes(ProgressBackup(), synced, Hiragana)
        assertTrue(changes.words.all { it.syncedAt == null } && changes.meanings.all { it.syncedAt == null })
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databases = mutableListOf<MojiDatabase>()

    private fun database() = Room.inMemoryDatabaseBuilder(context, MojiDatabase::class.java).allowMainThreadQueries().build()
        .also { databases += it }

    @After
    fun close() = databases.forEach { it.close() }

    @Test
    fun progressMovesToAnotherPhoneAndASecondImportChangesNothing() = runBlocking {
        val old = database()
        old.progressDao().save(full.cards, full.events, full.wordCards)
        full.words.forEach { old.wordDao().upsertWord(it) }
        old.wordDao().upsertMeanings(full.meanings)
        val json = write(old.backupDao().snapshot())

        val new = database()
        new.progressDao().save(listOf(card("su", 1)), listOf(event("local")))
        val first = new.backupDao().merge(read(json), Hiragana)
        assertEquals(ImportResult(cards = 4, events = 2, words = 2, meanings = 2), first)

        val moved = new.backupDao().snapshot()
        assertEquals(setOf("ka", "shi", "su"), moved.cards.map { it.kanaId }.toSet())
        assertEquals(setOf("e1", "e2", "local"), moved.events.map { it.id }.toSet())
        assertEquals(full.words.toSet(), moved.words.toSet())
        assertEquals(listOf("my-1"), new.wordDao().words().map { it.id })

        val second = new.backupDao().merge(read(json), Hiragana)
        assertTrue(second.isEmpty)
        assertFalse(first.isEmpty)
    }
}
