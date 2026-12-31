package com.example.voicetext

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stopRecording()
    }

    @Composable
    private fun Screen() {
        val state by vm.state.collectAsState()

        // Keep the screen on while working; a screen timeout would stop the recording.
        LaunchedEffect(state.mode) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (state.mode == Mode.RECORDING || state.mode == Mode.FILE) window.addFlags(flag)
            else window.clearFlags(flag)
        }

        val modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { Controls(state) }
                TextArea(state, Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) { Controls(state) }
                TextArea(state, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    @Composable
    private fun Controls(state: UiState) {
        val context = LocalContext.current
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) vm.startRecording() else vm.permissionDenied()
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) vm.transcribeFile(it)
        }
        val recording = state.mode == Mode.RECORDING

        Button(
            onClick = {
                if (recording) {
                    vm.stopRecording()
                } else if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    vm.startRecording()
                } else {
                    permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            enabled = recording || state.mode == Mode.IDLE,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors = if (recording) {
                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            } else ButtonDefaults.buttonColors(),
            // Smaller in landscape, so that Cancel stays on screen.
            modifier = Modifier.size(
                if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 96.dp else 160.dp,
            ),
        ) {
            Text(stringResource(if (recording) R.string.stop else R.string.record), fontSize = 24.sp)
        }

        OutlinedButton(
            onClick = { picker.launch(arrayOf("audio/*")) },
            enabled = state.mode == Mode.IDLE,
            modifier = Modifier.padding(top = 8.dp),
        ) { Text(stringResource(R.string.attach), fontSize = 18.sp) }

        when (state.mode) {
            Mode.LOADING -> Status(stringResource(R.string.loading))
            Mode.STOPPING -> Status(stringResource(R.string.finishing))
            Mode.FILE -> {
                // Name and Cancel share a row, so both fit on short screens.
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        state.fileName,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = vm::cancelFile) { Text(stringResource(R.string.cancel)) }
                }
                val bar = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                val progress = state.progress
                if (progress == null) LinearProgressIndicator(bar)
                else LinearProgressIndicator({ progress }, bar)
            }
            else -> {}
        }
    }

    @Composable
    private fun Status(text: String) {
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
    }

    @Composable
    private fun TextArea(state: UiState, modifier: Modifier) {
        val scroll = rememberScrollState()
        // Follow new text as it grows.
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        OutlinedCard(modifier) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(12.dp)) {
                // Messages live here, where there is room for them on small screens.
                if (state.message != 0) {
                    val detail = if (state.detail.isEmpty()) "" else "\n${state.detail}"
                    Text(
                        stringResource(state.message) + detail,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                SelectionContainer {
                    if (state.finalText.isNotEmpty() || state.partialText.isNotEmpty()) {
                        Text(
                            buildAnnotatedString {
                                append(state.finalText)
                                withStyle(SpanStyle(color = Color.Gray)) { append(state.partialText) }
                            },
                            fontSize = 20.sp,
                            lineHeight = 30.sp,
                        )
                    } else if (state.message == 0) {
                        Text(stringResource(R.string.hint), color = Color.Gray)
                    }
                }
            }
        }
    }
}
