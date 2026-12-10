package hu.sigee.moji.core

/**
 * A real Japanese word written only with kana from the catalogue (and the script's marks), read once all of its kana
 * are known.
 *
 * @param id stable identifier (persistence, translations of the meaning, future sync). Never change it once shipped.
 * @param text the word in its script.
 * @param kana [text] split into catalogue kana and marks; a yōon (きゃ) is one unit, like its card, and so is a mark
 *   (っ, ー), which has no card ([cardKana] are the units that do).
 */
data class Word(val id: String, val text: String, val kana: List<Kana>) {
    /**
     * Hepburn reading for display: n' where ん would otherwise merge with the next kana (ほんや → hon'ya), a small tsu
     * doubles the next consonant (きっぷ → kippu, マッチ → matchi) and a long-vowel mark puts a macron on the vowel
     * before it (コーヒー → kōhī).
     */
    val romaji: String get() = romajiOf(kana)

    /** [romaji] as it is typed: a long vowel written twice (コーヒー → koohii). */
    val typedRomaji: String get() = romajiOf(kana, typed = true)

    /** The kana with a card, the ones the learner has to know to read the word: [kana] without the marks. */
    val cardKana: List<Kana> get() = kana.filterNot { it.isMark }

    /** The marks (っ, ー) the word uses, each once. */
    val marks: List<Kana> get() = kana.filter { it.isMark }.distinctBy { it.id }

    /**
     * True if [typed] is a reading of the whole word, allowing every accepted spelling of each kana (si, tu, nn, …), a
     * long vowel typed twice, with a dash or a macron (koohii, ko-hi-, kōhī) and dashes between kana.
     */
    fun isReadAs(typed: String): Boolean {
        val text = normalize(typed)
        return text.length in forwardEnds(text).last()
    }

    /**
     * Finds which kana the learner misread in a wrong [typed] answer: the reading of exactly one kana was replaced
     * by the reading of another kana, the rest is right (ねこ typed "reko": ね read as れ). Kana the learner knows
     * ([known]) and look-alikes are preferred when several explanations fit. Returns null if no single swap explains it.
     * A mark is never the misread one: it has no card, and a missed mark is no mix-up with another kana.
     */
    fun misreadIn(typed: String, known: Collection<Kana>, script: KanaScript): Misread? {
        val text = normalize(typed)
        if (isReadAs(text)) return null
        val knownIds = known.map { it.id }.toSet()
        var best: Misread? = null
        var bestRank = Int.MAX_VALUE
        kana.forEachIndexed { i, target ->
            if (target.isMark) return@forEachIndexed
            val alike = script.lookAlikesOf(target).map { it.id }.toSet()
            for (other in script.all) {
                if (other.id == target.id) continue
                val rank = (if (other.id in knownIds) 0 else 2) + (if (other.id in alike) 0 else 1)
                // The word with that one kana swapped reads as typed (a small tsu before it doubles the new kana).
                if (rank < bestRank && text.length in forwardEnds(text, Misread(i, other)).last()) {
                    best = Misread(i, other)
                    bestRank = rank
                }
            }
        }
        return best
    }

    /**
     * How unit [i] may be typed when [swap] replaces one kana: a kana by its accepted spellings, a small tsu by the
     * first letter of the next kana (t before ch: matchi), a long-vowel mark by the vowel before it once more or a dash.
     */
    private fun spellings(i: Int, swap: Misread?): Set<String> {
        fun unit(j: Int) = if (swap != null && swap.position == j) swap.readAs else kana.getOrNull(j)
        val unit = unit(i) ?: return emptySet()
        return when {
            !unit.isMark -> unit.accepted
            unit.id == KanaScript.SOKUON -> unit(i + 1)?.accepted.orEmpty()
                .flatMap { s -> if (s.startsWith("ch")) listOf("c", "t") else listOf(s.take(1)) }.toSet()
            else -> setOfNotNull(unit(i - 1)?.romaji?.lastOrNull()?.toString(), "-")
        }
    }

    /**
     * ends[i] = every end position in [text] reachable by reading the first i units (of the word with [swap] applied),
     * dashes between them skipped.
     */
    private fun forwardEnds(text: String, swap: Misread? = null): List<Set<Int>> {
        fun skipDashes(p: Int): List<Int> = generateSequence(p) { q -> (q + 1).takeIf { text.getOrNull(q) == '-' } }.toList()
        val ends = mutableListOf(skipDashes(0).toSet())
        for (i in kana.indices) {
            ends += ends[i].flatMap { start ->
                spellings(i, swap).filter { text.startsWith(it, start) }.flatMap { skipDashes(start + it.length) }
            }.toSet()
        }
        return ends
    }

    companion object {
        /**
         * The reading of [kana] (see [romaji]); [typed]: a long vowel written twice rather than with a macron. A mark
         * that can't be read where it stands (a word the script would refuse) adds nothing.
         */
        fun romajiOf(kana: List<Kana>, typed: Boolean = false): String = buildString {
            kana.forEachIndexed { i, k ->
                val next = kana.getOrNull(i + 1)?.takeUnless { it.isMark }?.romaji
                when {
                    k.id == KanaScript.SOKUON && k.isMark -> if (next != null) append(if (next.startsWith("ch")) 't' else next[0])
                    k.id == KanaScript.CHOON && k.isMark -> {
                        val vowel = KanaScript.VOWELS.indexOf(lastOrNull() ?: ' ')
                        when {
                            vowel < 0 -> Unit
                            typed -> append(last())
                            else -> set(lastIndex, KanaScript.MACRONS[vowel])
                        }
                    }
                    else -> {
                        append(k.romaji)
                        if (k.id == "n" && next != null && (next.first() in "aiueo" || next.first() == 'y')) append('\'')
                    }
                }
            }
        }

        /**
         * A typed word reading made comparable: lower case, without spaces and apostrophes, a macron as a long vowel's
         * dash (kōhī → ko-hi-). Dashes stay: they may stand for a long-vowel mark.
         */
        internal fun normalize(typed: String): String = buildString {
            typed.trim().lowercase().forEach { c ->
                val macron = KanaScript.MACRONS.indexOf(c)
                when {
                    c.isWhitespace() || c == '\'' -> Unit
                    macron >= 0 -> append(KanaScript.VOWELS[macron % KanaScript.VOWELS.length]).append('-')
                    else -> append(c)
                }
            }
        }
    }
}

/** In a word, the kana at [position] was read as [readAs]. */
data class Misread(val position: Int, val readAs: Kana)

/** Script-independent rules about words; a script's bundled words are [KanaScript.words]. */
object Words {
    /** The learner can read a word once every kana in it has a reading card (marks have none). */
    fun isReadable(word: Word, states: Map<CardId, CardState>): Boolean =
        word.cardKana.all { states.containsKey(CardId(it.id, Skill.READING)) }

    /** The readable words of [words] (the app passes the bundled ones plus the learner's own). */
    fun readable(states: Map<CardId, CardState>, words: List<Word>): List<Word> = words.filter { isReadable(it, states) }

    /** How well [word] can be read: the lowest reading level among its kana, or null if it can't be read yet. */
    fun readingLevel(word: Word, states: Map<CardId, CardState>): Int? =
        if (!isReadable(word, states)) null else word.cardKana.minOf { states.getValue(CardId(it.id, Skill.READING)).level }

    /** Words that became readable because the learner just learned [newKana]: the reward for finishing a lesson. */
    fun unlockedBy(newKana: Collection<Kana>, states: Map<CardId, CardState>, words: List<Word>): List<Word> {
        val ids = newKana.map { it.id }.toSet()
        return readable(states, words).filter { word -> word.cardKana.any { it.id in ids } }
    }

    /** Prefix of the ids of words the learner added; bundled ids never start with it. */
    const val CUSTOM_PREFIX = "my-"

    /** Longest word the learner can add: longer ones don't fit on screen and are tiring to draw kana by kana. */
    const val MAX_CUSTOM_KANA = 10

    fun isCustom(id: String): Boolean = id.startsWith(CUSTOM_PREFIX)

    /** A new permanent id for a word the learner adds (a UUID, so words added on several devices never clash). */
    fun newCustomId(): String = CUSTOM_PREFIX + java.util.UUID.randomUUID()
}

/** The result of [KanaScript.checkWord]. */
sealed interface WordCheck {
    /** Fine: [text] in the script's kana, split into [kana]. */
    data class Ok(val text: String, val kana: List<Kana>) : WordCheck

    data object Empty : WordCheck

    /** [part] isn't a catalogue kana or mark of the script (another script, kanji), a mark where it can't be read, or
     * rōmaji that converts to none. */
    data class Unsupported(val part: String) : WordCheck

    data object TooLong : WordCheck

    /** [word] already has this spelling. */
    data class Duplicate(val word: Word) : WordCheck
}
