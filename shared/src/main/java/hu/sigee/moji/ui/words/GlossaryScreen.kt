package hu.sigee.moji.ui.words

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import hu.sigee.moji.AppContainer
import hu.sigee.moji.R
import hu.sigee.moji.appContainer
import hu.sigee.moji.core.CardId
import hu.sigee.moji.core.Kana
import hu.sigee.moji.core.Skill
import hu.sigee.moji.core.Word
import hu.sigee.moji.core.Words
import hu.sigee.moji.ui.components.SoundButton
import hu.sigee.moji.ui.ink.InkButton
import hu.sigee.moji.ui.ink.inkLevel
import hu.sigee.moji.ui.ink.inkWash
import hu.sigee.moji.ui.ink.washiPaper
import hu.sigee.moji.ui.theme.KanaFont
import hu.sigee.moji.ui.theme.LocalInkColors
import hu.sigee.moji.ui.LocalUserMeanings
import hu.sigee.moji.ui.wordMeaning
import hu.sigee.moji.ui.wordMeaningOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * A word in the glossary, inked by its weakest kana. [level] is null for one of the learner's own words that can't be
 * read yet; [missing] are the kana it still needs.
 */
data class GlossaryEntry(val word: Word, val level: Int?, val missing: List<Kana> = emptyList())

data class GlossaryUiState(
    val loading: Boolean = true,
    /** Readable words, in the order the lessons unlock them. */
    val entries: List<GlossaryEntry> = emptyList(),
    /** Words that later lessons will unlock. */
    val locked: Int = 0,
)

class GlossaryViewModel(container: AppContainer) : ViewModel() {
    private val script = container.script

    val state: StateFlow<GlossaryUiState> = combine(container.progress.cards, container.words.all) { cards, words ->
        // The learner's own words are always listed, so a word just added can be found and edited.
        val entries = words.mapNotNull { w ->
            val level = Words.readingLevel(w, cards)
            when {
                level != null -> GlossaryEntry(w, level)
                Words.isCustom(w.id) -> GlossaryEntry(w, null, w.cardKana.filter { !cards.containsKey(CardId(it.id, Skill.READING)) }.distinct())
                else -> null
            }
        }
        GlossaryUiState(loading = false, entries = entries, locked = script.words.count { Words.readingLevel(it, cards) == null })
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GlossaryUiState())

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer { GlossaryViewModel(container) }
        }
    }
}

/**
 * Every word the learner can read (and their own words not readable yet), with reading and meaning: tap one to practise
 * just that word, the pencil edits it, + adds a word.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlossaryScreen(
    viewModel: GlossaryViewModel,
    onPractice: (List<Word>) -> Unit,
    onEdit: (Word) -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var onlyMissing by rememberSaveable { mutableStateOf(false) }
    val resources = LocalContext.current.resources
    val bundled = LocalContext.current.appContainer.flavor.wordMeanings
    val meanings = LocalUserMeanings.current
    // Words without a meaning in the app language: none at all, or one borrowed from another language.
    val missing = remember(state.entries, meanings, resources) {
        state.entries.filter { e -> wordMeaningOf(e.word, resources, meanings, bundled).let { it == null || it.borrowedFrom != null } }
            .map { it.word.id }.toSet()
    }
    val shown = remember(state.entries, query, resources, meanings, onlyMissing, missing) {
        val q = query.trim().lowercase()
        val base = if (onlyMissing) state.entries.filter { it.word.id in missing } else state.entries
        if (q.isEmpty()) base
        else base.filter { (w, _) ->
            w.text.contains(q) || w.romaji.replace("'", "").contains(q.replace("'", "")) ||
                wordMeaning(w, resources, meanings, bundled).lowercase().contains(q)
        }
    }
    val readable = state.entries.count { it.level != null }
    Box(Modifier.fillMaxSize().washiPaper(seed = 29)) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.glossary)) },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.back)) }
                    },
                    actions = {
                        IconButton(onClick = onAdd) { Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add_word)) }
                    },
                )
            },
        ) { padding ->
            if (state.loading) {
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                return@Scaffold
            }
            if (state.entries.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.nothing_words), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    InkButton(stringResource(R.string.add_word), onAdd, seed = 14)
                    Spacer(Modifier.height(8.dp))
                    InkButton(stringResource(R.string.back), onBack, outlined = true)
                }
                return@Scaffold
            }
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        Text(
                            pluralStringResource(R.plurals.words_available, readable, readable),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.locked > 0) {
                            Text(
                                pluralStringResource(R.plurals.words_locked, state.locked, state.locked),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.glossary_hint), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.glossary_add_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.glossary_search)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (missing.isNotEmpty() || onlyMissing) {
                            Spacer(Modifier.height(6.dp))
                            val ink = LocalInkColors.current
                            FilterChip(
                                selected = onlyMissing,
                                onClick = { onlyMissing = !onlyMissing },
                                label = { Text(stringResource(R.string.missing_meaning_filter, missing.size)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = ink.sheet,
                                    selectedContainerColor = ink.ink,
                                    selectedLabelColor = ink.sheet,
                                ),
                            )
                        }
                        // A search narrows the list to a handful of words: practise them together.
                        val practisable = shown.filter { it.level != null }
                        if (query.isNotBlank() && practisable.size > 1) {
                            Spacer(Modifier.height(10.dp))
                            InkButton(
                                pluralStringResource(R.plurals.practise_shown, practisable.size, practisable.size),
                                { onPractice(practisable.map { it.word }) },
                                seed = 14,
                            )
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.glossary_no_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(shown, key = { it.word.id }) { entry ->
                    GlossaryRow(
                        entry,
                        // A word that can't be read yet can't be practised: open it instead.
                        onClick = { if (entry.level != null) onPractice(listOf(entry.word)) else onEdit(entry.word) },
                        onEdit = { onEdit(entry.word) },
                    )
                }
            }
        }
    }
}

@Composable
private fun GlossaryRow(entry: GlossaryEntry, onClick: () -> Unit, onEdit: () -> Unit) {
    val ink = LocalInkColors.current
    val level = inkLevel(entry.level)
    val readable = entry.level != null
    val action = stringResource(if (readable) R.string.practise_word else R.string.edit_word)
    val meaning = wordMeaningOf(entry.word)
    val faint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .inkWash(ink.inkWash, seed = entry.word.id.hashCode())
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .padding(start = 18.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(entry.word.text, fontFamily = KanaFont, fontSize = 28.sp, color = level.color, fontWeight = level.weight)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.word.romaji, style = MaterialTheme.typography.labelLarge, color = faint)
            when {
                meaning == null -> Text(stringResource(R.string.no_meaning), style = MaterialTheme.typography.bodyMedium, color = faint, fontStyle = FontStyle.Italic)
                // Borrowed from another language: shown faint, with its language code.
                meaning.borrowedFrom != null -> Text(wordMeaning(entry.word), style = MaterialTheme.typography.bodyMedium, color = faint)
                else -> Text(meaning.text, style = MaterialTheme.typography.bodyMedium)
            }
            if (!readable && entry.missing.isNotEmpty()) {
                Text(
                    stringResource(R.string.my_word_locked, entry.missing.joinToString(" ") { it.char }),
                    style = MaterialTheme.typography.bodySmall,
                    color = faint,
                )
            }
        }
        if (readable) SoundButton(entry.word.text, entry.word.id, size = 40.dp, seed = 31)
        IconButton(onClick = onEdit) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.edit_word), tint = ink.pencil, modifier = Modifier.size(20.dp))
        }
    }
}
