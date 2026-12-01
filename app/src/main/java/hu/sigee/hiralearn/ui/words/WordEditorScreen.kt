package hu.sigee.hiralearn.ui.words

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import hu.sigee.hiralearn.AppContainer
import hu.sigee.hiralearn.R
import hu.sigee.hiralearn.core.Word
import hu.sigee.hiralearn.core.WordCheck
import hu.sigee.hiralearn.core.Words
import hu.sigee.hiralearn.data.MeaningLanguages
import hu.sigee.hiralearn.ui.bundledMeaning
import hu.sigee.hiralearn.ui.ink.InkButton
import hu.sigee.hiralearn.ui.ink.inkWash
import hu.sigee.hiralearn.ui.ink.washiPaper
import hu.sigee.hiralearn.ui.theme.KanaFont
import hu.sigee.hiralearn.ui.theme.LocalInkColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WordEditorState(
    val loading: Boolean = true,
    /** The word being edited; null while adding a new one. */
    val word: Word? = null,
    /** The learner's own word (spelling editable, can be deleted), not a bundled one. */
    val custom: Boolean = true,
    /** What the meaning fields start with, language → text: the learner's meaning, else the bundled one. */
    val meanings: Map<String, String> = emptyMap(),
    /** A bundled word's bundled meanings, language → text. */
    val bundled: Map<String, String> = emptyMap(),
    /** A bundled word whose meaning the learner changed in some language. */
    val overridden: Boolean = false,
    /** Saved or deleted: the screen closes. */
    val done: Boolean = false,
)

/** Adds one of the learner's own words ([wordId] null), edits one, or changes the meanings of a bundled word. */
class WordEditorViewModel(private val container: AppContainer, private val wordId: String?) : ViewModel() {
    private val _state = MutableStateFlow(WordEditorState())
    val state: StateFlow<WordEditorState> = _state.asStateFlow()
    private var allWords: List<Word> = Words.all

    init {
        viewModelScope.launch {
            allWords = container.words.allSnapshot()
            val word = wordId?.let { container.words.word(it) }
            val custom = word == null || Words.isCustom(word.id)
            val own = word?.let { container.words.meaningsOf(it.id) }.orEmpty()
            val bundled = if (word == null || custom) emptyMap() else MeaningLanguages.all.mapNotNull { l ->
                bundledMeaning(word.id, container.resourcesIn(l))?.let { l to it }
            }.toMap()
            _state.value = WordEditorState(
                loading = false,
                word = word,
                custom = custom,
                meanings = MeaningLanguages.all.associateWith { own[it] ?: bundled[it].orEmpty() },
                bundled = bundled,
                overridden = !custom && own.isNotEmpty(),
            )
        }
    }

    fun check(input: String): WordCheck = Words.check(input, allWords, wordId)

    /** Saves the word (if [input] passes [check]) and its [meanings], language → text. */
    fun save(input: String, meanings: Map<String, String>) {
        val s = _state.value
        if (s.loading || s.done) return
        viewModelScope.launch {
            if (s.custom) {
                val ok = check(input) as? WordCheck.Ok ?: return@launch
                if (meanings.values.all { it.isBlank() }) return@launch
                container.words.saveCustom(s.word?.id, ok.text, meanings)
            } else {
                container.words.saveMeanings(s.word!!.id, meanings, s.bundled)
            }
            _state.value = s.copy(done = true)
        }
    }

    fun delete() {
        val word = _state.value.word ?: return
        viewModelScope.launch {
            container.words.delete(word.id)
            _state.value = _state.value.copy(done = true)
        }
    }

    fun restoreMeanings() {
        val word = _state.value.word ?: return
        viewModelScope.launch {
            container.words.resetMeanings(word.id)
            _state.value = _state.value.copy(done = true)
        }
    }

    companion object {
        fun factory(container: AppContainer, wordId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer { WordEditorViewModel(container, wordId) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordEditorScreen(viewModel: WordEditorViewModel, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onDone() }
    Box(Modifier.fillMaxSize().washiPaper(seed = 37)) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(if (state.word == null) R.string.add_word else R.string.edit_word)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back)) }
                    },
                )
            },
        ) { padding ->
            if (state.loading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Editor(state, viewModel, Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun Editor(state: WordEditorState, viewModel: WordEditorViewModel, modifier: Modifier) {
    val ink = LocalInkColors.current
    var input by rememberSaveable { mutableStateOf(state.word?.text.orEmpty()) }
    val languages = MeaningLanguages.all
    val current = stringResource(R.string.meaning_language)
    val names = stringArrayResource(R.array.language_names)
    // The app language first: that's the meaning the learner sees.
    val order = remember(current) { listOf(current) + (languages - current) }
    val meanings = languages.associateWith { l -> rememberSaveable(l) { mutableStateOf(state.meanings[l].orEmpty()) } }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    val check = remember(input) { if (state.custom) viewModel.check(input) else null }
    val noMeaning = state.custom && meanings.values.all { it.value.isBlank() }
    val canSave = (!state.custom || check is WordCheck.Ok) && !noMeaning

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.custom) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                label = { Text(stringResource(R.string.word_input)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            when (check) {
                is WordCheck.Ok -> WordPreview(Word(state.word?.id ?: "", check.text, check.kana))
                WordCheck.Empty -> Hint(stringResource(R.string.word_check_empty))
                is WordCheck.Unsupported -> Hint(stringResource(R.string.word_check_unsupported, check.part), ink.vermilion)
                WordCheck.TooLong -> Hint(stringResource(R.string.word_check_too_long, Words.MAX_CUSTOM_KANA), ink.vermilion)
                is WordCheck.Duplicate -> Hint(stringResource(R.string.word_check_duplicate, check.word.text), ink.vermilion)
                null -> Unit
            }
        } else {
            state.word?.let { WordPreview(it) }
            Hint(stringResource(R.string.bundled_word_note))
        }

        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.meanings_title), style = MaterialTheme.typography.titleMedium)
        Hint(stringResource(R.string.meanings_hint))
        order.forEach { l ->
            val field = meanings.getValue(l)
            OutlinedTextField(
                value = field.value,
                onValueChange = { field.value = it },
                singleLine = true,
                label = { Text(names.getOrElse(languages.indexOf(l)) { l }) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (noMeaning) Hint(stringResource(R.string.meaning_needed))

        Spacer(Modifier.height(6.dp))
        InkButton(
            stringResource(R.string.save),
            { viewModel.save(input, meanings.mapValues { it.value.value }) },
            Modifier.fillMaxWidth(),
            seed = 21,
            enabled = canSave,
        )
        if (state.custom && state.word != null) {
            InkButton(stringResource(R.string.delete_word), { confirmDelete = true }, Modifier.fillMaxWidth(), seed = 22, outlined = true)
        }
        if (!state.custom && state.overridden) {
            InkButton(stringResource(R.string.restore_meanings), viewModel::restoreMeanings, Modifier.fillMaxWidth(), seed = 23, outlined = true)
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = ink.sheet,
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 6.dp, bottomStart = 12.dp),
            title = { Text(stringResource(R.string.delete_word_title, state.word?.text.orEmpty())) },
            text = { Text(stringResource(R.string.delete_word_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.delete()
                }) { Text(stringResource(R.string.delete), color = ink.vermilion) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The word as it will be shown: in ink, with its reading. */
@Composable
private fun WordPreview(word: Word) {
    val ink = LocalInkColors.current
    Column(
        Modifier.fillMaxWidth().inkWash(ink.inkWash, seed = 41).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(word.text, fontFamily = KanaFont, fontSize = 40.sp, color = ink.ink)
        Text(word.romaji, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Hint(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
}
