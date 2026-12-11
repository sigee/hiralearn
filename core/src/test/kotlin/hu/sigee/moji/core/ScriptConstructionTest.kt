package hu.sigee.moji.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * How a [KanaScript] builds its catalogue, look-alikes, words and spellings, on a small script built anew in every test.
 *
 * Hiragana and Katakana are singletons: their constructor and lazy properties run once per JVM, before PIT inserts most
 * mutants, so a mutant there is often never executed and "survives" however well the tests pin the result. Which ones
 * survive then depends on the compiler's bytecode and on test order (Kotlin 2.5 dropped the kill rate from 91% to 89%
 * without a source change). A fresh script runs that code inside the test, so its mutants are judged on the behaviour.
 */
class ScriptConstructionTest {
    private class MiniScript(
        rows: List<KanaRow> = MINI_ROWS,
        sokuon: String? = "っ",
        choon: String? = null,
        strokesResource: String? = null,
        wordSpecs: List<String> = listOf("aki:あき", "kippu:きっぷ", "hon:ほん"),
    ) : KanaScript(
        name = "mini",
        rows = rows,
        // き/し only so that a yōon pair with look-alike initials exists; "ix" names a kana outside the catalogue.
        lookAlikeGroups = listOf("はほ", "あお", "きし", "ix", "ああ"),
        voicedBase = mapOf("が" to "か", "ば" to "は", "ぱ" to "は", "ぼ" to "ほ"),
        sokuon = sokuon,
        choon = choon,
        strokesResource = strokesResource,
        wordSpecs = wordSpecs,
    )

    private fun MiniScript.char(c: String): Kana = assertNotNull(byChar(c), c)

    @Test
    fun specsBecomeKanaWithIdsRomajiAndAcceptedSpellings() {
        val script = MiniScript()
        assertEquals(listOf("Vowels", "K-row", "H-row", "Y-row", "Voiced", "Yoon"), script.lessons.map { it.title })
        assertEquals(listOf("あ", "い", "う", "え", "お"), script.lessons[0].kana.map { it.char })
        assertEquals(Kana("a", "あ", "a", setOf("a"), 0, KanaGroup.BASIC), script.char("あ"))
        assertEquals(Kana("shi", "し", "shi", setOf("shi", "si"), 2, KanaGroup.BASIC), script.char("し"))
        // `#di` gives the id and is no spelling; the reading stays ji.
        assertEquals(Kana("di", "ぢ", "ji", setOf("ji", "di"), 4, KanaGroup.DAKUTEN), script.char("ぢ"))
        assertEquals(script.char("ぢ"), script.byId("di"))
        assertEquals(script.lessons.flatMap { it.kana }, script.all)
    }

    @Test
    fun marksAreTheScriptsOwnAndComeAfterTheLessons() {
        val lessons = MINI_ROWS.size
        assertEquals(
            listOf(Kana(KanaScript.SOKUON, "っ", "", emptySet(), lessons, KanaGroup.MARK)),
            MiniScript().marks,
        )
        assertEquals(
            listOf(Kana(KanaScript.CHOON, "ー", "", emptySet(), lessons, KanaGroup.MARK)),
            MiniScript(sokuon = null, choon = "ー", wordSpecs = emptyList()).marks,
        )
        assertEquals(emptyList(), MiniScript(sokuon = null, wordSpecs = listOf("aki:あき")).marks)
    }

    @Test
    fun aDuplicateKanaIdIsRejected() {
        val twice = MINI_ROWS + row("Again", KanaGroup.BASIC, "カ:ka")
        assertEquals("Duplicate kana id", assertFailsWith<IllegalStateException> { MiniScript(rows = twice) }.message)
    }

    @Test
    fun lookAlikesLinkGroupsVoicedFamiliesAndYoon() {
        val script = MiniScript()
        val alikes = script.all.associate { k -> k.char to script.lookAlikesOf(k).map { it.char }.toSet() }.filterValues { it.isNotEmpty() }
        assertEquals(
            mapOf(
                "あ" to setOf("お"), "お" to setOf("あ"),
                "き" to setOf("し"), "し" to setOf("き"),
                "か" to setOf("が"), "が" to setOf("か"),
                "は" to setOf("ほ", "ば", "ぱ"), "ほ" to setOf("は", "ぼ"),
                // Voiced kana: their base, each other, and the voiced kana of their base's look-alikes.
                "ば" to setOf("は", "ぱ", "ぼ"), "ぱ" to setOf("は", "ば", "ぼ"), "ぼ" to setOf("ほ", "ば", "ぱ"),
                // Yōon: same initial, or same small kana with look-alike initials.
                "きゃ" to setOf("きゅ", "しゃ"), "きゅ" to setOf("きゃ"),
                "しゃ" to setOf("しょ", "きゃ"), "しょ" to setOf("しゃ"),
            ),
            alikes,
        )
    }

    @Test
    fun wordsAreSplitIntoKanaAndFoundById() {
        val script = MiniScript()
        assertEquals(listOf("aki", "kippu", "hon"), script.words.map { it.id })
        assertEquals(listOf("き", "っ", "ぷ"), script.words[1].kana.map { it.char })
        assertEquals(script.words[2], script.wordById("hon"))
        assertNull(script.wordById("nope"))
    }

    @Test
    fun badWordsAreRejectedWhenTheWordsAreFirstRead() {
        val duplicate = MiniScript(wordSpecs = listOf("aki:あき", "aki:あお"))
        assertEquals("Duplicate word id", assertFailsWith<IllegalStateException> { duplicate.words }.message)
        val foreign = MiniScript(wordSpecs = listOf("neko:ねこ"))
        assertEquals("Word neko uses kana outside the catalogue", assertFailsWith<IllegalStateException> { foreign.words }.message)
    }

    @Test
    fun strokesComeFromTheResourceOrAreEmpty() {
        val none = MiniScript()
        assertNull(none.strokes.strokesFor(none.char("あ")))
        val loaded = MiniScript(strokesResource = "/hiragana_strokes.txt")
        assertTrue(loaded.strokes.strokesFor(loaded.char("あ")).orEmpty().isNotEmpty())
    }

    @Test
    fun romajiUsesTheFirstTaughtSpellingAndTheSyllabicN() {
        val script = MiniScript()
        assertEquals("じ", script.fromRomaji("ji"))
        assertEquals("ぢ", script.fromRomaji("di"))
        assertEquals("ほん", script.fromRomaji("hon"))
        assertEquals("かんぱ", script.fromRomaji("kanpa"))
        assertEquals("きっぷ", script.fromRomaji("kippu"))
    }

    @Test
    fun romajiAcceptsTheWholeAlphabetInEitherCase() {
        // z is the last letter: a typed word with it is rōmaji, and zz doubles it with the small tsu.
        assertEquals(WordCheck.Ok("ずし", Hiragana.split("ずし")!!), Hiragana.checkWord("zushi", emptyList()))
        assertEquals(WordCheck.Ok("ずし", Hiragana.split("ずし")!!), Hiragana.checkWord("ZUSHI", emptyList()))
        assertEquals(WordCheck.Ok("あい", Hiragana.split("あい")!!), Hiragana.checkWord("Ai", emptyList()))
        assertEquals("あっず", Hiragana.fromRomaji("azzu"))
    }

    private companion object {
        val MINI_ROWS = listOf(
            row("Vowels", KanaGroup.BASIC, "あ:a", "い:i", "う:u", "え:e", "お:o"),
            row("K-row", KanaGroup.BASIC, "か:ka", "き:ki"),
            row("H-row", KanaGroup.BASIC, "は:ha", "ほ:ho", "し:shi:si", "ん:n:nn"),
            row("Y-row", KanaGroup.BASIC, "や:ya", "ゆ:yu", "よ:yo"),
            row("Voiced", KanaGroup.DAKUTEN, "が:ga", "じ:ji:zi", "ぢ:ji:di|#di", "ば:ba", "ぱ:pa", "ぼ:bo", "ぷ:pu"),
            row("Yoon", KanaGroup.YOON, "きゃ:kya", "きゅ:kyu", "しゃ:sha", "しょ:sho"),
        )
    }
}
