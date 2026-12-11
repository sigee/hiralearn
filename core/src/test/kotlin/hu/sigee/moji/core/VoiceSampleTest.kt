package hu.sigee.moji.core

import hu.sigee.moji.core.Fixtures.kana
import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceSampleTest {
    private val now = 100 * Scheduler.DAY

    private fun mix(asked: String, answered: String, at: Long = now) = MixUp(kana(asked).id, kana(answered).id, at)

    private fun sample(mixUps: List<MixUp>) = VoiceSample.kana(Hiragana, mixUps, now).joinToString("") { it.char }

    @Test
    fun `without listening mix-ups the voice says the start of every row`() {
        assertEquals("あかさたなはまやらわ", sample(emptyList()))
    }

    @Test
    fun `the default is said in the app's own script`() {
        assertEquals("アカサタナハマヤラワ", VoiceSample.kana(Katakana, emptyList(), now).joinToString("") { it.char })
    }

    @Test
    fun `the voice says the pairs the learner mixes up, most confused first`() {
        assertEquals("ねれぬる", sample(listOf(mix("ぬ", "る"), mix("れ", "ね"), mix("ね", "れ"))))
    }

    @Test
    fun `a kana in two pairs is said once`() {
        assertEquals("ねれわ", sample(listOf(mix("れ", "ね"), mix("れ", "ね"), mix("れ", "わ"))))
    }

    @Test
    fun `only the most confused pairs are said`() {
        val mixUps = listOf(
            mix("れ", "ね"), mix("れ", "ね"), mix("れ", "ね"),
            mix("あ", "お"), mix("あ", "お"),
            mix("さ", "ち"), mix("さ", "ち"),
            mix("は", "ほ"),
        )
        assertEquals("ねれあおさち", sample(mixUps))
    }

    @Test
    fun `mix-ups the learner has long sorted out fall back to the default`() {
        val old = listOf(mix("れ", "ね", at = now - 20 * Confusions.HALF_LIFE))
        assertEquals(VoiceSample.default(Hiragana), VoiceSample.kana(Hiragana, old, now))
    }

    @Test
    fun `the voice pauses between kana`() {
        assertEquals("ね、れ", VoiceSample.spoken(listOf(kana("ね"), kana("れ"))))
    }
}
