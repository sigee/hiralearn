package hu.sigee.hiralearn.ui.settings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import hu.sigee.hiralearn.R
import hu.sigee.hiralearn.appContainer
import hu.sigee.hiralearn.data.BackupException
import hu.sigee.hiralearn.data.ProgressBackup
import hu.sigee.hiralearn.ui.ink.InkButton
import hu.sigee.hiralearn.ui.theme.LocalInkColors
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Export of all progress to a JSON file the learner picks, and import of one (merged, see
 * [hu.sigee.hiralearn.data.BackupMerge]), so progress can move to a phone without Android's backup.
 */
@Composable
internal fun BackupButtons() {
    val context = LocalContext.current
    val container = context.appContainer
    val ink = LocalInkColors.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<ProgressBackup?>(null) }

    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(MIME_JSON)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // The app scope, so leaving Settings doesn't cut the file off half-written.
        container.appScope.launch {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { container.backup.export(it) }
            }.isSuccess
            toast(context, if (ok) R.string.export_done else R.string.export_failed)
        }
    }

    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                pending = context.contentResolver.openInputStream(uri)!!.use { container.backup.read(it) }
            } catch (e: BackupException) {
                toast(context, e.reason.message())
            } catch (_: Exception) {
                toast(context, R.string.import_failed)
            }
        }
    }

    InkButton(stringResource(R.string.export_progress), {
        exportFile.launch("hiralearn-progress-${LocalDate.now()}.json")
    }, outlined = true, seed = 14)
    Spacer(Modifier.height(8.dp))
    // Some file managers don't know .json and call it plain text or just bytes.
    InkButton(stringResource(R.string.import_progress), {
        importFile.launch(arrayOf(MIME_JSON, "text/plain", "application/octet-stream"))
    }, outlined = true, seed = 15)

    pending?.let { backup ->
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = ink.sheet,
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 6.dp, bottomStart = 12.dp),
            title = { Text(stringResource(R.string.import_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.import_text,
                        backup.cards.size + backup.wordCards.size,
                        backup.events.size,
                        backup.words.count { it.deletedAt == null },
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    container.appScope.launch {
                        val result = runCatching { container.backup.import(backup) }.getOrNull()
                        // A file from before listening, or from a phone without a Japanese voice, may lack listening cards.
                        if (result != null && container.questionTypesNow().listening) {
                            container.progress.addMissingListeningCards(container.clock())
                        }
                        toast(
                            context,
                            when {
                                result == null -> R.string.import_failed
                                result.isEmpty -> R.string.import_nothing_new
                                else -> R.string.import_done
                            },
                        )
                    }
                }) { Text(stringResource(R.string.import_confirm)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private const val MIME_JSON = "application/json"

private fun BackupException.Reason.message(): Int = when (this) {
    BackupException.Reason.NOT_A_BACKUP -> R.string.import_not_backup
    BackupException.Reason.NEWER_VERSION -> R.string.import_newer
    BackupException.Reason.DAMAGED -> R.string.import_damaged
}

private suspend fun toast(context: Context, text: Int) = withContext(Dispatchers.Main) {
    Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}
