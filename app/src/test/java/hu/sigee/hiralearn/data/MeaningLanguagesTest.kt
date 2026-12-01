package hu.sigee.hiralearn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeaningLanguagesTest {
    @Test
    fun ownMeaningComesFirstThenBundled() {
        assertEquals(Meaning("Mieze"), MeaningLanguages.resolve("de", mapOf("de" to "Mieze"), "Katze"))
        assertEquals(Meaning("Katze"), MeaningLanguages.resolve("de", mapOf("en" to "kitty"), "Katze"))
        assertEquals(Meaning("Katze"), MeaningLanguages.resolve("de", mapOf("de" to " "), "Katze"))
    }

    @Test
    fun aMissingMeaningIsBorrowedEnglishFirst() {
        val own = mapOf("hu" to "levél", "en" to "letter")
        assertEquals(Meaning("letter", borrowedFrom = "en"), MeaningLanguages.resolve("de", own, null))
        assertEquals(Meaning("levél", borrowedFrom = "hu"), MeaningLanguages.resolve("en", mapOf("hu" to "levél"), null))
        assertEquals(Meaning("levél"), MeaningLanguages.resolve("hu", own, null))
    }

    @Test
    fun noMeaningAtAll() {
        assertNull(MeaningLanguages.resolve("en", emptyMap(), null))
        assertNull(MeaningLanguages.resolve("en", mapOf("de" to ""), ""))
    }

    @Test
    fun onlyChangedMeaningsAreWrittenAndBundledOnesAreNoOverride() {
        val rows = MeaningLanguages.changes(
            wordId = "neko",
            stored = mapOf("en" to "kitty"),
            edited = mapOf("en" to "cat", "hu" to "macska", "de" to " Mieze "),
            bundled = mapOf("en" to "cat", "hu" to "macska", "de" to "Katze"),
            now = 5,
        )
        // en back to the bundled meaning: the override is cleared; hu is the bundled one, nothing to store; de trimmed.
        assertEquals(listOf(WordMeaningEntity("neko", "en", "", 5), WordMeaningEntity("neko", "de", "Mieze", 5)), rows)
    }

    @Test
    fun clearingAMeaningOfAnOwnWordWritesAnEmptyRow() {
        val rows = MeaningLanguages.changes("my-1", mapOf("en" to "letter"), mapOf("en" to "", "de" to ""), emptyMap(), 7)
        assertEquals(listOf(WordMeaningEntity("my-1", "en", "", 7)), rows)
    }
}
