package hu.sigee.moji.core

import hu.sigee.moji.core.Fixtures.runSession
import hu.sigee.moji.core.Fixtures.strokes
import hu.sigee.moji.core.Fixtures.wordCards
import hu.sigee.moji.core.Fixtures.words
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Words in Review and Practice, with cards of their own (see [WordCards]). */
class WordReviewTest {
    private val now = 1_000_000L
    private val scheduler = Scheduler()

    /** The vowels, known well and not due: words ai, ie, ue, ao, iie can be read. */
    private val vowels = Fixtures.learned("あ", "い", "う", "え", "お", level = 5, due = now + Scheduler.DAY)

    private fun word(id: String) = Hiragana.wordById(id)!!

    private fun wordCard(id: String, skill: Skill = Skill.READING, level: Int = 3, due: Long = now - 1) =
        CardState(WordCards.id(word(id), skill), level, due, 0, null, 0, 0, 0, 0)

    private fun cards(vararg c: CardState) = c.associateBy { it.id }

    private fun review(states: Map<CardId, CardState>, words: Map<CardId, CardState>?, limit: Int = 20, seed: Int = 1) =
        StudySession.review(states, Hiragana, now, QuestionTypes(listening = false), limit, random = Random(seed), wordStates = words)

    private fun practice(states: Map<CardId, CardState>, words: Map<CardId, CardState>?, limit: Int = 20, seed: Int = 1) =
        StudySession.practice(states, Hiragana, now, QuestionTypes(listening = false), limit, random = Random(seed), wordStates = words)

    /** The wrong answer of a word question that names no mix-up. */
    private fun dontKnow(@Suppress("UNUSED_PARAMETER") q: WordQuestion): WordAnswer = WordAnswer.DontKnow

    @Test
    fun withoutWordCardsNoWordIsAsked() {
        val steps = runSession(practice(vowels, words = null)!!, now)
        assertTrue(steps.words().isEmpty())
    }

    @Test
    fun aDueWordIsAskedInReviewAndARightAnswerPushesItOut() {
        val due = wordCard("ai")
        val steps = runSession(review(vowels, cards(due))!!, now)
        assertEquals(listOf("ai"), steps.words().filter { !it.isNew }.map { it.question.word.id })
        assertEquals(scheduler.onCorrect(due, now), steps.wordCards().single { it.id == due.id })
    }

    @Test
    fun aWrongWordComesBackSoonerAndIsAskedAgainInTheSession() {
        val due = wordCard("ai", level = 6)
        val steps = runSession(review(vowels, cards(due))!!, now, wordAnswer = ::dontKnow)
        assertEquals(scheduler.onWrong(due, now), steps.wordCards().single { it.id == due.id })
        assertTrue(steps.words().count { it.question.word.id == "ai" } >= 2, "a missed word is asked again")
        assertTrue(word("ai") in review(vowels, cards(due))!!.let { s -> runSession(s, now, wordAnswer = ::dontKnow); s.summary.missedWords })
    }

    @Test
    fun practiceNeverPushesAWordOutButAMistakeBringsItBack() {
        val weak = wordCard("ie", level = 2, due = now + Scheduler.DAY)
        val right = runSession(practice(vowels, cards(weak))!!, now)
        assertTrue(right.words().any { it.question.word.id == "ie" })
        assertTrue(right.wordCards().none { it.id == weak.id }, "a right answer in Practice moves no word card")

        val wrong = runSession(practice(vowels, cards(weak))!!, now, wordAnswer = ::dontKnow)
        assertEquals(scheduler.onWrong(weak, now), wrong.wordCards().single { it.id == weak.id })
    }

    @Test
    fun aFewNewWordsAreMetAsChoiceAndGetTheirCards() {
        val steps = runSession(practice(vowels, emptyMap())!!, now)
        val new = steps.words().filter { it.isNew }
        assertEquals(WordCards.NEW_PER_SESSION, new.size)
        assertTrue(new.all { it.question.type == QuestionType.READING_CHOICE }, "a word is read before it is written or heard")
        val introduced = new.map { scheduler.introduce(WordCards.id(it.question.word, Skill.READING), now) }.toSet()
        assertEquals(introduced, steps.wordCards().toSet())
    }

    @Test
    fun aNewWordAnsweredWrongStartsAtTheBottomAndComesBackSoon() {
        val steps = runSession(practice(vowels, emptyMap())!!, now, wordAnswer = ::dontKnow)
        val first = steps.wordCards().distinctBy { it.id }
        assertEquals(WordCards.NEW_PER_SESSION, first.size)
        assertTrue(first.all { it.level == 1 && it.dueAt == now + 10 * Scheduler.MINUTE && it.timesWrong == 1 })
    }

    @Test
    fun newWordsNeverStartAReviewOnTheirOwn() {
        assertNull(review(vowels, emptyMap()))
        // Something due: then new words come along.
        val due = vowels + cards(Fixtures.card("あ", Skill.READING, due = now - 1))
        val session = assertNotNull(review(due, emptyMap()))
        assertTrue(runSession(session, now).words().any { it.isNew })
    }

    @Test
    fun aWordIsWrittenOrHeardOnlyOnceItHasAReadingCard() {
        val new = WordCards.new(vowels, cards(wordCard("ai", due = now + Scheduler.DAY)), Skill.entries.toSet(), Hiragana.words)
        assertEquals(listOf(word("ai") to Skill.WRITING, word("ai") to Skill.LISTENING), new.filter { it.second != Skill.READING })
        assertTrue(new.filter { it.second == Skill.READING }.none { it.first.id == "ai" })
    }

    @Test
    fun wordsTakeAtMostHalfASessionWhileKanaWait() {
        val many = Fixtures.learned("あ", "い", "う", "え", "お", "か", "き", "く", "け", "こ", level = 3, due = now - 1)
        val dueWords = Words.readable(many, Hiragana.words).take(8).map { wordCard(it.id) }
        val steps = runSession(review(many, cards(*dueWords.toTypedArray()), limit = 10)!!, now)
        assertEquals(5, steps.words().distinctBy { it.question.word }.size)
    }

    @Test
    fun wordsFillASessionWhenFewKanaWait() {
        val dueWords = listOf("ai", "ie", "ue", "ao").map { wordCard(it) }
        val oneDue = vowels + cards(Fixtures.card("あ", Skill.READING, due = now - 1))
        val steps = runSession(review(oneDue, cards(*dueWords.toTypedArray()), limit = 4)!!, now)
        assertEquals(setOf("ai", "ie", "ue"), steps.words().map { it.question.word.id }.toSet())
    }

    @Test
    fun wordsAreSpreadBetweenKanaQuestions() {
        val many = Fixtures.learned("あ", "い", "う", "え", "お", "か", "き", "く", "け", "こ", level = 3, due = now - 1)
        val dueWords = listOf("ai", "ie", "ue").map { wordCard(it) }
        val session = review(many.filterKeys { it.skill == Skill.READING }, cards(*dueWords.toTypedArray()), limit = 13)!!
        val order = runSession(session, now).map { it.task is Task.WordTask }
        assertEquals(13, order.size)
        assertTrue(order.zipWithNext().none { (a, b) -> a && b }, "no two words in a row: $order")
        assertTrue(!order.first(), "a session starts with kana")
    }

    @Test
    fun aKanaMixedUpInAWordIsResetAndAskedAgain() {
        val due = wordCard("ao", level = 1)
        val session = review(vowels, cards(due))!!
        val events = mutableListOf<ReviewEvent>()
        val kanaCards = mutableListOf<CardState>()
        val askedKana = mutableListOf<Kana>()
        var mixed: Misread? = null
        while (!session.isFinished) {
            when (val t = session.current!!) {
                is Task.Introduce -> session.acknowledgeIntroduction(now)
                is Task.Question -> {
                    if (mixed != null) askedKana += t.kana
                    session.commit(session.evaluate(Fixtures.correctAnswer(t)), now)
                }
                is Task.WordTask -> {
                    val q = t.question
                    val wrong = q.options.firstOrNull { it.misread != null && it.misread!!.readAs in Hiragana.split("あいうえお")!! }
                    val answer = if (q.word.id == "ao" && mixed == null && wrong != null) WordAnswer.Choice(wrong) else rightWordAnswer(q)
                    if (answer is WordAnswer.Choice && answer.option.misread != null) mixed = answer.option.misread
                    val update = session.commitWord(session.evaluateWord(answer), now)
                    events += update.events
                    kanaCards += update.cards
                }
            }
        }
        val misread = assertNotNull(mixed)
        val target = word("ao").kana[misread.position]
        assertEquals(
            listOf(CardId(target.id, Skill.READING), CardId(misread.readAs.id, Skill.READING)),
            kanaCards.map { it.id },
        )
        assertTrue(target in askedKana && misread.readAs in askedKana, "both kana are asked again")
        val event = events.single()
        assertEquals("ao", event.wordId)
        assertEquals(SessionMode.REVIEW, event.mode)
        assertEquals(misread.readAs.id, event.confusedWithKanaId)
        assertEquals(listOf(target, misread.readAs).toSet(), session.summary.troublesome.toSet())
    }

    @Test
    fun cantDrawTurnsWordDrawingIntoChoice() {
        val strong = wordCard("ue", skill = Skill.WRITING, level = 6)
        val session = StudySession.practice(
            vowels, Hiragana, now, QuestionTypes(choice = false, listening = false), random = Random(2),
            wordStates = cards(wordCard("ue", due = now + Scheduler.DAY), strong.copy(dueAt = now + Scheduler.DAY)),
        )!!
        session.disableDrawing()
        val steps = runSession(session, now)
        assertTrue(steps.words().none { it.question.type == QuestionType.WRITING_DRAWING })
        assertTrue(steps.words().any { it.question.type == QuestionType.WRITING_CHOICE })
    }

    @Test
    fun aWordNoLongerReadableIsNotAsked() {
        // A word card of a word whose kana card is gone (progress reset elsewhere) waits until it can be read again.
        val noE = vowels.filterKeys { it.kanaId != "e" }
        assertTrue(WordCards.due(noE, cards(wordCard("ie")), now, Skill.entries.toSet(), Hiragana.words).isEmpty())
        assertTrue(WordCards.due(vowels, cards(wordCard("ie", skill = Skill.LISTENING)), now, setOf(Skill.READING), Hiragana.words).isEmpty())
    }

    // ---- the Words screen -------------------------------------------------------------------------------------

    @Test
    fun theWordsScreenGivesNewWordsTheirCardsAndBringsMissedOnesBack() {
        val session = WordSession.start(vowels, Hiragana, QuestionTypes(listening = false, choice = true, typing = false, drawing = false),
            random = Random(3), wordStates = emptyMap(), now = now)!!
        val updates = mutableListOf<SessionUpdate>()
        var first = true
        while (!session.isFinished) {
            val q = session.current!!
            val answer = if (first) WordAnswer.DontKnow else rightWordAnswer(q)
            val firstWord = q.word
            updates += session.commit(session.evaluate(answer), now)
            if (first) {
                val card = updates.last().wordCards.single()
                assertEquals(WordCards.id(firstWord, q.type.skill), card.id)
                assertEquals(1, card.timesWrong)
            }
            first = false
        }
        // Every word asked got exactly one card per skill asked, and nothing moved twice.
        val ids = updates.flatMap { it.wordCards }.map { it.id }
        assertEquals(ids.distinct(), ids)
    }

    @Test
    fun theWordsScreenLeavesAKnownWordAloneWhenItIsRight() {
        val known = wordCard("ai", level = 4, due = now + Scheduler.DAY)
        val session = WordSession.startWith(listOf(word("ai")), vowels, Hiragana, QuestionTypes(listening = false),
            random = Random(1), wordStates = cards(known))!!
        val updates = buildList { while (!session.isFinished) add(session.commit(session.evaluate(rightWordAnswer(session.current!!)), now)) }
        assertTrue(updates.flatMap { it.wordCards }.none { it.id == known.id })
    }

    @Test
    fun theWordsScreenAsksWeakAndNewWordsBeforeKnownOnes() {
        val strong = Words.readable(vowels, Hiragana.words).associate { w -> wordCard(w.id, level = 8, due = now + Scheduler.DAY).let { it.id to it } }
        val weak = strong + cards(wordCard("ue", level = 1, due = now + Scheduler.DAY))
        assertEquals("ue", WordSession.wordsToRead(vowels, Hiragana.words, Random(0), wordStates = weak, now = now).first().id)
        val withNew = strong - WordCards.id(word("iie"), Skill.READING)
        assertEquals("iie", WordSession.wordsToRead(vowels, Hiragana.words, Random(0), wordStates = withNew, now = now).first().id)
        // A due card counts as weaker than the same level not due.
        val due = strong + cards(wordCard("ao", level = 8, due = now))
        assertEquals("ao", WordSession.wordsToRead(vowels, Hiragana.words, Random(0), wordStates = due, now = now).first().id)
    }

    // ---- details pinned for mutation testing ------------------------------------------------------------------

    /** The vowels with reading cards only, so words can only be read. */
    private val vowelsRead = vowels.filterKeys { it.skill == Skill.READING }

    /** All five vowel words have a reading card (so no new word joins), [dueIds] of them due. */
    private fun allVowelWords(vararg dueIds: String) = Words.readable(vowels, Hiragana.words).associate { w ->
        wordCard(w.id, due = if (w.id in dueIds) now - 1 else now + Scheduler.DAY).let { it.id to it }
    }

    @Test
    fun wordsSitEvenlyBetweenKanaInAFixedPattern() {
        val readingDue = listOf("あ", "い", "う", "え").associate { c -> Fixtures.card(c, Skill.READING, due = now - 1).let { it.id to it } }
        val session = review(vowelsRead + readingDue, allVowelWords("ai", "ie"))!!
        val pattern = runSession(session, now).joinToString("") { if (it.task is Task.WordTask) "w" else "k" }
        assertEquals("kkwkkw", pattern)
        // An exact middle: one word between three kana goes right after the second.
        val three = listOf("あ", "い", "う").associate { c -> Fixtures.card(c, Skill.READING, due = now - 1).let { it.id to it } }
        val one = runSession(review(vowelsRead + three, allVowelWords("ai"))!!, now)
        assertEquals("kkwk", one.joinToString("") { if (it.task is Task.WordTask) "w" else "k" })
    }

    @Test
    fun aWordMissedEveryTimeIsAskedThreeTimesAtMost() {
        val session = review(vowelsRead, allVowelWords("ai", "ie", "ue"))!!
        val steps = runSession(session, now, wordAnswer = ::dontKnow)
        val asked = steps.words().groupingBy { it.question.word.id }.eachCount()
        assertEquals(mapOf("ai" to 3, "ie" to 3, "ue" to 3), asked)
        assertEquals(9, session.summary.answered)
        assertEquals(0, session.summary.correct)
        assertEquals(listOf("ai", "ie", "ue"), session.summary.missedWords.map { it.id }.sorted())
    }

    @Test
    fun wordAnswersCountInTheScoreAndTheProgress() {
        val session = review(vowelsRead, allVowelWords("ai", "ie"))!!
        assertEquals(0f, session.progress)
        val first = session.current as Task.WordTask
        session.commitWord(session.evaluateWord(rightWordAnswer(first.question)), now)
        assertEquals(0.5f, session.progress)
        runSession(session, now)
        assertEquals(2, session.summary.answered)
        assertEquals(2, session.summary.correct)
        assertTrue(session.summary.missedWords.isEmpty())
    }

    @Test
    fun reviewSavesTypingForWordsItKnowsALittle() {
        val types = QuestionTypes(drawing = false, listening = false)
        fun typesAsked(level: Int) = (0 until 12).flatMap { seed ->
            val words = allVowelWords("ai").mapValues { (_, c) -> if (c.isDue(now)) c.copy(level = level) else c }
            val session = StudySession.review(vowelsRead, Hiragana, now, types, random = Random(seed), wordStates = words)!!
            runSession(session, now).words().map { it.question.type }
        }.toSet()
        assertEquals(setOf(QuestionType.READING_CHOICE), typesAsked(level = 1))
        assertEquals(setOf(QuestionType.READING_CHOICE, QuestionType.READING_TYPING), typesAsked(level = 2))
    }

    @Test
    fun dueWordsComeMostOverdueFirstAndPracticeWeakestFirst() {
        val a = wordCard("ai", due = now - 5)
        val b = wordCard("ie", due = now - 50)
        val c = wordCard("ue", due = now)
        assertEquals(listOf(b, a, c), WordCards.due(vowels, cards(a, c, b), now, setOf(Skill.READING), Hiragana.words))

        val strong = wordCard("ai", level = 6, due = now + 10)
        val weakLater = wordCard("ie", level = 2, due = now + 99)
        val weakSooner = wordCard("ue", level = 2, due = now + 50)
        assertEquals(listOf(weakSooner, weakLater, strong), WordCards.practice(vowels, cards(strong, weakLater, weakSooner), now, setOf(Skill.READING), Hiragana.words))
    }

    @Test
    fun aWordIsAskedInASkillOnlyIfAllItsKanaHaveThatCard() {
        val noWritingE = vowels - CardId("e", Skill.WRITING)
        assertTrue(WordCards.canAsk(word("ai"), Skill.WRITING, noWritingE))
        assertTrue(!WordCards.canAsk(word("ue"), Skill.WRITING, noWritingE))
        val writing = cards(wordCard("ue", Skill.WRITING), wordCard("ai", Skill.WRITING))
        assertEquals(listOf("ai"), WordCards.due(noWritingE, writing, now, Skill.entries.toSet(), Hiragana.words).map { it.id.kanaId })
    }
}
