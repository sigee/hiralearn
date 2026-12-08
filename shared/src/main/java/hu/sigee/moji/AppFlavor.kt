package hu.sigee.moji

import androidx.annotation.DrawableRes
import hu.sigee.moji.core.KanaScript
import hu.sigee.moji.reminder.MojiReminderWorker

/**
 * What makes one app of the family (HiraLearn, KataLearn) itself; everything else is shared. Texts that name the app or
 * its script are not here: an app overrides those string resources of :shared (app_name, all_inked, group_titles, …),
 * and its launcher icon and manifest live in the app module. So do the classes the system knows by name ([mainActivity],
 * [reminderWorker]): their names must never change once the app is published.
 *
 * @param script the kana the app teaches, with its stroke data and bundled words.
 * @param wordMeanings bundled word id → the string resource of its meaning; every word of [script] needs one, in every
 *   language.
 * @param backupFormat names the app in its progress files and their file names ("hiralearn-progress"); never change it,
 *   or older files can no longer be imported.
 * @param notificationIcon the status-bar icon of the review reminder.
 * @param mainActivity the app's launcher activity, its own subclass of [MojiActivity] (the reminder opens it).
 * @param reminderWorker the app's own subclass of [MojiReminderWorker], which the reminder schedules.
 * @param versionName shown in Settings (the app's BuildConfig.VERSION_NAME; :shared has no version of its own).
 */
class AppFlavor(
    val script: KanaScript,
    val wordMeanings: Map<String, Int>,
    val backupFormat: String,
    @param:DrawableRes val notificationIcon: Int,
    val mainActivity: Class<out MojiActivity>,
    val reminderWorker: Class<out MojiReminderWorker>,
    val versionName: String,
)
