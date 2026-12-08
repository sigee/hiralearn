package hu.sigee.moji.core

enum class KanaGroup { BASIC, DAKUTEN, YOON }

/**
 * One learnable item.
 *
 * @param id stable identifier used for persistence and (future) sync. Never change it once shipped. Within a script it
 *   is the Hepburn reading, so the same sound has the same id in every script (か and カ are both `ka`).
 * @param char the kana as displayed.
 * @param romaji the Hepburn reading shown to the learner.
 * @param accepted every typed answer counted as correct (Hepburn plus Kunrei/Nihon-shiki variants).
 */
data class Kana(
    val id: String,
    val char: String,
    val romaji: String,
    val accepted: Set<String>,
    val lesson: Int,
    val group: KanaGroup,
) {
    /** Two kana are indistinguishable by sound when they share an accepted reading (じ/ぢ, ず/づ, お/を). */
    fun soundsLike(other: Kana): Boolean = accepted.any { it in other.accepted }
}

data class Lesson(val index: Int, val title: String, val group: KanaGroup, val kana: List<Kana>)

/**
 * A kana writing system an app teaches (hiragana, katakana): its catalogue in lesson order, which kana look or sound
 * alike, its stroke data and its bundled words. All learning logic takes the script it works on, so every app runs the
 * same logic on its own kana; nothing in core may assume a particular script.
 *
 * @param name the script's English name, as in "Basic hiragana".
 * @param rows the lessons, each a row of specs `char:romaji[:alt1|alt2]`; the id is the romaji unless the alt list
 *   holds `#id`.
 * @param lookAlikeGroups strings of kana learners mix up because they look alike (each group links all its kana).
 * @param voicedBase voiced kana → its unvoiced base (が → か, ぱ → は).
 * @param strokesResource the Java resource with the stroke data (see `tools/kvg2txt.py`), or null while the script
 *   has none (then nothing is drawn, every writing question is multiple choice).
 * @param wordSpecs the bundled words, `id:text`, roughly in the order the lessons unlock them.
 */
abstract class KanaScript(
    val name: String,
    rows: List<KanaRow>,
    lookAlikeGroups: List<String>,
    voicedBase: Map<String, String>,
    private val strokesResource: String?,
    wordSpecs: List<String>,
) {
    val lessons: List<Lesson> = rows.mapIndexed { index, row ->
        Lesson(
            index = index,
            title = row.title,
            group = row.group,
            kana = row.items.map { spec ->
                val parts = spec.split(":")
                val rawAlts = parts.getOrNull(2)?.split("|").orEmpty()
                val explicitId = rawAlts.firstOrNull { it.startsWith("#") }?.removePrefix("#")
                Kana(
                    id = explicitId ?: parts[1],
                    char = parts[0],
                    romaji = parts[1],
                    accepted = rawAlts.filterNot { it.startsWith("#") }.toSet() + parts[1],
                    lesson = index,
                    group = row.group,
                )
            },
        )
    }

    val all: List<Kana> = lessons.flatMap { it.kana }

    private val byId: Map<String, Kana> = all.associateBy { it.id }
    private val byChar: Map<String, Kana> = all.associateBy { it.char }

    init {
        check(byId.size == all.size) { "Duplicate kana id" }
    }

    fun byId(id: String): Kana? = byId[id]
    fun byChar(char: String): Kana? = byChar[char]

    /** English name of [group]; the app shows translated ones. */
    fun groupTitle(group: KanaGroup): String = when (group) {
        KanaGroup.BASIC -> "Basic $name"
        KanaGroup.DAKUTEN -> "Dakuten & handakuten"
        KanaGroup.YOON -> "Combinations (yōon)"
    }

    private val lookAlikes: Map<String, Set<String>> by lazy {
        val map = mutableMapOf<String, MutableSet<String>>()
        fun link(a: String, b: String) {
            if (a == b || byChar[a] == null || byChar[b] == null) return
            map.getOrPut(a) { mutableSetOf() } += b
            map.getOrPut(b) { mutableSetOf() } += a
        }
        lookAlikeGroups.forEach { group ->
            val chars = group.map { it.toString() }
            chars.forEach { a -> chars.forEach { b -> link(a, b) } }
        }
        // Voiced kana are confused with their unvoiced base, with each other (ば/ぱ), and
        // inherit the look-alikes of their base (ぼ/ば like ほ/は).
        voicedBase.forEach { (voiced, base) -> link(voiced, base) }
        voicedBase.entries.groupBy({ it.value }, { it.key }).values.forEach { family ->
            family.forEach { a -> family.forEach { b -> link(a, b) } }
        }
        voicedBase.forEach { (voiced, base) ->
            map[base].orEmpty().toList().forEach { baseAlike ->
                voicedBase.filter { it.value == baseAlike }.keys.forEach { link(voiced, it) }
            }
        }
        // Yōon: same initial with a different small kana, or same small kana with a look-alike initial.
        val yoon = all.filter { it.group == KanaGroup.YOON }
        yoon.forEach { a ->
            yoon.forEach { b ->
                val sameInitial = a.char[0] == b.char[0]
                val sameSmall = a.char[1] == b.char[1]
                val initialsAlike = map[a.char[0].toString()]?.contains(b.char[0].toString()) == true
                if (sameInitial || (sameSmall && initialsAlike)) link(a.char, b.char)
            }
        }
        map
    }

    /** Kana that look similar to [kana] (unordered). */
    fun lookAlikesOf(kana: Kana): List<Kana> =
        lookAlikes[kana.char].orEmpty().mapNotNull { byChar[it] }

    /** Other kana pronounced the same (じ/ぢ, ず/づ, お/を): hearing the sound alone can't tell them apart. */
    fun soundAlikesOf(kana: Kana): List<Kana> = all.filter { it.id != kana.id && it.soundsLike(kana) }

    /**
     * The two kana a yōon is written with: its initial and the full-size kana of its small one (きゃ → き, や), or null
     * for a single kana. In Unicode a small ya, yu or yo comes right before its full-size kana, in both scripts.
     */
    fun yoonParts(kana: Kana): Pair<Kana, Kana>? {
        if (kana.char.length != 2) return null
        val initial = byChar(kana.char.substring(0, 1)) ?: return null
        val full = byChar((kana.char[1] + 1).toString()) ?: return null
        return initial to full
    }

    /** Reference strokes of this script; loaded on first use (parsing takes a moment, so apps warm it up early). */
    val strokes: StrokeLibrary by lazy {
        strokesResource?.let { StrokeLibrary.loadResource(it) } ?: StrokeLibrary(emptyMap())
    }

    /** The bundled words; meanings are translated in the app by id. */
    val words: List<Word> by lazy {
        wordSpecs.map { spec ->
            val (id, text) = spec.split(":")
            Word(id, text, split(text) ?: error("Word $id uses kana outside the catalogue"))
        }.also { words -> check(words.map { it.id }.toSet().size == words.size) { "Duplicate word id" } }
    }

    private val wordsById: Map<String, Word> by lazy { words.associateBy { it.id } }

    /** The bundled word with [id], or null (a learner's word, or a word of another version). */
    fun wordById(id: String): Word? = wordsById[id]

    /** Splits [text] into catalogue kana, taking a yōon (two characters) before a single kana. Null if it can't. */
    fun split(text: String): List<Kana>? {
        val out = mutableListOf<Kana>()
        var i = 0
        while (i < text.length) {
            val kana = kanaAt(text, i) ?: return null
            out += kana
            i += kana.char.length
        }
        return out
    }

    /** The catalogue kana at [i] in [text], a yōon (two characters) before a single kana. */
    private fun kanaAt(text: String, i: Int): Kana? =
        byChar(text.substring(i, minOf(i + 2, text.length))) ?: byChar(text.substring(i, i + 1))

    /**
     * Checks a word the learner wants to add, typed in this script or in rōmaji (converted with [fromRomaji]). It must
     * use only catalogue kana (no small っ, no ー, no kana of another script, no kanji), have at most
     * [Words.MAX_CUSTOM_KANA] kana and not be in [existing] yet; the word with id [editingId] (the one being edited)
     * doesn't count as a duplicate.
     */
    fun checkWord(input: String, existing: Collection<Word>, editingId: String? = null): WordCheck {
        val typed = input.filterNot { it.isWhitespace() }
        if (typed.isEmpty()) return WordCheck.Empty
        val text = if (typed.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }) {
            fromRomaji(typed) ?: return WordCheck.Unsupported(firstUnconvertible(typed))
        } else {
            typed
        }
        val kana = mutableListOf<Kana>()
        var i = 0
        while (i < text.length) {
            val k = kanaAt(text, i) ?: return WordCheck.Unsupported(text[i].toString())
            kana += k
            i += k.char.length
        }
        if (kana.size > Words.MAX_CUSTOM_KANA) return WordCheck.TooLong
        existing.firstOrNull { it.text == text && it.id != editingId }?.let { return WordCheck.Duplicate(it) }
        return WordCheck.Ok(text, kana)
    }

    /** Every accepted spelling → its kana; a spelling two kana share (ji, zu, o) goes to the one taught first. */
    private val bySpelling: Map<String, Kana> by lazy {
        buildMap { all.forEach { k -> k.accepted.forEach { putIfAbsent(it, k) } } }
    }

    /** The syllabic n (ん, ン). */
    private val syllabicN: String by lazy { byId("n")?.char ?: error("$name has no syllabic n") }

    /**
     * Rōmaji to kana, the way a Japanese keyboard does it: the longest spelling first (kya before ki), n before a
     * consonant or at the end is ん, and nn or n' is ん too (hon'ya → ほんや, konnichi → こんにち). Spellings two kana
     * share go to the common one (ji → じ, zu → ず, o → お); di, du and wo give ぢ, づ and を. Null if a part can't be
     * converted (a doubled consonant for っ, a letter that starts no kana).
     */
    fun fromRomaji(romaji: String): String? = convertRomaji(romaji.lowercase()).first

    private fun firstUnconvertible(romaji: String): String {
        val lower = romaji.lowercase()
        return lower.substring(convertRomaji(lower).second).take(2)
    }

    /** The conversion of [text], or null and the index where it got stuck. */
    private fun convertRomaji(text: String): Pair<String?, Int> {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == 'n') {
                val next = text.getOrNull(i + 1)
                when {
                    next == '\'' -> { out.append(syllabicN); i += 2; continue }
                    next == 'n' -> {
                        // nn before a vowel or y: the second n starts the next kana (konnichi, konnyaku).
                        val after = text.getOrNull(i + 2)
                        out.append(syllabicN)
                        i += if (after != null && (after in "aiueoy")) 1 else 2
                        continue
                    }
                    next == null || next !in "aiueoy" -> { out.append(syllabicN); i += 1; continue }
                }
            }
            val match = (3 downTo 1).firstNotNullOfOrNull { len ->
                if (i + len > text.length) null else bySpelling[text.substring(i, i + len)]?.takeIf { it.id != "n" }?.let { it to len }
            } ?: return null to i
            out.append(match.first.char)
            i += match.second
        }
        return out.toString() to text.length
    }

    override fun toString(): String = name
}

/** One lesson of a [KanaScript]: its English [title] and its kana as `char:romaji[:alt1|alt2]` specs. */
class KanaRow(val title: String, val group: KanaGroup, val items: List<String>)

internal fun row(title: String, group: KanaGroup, vararg items: String): KanaRow = KanaRow(title, group, items.toList())
