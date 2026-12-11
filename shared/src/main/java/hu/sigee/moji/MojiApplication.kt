package hu.sigee.moji

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import hu.sigee.moji.audio.KanaVoice
import hu.sigee.moji.core.Kana
import hu.sigee.moji.core.KanaScript
import hu.sigee.moji.core.QuestionTypes
import hu.sigee.moji.core.SessionUpdate
import hu.sigee.moji.core.StrokeLibrary
import hu.sigee.moji.core.VoiceSample
import hu.sigee.moji.data.BackupRepository
import hu.sigee.moji.data.MojiDatabase
import hu.sigee.moji.data.ProgressRepository
import hu.sigee.moji.data.SettingsStore
import hu.sigee.moji.data.UserMeanings
import hu.sigee.moji.data.VoiceChoice
import hu.sigee.moji.data.WordRepository
import hu.sigee.moji.reminder.ReviewReminder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The application of every app in the family; an app subclasses it and names its [flavor] (and its manifest names the
 * subclass), the rest is shared.
 */
abstract class MojiApplication : Application() {
    lateinit var container: AppContainer
        private set

    /** What makes this app itself: its script, word meanings and so on. */
    abstract val flavor: AppFlavor

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, flavor)
        // Parse the stroke data off the main thread before the first screen needs it.
        container.appScope.launch(Dispatchers.Default) { container.strokes }
        // Re-arms the daily reminder if the system dropped it (e.g. after a force stop); keeps an existing one.
        val reminder = container.settings.reminder.value
        if (reminder.enabled) ReviewReminder.apply(this, reminder, container.clock(), replace = false)
        // Kana learned without listening get their listening card as soon as listening is possible.
        container.appScope.launch {
            container.questionTypes.map { it.listening }.distinctUntilChanged().filter { it }.collect {
                container.progress.addMissingListeningCards(container.clock())
            }
        }
    }
}

/**
 * Manual dependency container; small enough that a DI framework isn't worth it. Tests pass their own [appScope],
 * [clock] and an in-memory database.
 */
class AppContainer(
    context: Context,
    val flavor: AppFlavor,
    /** Outlives screens, so saving progress is never cancelled when the user leaves a session. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    val clock: () -> Long = System::currentTimeMillis,
    createDatabase: () -> MojiDatabase = { MojiDatabase.create(context) },
) {
    private val appContext = context.applicationContext

    private val database by lazy(createDatabase)
    val progress by lazy { ProgressRepository(database.progressDao(), flavor.script) }
    val words by lazy { WordRepository(database.wordDao(), flavor.script, clock) }
    val backup by lazy { BackupRepository(database.backupDao(), flavor, clock) }

    /** The learner's own word meanings, kept loaded: every screen that shows a word shows its meaning. */
    val meanings: StateFlow<UserMeanings> by lazy { words.meanings.stateIn(appScope, SharingStarted.Eagerly, emptyMap()) }
    val settings = SettingsStore(context)
    val script: KanaScript get() = flavor.script
    val strokes: StrokeLibrary get() = flavor.script.strokes
    val voice = KanaVoice(context, settings.voice.value)

    /**
     * Speaks with [choice] from now on (null: the phone's default voice) and keeps it for next time. The new voice says
     * [sample] ([VoiceSample]: the kana the learner mixes up when listening), so they judge it on the sounds that
     * matter to them.
     */
    fun chooseVoice(choice: VoiceChoice?, sample: List<Kana>) {
        settings.setVoice(choice)
        voice.use(choice, VoiceSample.spoken(sample))
    }

    /** The question types actually asked: the learner's choice, with listening only while a Japanese voice works. */
    val questionTypes: StateFlow<QuestionTypes> =
        combine(settings.questionTypes, voice.status, ::effectiveTypes)
            .stateIn(appScope, SharingStarted.Eagerly, effectiveTypes(settings.questionTypes.value, voice.status.value))

    /** The app's resources in another [language] (en, hu, de), e.g. for a word's bundled meanings in every language. */
    fun resourcesIn(language: String): Resources {
        val config = Configuration(appContext.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
        return appContext.createConfigurationContext(config).resources
    }

    private val saveLock = Mutex()
    private val pendingSaves = mutableSetOf<Job>()

    /**
     * Saves a session step in [appScope], so leaving a session right after an answer keeps it. Saves are written one
     * at a time, in the order they were made.
     */
    fun saveProgress(update: SessionUpdate) {
        val job = appScope.launch(start = CoroutineStart.LAZY) { saveLock.withLock { progress.save(update) } }
        synchronized(pendingSaves) { pendingSaves += job }
        job.invokeOnCompletion { synchronized(pendingSaves) { pendingSaves -= job } }
        job.start()
    }

    /** The saves not written yet; tests wait for them. */
    internal fun unfinishedSaves(): List<Job> = synchronized(pendingSaves) { pendingSaves.toList() }

    /** [questionTypes] as of right now, without waiting for the flow to catch up. */
    fun questionTypesNow(): QuestionTypes = effectiveTypes(settings.questionTypes.value, voice.status.value)

    private fun effectiveTypes(types: QuestionTypes, voice: KanaVoice.Status): QuestionTypes =
        types.copy(listening = types.listening && voice == KanaVoice.Status.READY)
}

val Context.appContainer: AppContainer
    get() = (applicationContext as MojiApplication).container
