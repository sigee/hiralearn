package hu.sigee.moji.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The katakana catalogue, and that the script-independent logic really runs on a script other than hiragana. */
class KatakanaTest {
    private fun k(char: String): Kana = Katakana.byChar(char) ?: error("no katakana $char")

    private fun learned(vararg chars: String): Map<CardId, CardState> =
        chars.flatMap { c -> Skill.entries.map { CardState(CardId(k(c).id, it), 3, 0, 0, null, 0, 0, 0, 0) } }.associateBy { it.id }

    /** Ids are permanent database keys; katakana uses the same id as the hiragana of the same sound. */
    @Test
    fun sameLessonsAndIdsAsHiragana() {
        assertEquals(Hiragana.all.map { it.id }, Katakana.all.map { it.id })
        assertEquals(Hiragana.all.map { it.accepted }, Katakana.all.map { it.accepted })
        assertEquals(Hiragana.lessons.map { it.title to it.group }, Katakana.lessons.map { it.title to it.group })
        assertEquals(Katakana.all.size, Katakana.all.map { it.char }.toSet().size)
    }

    @Test
    fun everyCharIsKatakana() {
        Katakana.all.forEach { kana -> assertTrue(kana.char.all { it in 'ァ'..'ヶ' }, kana.char) }
        assertNull(Katakana.byChar("あ"), "hiragana is not in the katakana catalogue")
        Katakana.all.forEach {
            assertSame(it, Katakana.byId(it.id))
            assertSame(it, Katakana.byChar(it.char))
        }
    }

    @Test
    fun lookAlikesAreSymmetricAndWithinTheScript() {
        Katakana.all.forEach { a ->
            Katakana.lookAlikesOf(a).forEach { b ->
                assertTrue(a in Katakana.lookAlikesOf(b), "${a.char}/${b.char}")
                assertFalse(a == b)
            }
        }
        assertTrue(k("ツ") in Katakana.lookAlikesOf(k("シ")))
        assertTrue(k("ン") in Katakana.lookAlikesOf(k("ソ")))
        // Voiced kana inherit their base's look-alikes, and yōon link by initial.
        assertTrue(k("ジ") in Katakana.lookAlikesOf(k("ヅ")), "ヅ/ジ like ツ/シ")
        assertTrue(k("ジ") in Katakana.lookAlikesOf(k("シ")))
        assertTrue(k("シュ") in Katakana.lookAlikesOf(k("シャ")))
    }

    @Test
    fun soundAlikesAndYoonParts() {
        assertEquals(listOf(k("ヂ")), Katakana.soundAlikesOf(k("ジ")))
        assertEquals(k("キ") to k("ヤ"), Katakana.yoonParts(k("キャ")))
        assertEquals(Hiragana.byChar("き")!! to Hiragana.byChar("や")!!, Hiragana.yoonParts(Hiragana.byChar("きゃ")!!))
        assertNull(Katakana.yoonParts(k("キ")))
        assertEquals("Basic katakana", Katakana.groupTitle(KanaGroup.BASIC))
    }

    @Test
    fun romajiConvertsToKatakana() {
        assertEquals("カメラ", Katakana.fromRomaji("kamera"))
        assertEquals("ホンヤ", Katakana.fromRomaji("hon'ya"))
        assertEquals("パン", Katakana.fromRomaji("pan"))
        assertEquals("ジャム", Katakana.fromRomaji("jamu"))
        assertNull(Katakana.fromRomaji("kitte"), "no small ッ yet")
    }

    @Test
    fun checkWordAcceptsOnlyThisScript() {
        val ok = Katakana.checkWord("terebi", Katakana.words)
        assertTrue(ok is WordCheck.Duplicate, "テレビ is bundled")
        assertEquals(WordCheck.Ok("ピザ", listOf(k("ピ"), k("ザ"))), Katakana.checkWord("ピザ", Katakana.words))
        assertEquals(WordCheck.Unsupported("ぴ"), Katakana.checkWord("ぴざ", Katakana.words))
        assertEquals(WordCheck.Unsupported("ピ"), Hiragana.checkWord("ピザ", Hiragana.words))
    }

    @Test
    fun bundledWordsAreLoanwordsInKatakana() {
        assertTrue(Katakana.words.isNotEmpty())
        Katakana.words.forEach { w -> assertEquals(w.text, w.kana.joinToString("") { it.char }) }
        assertNotNull(Katakana.wordById("kamera"))
        assertNull(Katakana.wordById("neko"), "native words stay in hiragana")
        assertTrue(Katakana.words.none { Hiragana.wordById(it.id) != null }, "word ids are unique across apps")
        assertEquals("kamera", Katakana.wordById("kamera")!!.romaji)
    }

    @Test
    fun withoutStrokeDataNothingIsDrawn() {
        assertFalse(Katakana.strokes.canDraw(k("ア")))
        assertTrue(Hiragana.strokes.canDraw(Hiragana.byChar("あ")!!))
        val session = StudySession.learn(emptyMap(), Katakana, batchSize = 5, random = Random(0))!!
        val steps = Fixtures.runSession(session)
        assertEquals(Katakana.lessons.first().kana, steps.mapNotNull { (it.task as? Task.Introduce)?.kana })
        assertTrue(steps.mapNotNull { it.task as? Task.Question }.none { it.type == QuestionType.WRITING_DRAWING })
        assertTrue(steps.mapNotNull { it.task as? Task.Question }.all { q -> q.options.all { it in Katakana.all } })
    }

    @Test
    fun learningFollowsTheKatakanaLessons() {
        val vowels = learned("ア", "イ", "ウ", "エ", "オ")
        assertEquals(Katakana.lessons[1].kana, StudySession.nextNewKana(Katakana, vowels))
        assertEquals(listOf("aisu"), Words.unlockedBy(listOf(k("ス")), vowels + learned("サ", "シ", "ス", "セ", "ソ"), Katakana.words).map { it.id })
    }

    @Test
    fun reviewAsksKatakanaWordsAndMixUpsRankInKatakana() {
        val states = learned(*Katakana.lessons.take(4).flatMap { l -> l.kana.map { it.char } }.toTypedArray())
        val session = StudySession.review(states, Katakana, now = 0, wordStates = emptyMap(), random = Random(3))!!
        val words = Fixtures.runSession(session).mapNotNull { (it.task as? Task.WordTask)?.question?.word }
        assertTrue(words.isNotEmpty() && words.all { it in Katakana.words })
        val pairs = Confusions.rank(Katakana, listOf(MixUp("shi", "tsu", 0)), now = 0)
        assertEquals(listOf(k("シ") to k("ツ")), pairs.map { it.first to it.second })
    }

    @Test
    fun misreadsAreFoundAmongKatakana() {
        val word = Katakana.wordById("kamera")!!
        assertEquals(Misread(1, k("マ")), word.misreadIn("kamara", Katakana.all, Katakana))
        assertEquals(Misread(2, k("ル")), word.misreadIn("kameru", Katakana.all, Katakana))
    }
}
