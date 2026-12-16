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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.rideordie.sidekick.SidekickViewModel
import com.rideordie.sidekick.core.Tracker

@Composable
fun TrackerScreen(vm: SidekickViewModel, back: () -> Unit) {
    val t = vm.trackerView
    var editCash by remember { mutableStateOf(false) }
    var confirmNew by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Palette.Night)) {
        TopRow("Session tracker", back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Text("Tell ${vm.name} things like \"I just made 20 grand\", \"add a goal to buy a boat\" or \"remind me in 10 minutes to check the stash\", or change things here.",
                color = Palette.TextLo, fontSize = 13.sp)
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cash", color = Palette.TextLo, fontSize = 13.sp)
                        Text(t.money?.let { Tracker.dollars(it) } ?: "Not set", color = Palette.Sun, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = { editCash = true }) { Icon(Icons.Filled.Edit, contentDescription = "Change cash", tint = Palette.TextHi) }
                }
            }
            Section("Goals")
            AddRow("Add a goal") { vm.addGoal(it) }
            if (t.goals.isEmpty()) Empty("No goals yet.")
            t.goals.forEachIndexed { i, g ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = g.done, onCheckedChange = { vm.toggleGoal(i) },
                        colors = CheckboxDefaults.colors(checkedColor = Palette.Teal, uncheckedColor = Palette.TextLo, checkmarkColor = Palette.Night))
                    Text(g.text, color = if (g.done) Palette.TextLo else Palette.TextHi, fontSize = 15.sp,
                        textDecoration = if (g.done) TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
                    IconButton(onClick = { vm.removeGoal(i) }) { Icon(Icons.Filled.Delete, contentDescription = "Remove goal", tint = Palette.TextLo) }
                }
            }
            Section("Missions done")
            if (t.missions.isEmpty()) Empty("None yet this session.")
            t.missions.forEachIndexed { i, m -> ItemRow(m, "Remove mission") { vm.removeMission(i) } }
            Section("Notes")
            AddRow("Add a note") { vm.addNote(it) }
            if (t.notes.isEmpty()) Empty("No notes yet.")
            t.notes.forEachIndexed { i, n -> ItemRow(n, "Remove note") { vm.removeNote(i) } }
            Section("Reminders")
            if (t.reminders.isEmpty()) Empty("No reminders.")
            val now = System.currentTimeMillis()
            t.reminders.forEachIndexed { i, r ->
                val mins = (r.dueAt - now) / 60_000L
                val due = if (mins < 1) "in under a minute" else if (mins == 1L) "in 1 minute" else "in $mins minutes"
                ItemRow("${r.text}  ($due)", "Remove reminder") { vm.removeReminder(i) }
            }
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = { confirmNew = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Start a new session (clears all of this)", color = Palette.Pink)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
    if (editCash) {
        var value by remember { mutableStateOf(t.money?.toString() ?: "") }
        AlertDialog(
            onDismissRequest = { editCash = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("Cash") },
            text = {
                OutlinedTextField(value, { v -> value = v.filter { it.isDigit() || it == '-' }.take(13) }, singleLine = true,
                    label = { Text("Dollars") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.setMoney(value.toLongOrNull())
                    editCash = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editCash = false }) { Text("Cancel") } },
        )
    }
    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text("Start a new session?") },
            text = { Text("This clears cash, goals, missions, notes and reminders. The conversation stays.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.newSession()
                    confirmNew = false
                }) { Text("Clear it", color = Palette.Pink) }
            },
            dismissButton = { TextButton(onClick = { confirmNew = false }) { Text("Keep it") } },
        )
    }
}

@Composable
fun TopRow(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Palette.TextHi) }
        Text(title, color = Palette.TextHi, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Panel).padding(14.dp),
    ) { content() }
}

@Composable
fun Section(title: String) {
    Text(title, color = Palette.Teal, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
}

@Composable
private fun Empty(text: String) {
    Text(text, color = Palette.TextLo, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun ItemRow(text: String, removeLabel: String, remove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("•", color = Palette.Pink, fontSize = 18.sp)
        Spacer(Modifier.width(10.dp))
        Text(text, color = Palette.TextHi, fontSize = 15.sp, modifier = Modifier.weight(1f))
        IconButton(onClick = remove) { Icon(Icons.Filled.Delete, contentDescription = removeLabel, tint = Palette.TextLo) }
    }
}

@Composable
private fun AddRow(hint: String, add: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(text, { text = it.take(140) }, singleLine = true, placeholder = { Text(hint) }, modifier = Modifier.weight(1f))
        IconButton(onClick = {
            add(text)
            text = ""
        }, enabled = text.isNotBlank()) { Icon(Icons.Filled.Add, contentDescription = hint, tint = Palette.Teal) }
    }
}
