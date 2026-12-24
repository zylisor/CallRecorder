package com.sakib.callrecorder

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The profile that replaced the settings button on the home screen: your photo and name on top,
 * and the Settings screen (unchanged) one tap below.
 */
@Composable
fun ProfileScreen(nav: (Screen) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val tick = AppState.profileTick
    val name = remember(tick) { Profile.name(ctx) }
    val photo = remember(tick) { Profile.photo(ctx) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            // Decoding and shrinking a phone photo takes a moment, so it runs off the main thread.
            scope.launch {
                val ok = withContext(Dispatchers.IO) { Profile.save(ctx, uri) }
                AppState.profileTick++
                Toast.makeText(
                    ctx,
                    if (ok) "Photo saved" else "This picture could not be read. Try another one.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        GradientHeader(title = "My Profile", onBack = onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScreenScroll("PROFILE"))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(22.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ProfileAvatar(
                    photo = photo,
                    size = 112.dp,
                    onClick = { pickPhoto.launch("image/*") },
                    badge = true
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (name.isEmpty()) "Add your name" else name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Tap the photo to change it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                    draft = name
                    editing = true
                }) {
                    Text(if (name.isEmpty()) "Set up profile" else "Edit profile")
                }
            }

            SectionTitle("Profile")
            SettingsCard {
                LinkRow("Change profile photo",
                    if (photo == null) "Pick a picture from this phone" else "Pick a different picture") {
                    pickPhoto.launch("image/*")
                }
                if (photo != null) {
                    RowDivider()
                    LinkRow("Remove photo", "Go back to the default picture") {
                        Profile.clear(ctx)
                        Toast.makeText(ctx, "Photo removed", Toast.LENGTH_SHORT).show()
                    }
                }
                RowDivider()
                LinkRow("Name", if (name.isEmpty()) "Not set" else name) {
                    draft = name
                    editing = true
                }
            }

            SectionTitle("Settings")
            SettingsCard {
                LinkRow("Open settings",
                    "Recording, who to record, folder, appearance, app lock, both voices, advanced") {
                    nav(Screen.SETTINGS)
                }
            }

            Spacer(Modifier.height(26.dp))
            Text(
                "CallRecorder " + AppInfo.version(ctx),
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Your name") },
            text = {
                Column {
                    Text(
                        "Shown on this screen only. It is not sent anywhere.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { v -> draft = v.take(40) },
                        singleLine = true,
                        label = { Text("Name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    Profile.setName(ctx, draft)
                    editing = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Round avatar. Shows the stored photo, or a person outline when there is none. Used on this
 * screen (112 dp, with the camera badge) and in the home screen header (34 dp).
 */
@Composable
fun ProfileAvatar(
    photo: ImageBitmap?,
    size: Dp,
    onClick: () -> Unit,
    badge: Boolean = false,
    borderColor: Color? = null
) {
    val shape = CircleShape
    Box(modifier = Modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(MaterialTheme.colorScheme.primaryContainer)
                .then(if (borderColor != null) Modifier.border(size * 0.045f, borderColor, shape) else Modifier)
                .clickable { onClick() },
            contentAlignment = Alignment.Center
        ) {
            if (photo != null) {
                Image(
                    bitmap = photo,
                    contentDescription = "Profile photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AppIcon(Ico.PERSON, MaterialTheme.colorScheme.onPrimaryContainer, size * 0.52f)
            }
        }
        if (badge) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(size * 0.3f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(Ico.CAMERA, Color.White, size * 0.17f)
            }
        }
    }
}
