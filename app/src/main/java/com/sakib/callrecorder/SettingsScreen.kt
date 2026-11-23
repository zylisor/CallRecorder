package com.sakib.callrecorder

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var autoRecord by remember { mutableStateOf(prefs.autoRecord) }
    var strategy by remember { mutableStateOf(prefs.strategy) }
    var speaker by remember { mutableStateOf(prefs.speakerAuto) }
    var days by remember { mutableIntStateOf(prefs.autoDeleteDays) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()) {
            Text("Auto-record calls")
            Switch(checked = autoRecord, onCheckedChange = { autoRecord = it; prefs.autoRecord = it })
        }
        Spacer(Modifier.height(12.dp))

        Text("Recording method", style = MaterialTheme.typography.titleMedium)
        ChoiceRow("Auto (recommended)",
            "Uses Accessibility if it is turned on, otherwise the microphone. Root is tried last, only if found.",
            strategy == Strategy.AUTO) { strategy = Strategy.AUTO; prefs.strategy = Strategy.AUTO }
        ChoiceRow("A: Accessibility-assisted",
            "Needs the Call Recorder accessibility service turned on.",
            strategy == Strategy.ACCESSIBILITY) { strategy = Strategy.ACCESSIBILITY; prefs.strategy = Strategy.ACCESSIBILITY }
        ChoiceRow("B: Microphone only",
            "Best available microphone source. Usually needs speakerphone to hear the other person.",
            strategy == Strategy.MIC) { strategy = Strategy.MIC; prefs.strategy = Strategy.MIC }
        ChoiceRow("C: Root",
            "Only for rooted phones. Experimental and untested.",
            strategy == Strategy.ROOT) { strategy = Strategy.ROOT; prefs.strategy = Strategy.ROOT }

        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Turn on speakerphone automatically")
                Text("Helps the microphone hear the other person. May not work on every phone.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = speaker, onCheckedChange = { speaker = it; prefs.speakerAuto = it })
        }

        Spacer(Modifier.height(12.dp))
        Text("Auto-delete recordings", style = MaterialTheme.typography.titleMedium)
        ChoiceRow("Never", "", days == 0) { days = 0; prefs.autoDeleteDays = 0 }
        ChoiceRow("After 7 days", "", days == 7) { days = 7; prefs.autoDeleteDays = 7 }
        ChoiceRow("After 30 days", "", days == 30) { days = 30; prefs.autoDeleteDays = 30 }
        ChoiceRow("After 90 days", "", days == 90) { days = 90; prefs.autoDeleteDays = 90 }

        Spacer(Modifier.height(16.dp))
        Button(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun ChoiceRow(title: String, desc: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(title)
            if (desc.isNotEmpty()) Text(desc, style = MaterialTheme.typography.bodySmall)
        }
    }
}
