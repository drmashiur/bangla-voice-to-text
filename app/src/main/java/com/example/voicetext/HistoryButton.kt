package com.example.voicetext

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryButton(history: History, enabled: Boolean, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = modifier, enabled = enabled) {
        Text(stringResource(R.string.history))
    }
    if (!open) return

    var entries by remember { mutableStateOf<List<History.Entry>?>(null) }
    var selected by remember { mutableStateOf<History.Entry?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val date = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val entry = selected
    LaunchedEffect(entry, deleting) {
        try {
            if (entry == null) {
                entries = withContext(Dispatchers.IO) { history.entries() }
            } else if (deleting) {
                withContext(Dispatchers.IO) { if (!entry.file.delete()) throw IOException() }
                entries = entries?.minus(entry)
                selected = null
                deleting = false
            } else {
                text = withContext(Dispatchers.IO) { entry.file.readText() }
            }
        } catch (_: IOException) {
            failed = true
        }
    }
    fun back() {
        when {
            failed -> open = false
            deleting -> return
            confirm -> confirm = false
            entry != null -> { selected = null; text = null }
            else -> open = false
        }
    }
    AlertDialog(
        onDismissRequest = ::back,
        title = { Text(stringResource(R.string.history)) },
        text = {
            when {
                failed -> Text(stringResource(R.string.history_error))
                confirm -> Text(stringResource(R.string.confirm_remove))
                entries == null || deleting -> CircularProgressIndicator()
                entry != null -> SelectionContainer {
                    Text(text.orEmpty(), Modifier.verticalScroll(rememberScrollState()))
                }
                entries.isNullOrEmpty() -> Text(stringResource(R.string.empty_history))
                else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(entries.orEmpty(), key = { it.file.name }) { item ->
                        Column(Modifier.fillMaxWidth().clickable { selected = item }.padding(vertical = 12.dp)) {
                            Text(date.format(Date(item.file.lastModified())), style = MaterialTheme.typography.labelMedium)
                            Text(item.preview, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::back) {
                Text(stringResource(if (confirm) R.string.cancel else R.string.close))
            }
        },
        dismissButton = {
            if (entry != null && !failed && !deleting) {
                TextButton(onClick = {
                    if (confirm) { confirm = false; deleting = true } else confirm = true
                }) { Text(stringResource(R.string.remove_entry), color = MaterialTheme.colorScheme.error) }
            }
        },
    )
}
