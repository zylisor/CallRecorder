package com.sakib.callrecorder

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
fun ContactListScreen(kind: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var tick by remember { mutableIntStateOf(0) }
    val items = remember(tick) { prefs.getList(kind) }
    var showAdd by remember { mutableStateOf(false) }
    val title = if (kind == "selected") "Selected contacts" else "Ignored contacts"

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri: Uri? ->
        if (uri != null) {
            val n = Contacts.addFromUri(ctx, prefs, kind, uri)
            Toast.makeText(ctx, if (n > 0) "Added " + n + " number(s)" else "No number found", Toast.LENGTH_SHORT).show()
            tick++
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = title, onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("LIST_" + kind))
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (Perm.has(ctx, Manifest.permission.READ_CONTACTS)) {
                        pick.launch(null)
                    } else {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                    }
                }) { Text("Add from contacts") }
                OutlinedButton(onClick = { showAdd = true }) { Text("Add a number") }
            }
            Spacer(Modifier.height(12.dp))
            if (items.isEmpty()) {
                Text("The list is empty.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SettingsCard {
                items.forEachIndexed { index, item ->
                    if (index > 0) RowDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (item.second.isEmpty()) item.first else item.second,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (item.second.isNotEmpty()) {
                                Text(item.first, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        TextButton(onClick = {
                            prefs.removeFromList(kind, item.first)
                            tick++
                        }) { Text("Remove") }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add a number") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text("Name (optional)") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = number, onValueChange = { number = it }, singleLine = true,
                        label = { Text("Phone number") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (number.isNotBlank()) {
                        prefs.addToList(kind, number.trim(), name.trim())
                        tick++
                    }
                    showAdd = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun HelpScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "How to use", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("HELP"))
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            val c = MaterialTheme.colorScheme.onBackground
            Text("1. Finish the Setup guide once (Settings > Setup guide).", color = c)
            Spacer(Modifier.height(8.dp))
            Text("2. The small dot under your profile picture stays green while the app is ready. " +
                "Tap it while it is red to finish the set up. After a phone restart, open this app once.",
                color = c)
            Spacer(Modifier.height(8.dp))
            Text("3. Make or take a call. A notification shows 'Recording: name' while it records.", color = c)
            Spacer(Modifier.height(8.dp))
            Text("4. Tap a recording to play, share, rename or delete it. Tap the star to keep it as a favourite.", color = c)
            Spacer(Modifier.height(8.dp))
            Text("5. If the other person is silent or very quiet, turn on speakerphone " +
                "(Settings > Advanced > Speakerphone automatically) and check Diagnostics.", color = c)
            Spacer(Modifier.height(16.dp))
            Text("Android 10 and newer do not let normal apps record the other side of a call directly. " +
                "Results depend on your phone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
