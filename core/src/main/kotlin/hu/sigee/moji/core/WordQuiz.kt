package hu.sigee.moji.core

import kotlin.random.Random

/**
 * Asking and grading word questions, shared by [WordSession] (the Words screen) and the word steps of Review and
 * Practice ([StudySession]).
 *
 * @param known kana the learner can be expected to know (those with a reading card).
 */
internal class WordQuiz(
    private val script: KanaScript,
    private val known: Collection<Kana>,
    private val random: Random,
) {
    private val strokes = script.strokes
    private val grader = HandwritingGrader(strokes)

    fun question(word: Word, type: QuestionType): WordQuestion =
        WordQuestion(word, type, if (type.isChoice) optionsFor(word) else emptyList())

    fun evaluate(question: WordQuestion, answer: WordAnswer): WordEvaluation {
        val word = question.word
        return when (answer) {
            WordAnswer.DontKnow -> WordEvaluation(question, answer, correct = false, misread = null)
            is WordAnswer.Choice -> WordEvaluation(question, answer, answer.option.misread == null, answer.option.misread)
            is WordAnswer.Typed -> {
                val ok = word.isReadAs(answer.text)
                WordEvaluation(question, answer, ok, if (ok) null else word.misreadIn(answer.text, known, script))
            }
            is WordAnswer.Drawn -> {
                require(answer.kana.size == word.kana.size) { "One drawing per kana of ${word.text}" }
                val results = word.kana.mapIndexed { i, k -> grader.grade(answer.kana[i], k, known) }
                val ok = results.all { it.correct }
                // A mark drawn like a kana is wrong, but no mix-up: marks have no card.
                val misread = results.withIndex().firstNotNullOfOrNull { (i, r) ->
                    r.lookedLike?.takeUnless { word.kana[i].isMark }?.let { Misread(i, it) }
                }
                WordEvaluation(question, answer, ok, if (ok) null else misread, results)
            }
        }
    }

    /** [type] for [word], or the choice question of the same skill when [word] can't be drawn that way. */
    fun typeFor(word: Word, type: QuestionType, drawingEnabled: Boolean): QuestionType = when (type) {
        QuestionType.WRITING_DRAWING -> if (canDraw(word, drawingEnabled)) type else QuestionType.WRITING_CHOICE
        QuestionType.LISTENING_DRAWING -> if (canDrawHeard(word, drawingEnabled)) type else QuestionType.LISTENING_CHOICE
        else -> type
    }

    /** A question of [skill] for [word], drawn or typed at random when both that and choice are on. */
    fun typeOf(word: Word, skill: Skill, types: QuestionTypes): QuestionType {
        fun harder(possible: Boolean) = possible && (!types.choice || random.nextBoolean())
        return when (skill) {
            Skill.READING -> if (harder(types.typing)) QuestionType.READING_TYPING else QuestionType.READING_CHOICE
            Skill.WRITING -> if (harder(canDraw(word, types.drawing))) QuestionType.WRITING_DRAWING else QuestionType.WRITING_CHOICE
            Skill.LISTENING ->
                if (harder(canDrawHeard(word, types.drawing))) QuestionType.LISTENING_DRAWING else QuestionType.LISTENING_CHOICE
        }
    }

    private fun canDraw(word: Word, drawingEnabled: Boolean): Boolean = drawingEnabled && word.kana.all { strokes.canDraw(it) }

    /**
     * Writing a heard word needs every kana to be the usual spelling of its sound. Words mostly settle it (みず, not
     * みづ), but a word with ぢ, づ or を sounds just like one spelled with じ, ず or お, so those are only asked as choice
     * (where options never sound like the answer). A sound-alike from an earlier lesson marks the rarer spelling.
     */
    private fun canDrawHeard(word: Word, drawingEnabled: Boolean): Boolean =
        canDraw(word, drawingEnabled) && word.kana.none { k -> script.soundAlikesOf(k).any { it.lesson <= k.lesson } }

    /**
     * The right spelling plus up to [StudySession.OPTION_COUNT]-1 wrong ones, each the word with one kana (never a mark) swapped:
     * for a look-alike the learner knows first, then another known kana, then any kana. A swapped kana never sounds
     * like the original (じ/ぢ would make two options the same reading), and no two options read the same, so the
     * options work for reading, writing and listening alike.
     */
    private fun optionsFor(word: Word): List<WordOption> {
        val tiers = word.kana.indices.filterNot { word.kana[it].isMark }.map { i ->
            val original = word.kana[i]
            val sameShape = script.all.filter { it.char.length == original.char.length && !it.soundsLike(original) }
            val alike = script.lookAlikesOf(original).filter { it in known && it in sameShape }
            Triple(i, alike, sameShape)
        }
        val candidates = tiers.flatMap { (i, alike, _) -> alike.map { Misread(i, it) } }.shuffled(random) +
            tiers.flatMap { (i, _, same) -> same.filter { it in known }.map { Misread(i, it) } }.shuffled(random) +
            tiers.flatMap { (i, _, same) -> same.map { Misread(i, it) } }.shuffled(random)
        val options = mutableListOf(WordOption(word.kana, null))
        for (misread in candidates) {
            if (options.size >= StudySession.OPTION_COUNT) break
            val swapped = WordOption(word.kana.toMutableList().also { it[misread.position] = misread.readAs }, misread)
            if (options.any { it.romaji == swapped.romaji } || word.isReadAs(swapped.romaji)) continue
            options += swapped
        }
        return options.shuffled(random)
    }

    companion object {
        val QuestionType.isChoice: Boolean
            get() = this == QuestionType.READING_CHOICE || this == QuestionType.WRITING_CHOICE || this == QuestionType.LISTENING_CHOICE
    }
}

/**
 * Words have a spaced-repetition schedule of their own, like kana: one card per (word, skill), in a map of their own
 * (never mixed with kana cards) whose [CardId.kanaId] holds the word id. A word's card is created the first time the
 * word is asked in that skill; reading comes first, writing and listening once the word has a reading card.
 */
object WordCards {
    /** How many words without a card a Review or Practice session brings in. */
    const val NEW_PER_SESSION = 3

    fun id(word: Word, skill: Skill): CardId = CardId(word.id, skill)

    /** The word of [words] a word card belongs to, or null for a word no longer there (a deleted word of the learner's). */
    fun wordOf(card: CardState, words: List<Word>): Word? = words.firstOrNull { it.id == card.id.kanaId }

    /** Every kana of [word] has a [skill] card, so the word can be asked in that skill. */
    fun canAsk(word: Word, skill: Skill, states: Map<CardId, CardState>): Boolean =
        word.cardKana.all { states.containsKey(CardId(it.id, skill)) }

    /** Due word cards of [skills] whose word can still be asked, most overdue first. */
    fun due(
        states: Map<CardId, CardState>,
        wordStates: Map<CardId, CardState>,
        now: Long,
        skills: Set<Skill>,
        words: List<Word>,
    ): List<CardState> =
        askable(states, wordStates, skills, words).filter { it.isDue(now) }.sortedBy { it.dueAt }

    /** Word cards that aren't due, weakest first, then the ones due soonest (as [StudySession.practiceCards]). */
    fun practice(
        states: Map<CardId, CardState>,
        wordStates: Map<CardId, CardState>,
        now: Long,
        skills: Set<Skill>,
        words: List<Word>,
    ): List<CardState> =
        askable(states, wordStates, skills, words).filter { !it.isDue(now) }.sortedWith(compareBy({ it.level }, { it.dueAt }))

    /**
     * (word, skill) pairs the learner could meet next: readable words of [words] without a card for that skill, in
     * their order (the catalogue roughly follows the order kana are taught; the learner's own words come after it).
     * A word is read before it is written or heard.
     */
    fun new(
        states: Map<CardId, CardState>,
        wordStates: Map<CardId, CardState>,
        skills: Set<Skill>,
        words: List<Word>,
    ): List<Pair<Word, Skill>> =
        Skill.entries.filter { it in skills }.flatMap { skill ->
            Words.readable(states, words).filter { w ->
                id(w, skill) !in wordStates && canAsk(w, skill, states) &&
                    (skill == Skill.READING || id(w, Skill.READING) in wordStates)
            }.map { it to skill }
        }

    private fun askable(
        states: Map<CardId, CardState>,
        wordStates: Map<CardId, CardState>,
        skills: Set<Skill>,
        words: List<Word>,
    ): List<CardState> {
        val byId = words.associateBy { it.id }
        return wordStates.values.filter { card ->
            val word = byId[card.id.kanaId]
            card.id.skill in skills && word != null && Words.isReadable(word, states) && canAsk(word, card.id.skill, states)
        }
    }
}
