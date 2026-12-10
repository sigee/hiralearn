package hu.sigee.moji.core

import hu.sigee.moji.core.Fixtures.learned
import hu.sigee.moji.core.Fixtures.strokes
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CustomWordsTest {
    private fun ok(input: String, existing: List<Word> = Hiragana.words): WordCheck.Ok = assertIs<WordCheck.Ok>(Hiragana.checkWord(input, existing))

    private fun custom(text: String): Word = Word(Words.newCustomId(), text, Hiragana.split(text)!!)

    @Test
    fun romajiConvertsLikeAJapaneseKeyboard() {
        assertEquals("ねこ", Hiragana.fromRomaji("neko"))
        assertEquals("きょう", Hiragana.fromRomaji("kyou"))
        assertEquals("ほんや", Hiragana.fromRomaji("hon'ya"))
        assertEquals("ほにゃ", Hiragana.fromRomaji("honya"))
        assertEquals("こんにちわ", Hiragana.fromRomaji("konnichiwa"))
        assertEquals("こんにゃく", Hiragana.fromRomaji("konnyaku"))
        assertEquals("ほん", Hiragana.fromRomaji("hon"))
        assertEquals("ほん", Hiragana.fromRomaji("honn"))
        assertEquals("せんせい", Hiragana.fromRomaji("sensei"))
        assertEquals("おんな", Hiragana.fromRomaji("onna"))
        assertEquals("しち", Hiragana.fromRomaji("siti"))
        assertEquals("ちゃ", Hiragana.fromRomaji("CHA"))
        // Shared spellings go to the usual kana; the rare one has its own spelling.
        assertEquals("じず", Hiragana.fromRomaji("jizu"))
        assertEquals("ぢづを", Hiragana.fromRomaji("diduwo"))
        assertEquals("お", Hiragana.fromRomaji("o"))
        // A doubled consonant is the small っ (t before ch); hiragana has no long-vowel mark, so a macron is the vowel twice.
        assertEquals("きって", Hiragana.fromRomaji("kitte"))
        assertEquals("まっちゃ", Hiragana.fromRomaji("matcha"))
        assertEquals("まっちゃ", Hiragana.fromRomaji("maccha"))
        assertEquals("とおい", Hiragana.fromRomaji("tōi"))
        assertEquals("おおきい", Hiragana.fromRomaji("ookii"))
        // Unknown letters, and a dash in a script without ー, can't be converted.
        assertNull(Hiragana.fromRomaji("ra-men"))
        assertNull(Hiragana.fromRomaji("lemon"))
        assertNull(Hiragana.fromRomaji("ny"))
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
        assertEquals("っ", assertIs<WordCheck.Unsupported>(Hiragana.checkWord("あっ", Hiragana.words)).part)
        assertEquals("らっぱ", ok("rappa", emptyList()).text)
    }

    @Test
    fun checkRejectsWhatTheLessonsDontTeach() {
        assertEquals(WordCheck.Empty, Hiragana.checkWord("  ", Hiragana.words))
        // A small っ must come before a kana starting with a consonant; hiragana words have no ー.
        assertEquals(WordCheck.Unsupported("っ"), Hiragana.checkWord("あっ", Hiragana.words))
        assertEquals(WordCheck.Unsupported("っ"), Hiragana.checkWord("っか", Hiragana.words))
        assertEquals(WordCheck.Unsupported("っ"), Hiragana.checkWord("かっあ", Hiragana.words))
        assertEquals(WordCheck.Unsupported("っ"), Hiragana.checkWord("かっん", Hiragana.words))
        assertEquals(WordCheck.Unsupported("っ"), Hiragana.checkWord("かっっか", Hiragana.words))
        assertEquals(WordCheck.Unsupported("ー"), Hiragana.checkWord("らーめん", Hiragana.words))
        assertEquals(WordCheck.Unsupported("カ"), Hiragana.checkWord("カメラ", Hiragana.words))
        assertEquals(WordCheck.Unsupported("ゃ"), Hiragana.checkWord("ゃ", Hiragana.words))
        assertEquals(WordCheck.Unsupported("-m"), Hiragana.checkWord("ra-men", Hiragana.words))
        assertEquals(WordCheck.Unsupported("l"), Hiragana.checkWord("l", Hiragana.words))
        assertEquals(WordCheck.Ok("あ".repeat(Words.MAX_CUSTOM_KANA), List(Words.MAX_CUSTOM_KANA) { Hiragana.byChar("あ")!! }), Hiragana.checkWord("あ".repeat(10), emptyList()))
        assertEquals(WordCheck.TooLong, Hiragana.checkWord("あ".repeat(Words.MAX_CUSTOM_KANA + 1), emptyList()))
    }

    @Test
    fun checkFindsDuplicatesButNotTheWordBeingEdited() {
        val neko = Hiragana.wordById("neko")!!
        assertEquals(WordCheck.Duplicate(neko), Hiragana.checkWord("neko", Hiragana.words))
        assertIs<WordCheck.Ok>(Hiragana.checkWord("ねこ", Hiragana.words, editingId = "neko"))
        val mine = custom("てがみ")
        assertEquals(WordCheck.Duplicate(mine), Hiragana.checkWord("てがみ", Hiragana.words + mine))
        assertIs<WordCheck.Ok>(Hiragana.checkWord("てがみ", Hiragana.words + mine, editingId = mine.id))
    }

    @Test
    fun customIdsNeverLookLikeBundledOnes() {
        val id = Words.newCustomId()
        assertTrue(Words.isCustom(id))
        assertFalse(id == Words.newCustomId())
        Hiragana.words.forEach { assertFalse(Words.isCustom(it.id), it.id) }
    }

    @Test
    fun customWordsAreReadUnlockedAndUsedForRetests() {
        val tegami = custom("てがみ")
        val words = Hiragana.words + tegami
        val states = learned(*Hiragana.lessons.take(7).flatMap { l -> l.kana.map { it.char } }.toTypedArray()) +
            learned("が", "ぎ", "ぐ", "げ", "ご")
        assertTrue(tegami in Words.readable(states, words))
        assertFalse(tegami in Words.readable(states, Hiragana.words))
        assertTrue(tegami in Words.unlockedBy(listOf(Hiragana.byChar("が")!!), states, words))
        assertTrue(tegami in WordSession.wordsToRead(states, words, Random(1)))

        val session = WordSession.start(states, Hiragana, QuestionTypes(drawing = false), limit = 500, random = Random(2), words = words)!!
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
        val session = WordSession.startWith(listOf(Hiragana.wordById("tenki")!!), states, Hiragana, types, random = Random(3), allWords = Hiragana.words + tegami)!!
        assertEquals(QuestionType.READING_TYPING, session.current!!.type)
        // て read as へ: て is not known, so another word with て comes back.
        session.commit(session.evaluate(WordAnswer.Typed("henki")), 0)
        val later = generateSequence { session.current?.also { session.commit(session.evaluate(rightWordAnswer(it)), 0) } }.map { it.word }.toList()
        assertTrue(tegami in later, later.map { it.text }.toString())
    }

    @Test
    fun learnListsCustomWordsAmongTheUnlocked() {
        val aoi = custom("あおい")
        val session = StudySession.learn(emptyMap(), Hiragana, listeningEnabled = false, random = Random(4), words = Hiragana.words + aoi)!!
        val steps = Fixtures.runSession(session)
        assertTrue(steps.isNotEmpty())
        assertTrue(aoi in session.summary.newWords)
    }
}
