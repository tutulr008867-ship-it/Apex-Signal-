package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.FirebaseConfigImporter
import com.example.ai.FirebaseConfigStatus
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldBull
import com.example.ui.theme.GoldTarget
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.RoseBear
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun FirebaseJsonDialog(
    currentStatus: FirebaseConfigStatus,
    launchIntent: Intent?,
    onStatusChanged: (FirebaseConfigStatus) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var jsonText by remember { mutableStateOf("") }
    var feedbackError by remember { mutableStateOf<String?>(null) }
    var feedbackWarning by remember { mutableStateOf<String?>(null) }
    var feedbackSuccess by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            FirebaseConfigImporter.readJsonFromUri(context, uri)
                .onSuccess { content ->
                    jsonText = content
                    feedbackError = null
                    feedbackWarning = null
                    feedbackSuccess = "File loaded. Tap Save & Initialize to connect."
                }
                .onFailure { err ->
                    feedbackError = err.localizedMessage ?: "Failed to read file."
                    feedbackSuccess = null
                }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(
                text = "Import google-services.json",
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Status banner
                val isReady = currentStatus.isInitialized
                val statusColor = if (isReady) EmeraldBull else GoldTarget
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(statusColor.copy(alpha = 0.12f))
                        .border(1.dp, statusColor.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isReady) {
                            "Connected: ${currentStatus.projectId ?: "Firebase"}" +
                                if (currentStatus.isImportedFromUser) " (Imported)" else " (Built-in)"
                        } else {
                            "Not configured — pick or paste your google-services.json file."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusColor
                    )
                }

                // File Picker & Paste quick actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_json_file_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick File", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            val clip = clipboard.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                jsonText = clip
                                feedbackError = null
                                feedbackSuccess = "Pasted from clipboard."
                            } else {
                                feedbackError = "Clipboard is empty."
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("paste_json_clipboard_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = EmeraldBull, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Paste", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Multi-line JSON editor
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        feedbackError = null
                        feedbackWarning = null
                    },
                    label = { Text("Paste google-services.json content") },
                    placeholder = { Text("{ \"project_info\": { ... } }") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp
                    ),
                    maxLines = 7,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ObsidianSurfaceHigh)
                        .testTag("firebase_json_input")
                )

                Text(
                    text = "Stored privately on this device only. Expected package: ${context.packageName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )

                feedbackError?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = RoseBear)
                }
                feedbackWarning?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = GoldTarget)
                }
                feedbackSuccess?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = EmeraldBull)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val intent = launchIntent ?: (context as? Activity)?.intent
                    FirebaseConfigImporter.importAndInitialize(context, jsonText, intent)
                        .onSuccess { status ->
                            onStatusChanged(status)
                            feedbackError = null
                            if (!status.packageMatched) {
                                feedbackWarning = "Connected (${status.projectId}), but JSON package_name didn't match ${context.packageName}."
                                feedbackSuccess = null
                            } else {
                                feedbackSuccess = "Connected to ${status.projectId}! AI analysis is ready."
                                onDismiss()
                            }
                        }
                        .onFailure { err ->
                            feedbackError = err.localizedMessage ?: "Invalid google-services.json."
                            feedbackSuccess = null
                        }
                },
                enabled = jsonText.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldBull,
                    contentColor = ObsidianVoid
                ),
                modifier = Modifier.testTag("save_firebase_json_button")
            ) {
                Text("Save & Connect")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (currentStatus.isImportedFromUser) {
                    TextButton(
                        onClick = {
                            val updated = FirebaseConfigImporter.clearImportedConfig(context)
                            onStatusChanged(updated)
                            jsonText = ""
                            feedbackSuccess = "Saved JSON removed."
                            feedbackError = null
                        },
                        modifier = Modifier.testTag("remove_firebase_json_button")
                    ) {
                        Text("Remove", color = RoseBear)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Close", color = TextSecondary)
                }
            }
        }
    )
}
