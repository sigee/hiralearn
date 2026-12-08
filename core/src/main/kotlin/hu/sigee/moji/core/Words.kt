package hu.sigee.moji.core

/**
 * A real Japanese word written only with kana from the catalogue, read once all of its kana are known.
 *
 * @param id stable identifier (persistence, translations of the meaning, future sync). Never change it once shipped.
 * @param text the word in its script.
 * @param kana [text] split into catalogue kana; a yōon (きゃ) is one unit, like its card.
 */
data class Word(val id: String, val text: String, val kana: List<Kana>) {
    /** Hepburn reading for display, with n' where ん would otherwise merge with the next kana (ほんや → hon'ya). */
    val romaji: String get() = romajiOf(kana)

    /** True if [typed] is a reading of the whole word, allowing every accepted spelling of each kana (si, tu, nn, …). */
    fun isReadAs(typed: String): Boolean {
        val text = StudySession.normalizeTyped(typed)
        return text.length in forwardEnds(text, kana.size).last()
    }

    /**
     * Finds which kana the learner misread in a wrong [typed] answer: the reading of exactly one kana was replaced
     * by the reading of another kana, the rest is right (ねこ typed "reko": ね read as れ). Kana the learner knows
     * ([known]) and look-alikes are preferred when several explanations fit. Returns null if no single swap explains it.
     */
    fun misreadIn(typed: String, known: Collection<Kana>, script: KanaScript): Misread? {
        val text = StudySession.normalizeTyped(typed)
        if (isReadAs(text)) return null
        val forward = forwardEnds(text, kana.size)
        val backward = backwardStarts(text)
        val knownIds = known.map { it.id }.toSet()
        var best: Misread? = null
        var bestRank = Int.MAX_VALUE
        kana.forEachIndexed { i, target ->
            val alike = script.lookAlikesOf(target).map { it.id }.toSet()
            for (start in forward[i]) for (end in backward[i + 1]) {
                if (end <= start) continue
                val segment = text.substring(start, end)
                for (other in script.all) {
                    if (other.id == target.id || segment !in other.accepted) continue
                    val rank = (if (other.id in knownIds) 0 else 2) + (if (other.id in alike) 0 else 1)
                    if (rank < bestRank) {
                        best = Misread(i, other)
                        bestRank = rank
                    }
                }
            }
        }
        return best
    }

    /** forward[i] = every end position in [text] reachable by reading the first i kana. */
    private fun forwardEnds(text: String, count: Int): List<Set<Int>> {
        val ends = mutableListOf(setOf(0))
        for (i in 0 until count) {
            ends += ends[i].flatMap { start -> kana[i].accepted.filter { text.startsWith(it, start) }.map { start + it.length } }.toSet()
        }
        return ends
    }

    /** backward[i] = every start position in [text] from which kana i..end read the rest of [text] exactly. */
    private fun backwardStarts(text: String): List<Set<Int>> {
        val starts = MutableList(kana.size + 1) { emptySet<Int>() }
        starts[kana.size] = setOf(text.length)
        for (i in kana.lastIndex downTo 0) {
            starts[i] = starts[i + 1].flatMap { end ->
                kana[i].accepted.filter { text.startsWith(it, end - it.length) }.map { end - it.length }
            }.toSet()
        }
        return starts
    }

    companion object {
        fun romajiOf(kana: List<Kana>): String = buildString {
            kana.forEachIndexed { i, k ->
                append(k.romaji)
                val next = kana.getOrNull(i + 1)?.romaji?.first()
                if (k.id == "n" && next != null && (next in "aiueo" || next == 'y')) append('\'')
            }
        }
    }
}

/** In a word, the kana at [position] was read as [readAs]. */
data class Misread(val position: Int, val readAs: Kana)

/** Script-independent rules about words; a script's bundled words are [KanaScript.words]. */
object Words {
    /** The learner can read a word once every kana in it has a reading card. */
    fun isReadable(word: Word, states: Map<CardId, CardState>): Boolean =
        word.kana.all { states.containsKey(CardId(it.id, Skill.READING)) }

    /** The readable words of [words] (the app passes the bundled ones plus the learner's own). */
    fun readable(states: Map<CardId, CardState>, words: List<Word>): List<Word> = words.filter { isReadable(it, states) }

    /** How well [word] can be read: the lowest reading level among its kana, or null if it can't be read yet. */
    fun readingLevel(word: Word, states: Map<CardId, CardState>): Int? =
        if (!isReadable(word, states)) null else word.kana.minOf { states.getValue(CardId(it.id, Skill.READING)).level }

    /** Words that became readable because the learner just learned [newKana]: the reward for finishing a lesson. */
    fun unlockedBy(newKana: Collection<Kana>, states: Map<CardId, CardState>, words: List<Word>): List<Word> {
        val ids = newKana.map { it.id }.toSet()
        return readable(states, words).filter { word -> word.kana.any { it.id in ids } }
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

    /** [part] isn't a catalogue kana (っ, ー, another script, kanji) or rōmaji that converts to one. */
    data class Unsupported(val part: String) : WordCheck

    data object TooLong : WordCheck

    /** [word] already has this spelling. */
    data class Duplicate(val word: Word) : WordCheck
}
