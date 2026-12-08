package hu.sigee.moji.data

import hu.sigee.moji.core.KanaScript
import hu.sigee.moji.core.Word
import hu.sigee.moji.core.Words
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The learner's meanings: word id → language code → meaning. Only non-empty meanings are in it. */
typealias UserMeanings = Map<String, Map<String, String>>

/** A meaning to show; [borrowedFrom] is the language it is in when the app language has none. */
data class Meaning(val text: String, val borrowedFrom: String? = null)

object MeaningLanguages {
    /** The app languages, English first: the order borrowed meanings are looked for in. */
    val all = listOf("en", "hu", "de")

    /**
     * The meaning to show in [language]: the learner's own ([own]), else the bundled one ([bundled], only bundled
     * words have it), else the learner's meaning in another language, marked with it. Null if there is none at all.
     */
    fun resolve(language: String, own: Map<String, String>, bundled: String?): Meaning? {
        own[language]?.takeIf { it.isNotBlank() }?.let { return Meaning(it) }
        bundled?.takeIf { it.isNotBlank() }?.let { return Meaning(it) }
        return all.filter { it != language }.firstNotNullOfOrNull { l -> own[l]?.takeIf { it.isNotBlank() }?.let { Meaning(it, l) } }
    }

    /**
     * The rows to write when the learner saves [edited] meanings (language → text) over [stored] ones: only the
     * languages whose text changed, trimmed; an empty text clears a meaning. [bundled] are the bundled meanings of a
     * bundled word: a meaning equal to its bundled one is stored as empty, so it isn't an override.
     */
    fun changes(
        wordId: String,
        stored: Map<String, String>,
        edited: Map<String, String>,
        bundled: Map<String, String>,
        now: Long,
    ): List<WordMeaningEntity> = edited.mapNotNull { (language, raw) ->
        val text = raw.trim().takeIf { it != bundled[language] }.orEmpty()
        if (text == stored[language].orEmpty()) null else WordMeaningEntity(wordId, language, text, now)
    }
}

/** The learner's own words and meanings, next to the bundled words of [script]. */
class WordRepository(private val dao: WordDao, private val script: KanaScript, private val clock: () -> Long) {

    /** Bundled words followed by the learner's own, oldest first. */
    val all: Flow<List<Word>> = dao.observeWords().map { rows -> script.words + rows.mapNotNull { it.toWord() } }

    suspend fun allSnapshot(): List<Word> = script.words + dao.words().mapNotNull { it.toWord() }

    val meanings: Flow<UserMeanings> = dao.observeMeanings().map { rows ->
        rows.groupBy { it.wordId }.mapValues { (_, list) -> list.associate { it.language to it.text } }
    }

    /** A bundled word or one of the learner's (also a deleted one, so an open screen can still show it). */
    suspend fun word(id: String): Word? = script.wordById(id) ?: dao.word(id)?.toWord()

    /** The learner's meanings of [wordId] (language → text), only the non-empty ones. */
    suspend fun meaningsOf(wordId: String): Map<String, String> =
        dao.meaningsOf(wordId).filter { it.text.isNotEmpty() }.associate { it.language to it.text }

    /**
     * Saves one of the learner's words: a new one if [id] is null. [text] must have passed [KanaScript.checkWord].
     * Returns the word's id.
     */
    suspend fun saveCustom(id: String?, text: String, meanings: Map<String, String>): String {
        val now = clock()
        val existing = id?.let { dao.word(it) }
        val row = existing?.copy(text = text, updatedAt = now, deletedAt = null)
            ?: CustomWordEntity(id = id ?: Words.newCustomId(), text = text, createdAt = now, updatedAt = now)
        val stored = dao.meaningsOf(row.id).associate { it.language to it.text }
        val wordChanged = existing == null || existing.text != text || existing.deletedAt != null
        dao.save(if (wordChanged) row else null, MeaningLanguages.changes(row.id, stored, meanings, emptyMap(), now))
        return row.id
    }

    /** Saves the learner's own meanings of a bundled word; meanings equal to [bundled] are no override. */
    suspend fun saveMeanings(wordId: String, meanings: Map<String, String>, bundled: Map<String, String>) {
        val now = clock()
        val stored = dao.meaningsOf(wordId).associate { it.language to it.text }
        dao.save(null, MeaningLanguages.changes(wordId, stored, meanings, bundled, now))
    }

    /** Back to the bundled meanings of a bundled word. */
    suspend fun resetMeanings(wordId: String) {
        val now = clock()
        val cleared = dao.meaningsOf(wordId).filter { it.text.isNotEmpty() }.map { it.copy(text = "", updatedAt = now, syncedAt = null) }
        dao.save(null, cleared)
    }

    suspend fun delete(id: String) = dao.markDeleted(id, clock())

    private fun CustomWordEntity.toWord(): Word? = script.split(text)?.let { Word(id, text, it) }
}
