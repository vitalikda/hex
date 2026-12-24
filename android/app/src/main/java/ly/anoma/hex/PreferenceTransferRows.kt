package ly.anoma.hex

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.preferences.PreferenceTransfer
import ly.anoma.hex.preferences.PortableStore
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.Style


private fun transferLabel(context: android.content.Context, key: String): String =
    PreferenceTransfer.label(key)?.let { context.getString(it) }
        ?: key.filterNot(Char::isISOControl).take(80).ifBlank { context.getString(R.string.transfer_unknown_field) }

private fun transferValue(context: android.content.Context, key: String, value: Any?): String = when {
    value == null -> context.getString(R.string.transfer_automatic)
    value is Boolean -> context.getString(if (value) R.string.transfer_on else R.string.transfer_off)
    key == "typing.layout" -> Spoken.matching(value as? String)?.label ?: value.toString()
    key == "typing.quickLayouts" -> value.toString().split(',').joinToString(", ") { Spoken.matching(it)?.label ?: it }
    key == "speech.spoken" -> DictationLanguage.matching(value as? String)?.label ?: value.toString()
    key == "speech.style" -> Style.entries.firstOrNull { it.name == value }?.let { context.getString(it.label) } ?: value.toString()
    key == "typing.keyboardHeight" -> context.getString(KeyboardHeight.of(value as String).label)
    key == "typing.holdDelay" -> context.getString(HoldDelay.of(value as String).label)
    key == "typing.holdSpace" -> context.getString(HoldSpace.of(value as String).label)
    key == "typing.deleteWordsDelay" || key == "typing.holdDelayCustom" ->
        context.getString(R.string.delete_words_delay_ms, value)
    key == "typing.deleteWordsSpeedup" -> context.getString(R.string.delete_words_speedup_percent, value)
    else -> value.toString()
}

@Composable
internal fun PreferenceTransferRows(typing: TypingPreferences, revision: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PreferenceTransfer.Preview?>(null) }
    var busy by remember { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val ok = runCatching { withContext(Dispatchers.IO) {
                val bytes = PreferenceTransfer.encode(context)
                context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("No output")
            } }.isSuccess
            busy = false
            dialog = if (ok) "exported" else "error"
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val result = runCatching { withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { PreferenceTransfer.parse(it, context) } ?: error("No input")
            } }
            busy = false
            preview = result.getOrNull()
            dialog = if (preview != null) "preview" else "error"
        }
    }
    val enabled = remember(revision) { typing.preferenceTransfer }
    Toggle(stringResource(R.string.transfer_lab), stringResource(R.string.transfer_lab_detail), enabled) {
        typing.preferenceTransfer = it
    }
    if (enabled) {
        Rule(); Entry(stringResource(R.string.transfer_export), action = { if (!busy) dialog = "export" })
        Rule(); Entry(stringResource(R.string.transfer_import), action = { if (!busy) open.launch(arrayOf("application/json", "text/*")) })
    }
    if (dialog.isNotEmpty()) {
        val title = when (dialog) {
            "export" -> R.string.transfer_export
            "preview" -> R.string.transfer_preview
            "exported", "applied" -> R.string.transfer_done
            else -> R.string.transfer_error
        }
        val body = when (dialog) {
            "export" -> stringResource(R.string.transfer_export_detail)
            "preview" -> {
                val p = preview!!
                val changes = p.changes.entries.joinToString("\n") { "${transferLabel(context, it.key)}: ${transferValue(context, it.key, it.value)}" }
                val skipped = p.skipped.entries.joinToString("\n") { (key, reason) ->
                    val message = when (reason) {
                        PreferenceTransfer.Skip.Unknown -> R.string.transfer_unknown
                        PreferenceTransfer.Skip.Invalid -> R.string.transfer_invalid
                        PreferenceTransfer.Skip.Unavailable -> R.string.transfer_unavailable
                        PreferenceTransfer.Skip.Unchanged -> R.string.transfer_unchanged
                    }
                    "${transferLabel(context, key)}: ${context.getString(message)}"
                }
                listOf(context.getString(R.string.transfer_changes), changes.ifEmpty { context.getString(R.string.transfer_none) },
                    context.getString(R.string.transfer_skipped), skipped.ifEmpty { context.getString(R.string.transfer_none) }).joinToString("\n")
            }
            "exported" -> stringResource(R.string.transfer_exported)
            "applied" -> stringResource(R.string.transfer_applied)
            else -> stringResource(R.string.transfer_error_detail)
        }
        AlertDialog(onDismissRequest = { dialog = "" }, title = { Text(stringResource(title)) }, text = { Text(body, modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = {
                when (dialog) {
                    "export" -> { dialog = ""; create.launch("hex-preferences.json") }
                    "preview" -> {
                        val changes = preview!!.changes
                        dialog = ""
                        scope.launch {
                            busy = true
                            val ok = runCatching { withContext(Dispatchers.IO) { PortableStore.get(context).applyImport(changes) } }.isSuccess
                            busy = false
                            dialog = if (ok) "applied" else "error"
                        }
                    }
                    else -> dialog = ""
                }
            }) { Text(stringResource(if (dialog == "export") R.string.transfer_save else if (dialog == "preview") R.string.transfer_apply else android.R.string.ok)) } },
            dismissButton = if (dialog == "export" || dialog == "preview") ({ TextButton(onClick = { dialog = "" }) { Text(stringResource(android.R.string.cancel)) } }) else null)
    }
}
