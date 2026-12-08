package hu.sigee.moji.data

import hu.sigee.moji.core.Hiragana
import hu.sigee.moji.core.Words
import hu.sigee.moji.testing.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** [WordRepository] against an in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class WordRepositoryTest {
    private val scope = TestScope()
    private lateinit var app: TestApp
    private val repo get() = app.container.words
    private val dao get() = app.database.wordDao()

    @Before
    fun setUp() {
        app = TestApp(scope)
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun ownWordsFollowTheBundledOnes() = scope.runTest {
        val id = repo.saveCustom(null, "あお", mapOf("en" to "blue"))
        app.now += 1
        val second = repo.saveCustom(null, "しろ", emptyMap())

        assertTrue(Words.isCustom(id))
        val all = repo.allSnapshot()
        assertEquals(Hiragana.words, all.take(Hiragana.words.size))
        assertEquals(listOf(id to "あお", second to "しろ"), all.drop(Hiragana.words.size).map { it.id to it.text })
        assertEquals(all, repo.all.first())
        assertEquals(listOf("あ", "お"), repo.word(id)!!.kana.map { it.char })
    }

    @Test
    fun editingKeepsTheIdAndCreationTime() = scope.runTest {
        val id = repo.saveCustom(null, "あお", mapOf("en" to "blue"))
        app.now += 100
        assertEquals(id, repo.saveCustom(id, "あおい", mapOf("en" to "blue", "de" to "blau")))

        val row = dao.word(id)!!
        assertEquals("あおい", row.text)
        assertEquals(TestApp.START, row.createdAt)
        assertEquals(TestApp.START + 100, row.updatedAt)
        assertEquals(mapOf("en" to "blue", "de" to "blau"), repo.meaningsOf(id))
    }

    /** Changing only a meaning leaves the word's row alone, so a future sync doesn't see the word as changed. */
    @Test
    fun changingOnlyAMeaningDoesNotTouchTheWord() = scope.runTest {
        val id = repo.saveCustom(null, "あお", mapOf("en" to "blue"))
        app.now += 100
        repo.saveCustom(id, "あお", mapOf("en" to "azure"))

        assertEquals(TestApp.START, dao.word(id)!!.updatedAt)
        assertEquals(mapOf("en" to "azure"), repo.meaningsOf(id))
    }

    @Test
    fun aDeletedWordIsHiddenButKept() = scope.runTest {
        val id = repo.saveCustom(null, "あお", mapOf("en" to "blue"))
        app.now += 5
        repo.delete(id)

        assertTrue(repo.allSnapshot().none { it.id == id })
        assertTrue(repo.all.first().none { it.id == id })
        assertNotNull("an open screen can still show it", repo.word(id))
        assertEquals(TestApp.START + 5, dao.word(id)!!.deletedAt)

        app.now += 5
        repo.saveCustom(id, "あお", mapOf("en" to "blue"))
        assertNull("saving it again brings it back", dao.word(id)!!.deletedAt)
        assertTrue(repo.allSnapshot().any { it.id == id })
    }

    @Test
    fun aBundledWordIsFoundById() = scope.runTest {
        assertEquals(Hiragana.wordById("neko"), repo.word("neko"))
        assertNull(repo.word("my-missing"))
    }

    @Test
    fun ownMeaningsOfABundledWordOverrideOnlyWhereTheyDiffer() = scope.runTest {
        val bundled = mapOf("en" to "cat", "hu" to "macska", "de" to "Katze")
        repo.saveMeanings("neko", mapOf("en" to "cat", "hu" to "cica", "de" to "Katze"), bundled)

        assertEquals(mapOf("hu" to "cica"), repo.meaningsOf("neko"))
        assertEquals(mapOf("neko" to mapOf("hu" to "cica")), repo.meanings.first())
    }

    /** Reset clears the rows rather than deleting them, so a future sync can pass the reset on. */
    @Test
    fun resetGoesBackToTheBundledMeanings() = scope.runTest {
        repo.saveMeanings("neko", mapOf("hu" to "cica", "de" to "Mieze"), mapOf("hu" to "macska", "de" to "Katze"))
        app.now += 10
        repo.resetMeanings("neko")

        assertEquals(emptyMap<String, String>(), repo.meaningsOf("neko"))
        assertEquals(emptyMap<String, Any>(), repo.meanings.first())
        val rows = dao.meaningsOf("neko")
        assertEquals(setOf("hu", "de"), rows.map { it.language }.toSet())
        assertTrue(rows.all { it.text.isEmpty() && it.updatedAt == TestApp.START + 10 })
    }

    @Test
    fun clearingAnOwnWordsMeaningHidesIt() = scope.runTest {
        val id = repo.saveCustom(null, "あお", mapOf("en" to "blue", "hu" to "kék"))
        repo.saveCustom(id, "あお", mapOf("en" to "", "hu" to "kék"))

        assertEquals(mapOf("hu" to "kék"), repo.meaningsOf(id))
        assertEquals(mapOf(id to mapOf("hu" to "kék")), repo.meanings.first())
    }
}
