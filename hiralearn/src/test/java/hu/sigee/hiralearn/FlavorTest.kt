package hu.sigee.hiralearn

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import hu.sigee.moji.core.Hiragana
import hu.sigee.moji.data.MeaningLanguages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What this app adds to the shared one: its script, word meanings and the texts that name it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class FlavorTest {
    private val app: HiraLearnApplication = ApplicationProvider.getApplicationContext()

    @Test
    fun teachesHiragana() {
        assertEquals(Hiragana, app.flavor.script)
        assertEquals("HiraLearn", app.getString(R.string.app_name))
    }

    /**
     * The system knows these by name (launcher shortcuts, scheduled WorkManager jobs): renaming one breaks them on phones
     * that already have the app.
     */
    @Test
    fun classesTheSystemKnowsByNameKeepTheirNames() {
        assertEquals("hu.sigee.hiralearn.MainActivity", app.flavor.mainActivity.name)
        assertEquals("hu.sigee.hiralearn.reminder.ReminderWorker", app.flavor.reminderWorker.name)
        val launcher = app.packageManager.getLaunchIntentForPackage(app.packageName)
        assertEquals("hu.sigee.hiralearn.MainActivity", launcher?.component?.className)
    }

    @Test
    fun everyBundledWordHasAMeaningInEveryLanguage() {
        val flavor = app.flavor
        assertEquals(flavor.script.words.map { it.id }.toSet(), flavor.wordMeanings.keys)
        MeaningLanguages.all.forEach { language ->
            val resources = app.container.resourcesIn(language)
            flavor.script.words.forEach { word ->
                assertTrue("${word.id} ($language)", resources.getString(flavor.wordMeanings.getValue(word.id)).isNotBlank())
            }
        }
    }

    /** The shared texts are neutral ("kana", "this app"); the app overrides the ones that name it or its script. */
    @Test
    fun textsNameTheAppAndItsScriptInEveryLanguage() {
        MeaningLanguages.all.forEach { language ->
            val resources = app.container.resourcesIn(language)
            assertTrue(language, resources.getStringArray(R.array.group_titles).first().contains("hiragana", ignoreCase = true))
            listOf(R.string.all_inked, R.string.word_input, R.string.word_check_unsupported).forEach {
                assertTrue("$language: ${resources.getString(it)}", resources.getString(it).contains("hiragana", ignoreCase = true))
            }
            listOf(R.string.import_not_backup, R.string.import_newer, R.string.reminder_blocked).forEach {
                assertTrue("$language: ${resources.getString(it)}", resources.getString(it).contains("HiraLearn"))
            }
        }
    }
}
