package hu.sigee.moji.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import hu.sigee.moji.AppFlavor
import hu.sigee.moji.core.KanaScript
import hu.sigee.moji.core.QuestionType
import hu.sigee.moji.core.SessionMode
import hu.sigee.moji.core.Skill
import hu.sigee.moji.core.Words
import java.io.InputStream
import java.io.OutputStream
import java.io.Reader
import java.io.Writer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Everything the learner made, as stored: what a backup file holds. Deleted words and cleared meanings are in it too,
 * so a deletion on one phone isn't undone by an older file from another (the same rules a future sync will need).
 */
data class ProgressBackup(
    val cards: List<CardEntity> = emptyList(),
    val wordCards: List<WordCardEntity> = emptyList(),
    val events: List<ReviewEventEntity> = emptyList(),
    val words: List<CustomWordEntity> = emptyList(),
    val meanings: List<WordMeaningEntity> = emptyList(),
)

/** What an import changed. */
data class ImportResult(val cards: Int, val events: Int, val words: Int, val meanings: Int) {
    val isEmpty: Boolean get() = cards == 0 && events == 0 && words == 0 && meanings == 0
}

/** Why a file can't be imported. */
class BackupException(val reason: Reason, cause: Throwable? = null) : Exception(reason.name, cause) {
    enum class Reason {
        /** Not a backup of this app at all (another JSON file, a photo, …). */
        NOT_A_BACKUP,

        /** Written by a newer app version in a format this one doesn't know. */
        NEWER_VERSION,

        /** A backup of this app, but cut off or damaged. */
        DAMAGED,
    }
}

/**
 * Combining a backup with the progress already on the phone. Nothing is ever deleted: every row is matched by its
 * permanent key and the more recently changed one wins (`updatedAt`, last writer wins, as sync will do), and review
 * events, which never change, are simply added if they are new. Importing the same file twice changes nothing.
 */
object BackupMerge {
    /**
     * The rows of [incoming] to write over [local] (events: the ones to add, if new). Rows for kana or words this
     * app version doesn't know (a file from a newer version) are left out, so nothing can point at a missing kana.
     * Written rows count as changes this phone hasn't synced yet.
     */
    fun changes(local: ProgressBackup, incoming: ProgressBackup, script: KanaScript): ProgressBackup {
        val localWords = local.words.associateBy { it.id }
        val words = incoming.words
            .filter { Words.isCustom(it.id) && script.wordById(it.id) == null }
            .newerThan(localWords, { it.id }, { it.updatedAt })
            .map { it.copy(syncedAt = null) }
        val knownWords = localWords.keys + incoming.words.map { it.id }.filter { Words.isCustom(it) }
        fun isWord(id: String) = script.wordById(id) != null || id in knownWords

        return ProgressBackup(
            cards = incoming.cards
                .filter { script.byId(it.kanaId) != null }
                .newerThan(local.cards.associateBy { it.kanaId to it.skill }, { it.kanaId to it.skill }, { it.updatedAt }),
            wordCards = incoming.wordCards
                .filter { isWord(it.wordId) }
                .newerThan(local.wordCards.associateBy { it.wordId to it.skill }, { it.wordId to it.skill }, { it.updatedAt }),
            events = incoming.events
                .filter { e ->
                    script.byId(e.kanaId) != null &&
                        (e.confusedWithKanaId == null || script.byId(e.confusedWithKanaId) != null) &&
                        (e.wordId == null || isWord(e.wordId))
                }
                .distinctBy { it.id }
                .map { it.copy(syncedAt = null) },
            words = words,
            meanings = incoming.meanings
                .filter { isWord(it.wordId) }
                .newerThan(local.meanings.associateBy { it.wordId to it.language }, { it.wordId to it.language }, { it.updatedAt })
                .map { it.copy(syncedAt = null) },
        )
    }

    /** The rows that are new or changed later than the local row with the same key; the newest one per key. */
    private fun <T, K> List<T>.newerThan(local: Map<K, T>, key: (T) -> K, updatedAt: (T) -> Long): List<T> =
        groupBy(key).mapNotNull { (k, rows) ->
            val newest = rows.maxBy(updatedAt)
            val mine = local[k]
            newest.takeIf { mine == null || updatedAt(it) > updatedAt(mine) }
        }
}

/**
 * The backup file: JSON, streamed, so years of review events don't need to fit in memory as a tree. Field names are the
 * database columns. Unknown fields are skipped, so a newer app can add fields without breaking older ones; a change
 * older apps would misread must raise [VERSION].
 *
 * [format] names the app the file belongs to ([AppFlavor.backupFormat]): a HiraLearn file is not a KataLearn backup, as
 * the same kana ids mean different kana there.
 */
class BackupFile(private val format: String) {
    companion object {
        const val VERSION = 1
    }

    fun write(backup: ProgressBackup, exportedAt: Long, out: Writer) {
        JsonWriter(out).use { w ->
            w.setIndent(" ")
            w.beginObject()
            w.name("format").value(format)
            w.name("version").value(VERSION.toLong())
            w.name("exportedAt").value(exportedAt)
            w.array("cards", backup.cards) { c ->
                name("kanaId").value(c.kanaId)
                name("skill").value(c.skill.name)
                cardFields(c.level, c.dueAt, c.introducedAt, c.lastReviewedAt, c.timesCorrect, c.timesWrong, c.lapses, c.updatedAt)
            }
            w.array("wordCards", backup.wordCards) { c ->
                name("wordId").value(c.wordId)
                name("skill").value(c.skill.name)
                cardFields(c.level, c.dueAt, c.introducedAt, c.lastReviewedAt, c.timesCorrect, c.timesWrong, c.lapses, c.updatedAt)
            }
            w.array("events", backup.events) { e ->
                name("id").value(e.id)
                name("kanaId").value(e.kanaId)
                name("skill").value(e.skill.name)
                name("questionType").value(e.questionType.name)
                name("correct").value(e.correct)
                e.confusedWithKanaId?.let { name("confusedWithKanaId").value(it) }
                name("mode").value(e.mode.name)
                name("answeredAt").value(e.answeredAt)
                e.wordId?.let { name("wordId").value(it) }
            }
            w.array("words", backup.words) { word ->
                name("id").value(word.id)
                name("text").value(word.text)
                name("createdAt").value(word.createdAt)
                name("updatedAt").value(word.updatedAt)
                word.deletedAt?.let { name("deletedAt").value(it) }
            }
            w.array("meanings", backup.meanings) { m ->
                name("wordId").value(m.wordId)
                name("language").value(m.language)
                name("text").value(m.text)
                name("updatedAt").value(m.updatedAt)
            }
            w.endObject()
        }
    }

    /** Reads a backup; throws [BackupException] for anything that isn't a complete backup this version understands. */
    fun read(input: Reader): ProgressBackup {
        try {
            JsonReader(input).use { r ->
                var format: String? = null
                var version: Int? = null
                val cards = mutableListOf<CardEntity>()
                val wordCards = mutableListOf<WordCardEntity>()
                val events = mutableListOf<ReviewEventEntity>()
                val words = mutableListOf<CustomWordEntity>()
                val meanings = mutableListOf<WordMeaningEntity>()
                if (r.peek() != JsonToken.BEGIN_OBJECT) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
                r.beginObject()
                while (r.hasNext()) {
                    val name = r.nextName()
                    // The header comes first; check it before reading (and maybe misreading) any rows.
                    if (name !in setOf("format", "version", "exportedAt")) checkHeader(format, version)
                    when (name) {
                        "format" -> format = r.nextString()
                        "version" -> version = r.nextInt()
                        "cards" -> r.readArray { cardRow()?.let { cards += it.toKanaCard() } }
                        "wordCards" -> r.readArray { cardRow()?.let { wordCards += it.toWordCard() } }
                        "events" -> r.readArray { eventRow()?.let { events += it } }
                        "words" -> r.readArray { words += wordRow() }
                        "meanings" -> r.readArray { meanings += meaningRow() }
                        else -> r.skipValue()
                    }
                }
                r.endObject()
                checkHeader(format, version)
                return ProgressBackup(cards, wordCards, events, words, meanings)
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            // Malformed JSON, a missing field, a wrong type: a damaged file. Nothing has been written yet.
            throw BackupException(BackupException.Reason.DAMAGED, e)
        }
    }

    private fun checkHeader(found: String?, version: Int?) {
        if (found != format || version == null) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        if (version > VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION)
    }

    private fun JsonWriter.cardFields(
        level: Int, dueAt: Long, introducedAt: Long, lastReviewedAt: Long?,
        timesCorrect: Int, timesWrong: Int, lapses: Int, updatedAt: Long,
    ) {
        name("level").value(level.toLong())
        name("dueAt").value(dueAt)
        name("introducedAt").value(introducedAt)
        lastReviewedAt?.let { name("lastReviewedAt").value(it) }
        name("timesCorrect").value(timesCorrect.toLong())
        name("timesWrong").value(timesWrong.toLong())
        name("lapses").value(lapses.toLong())
        name("updatedAt").value(updatedAt)
    }

    private fun <T> JsonWriter.array(name: String, rows: List<T>, row: JsonWriter.(T) -> Unit) {
        name(name).beginArray()
        rows.forEach { beginObject(); row(it); endObject() }
        endArray()
    }

    private fun JsonReader.readArray(row: JsonReader.() -> Unit) {
        beginArray()
        while (hasNext()) row()
        endArray()
    }

    /** One object's fields by name; null values are left out. */
    private fun JsonReader.fields(): Map<String, Any> {
        val map = HashMap<String, Any>()
        beginObject()
        while (hasNext()) {
            val name = nextName()
            when (peek()) {
                JsonToken.NULL -> nextNull()
                JsonToken.STRING -> map[name] = nextString()
                // Every known number is a whole one; a fraction can only be a field this version doesn't read.
                JsonToken.NUMBER -> nextString().toLongOrNull()?.let { map[name] = it }
                JsonToken.BOOLEAN -> map[name] = nextBoolean()
                else -> skipValue()
            }
        }
        endObject()
        return map
    }

    private fun Map<String, Any>.string(name: String) = get(name) as? String ?: throw IllegalArgumentException("$name missing")
    private fun Map<String, Any>.long(name: String) = get(name) as? Long ?: throw IllegalArgumentException("$name missing")
    private fun Map<String, Any>.longOrNull(name: String) = get(name) as Long?
    private fun Map<String, Any>.int(name: String) = Math.toIntExact(long(name))

    /** A kana or word card; null if its skill is one this version doesn't have. */
    private class CardRow(
        val id: String, val skill: Skill, val level: Int, val dueAt: Long, val introducedAt: Long, val lastReviewedAt: Long?,
        val timesCorrect: Int, val timesWrong: Int, val lapses: Int, val updatedAt: Long,
    ) {
        fun toKanaCard() = CardEntity(id, skill, level, dueAt, introducedAt, lastReviewedAt, timesCorrect, timesWrong, lapses, updatedAt)
        fun toWordCard() = WordCardEntity(id, skill, level, dueAt, introducedAt, lastReviewedAt, timesCorrect, timesWrong, lapses, updatedAt)
    }

    private fun JsonReader.cardRow(): CardRow? {
        val f = fields()
        val skill = enumOrNull<Skill>(f.string("skill")) ?: return null
        return CardRow(
            id = (f["kanaId"] ?: f["wordId"]) as? String ?: throw IllegalArgumentException("card id missing"),
            skill = skill,
            level = f.int("level"),
            dueAt = f.long("dueAt"),
            introducedAt = f.long("introducedAt"),
            lastReviewedAt = f.longOrNull("lastReviewedAt"),
            timesCorrect = f.int("timesCorrect"),
            timesWrong = f.int("timesWrong"),
            lapses = f.int("lapses"),
            updatedAt = f.long("updatedAt"),
        )
    }

    /** An event; null if it has a skill, question type or mode this version doesn't have. */
    private fun JsonReader.eventRow(): ReviewEventEntity? {
        val f = fields()
        return ReviewEventEntity(
            id = f.string("id"),
            kanaId = f.string("kanaId"),
            skill = enumOrNull<Skill>(f.string("skill")) ?: return null,
            questionType = enumOrNull<QuestionType>(f.string("questionType")) ?: return null,
            correct = f["correct"] as? Boolean ?: throw IllegalArgumentException("correct missing"),
            confusedWithKanaId = f["confusedWithKanaId"] as String?,
            mode = enumOrNull<SessionMode>(f.string("mode")) ?: return null,
            answeredAt = f.long("answeredAt"),
            wordId = f["wordId"] as String?,
        )
    }

    private fun JsonReader.wordRow(): CustomWordEntity {
        val f = fields()
        return CustomWordEntity(
            id = f.string("id"),
            text = f.string("text"),
            createdAt = f.long("createdAt"),
            updatedAt = f.long("updatedAt"),
            deletedAt = f.longOrNull("deletedAt"),
        )
    }

    private fun JsonReader.meaningRow(): WordMeaningEntity {
        val f = fields()
        return WordMeaningEntity(wordId = f.string("wordId"), language = f.string("language"), text = f.string("text"), updatedAt = f.long("updatedAt"))
    }

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? = enumValues<E>().firstOrNull { it.name == name }
}

@Dao
abstract class BackupDao {
    @Query("SELECT * FROM cards")
    abstract suspend fun cards(): List<CardEntity>

    @Query("SELECT * FROM word_cards")
    abstract suspend fun wordCards(): List<WordCardEntity>

    @Query("SELECT * FROM review_events ORDER BY answeredAt")
    abstract suspend fun events(): List<ReviewEventEntity>

    /** Deleted words too: see [ProgressBackup]. */
    @Query("SELECT * FROM custom_words ORDER BY createdAt")
    abstract suspend fun words(): List<CustomWordEntity>

    /** Cleared meanings too. */
    @Query("SELECT * FROM word_meanings")
    abstract suspend fun meanings(): List<WordMeaningEntity>

    @Upsert
    abstract suspend fun upsertCards(rows: List<CardEntity>)

    @Upsert
    abstract suspend fun upsertWordCards(rows: List<WordCardEntity>)

    @Upsert
    abstract suspend fun upsertWords(rows: List<CustomWordEntity>)

    @Upsert
    abstract suspend fun upsertMeanings(rows: List<WordMeaningEntity>)

    /** Row ids of the added events, -1 for one that was already there. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertEvents(rows: List<ReviewEventEntity>): List<Long>

    /** A consistent snapshot, even while a session is saving answers. */
    @Transaction
    open suspend fun snapshot(): ProgressBackup = ProgressBackup(cards(), wordCards(), events(), words(), meanings())

    /** Merges [incoming] into the database in one transaction (see [BackupMerge]). */
    @Transaction
    open suspend fun merge(incoming: ProgressBackup, script: KanaScript): ImportResult {
        // Events are matched by the database itself, so the whole log never has to be loaded.
        val local = ProgressBackup(cards = cards(), wordCards = wordCards(), words = words(), meanings = meanings())
        val changes = BackupMerge.changes(local, incoming, script)
        upsertWords(changes.words)
        upsertMeanings(changes.meanings)
        upsertCards(changes.cards)
        upsertWordCards(changes.wordCards)
        val added = insertEvents(changes.events).count { it != -1L }
        return ImportResult(changes.cards.size + changes.wordCards.size, added, changes.words.size, changes.meanings.size)
    }
}

/** Export and import of all progress as a file the learner keeps, e.g. to move to a new phone. */
class BackupRepository(private val dao: BackupDao, private val flavor: AppFlavor, private val clock: () -> Long) {
    private val file = BackupFile(flavor.backupFormat)

    suspend fun export(out: OutputStream) = withContext(Dispatchers.IO) {
        val backup = dao.snapshot()
        file.write(backup, clock(), out.bufferedWriter(Charsets.UTF_8))
    }

    /** Reads a file to import; throws [BackupException]. Nothing is written yet. */
    suspend fun read(input: InputStream): ProgressBackup = withContext(Dispatchers.IO) {
        file.read(input.bufferedReader(Charsets.UTF_8))
    }

    suspend fun import(backup: ProgressBackup): ImportResult = withContext(Dispatchers.IO) { dao.merge(backup, flavor.script) }
}
