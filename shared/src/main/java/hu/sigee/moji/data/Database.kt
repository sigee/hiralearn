package hu.sigee.moji.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import hu.sigee.moji.core.QuestionType
import hu.sigee.moji.core.SessionMode
import hu.sigee.moji.core.Skill
import kotlinx.coroutines.flow.Flow

/** Current spaced-repetition state of one (kana, skill). */
@Entity(tableName = "cards", primaryKeys = ["kanaId", "skill"])
data class CardEntity(
    val kanaId: String,
    val skill: Skill,
    val level: Int,
    val dueAt: Long,
    val introducedAt: Long,
    val lastReviewedAt: Long?,
    val timesCorrect: Int,
    val timesWrong: Int,
    val lapses: Int,
    /** For future sync: last-writer-wins per card. */
    val updatedAt: Long,
)

/**
 * Current spaced-repetition state of one (word, skill), like [CardEntity] for kana. Word ids are permanent
 * (see `Words.kt`), so they are safe keys for a future sync too.
 */
@Entity(tableName = "word_cards", primaryKeys = ["wordId", "skill"])
data class WordCardEntity(
    val wordId: String,
    val skill: Skill,
    val level: Int,
    val dueAt: Long,
    val introducedAt: Long,
    val lastReviewedAt: Long?,
    val timesCorrect: Int,
    val timesWrong: Int,
    val lapses: Int,
    /** For future sync: last-writer-wins per card. */
    val updatedAt: Long,
)

/**
 * Append-only log of every answer. Ids are UUIDs, so logs from several devices can be merged
 * without conflicts; [syncedAt] stays null until a future sync uploads the event.
 */
@Entity(tableName = "review_events", indices = [Index("answeredAt"), Index("syncedAt")])
data class ReviewEventEntity(
    @PrimaryKey val id: String,
    val kanaId: String,
    val skill: Skill,
    val questionType: QuestionType,
    val correct: Boolean,
    val confusedWithKanaId: String?,
    val mode: SessionMode,
    val answeredAt: Long,
    val syncedAt: Long? = null,
    /** The word a mix-up was found in, if it was a word question. */
    val wordId: String? = null,
)

/** The columns of a review event that matter for confusions. */
data class MixUpRow(val kanaId: String, val confusedWithKanaId: String, val answeredAt: Long)

/** A right answer in a drill; these clear confusion pairs. */
data class DrillAnswerRow(val kanaId: String, val skill: Skill, val answeredAt: Long)

@Dao
abstract class ProgressDao {
    @Query("SELECT * FROM cards")
    abstract fun observeCards(): Flow<List<CardEntity>>

    @Query("SELECT * FROM cards")
    abstract suspend fun cards(): List<CardEntity>

    @Upsert
    abstract suspend fun upsertCards(cards: List<CardEntity>)

    @Query("SELECT * FROM word_cards")
    abstract fun observeWordCards(): Flow<List<WordCardEntity>>

    @Query("SELECT * FROM word_cards")
    abstract suspend fun wordCards(): List<WordCardEntity>

    @Upsert
    abstract suspend fun upsertWordCards(cards: List<WordCardEntity>)

    @Query("DELETE FROM word_cards")
    abstract suspend fun deleteWordCards()

    /** Adds cards that don't exist yet; an existing card (maybe just answered) is never overwritten. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertCardsIfAbsent(cards: List<CardEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertEvents(events: List<ReviewEventEntity>)

    @Query("SELECT kanaId, confusedWithKanaId, answeredAt FROM review_events WHERE confusedWithKanaId IS NOT NULL")
    abstract fun observeMixUps(): Flow<List<MixUpRow>>

    @Query("SELECT kanaId, confusedWithKanaId, answeredAt FROM review_events WHERE confusedWithKanaId IS NOT NULL")
    abstract suspend fun mixUps(): List<MixUpRow>

    @Query("SELECT kanaId, confusedWithKanaId, answeredAt FROM review_events WHERE confusedWithKanaId IS NOT NULL AND skill = 'LISTENING'")
    abstract suspend fun listeningMixUps(): List<MixUpRow>

    @Query("SELECT kanaId, skill, answeredAt FROM review_events WHERE mode = 'DRILL' AND correct = 1")
    abstract fun observeDrillAnswers(): Flow<List<DrillAnswerRow>>

    @Query("SELECT kanaId, skill, answeredAt FROM review_events WHERE mode = 'DRILL' AND correct = 1")
    abstract suspend fun drillAnswers(): List<DrillAnswerRow>

    @Query("SELECT COUNT(*) FROM review_events WHERE answeredAt >= :since")
    abstract fun observeAnswerCountSince(since: Long): Flow<Int>

    /** Debug helper: every card becomes due at [now]. Returns the number of cards changed. */
    @Query("UPDATE cards SET dueAt = :now, updatedAt = :now")
    abstract suspend fun makeAllDue(now: Long): Int

    @Query("UPDATE word_cards SET dueAt = :now, updatedAt = :now")
    abstract suspend fun makeAllWordsDue(now: Long): Int

    @Query("DELETE FROM cards")
    abstract suspend fun deleteCards()

    @Query("DELETE FROM review_events")
    abstract suspend fun deleteEvents()

    @Transaction
    open suspend fun save(cards: List<CardEntity>, events: List<ReviewEventEntity>, wordCards: List<WordCardEntity> = emptyList()) {
        if (cards.isNotEmpty()) upsertCards(cards)
        if (wordCards.isNotEmpty()) upsertWordCards(wordCards)
        if (events.isNotEmpty()) insertEvents(events)
    }

    @Transaction
    open suspend fun deleteAll() {
        deleteCards()
        deleteWordCards()
        deleteEvents()
    }
}

@Database(
    entities = [CardEntity::class, ReviewEventEntity::class, CustomWordEntity::class, WordMeaningEntity::class, WordCardEntity::class],
    version = 3,
    exportSchema = true,
    // 2: the learner's own words and meanings (two new tables, nothing else changes).
    // 3: word cards, and the word of a mix-up found in a word.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class MojiDatabase : RoomDatabase() {
    abstract fun progressDao(): ProgressDao
    abstract fun wordDao(): WordDao
    abstract fun backupDao(): BackupDao

    companion object {
        // The file name HiraLearn has always used; every app keeps it (each has its own data directory), so installed
        // apps keep their progress and the backup rules in res/xml fit every app.
        fun create(context: Context): MojiDatabase =
            Room.databaseBuilder(context, MojiDatabase::class.java, "hiralearn.db").build()
    }
}

/**
 * A word the learner added. The id is permanent ([hu.sigee.moji.core.Words.newCustomId]); a deleted word keeps its
 * row with [deletedAt] set, so a future sync can pass the deletion on.
 */
@Entity(tableName = "custom_words")
data class CustomWordEntity(
    @PrimaryKey val id: String,
    /** The word in hiragana. */
    val text: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
    val syncedAt: Long? = null,
)

/**
 * The learner's meaning of a word in one language (a language code: en, hu, de): the meaning of their own word, or
 * their own meaning of a bundled word, shown instead of the bundled one. An empty [text] means "no meaning": rows are
 * cleared, not deleted, so a future sync can pass that on (last writer wins by [updatedAt]).
 */
@Entity(tableName = "word_meanings", primaryKeys = ["wordId", "language"])
data class WordMeaningEntity(
    val wordId: String,
    val language: String,
    val text: String,
    val updatedAt: Long,
    val syncedAt: Long? = null,
)

@Dao
abstract class WordDao {
    @Query("SELECT * FROM custom_words WHERE deletedAt IS NULL ORDER BY createdAt")
    abstract fun observeWords(): Flow<List<CustomWordEntity>>

    @Query("SELECT * FROM custom_words WHERE deletedAt IS NULL ORDER BY createdAt")
    abstract suspend fun words(): List<CustomWordEntity>

    @Query("SELECT * FROM custom_words WHERE id = :id")
    abstract suspend fun word(id: String): CustomWordEntity?

    @Query("SELECT * FROM word_meanings WHERE text != ''")
    abstract fun observeMeanings(): Flow<List<WordMeaningEntity>>

    @Query("SELECT * FROM word_meanings WHERE wordId = :wordId")
    abstract suspend fun meaningsOf(wordId: String): List<WordMeaningEntity>

    @Upsert
    abstract suspend fun upsertWord(word: CustomWordEntity)

    @Upsert
    abstract suspend fun upsertMeanings(meanings: List<WordMeaningEntity>)

    @Query("UPDATE custom_words SET deletedAt = :now, updatedAt = :now WHERE id = :id")
    abstract suspend fun markDeleted(id: String, now: Long)

    @Transaction
    open suspend fun save(word: CustomWordEntity?, meanings: List<WordMeaningEntity>) {
        word?.let { upsertWord(it) }
        if (meanings.isNotEmpty()) upsertMeanings(meanings)
    }
}
