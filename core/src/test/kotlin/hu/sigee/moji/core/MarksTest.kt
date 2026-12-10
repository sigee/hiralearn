package hu.sigee.moji.core

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The small tsu (っ, ッ) and the long-vowel mark (ー) in words: no cards of their own, read as part of the word. */
class MarksTest {
    private fun word(script: KanaScript, text: String) = Word("w", text, script.split(text) ?: error("can't split $text"))
    private fun kata(text: String) = word(Katakana, text)
    private fun hira(text: String) = word(Hiragana, text)
    private fun k(char: String): Kana = Katakana.byChar(char) ?: error("no katakana $char")

    private fun learned(vararg chars: String, level: Int = 3): Map<CardId, CardState> =
        chars.flatMap { c -> Skill.entries.map { CardState(CardId(k(c).id, it), level, 0, 0, null, 0, 0, 0, 0) } }.associateBy { it.id }

    @Test
    fun theMarksOfEachScript() {
        assertEquals(listOf("ッ", "ー"), Katakana.marks.map { it.char })
        assertEquals(listOf("っ"), Hiragana.marks.map { it.char })
        assertEquals(listOf(KanaScript.SOKUON, KanaScript.CHOON), Katakana.marks.map { it.id })
        assertTrue(Katakana.marks.all { it.isMark && it.group == KanaGroup.MARK && it.accepted.isEmpty() })
        assertFalse(k("ツ").isMark)
        assertNull(Katakana.byChar("ッ"), "a mark is no catalogue kana")
    }

    @Test
    fun romajiDoublesTheConsonantAndLengthensTheVowel() {
        assertEquals("kippu", hira("きっぷ").romaji)
        assertEquals("matchi", kata("マッチ").romaji)
        assertEquals("beddo", kata("ベッド").romaji)
        assertEquals("kōhī", kata("コーヒー").romaji)
        assertEquals("koohii", kata("コーヒー").typedRomaji)
        assertEquals("rāmen", kata("ラーメン").romaji)
        assertEquals("shawā", kata("シャワー").romaji)
        assertEquals("yōroppa", kata("ヨーロッパ").romaji)
        assertEquals("kēki", kata("ケーキ").romaji)
        assertEquals("sūpu", kata("スープ").romaji)
        assertEquals("hon'ya", kata("ホンヤ").romaji)
        // A mark where it can't be read (only in a hand-made list) adds nothing.
        assertEquals("a", Word.romajiOf(listOf(k("ア"), Katakana.marks[0])))
        assertEquals("n", Word.romajiOf(listOf(k("ン"), Katakana.marks[1])))
        assertEquals("n", Word.romajiOf(listOf(k("ン"), Katakana.marks[1]), typed = true))
    }

    @Test
    fun aLongVowelIsTypedTwiceWithADashOrAMacron() {
        val coffee = kata("コーヒー")
        listOf("koohii", "kōhī", "ko-hi-", "KOOHII", " koo hii ", "kôhî").forEach { assertTrue(coffee.isReadAs(it), it) }
        listOf("kohi", "koohi", "kohii", "kooohii", "koo-hii-x").forEach { assertFalse(coffee.isReadAs(it), it) }
    }

    @Test
    fun romajiWithMacronsAndDoubledConsonantsBecomesKana() {
        // ā is the first macron: a long vowel in katakana, the vowel twice where the script has no ー.
        assertEquals("カーメン", Katakana.fromRomaji("kāmen"))
        assertEquals("かあめん", Hiragana.fromRomaji("kāmen"))
        // z is the last letter that can be doubled.
        assertEquals("オッザ", Katakana.fromRomaji("ozza"))
        assertEquals("きっぷ", Hiragana.fromRomaji("kippu"))
    }

    @Test
    fun aSmallTsuIsTheNextConsonantTwice() {
        assertTrue(kata("ベッド").isReadAs("beddo"))
        assertFalse(kata("ベッド").isReadAs("bedo"))
        assertFalse(kata("ベッド").isReadAs("bettdo"))
        assertTrue(kata("マッチ").isReadAs("matchi"))
        assertTrue(kata("マッチ").isReadAs("macchi"))
        assertTrue(kata("マッチ").isReadAs("matti"))
        assertFalse(kata("マッチ").isReadAs("machi"))
        assertTrue(hira("きっぷ").isReadAs("kippu"))
        assertTrue(hira("いっしょ").isReadAs("issho"))
        assertTrue(hira("いっしょ").isReadAs("issyo"))
        // Dashes between kana are still fine where no ー is.
        assertTrue(hira("きっぷ").isReadAs("kip-pu"))
        assertTrue(hira("きっぷ").isReadAs("-kippu-"))
    }

    @Test
    fun aMisreadIsAKanaNeverAMark() {
        val bed = kata("ベッド")
        assertEquals(Misread(0, k("ケ")), bed.misreadIn("keddo", emptyList(), Katakana))
        assertEquals(Misread(2, k("ト")), bed.misreadIn("betto", emptyList(), Katakana))
        val coffee = kata("コーヒー")
        assertEquals(Misread(2, k("ミ")), coffee.misreadIn("koomii", emptyList(), Katakana))
        // Leaving out a mark is wrong, but no kana was taken for another.
        assertNull(coffee.misreadIn("kohi", emptyList(), Katakana))
        assertNull(bed.misreadIn("bedo", emptyList(), Katakana))
        assertNull(coffee.misreadIn("koohii", emptyList(), Katakana))
    }

    @Test
    fun marksNeedNoCard() {
        val sauce = kata("ソース")
        assertEquals(listOf(k("ソ"), k("ス")), sauce.cardKana)
        assertEquals(listOf(Katakana.marks[1]), sauce.marks)
        val states = learned("ソ", "ス", level = 2) + learned("ア", level = 5)
        assertTrue(Words.isReadable(sauce, states))
        assertEquals(2, Words.readingLevel(sauce, states))
        assertTrue(WordCards.canAsk(sauce, Skill.WRITING, states))
        assertFalse(Words.isReadable(kata("ベッド"), learned("ベ")))
        assertEquals(listOf(Katakana.marks[0]), kata("ヨーロッパ").marks.filter { it.id == KanaScript.SOKUON })
        assertEquals(2, kata("ヨーロッパ").marks.size)
    }

    @Test
    fun optionsNeverSwapAMark() {
        val known = Katakana.all
        val words = listOf("ベッド", "コーヒー", "ヨーロッパ", "サッカー").map(::kata)
        (0 until 30).forEach { seed ->
            val quiz = WordQuiz(Katakana, known, Random(seed))
            words.forEach { w ->
                val q = quiz.question(w, QuestionType.READING_CHOICE)
                assertEquals(StudySession.OPTION_COUNT, q.options.size)
                q.options.forEach { option ->
                    w.kana.forEachIndexed { i, unit -> if (unit.isMark) assertEquals(unit, option.kana[i], "${w.text}: ${option.text}") }
                    option.misread?.let { assertFalse(w.kana[it.position].isMark) }
                }
                assertEquals(1, q.options.count { it.misread == null && it.text == w.text })
                assertEquals(q.options.size, q.options.map { it.romaji }.toSet().size)
            }
        }
    }

    @Test
    fun aWordWithMarksIsDrawnMarkByMarkAndAWrongMarkIsNoMixUp() {
        val strokes = Katakana.strokes
        val bed = kata("ベッド")
        val quiz = WordQuiz(Katakana, Katakana.all, Random(0))
        assertEquals(QuestionType.WRITING_DRAWING, quiz.typeFor(bed, QuestionType.WRITING_DRAWING, drawingEnabled = true))
        val q = quiz.question(bed, QuestionType.WRITING_DRAWING)
        val right = quiz.evaluate(q, WordAnswer.Drawn(bed.kana.map { strokes.strokesFor(it)!! }))
        assertTrue(right.correct)
        // シ drawn where ッ goes: wrong, but no kana card is reset for it.
        val wrong = quiz.evaluate(q, WordAnswer.Drawn(listOf(strokes.strokesFor(k("ベ"))!!, strokes.strokesFor(k("シ"))!!, strokes.strokesFor(k("ド"))!!)))
        assertFalse(wrong.correct)
        assertFalse(wrong.drawings!![1].correct)
        assertNull(wrong.misread)
        // A kana drawn like another is still a mix-up.
        val mixed = quiz.evaluate(q, WordAnswer.Drawn(listOf(strokes.strokesFor(k("ベ"))!!, strokes.strokesFor(Katakana.marks[0])!!, strokes.strokesFor(k("ト"))!!)))
        assertFalse(mixed.correct)
        assertEquals(Misread(2, k("ト")), mixed.misread)
    }

    @Test
    fun aMarkCanBeDrawnInBothScripts() {
        assertTrue(Hiragana.strokes.canDraw(Hiragana.marks.single()))
        Katakana.marks.forEach { assertTrue(Katakana.strokes.canDraw(it), it.char) }
        val grader = HandwritingGrader(Katakana.strokes)
        val long = Katakana.marks[1]
        assertTrue(grader.grade(Katakana.strokes.strokesFor(long)!!, long, Katakana.all).correct)
    }

    @Test
    fun bundledWordsUseMarksOnlyWhereTheyCanBeRead() {
        val katakanaWithMarks = Katakana.words.filter { it.marks.isNotEmpty() }
        assertTrue(katakanaWithMarks.size >= 70, "${katakanaWithMarks.size}")
        assertTrue(Hiragana.words.any { it.marks.isNotEmpty() })
        assertTrue(Hiragana.words.none { w -> w.kana.any { it.id == KanaScript.CHOON } }, "native words don't use ー")
        (Hiragana.words + Katakana.words).forEach { w ->
            assertEquals(w, Word(w.id, w.text, (if (w in Hiragana.words) Hiragana else Katakana).split(w.text)!!))
            assertTrue(w.isReadAs(w.typedRomaji), w.text)
            assertTrue(w.isReadAs(w.romaji), w.text)
        }
    }
}
