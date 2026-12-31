package com.example.voicetext

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private const val SITE = "https://drmashiur.com"

/** The About button and its dialog. */
@Composable
fun AboutButton(modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = true }, modifier = modifier) { Text(stringResource(R.string.about)) }
    if (open) AboutDialog { open = false }
}

@Composable
private fun AboutDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var licenses by rememberSaveable { mutableStateOf(false) }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.app_name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (licenses) {
                    val notices = remember {
                        context.assets.open("NOTICES.txt").bufferedReader().use { it.readText() }
                    }
                    Text(notices, style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(stringResource(R.string.about_version, version))
                    Text(stringResource(R.string.about_offline), Modifier.padding(top = 8.dp))
                    Text(
                        stringResource(R.string.about_developer),
                        Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(stringResource(R.string.developer_name), style = MaterialTheme.typography.titleMedium)
                    // Opens in the browser; the app itself has no internet permission.
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SITE)))
                        } catch (_: ActivityNotFoundException) {
                            // No browser installed: the address is still readable.
                        }
                    }) { Text(stringResource(R.string.developer_site)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        dismissButton = {
            if (!licenses) TextButton(onClick = { licenses = true }) { Text(stringResource(R.string.licenses)) }
        },
    )
}
