package com.rideordie.sidekick.ui

import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.rideordie.sidekick.ChatLine
import com.rideordie.sidekick.Mood
import com.rideordie.sidekick.SidekickViewModel

/** What the screen asks the activity for (permissions live there). */
class TalkActions(
    val talk: () -> Unit,
    val handsFree: (Boolean) -> Unit,
    val camera: (Boolean) -> Unit,
    val watch: (Boolean) -> Unit,
    val look: () -> Unit,
    val openTracker: () -> Unit,
    val openSettings: () -> Unit,
)

@Composable
fun TalkScreen(vm: SidekickViewModel, act: TalkActions) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Night)) {
        val wide = maxWidth > maxHeight * 1.15f && maxWidth > 600.dp
        val leftWidth = maxWidth * 0.42f
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(leftWidth).fillMaxHeight().padding(12.dp)) {
                    Header(vm, act)
                    OrbPanel(vm, Modifier.weight(1f).fillMaxWidth())
                    Toggles(vm, act)
                    InputRow(vm, act)
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(top = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    CameraCard(vm, act)
                    ChatList(vm, Modifier.weight(1f))
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Header(vm, act)
                OrbPanel(vm, Modifier.fillMaxWidth().height(132.dp))
                CameraCard(vm, act)
                ChatList(vm, Modifier.weight(1f))
                Toggles(vm, act)
                InputRow(vm, act)
            }
        }
    }
}

@Composable
private fun Header(vm: SidekickViewModel, act: TalkActions) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(vm.name, color = Palette.TextHi, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(vm.persona.title, color = Palette.TextLo, fontSize = 13.sp)
        }
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(Palette.Panel2).padding(horizontal = 10.dp, vertical = 5.dp)
                .semantics { contentDescription = "AI calls today: ${vm.callsToday}" },
        ) {
            Text("${vm.callsToday} today", color = Palette.TextLo, fontSize = 12.sp)
        }
        IconButton(onClick = act.openTracker) {
            Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Tracker", tint = Palette.TextHi)
        }
        IconButton(onClick = act.openSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Palette.TextHi)
        }
    }
}

@Composable
private fun OrbPanel(vm: SidekickViewModel, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Orb(vm.mood, vm.level, Modifier.size(120.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (vm.mood == Mood.LISTENING && vm.heard.isNotBlank()) "“${vm.heard}”" else vm.mood.label,
                color = when (vm.mood) {
                    Mood.LISTENING -> Palette.Pink
                    Mood.THINKING -> Palette.Violet
                    Mood.LOOKING, Mood.SPEAKING -> Palette.Sun
                    else -> Palette.Teal
                },
                fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            val n = vm.notice
            if (n != null) {
                Spacer(Modifier.height(4.dp))
                Text(n, color = Palette.TextLo, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { vm.notice = null })
            }
        }
    }
}

@Composable
private fun CameraCard(vm: SidekickViewModel, act: TalkActions) {
    AnimatedVisibility(vm.cameraOn) {
        Box(
            Modifier.fillMaxWidth().padding(vertical = 6.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
                .border(1.dp, if (vm.watching) Palette.Sun else Palette.Line, RoundedCornerShape(14.dp)).background(Palette.Panel),
        ) {
            CameraPreview(vm, Modifier.fillMaxSize())
            if (!vm.cameraReady) {
                Text(vm.cameraProblem ?: "Starting the camera…", color = Palette.TextLo, fontSize = 14.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(16.dp))
            }
            Row(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(Palette.Night.copy(alpha = 0.7f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(if (vm.watching) "Watching · every ${vm.prefs.watchSeconds} s" else "Point me at the TV",
                        color = if (vm.watching) Palette.Sun else Palette.TextHi, fontSize = 12.sp)
                }
            }
            IconButton(
                onClick = { act.camera(false) },
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(36.dp).clip(CircleShape)
                    .background(Palette.Night.copy(alpha = 0.7f)),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Turn the camera off", tint = Palette.TextHi, modifier = Modifier.size(20.dp))
            }
            if (vm.cameraReady) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(50))
                        .background(Palette.Sun).clickable { act.look() }.padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text("Look now", color = Palette.Night, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(vm: SidekickViewModel, modifier: Modifier) {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val view = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    AndroidView(factory = { view }, modifier = modifier)
    DisposableEffect(owner) {
        vm.eyes.bind(owner, view, onReady = { vm.cameraStarted(true) }, onError = { vm.cameraStarted(false, it) })
        onDispose {
            vm.eyes.unbind()
            vm.cameraStarted(false)
        }
    }
}

@Composable
private fun ChatList(vm: SidekickViewModel, modifier: Modifier) {
    val state = rememberLazyListState()
    LaunchedEffect(vm.chat.size) {
        if (vm.chat.isNotEmpty()) state.animateScrollToItem(vm.chat.size - 1)
    }
    if (vm.chat.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Tap the mic and ask me anything about your game.", color = Palette.TextLo, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(modifier.fillMaxWidth(), state = state, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(vm.chat) { line -> Bubble(line) }
    }
}

@Composable
private fun Bubble(line: ChatLine) {
    val uri = LocalUriHandler.current
    when (line.who) {
        "info" -> Text(
            line.text, color = Palette.TextLo, fontSize = 13.sp, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        )
        "you" -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Column(
                Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).background(Palette.Panel2)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(line.text, color = Palette.TextHi, fontSize = 15.sp)
                if (line.photo) Text("with a photo of the TV", color = Palette.TextLo, fontSize = 11.sp)
            }
        }
        else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            Column(
                Modifier.widthIn(max = 340.dp).clip(RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                    .background(Brush.linearGradient(listOf(Palette.Pink.copy(alpha = 0.22f), Palette.Violet.copy(alpha = 0.18f))))
                    .border(1.dp, Palette.Pink.copy(alpha = 0.35f), RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(line.text, color = Palette.TextHi, fontSize = 16.sp)
                if (line.photo) Text("looked at the TV", color = Palette.Sun, fontSize = 11.sp)
                if (line.wikiTitle != null && line.wikiUrl != null) {
                    Text(
                        "From the GTA Wiki: ${line.wikiTitle}", color = Palette.Teal, fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp).clickable { runCatching { uri.openUri(line.wikiUrl) } },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Toggles(vm: SidekickViewModel, act: TalkActions) {
    // (wraps onto a second line on narrow screens, so every button stays reachable)
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Toggle("Hands-free", vm.handsFree, AppIcons.Mic) { act.handsFree(!vm.handsFree) }
        Toggle("Camera", vm.cameraOn, AppIcons.Camera) { act.camera(!vm.cameraOn) }
        Toggle("Watch", vm.watching, AppIcons.Eye) { act.watch(!vm.watching) }
        Toggle("What's on screen?", false, AppIcons.Eye, accent = true) { act.look() }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, accent: Boolean = false, click: () -> Unit) {
    FilterChip(
        selected = on, onClick = click,
        label = { Text(label, fontSize = 14.sp) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (accent) Palette.Sun.copy(alpha = 0.16f) else Palette.Panel,
            labelColor = Palette.TextHi, iconColor = if (accent) Palette.Sun else Palette.TextLo,
            selectedContainerColor = Palette.Teal.copy(alpha = 0.25f), selectedLabelColor = Palette.TextHi,
            selectedLeadingIconColor = Palette.Teal,
        ),
    )
}

@Composable
private fun InputRow(vm: SidekickViewModel, act: TalkActions) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(500) },
            placeholder = { Text("Type to ${vm.name}…", color = Palette.TextLo) },
            singleLine = true, modifier = Modifier.weight(1f).semantics { contentDescription = "Message" },
            shape = RoundedCornerShape(24.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                vm.send(text)
                text = ""
            }),
            trailingIcon = {
                IconButton(onClick = {
                    vm.send(text)
                    text = ""
                }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = if (text.isNotBlank()) Palette.Teal else Palette.TextLo)
                }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Teal, unfocusedBorderColor = Palette.Line,
                focusedTextColor = Palette.TextHi, unfocusedTextColor = Palette.TextHi, cursorColor = Palette.Teal,
            ),
        )
        Spacer(Modifier.width(10.dp))
        val listening = vm.mood == Mood.LISTENING
        FloatingActionButton(
            onClick = act.talk, shape = CircleShape,
            containerColor = if (listening) Palette.Pink else Palette.Teal,
            contentColor = Palette.Night,
            modifier = Modifier.size(64.dp),
        ) {
            Icon(if (listening) AppIcons.Stop else AppIcons.Mic, contentDescription = if (listening) "Stop listening" else "Talk", modifier = Modifier.size(30.dp))
        }
    }
}

/** Fills a column's remaining space (used by the settings and tracker screens). */
@Composable
fun ColumnScope.Grow() = Spacer(Modifier.weight(1f))
