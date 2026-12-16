package com.rideordie.sidekick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rideordie.sidekick.Mood
import com.rideordie.sidekick.SidekickViewModel
import com.rideordie.sidekick.core.Persona

/** What onboarding needs from the activity. */
class Permits(
    val mic: Boolean,
    val camera: Boolean,
    val askMic: () -> Unit,
    val askCamera: () -> Unit,
)

/** First run: what this is, the free key, permissions, and who the sidekick is. */
@Composable
fun Onboarding(vm: SidekickViewModel, permits: Permits) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val uri = LocalUriHandler.current
    Column(
        Modifier.fillMaxSize().background(Palette.Night).verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Step ${step + 1} of 4", color = Palette.TextLo, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        when (step) {
            0 -> {
                Orb(Mood.IDLE, 0f, Modifier.size(150.dp))
                Title("Meet your sidekick")
                Body("Ride or Die sits next to you while you play GTA VI on your PS5. Talk to it hands-free and it talks back.")
                Bullet("Plans heists, hypes you up and roasts your driving.")
                Bullet("Keeps track of your cash, goals, missions and notes, and reminds you of things.")
                Bullet("Looks up game facts on the GTA Wiki.")
                Bullet("Points the phone's camera at your TV to see what's going on.")
                Body("It's free. It can't control your PS5; it's the voice beside you.")
            }
            1 -> {
                Title("Get your free AI key")
                Body("The sidekick's brain is Google's free Gemini API. You need a free key once (no card needed):")
                Bullet("1. Tap the button below to open Google AI Studio.")
                Bullet("2. Sign in with your Google account and accept the terms.")
                Bullet("3. Tap \"Create API key\" and copy the key (it starts with \"AIza\").")
                Bullet("4. Come back here, paste it and tap \"Check & save key\".")
                Button(
                    onClick = { runCatching { uri.openUri(KEY_PAGE) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Pink),
                    modifier = Modifier.padding(vertical = 10.dp),
                ) { Text("Get a free key") }
                KeyEditor(vm)
                Spacer(Modifier.height(8.dp))
                Text("On Google's free tier, what you send may be used to improve Google's products, so keep it to game talk.",
                    color = Palette.TextLo, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            2 -> {
                Title("Microphone and camera")
                Body("The microphone is how you talk to your sidekick. The camera is optional: it lets it look at your TV when you ask.")
                PermitRow("Microphone", permits.mic, permits.askMic)
                PermitRow("Camera (optional)", permits.camera, permits.askCamera)
            }
            else -> {
                Title("Who's riding with you?")
                Persona.entries.forEach { p -> Choice(p.title, p.blurb, vm.persona == p) { vm.choosePersona(p) } }
                var name by remember(vm.persona) { mutableStateOf(vm.name) }
                OutlinedTextField(name, {
                    name = it.take(24)
                    if (name.isNotBlank()) vm.chooseName(name)
                }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) TextButton(onClick = { step-- }) { Text("Back", color = Palette.TextLo) } else Spacer(Modifier.width(1.dp))
            when (step) {
                1 -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!vm.hasKey) TextButton(onClick = { step = 2 }) { Text("Later", color = Palette.TextLo) }
                    Button(onClick = { step = 2 }, enabled = vm.hasKey,
                        colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal, contentColor = Palette.Night)) { Text("Next") }
                }
                3 -> Button(onClick = { vm.finishOnboarding() },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Pink)) { Text("Let's ride") }
                else -> Button(onClick = { step++ },
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Teal, contentColor = Palette.Night)) { Text("Next") }
            }
        }
    }
}

@Composable
private fun Title(t: String) {
    Text(t, color = Palette.TextHi, fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.padding(vertical = 12.dp))
}

@Composable
private fun Body(t: String) {
    Text(t, color = Palette.TextHi, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
private fun Bullet(t: String) {
    Text(t, color = Palette.TextLo, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
}

@Composable
private fun PermitRow(label: String, granted: Boolean, ask: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.TextHi, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (granted) Text("Allowed", color = Palette.Teal, fontSize = 15.sp)
        else OutlinedButton(onClick = ask) { Text("Allow") }
    }
}
