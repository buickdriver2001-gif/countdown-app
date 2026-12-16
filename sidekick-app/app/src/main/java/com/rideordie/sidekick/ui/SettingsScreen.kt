package com.rideordie.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.rideordie.sidekick.BuildConfig
import com.rideordie.sidekick.SidekickViewModel
import com.rideordie.sidekick.core.Persona
import kotlin.math.roundToInt

const val KEY_PAGE = "https://aistudio.google.com/apikey"

@Composable
fun SettingsScreen(vm: SidekickViewModel, back: () -> Unit) {
    val uri = LocalUriHandler.current
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        vm.loadModels()
        vm.refreshVoices()
    }
    Column(Modifier.fillMaxSize().background(Palette.Night)) {
        TopRow("Settings", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Section("Your free AI key")
            KeyEditor(vm)
            TextButton(onClick = { runCatching { uri.openUri(KEY_PAGE) } }) { Text("Get a free key from Google AI Studio", color = Palette.Teal) }

            if (vm.models.isNotEmpty()) {
                Section("AI model")
                Text("Gemma 4 has the most generous free allowance. Flash models are smarter but you get fewer free calls a day.",
                    color = Palette.TextLo, fontSize = 13.sp)
                vm.models.forEach { m ->
                    Choice(m.displayName, m.id, vm.model == m.id) { vm.chooseModel(m.id) }
                }
            }

            Section("Personality")
            Persona.entries.forEach { p ->
                Choice(p.title, p.blurb, vm.persona == p) { vm.choosePersona(p) }
            }
            var name by remember(vm.name) { mutableStateOf(vm.name) }
            OutlinedTextField(name, { name = it.take(24) }, singleLine = true, label = { Text("Name") },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            if (name.trim() != vm.name) {
                TextButton(onClick = { vm.chooseName(name) }) { Text("Save name", color = Palette.Teal) }
            }

            Section("Voice")
            SwitchRow("Speak replies out loud", vm.prefs.speakReplies) { vm.setSpeak(it) }
            VoicePicker(vm)
            var rate by remember { mutableFloatStateOf(vm.prefs.speechRate) }
            SliderRow("Speed", rate, 0.7f..1.5f, "%.2fx".format(rate)) {
                rate = it
                vm.setRate(it)
            }
            var pitch by remember { mutableFloatStateOf(vm.prefs.pitch) }
            SliderRow("Pitch", pitch, 0.7f..1.4f, "%.2f".format(pitch)) {
                pitch = it
                vm.setPitch(it)
            }
            OutlinedButton(onClick = { vm.testVoice() }) { Text("Test the voice") }

            Section("Watching the TV")
            Text("Stand the phone where its back camera sees the TV. In watch mode it takes a look every so often and only speaks up when something's happening.",
                color = Palette.TextLo, fontSize = 13.sp)
            var secs by remember { mutableFloatStateOf(vm.prefs.watchSeconds.toFloat()) }
            SliderRow("Look every", secs, 20f..120f, "${secs.roundToInt()} s", steps = 19) {
                secs = it
                vm.setWatchSeconds(it.roundToInt())
            }

            Section("Game facts")
            var wiki by remember { mutableStateOf(vm.prefs.wikiEnabled) }
            SwitchRow("Look things up on the GTA Wiki", wiki) {
                wiki = it
                vm.setWiki(it)
            }

            Section("Free allowance")
            Text("AI calls today: ${vm.callsToday}. Google's free daily allowance resets at ${vm.resetTime()} your time. " +
                "Limits are set by Google and can change; the app slows itself down to stay inside them.",
                color = Palette.TextLo, fontSize = 13.sp)

            Section("Privacy")
            Text("Your key is kept only on this phone. What you say, type and show the camera goes to Google's Gemini API to get an answer; " +
                "on the free tier Google may use it to improve its products, so keep it to game talk. Hands-free listening for " +
                "\"hey partner\" happens on the phone and sends nothing.",
                color = Palette.TextLo, fontSize = 13.sp)

            Section("Conversation")
            OutlinedButton(onClick = { confirmClear = true }) { Text("Clear the conversation", color = Palette.Pink) }

            Section("About")
            Text("Ride or Die ${BuildConfig.VERSION_NAME}. A fan-made companion app, not affiliated with or endorsed by Rockstar Games " +
                "or Take-Two Interactive. Game facts from the GTA Wiki (Fandom), CC BY-SA. Hands-free listening by Vosk (Apache 2.0).",
                color = Palette.TextLo, fontSize = 13.sp)
            Spacer(Modifier.height(40.dp))
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("Clear the conversation?") },
            text = { Text("${vm.name} forgets what you've talked about. The tracker stays.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearChat()
                    confirmClear = false
                }) { Text("Clear", color = Palette.Pink) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep it") } },
        )
    }
}

/** The key field with a show/hide switch and a check button. */
@Composable
fun KeyEditor(vm: SidekickViewModel, onWorked: () -> Unit = {}) {
    var key by remember { mutableStateOf(vm.prefs.apiKey) }
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(
        key, { key = it.trim().take(200) }, singleLine = true,
        label = { Text("Paste your key here") },
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "AI key" },
        trailingIcon = {
            TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show", color = Palette.TextLo) }
        },
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Button(
            onClick = { vm.testKey(key) { ok -> if (ok) onWorked() } }, enabled = !vm.keyTesting && key.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal, contentColor = Palette.Night),
        ) { Text("Check & save key") }
        Spacer(Modifier.width(12.dp))
        if (vm.keyTesting) CircularProgressIndicator(Modifier.width(22.dp).height(22.dp), color = Palette.Teal, strokeWidth = 2.dp)
    }
    if (vm.keyStatus.isNotBlank()) {
        Text(vm.keyStatus, color = when (vm.keyOk) {
            true -> Palette.Teal
            false -> Palette.Danger
            null -> Palette.TextLo
        }, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun Choice(title: String, sub: String, selected: Boolean, pick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Palette.Panel2 else Palette.Panel)
            .border(1.dp, if (selected) Palette.Teal else Palette.Line, RoundedCornerShape(12.dp))
            .clickable(onClick = pick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = pick, colors = RadioButtonDefaults.colors(selectedColor = Palette.Teal, unselectedColor = Palette.TextLo))
        Column(Modifier.padding(start = 6.dp)) {
            Text(title, color = Palette.TextHi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (sub.isNotBlank()) Text(sub, color = Palette.TextLo, fontSize = 13.sp)
        }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, set: (Boolean) -> Unit) {
    var state by remember(on) { mutableStateOf(on) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.TextHi, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Switch(checked = state, onCheckedChange = {
            state = it
            set(it)
        }, colors = SwitchDefaults.colors(checkedThumbColor = Palette.Night, checkedTrackColor = Palette.Teal))
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, steps: Int = 0, set: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.TextHi, fontSize = 15.sp, modifier = Modifier.width(90.dp))
        Slider(value, set, valueRange = range, steps = steps, modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Palette.Teal, activeTrackColor = Palette.Teal))
        Text(shown, color = Palette.TextLo, fontSize = 13.sp, modifier = Modifier.width(56.dp).padding(start = 8.dp))
    }
}

@Composable
private fun VoicePicker(vm: SidekickViewModel) {
    var open by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(vm.prefs.voiceName) }
    val label = vm.voices.firstOrNull { it.first == chosen }?.second ?: "Phone's default voice"
    Box {
        OutlinedButton(onClick = {
            vm.refreshVoices()
            open = true
        }, modifier = Modifier.fillMaxWidth()) {
            Text("Voice: $label", maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Phone's default voice") }, onClick = {
                chosen = ""
                vm.setVoice("")
                open = false
            })
            if (vm.voices.isEmpty()) {
                DropdownMenuItem(text = { Text("No other voices installed") }, onClick = { open = false }, enabled = false)
            }
            vm.voices.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = {
                    chosen = id
                    vm.setVoice(id)
                    open = false
                    vm.testVoice()
                })
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}
