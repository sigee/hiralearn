package hu.sigee.katalearn

import hu.sigee.katalearn.reminder.ReminderWorker
import hu.sigee.moji.AppFlavor
import hu.sigee.moji.MojiApplication
import hu.sigee.moji.core.Katakana

/** KataLearn: the shared app, teaching katakana and loanwords. */
class KataLearnApplication : MojiApplication() {
    override val flavor = AppFlavor(
        script = Katakana,
        wordMeanings = wordMeanings,
        backupFormat = "katalearn-progress",
        notificationIcon = R.drawable.ic_notification,
        mainActivity = MainActivity::class.java,
        reminderWorker = ReminderWorker::class.java,
        versionName = BuildConfig.VERSION_NAME,
    )
}
