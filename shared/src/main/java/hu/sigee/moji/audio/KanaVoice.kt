package hu.sigee.moji.audio

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import hu.sigee.moji.core.Kana
import hu.sigee.moji.data.VoiceChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/** A Japanese voice the learner can pick: [number] counts the voices of one engine, as their names mean nothing to people. */
data class VoiceOption(val choice: VoiceChoice, val engineLabel: String, val number: Int, val needsNetwork: Boolean)

/**
 * Says kana aloud with the phone's Japanese text-to-speech. It adds nothing to the APK and needs no licence, but a
 * phone may have no Japanese voice: then [status] becomes [Status.UNAVAILABLE] and the listening skill is turned off.
 *
 * Voices differ a lot in how clearly they say a single syllable (れ can sound like ね), so the learner may pick another
 * engine or voice ([choice]); without one, or when the chosen one is gone, the phone's default Japanese voice speaks.
 */
class KanaVoice(context: Context, private var choice: VoiceChoice? = null) {
    enum class Status { CHECKING, READY, UNAVAILABLE }

    private val appContext = context.applicationContext
    private val _status = MutableStateFlow(Status.CHECKING)
    val status: StateFlow<Status> = _status.asStateFlow()

    private var engine: TextToSpeech? = null

    /** The engine package [engine] was asked for; null for the phone's default engine. */
    private var enginePackage: String? = null

    /** Said once the engine is ready, so a newly chosen voice is heard at once. */
    private var pendingSample: String? = null

    init {
        connect(choice?.engine)
    }

    private fun connect(packageName: String?) {
        _status.value = Status.CHECKING
        engine?.shutdown()
        engine = null
        enginePackage = packageName
        // The listener can run before the constructor returns (no engine at all), so it never touches [engine]
        // in the error case.
        lateinit var tts: TextToSpeech
        val listener = TextToSpeech.OnInitListener { result ->
            if (result != TextToSpeech.SUCCESS) {
                // A chosen engine that no longer works falls back to the phone's default.
                if (packageName != null) connect(null) else _status.value = Status.UNAVAILABLE
                return@OnInitListener
            }
            engine = tts
            useJapanese(tts)
        }
        tts = if (packageName == null) TextToSpeech(appContext, listener) else TextToSpeech(appContext, listener, packageName)
    }

    private fun useJapanese(tts: TextToSpeech) {
        val ok = runCatching { tts.setLanguage(Locale.JAPANESE) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
        if (!ok && enginePackage != null) {
            // The chosen engine has lost its Japanese voice; the default engine may still have one.
            connect(null)
            return
        }
        if (ok) {
            choice?.let { wanted -> japaneseVoicesOf(tts).firstOrNull { it.name == wanted.name }?.let { tts.voice = it } }
            // A little slower than normal speech: learners hear a single sound, not a sentence.
            tts.setSpeechRate(SPEECH_RATE)
        }
        _status.value = if (ok) Status.READY else Status.UNAVAILABLE
        val sample = pendingSample
        pendingSample = null
        if (ok && sample != null) speak(sample, SAMPLE_ID)
    }

    /** Looks again, e.g. after the learner installed a Japanese voice. */
    fun refresh() {
        val tts = engine
        if (tts == null) connect(choice?.engine) else useJapanese(tts)
    }

    /** Speaks with [newChoice] from now on (null: the phone's default), and says [sample] with it. */
    fun use(newChoice: VoiceChoice?, sample: String) {
        choice = newChoice
        pendingSample = sample
        val tts = engine
        if (tts == null || newChoice?.engine != enginePackage) connect(newChoice?.engine) else useJapanese(tts)
    }

    /**
     * The installed Japanese voices of every engine on the phone. Engines other than the one in use are started just
     * long enough to ask them, so this takes a moment.
     */
    suspend fun japaneseVoices(): List<VoiceOption> = withContext(Dispatchers.Main) {
        val current = engine ?: return@withContext emptyList()
        current.engines.flatMap { info ->
            val voices = if (info.name == enginePackage || (enginePackage == null && info.name == current.defaultEngine)) {
                japaneseVoicesOf(current)
            } else {
                voicesOfOtherEngine(info.name)
            }
            voices
                .sortedWith(compareBy<Voice>({ it.isNetworkConnectionRequired }, { -it.quality }, { it.name }))
                .mapIndexed { i, v -> VoiceOption(VoiceChoice(info.name, v.name), info.label, i + 1, v.isNetworkConnectionRequired) }
        }
    }

    private suspend fun voicesOfOtherEngine(packageName: String): List<Voice> = suspendCancellableCoroutine { cont ->
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(appContext, { result ->
            val voices = if (result == TextToSpeech.SUCCESS) japaneseVoicesOf(tts) else emptyList()
            tts.shutdown()
            if (cont.isActive) cont.resume(voices)
        }, packageName)
        cont.invokeOnCancellation { tts.shutdown() }
    }

    private fun japaneseVoicesOf(tts: TextToSpeech): List<Voice> =
        runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language == Locale.JAPANESE.language }
            .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }

    fun speak(kana: Kana) = speak(kana.char, kana.id)

    /** Says [text] (kana or a word in kana); [utteranceId] names it for the engine. */
    fun speak(text: String, utteranceId: String) {
        if (_status.value != Status.READY) return
        engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stop() {
        engine?.stop()
    }

    /** Opens the screen that installs voice data, or the text-to-speech settings. Returns false if neither exists. */
    fun openInstall(context: Context): Boolean {
        val intents = listOf(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA), Intent("com.android.settings.TTS_SETTINGS"))
        return intents.any { intent ->
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }

    private companion object {
        const val SPEECH_RATE = 0.85f
        const val SAMPLE_ID = "voice-sample"
    }
}
