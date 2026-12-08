package hu.sigee.moji.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import hu.sigee.moji.R
import hu.sigee.moji.appContainer
import hu.sigee.moji.core.KanaGroup
import hu.sigee.moji.core.Lesson
import hu.sigee.moji.core.Scheduler
import hu.sigee.moji.core.Word
import hu.sigee.moji.data.Meaning
import hu.sigee.moji.data.MeaningLanguages
import hu.sigee.moji.data.UserMeanings

/** Localised lesson name; core keeps only English titles, the app translates by lesson index. */
@Composable
fun lessonTitle(lesson: Lesson): String = stringArrayResource(R.array.lesson_titles).getOrElse(lesson.index) { lesson.title }

@Composable
fun groupTitle(group: KanaGroup): String {
    val script = LocalContext.current.appContainer.script
    return stringArrayResource(R.array.group_titles).getOrElse(group.ordinal) { script.groupTitle(group) }
}

/** "5 min", "3 h 20 min", "4 days", localised. Used after "in …" / "… múlva". */
@Composable
fun formatDuration(ms: Long): String {
    val minutes = ((ms.coerceAtLeast(0) + Scheduler.MINUTE - 1) / Scheduler.MINUTE).toInt()
    return when {
        minutes < 60 -> stringResource(R.string.duration_min, minutes)
        minutes < 24 * 60 -> stringResource(R.string.duration_h_min, minutes / 60, minutes % 60)
        else -> (minutes / (24 * 60)).let { pluralStringResource(R.plurals.duration_days, it, it) }
    }
}

/** The learner's own word meanings, provided once for the whole app (see MojiActivity). */
val LocalUserMeanings = staticCompositionLocalOf<UserMeanings> { emptyMap() }

/**
 * The meaning of a word in the app language: the learner's own, else the bundled translation (core keeps only the word,
 * the app translates by word id), else the learner's meaning in another language. Null if it has none.
 */
@Composable
fun wordMeaningOf(word: Word): Meaning? = LocalContext.current.let { wordMeaningOf(word, it.resources, LocalUserMeanings.current, it.appContainer.flavor.wordMeanings) }

/** [wordMeaningOf] outside composition; [bundled] is the app's [hu.sigee.moji.AppFlavor.wordMeanings]. */
fun wordMeaningOf(word: Word, resources: Resources, meanings: UserMeanings, bundled: Map<String, Int>): Meaning? =
    MeaningLanguages.resolve(resources.getString(R.string.meaning_language), meanings[word.id].orEmpty(), bundledMeaning(word.id, resources, bundled))

/** The meaning as shown: a borrowed one ends with its language, "cat (EN)"; empty if the word has none. */
@Composable
fun wordMeaning(word: Word): String = LocalContext.current.let { wordMeaning(word, it.resources, LocalUserMeanings.current, it.appContainer.flavor.wordMeanings) }

/** [wordMeaning] outside composition (e.g. to search the glossary). */
fun wordMeaning(word: Word, resources: Resources, meanings: UserMeanings, bundled: Map<String, Int>): String {
    val m = wordMeaningOf(word, resources, meanings, bundled) ?: return ""
    return m.borrowedFrom?.let { resources.getString(R.string.meaning_borrowed, m.text, it.uppercase()) } ?: m.text
}

/**
 * The bundled meaning of a bundled word in the language of [resources]; null for the learner's words. [bundled] is the
 * app's [hu.sigee.moji.AppFlavor.wordMeanings] (core keeps only the word, each app translates its own words by id).
 */
fun bundledMeaning(wordId: String, resources: Resources, bundled: Map<String, Int>): String? = bundled[wordId]?.let { resources.getString(it) }

