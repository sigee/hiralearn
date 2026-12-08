package hu.sigee.hiralearn.reminder

import android.content.Context
import androidx.work.WorkerParameters
import hu.sigee.moji.reminder.MojiReminderWorker

/** The daily reminder. Its name must never change: WorkManager keeps the scheduled reminder by this class name. */
class ReminderWorker(context: Context, params: WorkerParameters) : MojiReminderWorker(context, params)
