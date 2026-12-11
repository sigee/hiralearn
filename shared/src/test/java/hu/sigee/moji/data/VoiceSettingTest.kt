package hu.sigee.moji.data

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The chosen Japanese voice outlives the app; going back to the phone's default forgets it. */
@RunWith(RobolectricTestRunner::class)
class VoiceSettingTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theDefaultVoiceIsUsedUntilOneIsChosen() {
        assertNull(SettingsStore(context).voice.value)
    }

    @Test
    fun aChosenVoiceIsKept() {
        val choice = VoiceChoice("com.google.android.tts", "ja-jp-x-jab-local")
        SettingsStore(context).setVoice(choice)

        assertEquals(choice, SettingsStore(context).voice.value)
    }

    @Test
    fun choosingTheDefaultForgetsTheVoice() {
        SettingsStore(context).setVoice(VoiceChoice("com.google.android.tts", "ja-jp-x-jab-local"))
        SettingsStore(context).setVoice(null)

        assertNull(SettingsStore(context).voice.value)
    }
}
