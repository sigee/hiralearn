package hu.sigee.hiralearn

import hu.sigee.hiralearn.reminder.ReminderWorker
import hu.sigee.moji.AppFlavor
import hu.sigee.moji.MojiApplication
import hu.sigee.moji.core.Hiragana

/** HiraLearn: the shared app, teaching hiragana and native words. */
class HiraLearnApplication : MojiApplication() {
    override val flavor = AppFlavor(
        script = Hiragana,
        wordMeanings = wordMeanings,
        // Files exported before the apps were split say this too; never change it.
        backupFormat = "hiralearn-progress",
        notificationIcon = R.drawable.ic_notification,
        mainActivity = MainActivity::class.java,
        reminderWorker = ReminderWorker::class.java,
        versionName = BuildConfig.VERSION_NAME,
    )
}
