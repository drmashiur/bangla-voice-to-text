package com.example.voicetext

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers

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
        // After a rotation or restart the same intent is still there; it was already handled.
        if (savedInstanceState == null) receive(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        // Reopening from the recent apps list must not import the file again.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        sharedAudio(intent)?.let(vm::receiveShared)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stopRecording()
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Screen() {
        // Immediate dispatch keeps the cursor in place while the user edits the text.
        val state by vm.state.collectAsState(Dispatchers.Main.immediate)

        // Keep the screen on while working; a screen timeout would stop the recording.
        LaunchedEffect(state.mode) {
            val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            if (state.mode == Mode.RECORDING || state.mode == Mode.FILE) window.addFlags(flag)
            else window.clearFlags(flag)
        }

        val configuration = LocalConfiguration.current
        val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val modifier = Modifier.fillMaxSize().safeDrawingPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
        if (landscape) {
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Header(state, 96.dp)
                    Actions(state)
                    Feedback(state)
                }
                TextArea(state, Modifier.weight(1f).fillMaxSize())
            }
        } else {
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                // While the keyboard is open for editing, the text gets the room.
                if (!WindowInsets.isImeVisible) {
                    Header(state, if (configuration.screenHeightDp < 700) 128.dp else 152.dp)
                }
                Actions(state)
                Feedback(state)
                TextArea(state, Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp))
            }
        }
    }

    /** The record button, with About in the corner so that it takes no extra height. */
    @Composable
    private fun Header(state: UiState, size: Dp) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            RecordButton(state, size)
            HistoryButton(vm.history, state.mode == Mode.IDLE, Modifier.align(Alignment.TopStart))
            AboutButton(Modifier.align(Alignment.TopEnd))
        }
    }

    @Composable
    private fun RecordButton(state: UiState, size: Dp) {
        val context = LocalContext.current
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) vm.startRecording() else vm.permissionDenied()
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
            modifier = Modifier.size(size),
        ) {
            Text(stringResource(if (recording) R.string.stop else R.string.record), fontSize = 24.sp)
        }
    }

    /** Attach, Copy and Share in one row. */
    @Composable
    private fun Actions(state: UiState) {
        val context = LocalContext.current
        val picker = rememberLauncherForActivityResult(PickAudio()) {
            if (it != null) {
                PickAudio.remember(context, it)
                vm.transcribeFile(it)
            }
        }
        // Text is complete, and so can be taken elsewhere, only when nothing is being recognized.
        val busy = state.mode == Mode.RECORDING || state.mode == Mode.STOPPING || state.mode == Mode.FILE
        val hasText = !busy && state.finalText.isNotBlank()

        // Intrinsic height: all three stay as tall as the one with the longest label.
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Action(R.drawable.ic_attach, R.string.attach, state.mode == Mode.IDLE, Modifier.weight(1f)) {
                picker.launch(arrayOf("audio/*", "application/ogg"))
            }
            Action(R.drawable.ic_copy, R.string.copy, hasText, Modifier.weight(1f)) {
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), state.finalText))
                Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
            }
            Action(R.drawable.ic_share, R.string.share, hasText, Modifier.weight(1f)) {
                startActivity(Intent.createChooser(textShareIntent(state.finalText), getString(R.string.share_text)))
            }
        }
    }

    @Composable
    private fun Action(icon: Int, label: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            modifier = modifier.fillMaxHeight().heightIn(min = 64.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(painterResource(icon), contentDescription = null)
                Text(stringResource(label), fontSize = 14.sp, textAlign = TextAlign.Center)
            }
        }
    }

    /** Loading, progress and the confirmation for shared files. */
    @Composable
    private fun Feedback(state: UiState) {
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
        if (state.pending.isNotEmpty()) SharedCard(state)
    }

    @Composable
    private fun SharedCard(state: UiState) {
        Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
                Text(stringResource(R.string.shared_audio), style = MaterialTheme.typography.titleSmall)
                for (item in state.pending.take(3)) {
                    Text(item.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                if (state.pending.size > 3) Text("+${state.pending.size - 3}")
                if (state.finalText.isNotBlank()) {
                    Text(
                        stringResource(R.string.replace_warning),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = vm::dismissShared) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = vm::confirmShared, enabled = state.mode == Mode.IDLE) {
                        Text(stringResource(R.string.transcribe))
                    }
                }
            }
        }
    }

    @Composable
    private fun Status(text: String) {
        Text(text, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
    }

    @Composable
    private fun TextArea(state: UiState, modifier: Modifier) {
        val scroll = rememberScrollState()
        val editable = state.mode == Mode.IDLE && state.finalText.isNotEmpty()
        // Follow new text as it grows, but never pull the view away from someone editing.
        LaunchedEffect(scroll.maxValue) {
            if (state.mode != Mode.IDLE) scroll.scrollTo(scroll.maxValue)
        }
        val style = TextStyle(
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            lineHeight = 30.sp,
        )
        OutlinedCard(modifier) {
            BoxWithConstraints {
                // The editable text fills the box, so a tap anywhere in it starts editing.
                val room = maxHeight - 24.dp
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
                    // Stays editable after the last character is deleted.
                    var editing by remember { mutableStateOf(false) }
                    if (state.mode != Mode.IDLE) editing = false else if (editable) editing = true
                    if (editing) {
                        BasicTextField(
                            value = state.finalText,
                            onValueChange = vm::editText,
                            textStyle = style,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().heightIn(min = room),
                        )
                    } else if (state.finalText.isNotEmpty() || state.partialText.isNotEmpty()) {
                        SelectionContainer {
                            Text(
                                buildAnnotatedString {
                                    append(state.finalText)
                                    withStyle(SpanStyle(color = Color.Gray)) { append(state.partialText) }
                                },
                                style = style,
                            )
                        }
                    } else if (state.message == 0) {
                        Text(stringResource(R.string.hint), color = Color.Gray)
                    }
                }
            }
        }
    }
}
