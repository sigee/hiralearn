package hu.sigee.moji.core

/**
 * What a newly chosen text-to-speech voice says, so the learner can judge it by ear: the kana they mix up when
 * listening, since those are the sounds a voice must make clear. A learner without such mix-ups hears the start of
 * the gojūon chant, a little of every consonant.
 */
object VoiceSample {
    /** a, ka, sa, ta, na, ha, ma, ya, ra, wa: the first kana of each row, the same ids in every script. */
    private val DEFAULT_IDS = listOf("a", "ka", "sa", "ta", "na", "ha", "ma", "ya", "ra", "wa")

    /** How many of the most-confused listening pairs are said. */
    const val PAIRS = 3

    /** The sample when there is nothing to go on: [DEFAULT_IDS] in [script]. */
    fun default(script: KanaScript): List<Kana> = DEFAULT_IDS.mapNotNull { script.byId(it) }

    /** The sample in [script] for [listeningMixUps] (mix-ups in listening questions only) at [now]. */
    fun kana(script: KanaScript, listeningMixUps: List<MixUp>, now: Long): List<Kana> {
        val pairs = Confusions.rank(script, listeningMixUps, now, limit = PAIRS)
        if (pairs.isEmpty()) return default(script)
        return pairs.flatMap { it.kana }.distinct()
    }

    /** [kana] as the voice is given them: "、" makes the engine pause between kana, so each is heard on its own. */
    fun spoken(kana: List<Kana>): String = kana.joinToString("、") { it.char }
}
