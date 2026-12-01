package hu.sigee.hiralearn.core

import hu.sigee.hiralearn.core.Fixtures.learned
import hu.sigee.hiralearn.core.Fixtures.strokes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomWordsTest {
    private fun ok(input: String, existing: List<Word> = Words.all): WordCheck.Ok = assertIs<WordCheck.Ok>(Words.check(input, existing))

    private fun custom(text: String): Word = Word(Words.newCustomId(), text, Words.split(text)!!)

    @Test
    fun romajiConvertsLikeAJapaneseKeyboard() {
        assertEquals("ねこ", Words.fromRomaji("neko"))
        assertEquals("きょう", Words.fromRomaji("kyou"))
        assertEquals("ほんや", Words.fromRomaji("hon'ya"))
        assertEquals("ほにゃ", Words.fromRomaji("honya"))
        assertEquals("こんにちわ", Words.fromRomaji("konnichiwa"))
        assertEquals("こんにゃく", Words.fromRomaji("konnyaku"))
        assertEquals("ほん", Words.fromRomaji("hon"))
        assertEquals("ほん", Words.fromRomaji("honn"))
        assertEquals("せんせい", Words.fromRomaji("sensei"))
        assertEquals("おんな", Words.fromRomaji("onna"))
        assertEquals("しち", Words.fromRomaji("siti"))
        assertEquals("ちゃ", Words.fromRomaji("CHA"))
        // Shared spellings go to the usual kana; the rare one has its own spelling.
        assertEquals("じず", Words.fromRomaji("jizu"))
        assertEquals("ぢづを", Words.fromRomaji("diduwo"))
        assertEquals("お", Words.fromRomaji("o"))
        // っ and unknown letters can't be converted.
        assertNull(Words.fromRomaji("kitte"))
        assertNull(Words.fromRomaji("lemon"))
        assertNull(Words.fromRomaji("ny"))
    }

    @Test
    fun checkAcceptsHiraganaOrRomajiAndSplitsIt() {
        val word = ok("てがみ")
        assertEquals("てがみ", word.text)
        assertEquals(listOf("te", "ga", "mi"), word.kana.map { it.id })
        assertEquals("てがみ", ok(" te gami ").text)
        assertEquals(listOf("kyo", "u"), ok("kyou", emptyList()).kana.map { it.id })
        assertEquals(1, ok("き").kana.size)
    }

    @Test
    fun everyLatinLetterAndTheApostropheCountAsRomaji() {
        // a, z, A and Z are the ends of the letter ranges; ' is how ん before a vowel or y is typed.
        assertEquals("みず", ok("mizu", emptyList()).text)
        assertEquals("ぞう", ok("ZOU", emptyList()).text)
        assertEquals("ああ", ok("Aa", emptyList()).text)
        assertEquals("ほんや", ok("hon'ya", emptyList()).text)
        assertEquals("っ", assertIs<WordCheck.Unsupported>(Words.check("きって", Words.all)).part)
    }

    @Test
    fun checkRejectsWhatTheLessonsDontTeach() {
        assertEquals(WordCheck.Empty, Words.check("  ", Words.all))
        assertEquals(WordCheck.Unsupported("っ"), Words.check("きって", Words.all))
        assertEquals(WordCheck.Unsupported("ー"), Words.check("らーめん", Words.all))
        assertEquals(WordCheck.Unsupported("カ"), Words.check("カメラ", Words.all))
        assertEquals(WordCheck.Unsupported("ゃ"), Words.check("ゃ", Words.all))
        assertEquals(WordCheck.Unsupported("tt"), Words.check("kitte", Words.all))
        assertEquals(WordCheck.Unsupported("l"), Words.check("l", Words.all))
        assertEquals(WordCheck.Ok("あ".repeat(Words.MAX_CUSTOM_KANA), List(Words.MAX_CUSTOM_KANA) { Hiragana.byChar("あ")!! }), Words.check("あ".repeat(10), emptyList()))
        assertEquals(WordCheck.TooLong, Words.check("あ".repeat(Words.MAX_CUSTOM_KANA + 1), emptyList()))
    }

    @Test
    fun checkFindsDuplicatesButNotTheWordBeingEdited() {
        val neko = Words.byId("neko")!!
        assertEquals(WordCheck.Duplicate(neko), Words.check("neko", Words.all))
        assertIs<WordCheck.Ok>(Words.check("ねこ", Words.all, editingId = "neko"))
        val mine = custom("てがみ")
        assertEquals(WordCheck.Duplicate(mine), Words.check("てがみ", Words.all + mine))
        assertIs<WordCheck.Ok>(Words.check("てがみ", Words.all + mine, editingId = mine.id))
    }

    @Test
    fun customIdsNeverLookLikeBundledOnes() {
        val id = Words.newCustomId()
        assertTrue(Words.isCustom(id))
        assertFalse(id == Words.newCustomId())
        Words.all.forEach { assertFalse(Words.isCustom(it.id), it.id) }
    }

    @Test
    fun customWordsAreReadUnlockedAndUsedForRetests() {
        val tegami = custom("てがみ")
        val words = Words.all + tegami
        val states = learned(*Hiragana.lessons.take(7).flatMap { l -> l.kana.map { it.char } }.toTypedArray()) +
            learned("が", "ぎ", "ぐ", "げ", "ご")
        assertTrue(tegami in Words.readable(states, words))
        assertFalse(tegami in Words.readable(states))
        assertTrue(tegami in Words.unlockedBy(listOf(Hiragana.byChar("が")!!), states, words))
        assertTrue(tegami in WordSession.wordsToRead(states, Random(1), words))

        val session = WordSession.start(states, strokes, QuestionTypes(drawing = false), limit = 500, random = Random(2), words = words)!!
        val asked = generateSequence { session.current?.also { session.commit(session.evaluate(rightWordAnswer(it)), 0) } }
            .map { it.word }.toList()
        assertTrue(tegami in asked)
    }

    @Test
    fun aMixUpCanBringBackACustomWord() {
        // Only two words with て: a mix-up in one brings back the other, here the learner's own.
        val tegami = custom("てがみ")
        val states = readingOnly("て", "が", "み", "ん", "き")
        val types = QuestionTypes(choice = false, listening = false)
        val session = WordSession.startWith(listOf(Words.byId("tenki")!!), states, strokes, types, random = Random(3), allWords = Words.all + tegami)!!
        assertEquals(QuestionType.READING_TYPING, session.current!!.type)
        // て read as へ: て is not known, so another word with て comes back.
        session.commit(session.evaluate(WordAnswer.Typed("henki")), 0)
        val later = generateSequence { session.current?.also { session.commit(session.evaluate(rightWordAnswer(it)), 0) } }.map { it.word }.toList()
        assertTrue(tegami in later, later.map { it.text }.toString())
    }

    @Test
    fun learnListsCustomWordsAmongTheUnlocked() {
        val aoi = custom("あおい")
        val session = StudySession.learn(emptyMap(), strokes, listeningEnabled = false, random = Random(4), words = Words.all + aoi)!!
        val steps = Fixtures.runSession(session)
        assertTrue(steps.isNotEmpty())
        assertTrue(aoi in session.summary.newWords)
    }
}
