package com.streamflow.app.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.streamflow.app.core.backup.BackupCodec
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupFileActions(
    val onExport: () -> Unit,
    val onImport: () -> Unit,
)

/**
 * SAF-backed JSON export/import helpers shared by TV and mobile Settings.
 * The exported file never contains API keys, Debrid tokens, or plugin credentials.
 */
@Composable
fun rememberBackupFileActions(
    onExportBackup: suspend () -> Result<String>,
    onImportBackup: (String) -> Unit,
    onStatusMessage: (String) -> Unit,
): BackupFileActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExportJson by remember { mutableStateOf<String?>(null) }

    val createLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val json = pendingExportJson
        pendingExportJson = null
        if (uri == null || json == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: error("Could not open destination file")
                    stream.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
            }
            result.onSuccess { onStatusMessage("Backup exported") }
                .onFailure { onStatusMessage("Export failed: ${it.message ?: "Unknown error"}") }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val input = context.contentResolver.openInputStream(uri)
                        ?: error("Could not open backup file")
                    input.use { stream ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        while (out.size() <= BackupCodec.MAX_BACKUP_BYTES) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                        if (out.size() > BackupCodec.MAX_BACKUP_BYTES) {
                            error("Backup file is too large")
                        }
                        out.toByteArray().toString(Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (text == null) {
                onStatusMessage("Could not read backup file")
            } else {
                onImportBackup(text)
            }
        }
    }

    return remember(createLauncher, openLauncher, onExportBackup, onImportBackup, onStatusMessage) {
        BackupFileActions(
            onExport = {
                scope.launch {
                    onExportBackup()
                        .onSuccess { json ->
                            pendingExportJson = json
                            val fileName = "streamflow-backup-${System.currentTimeMillis()}.json"
                            runCatching { createLauncher.launch(fileName) }
                                .onFailure {
                                    pendingExportJson = null
                                    onStatusMessage("No file picker available on this device")
                                }
                        }
                        .onFailure {
                            onStatusMessage("Export failed: ${it.message ?: "Unknown error"}")
                        }
                }
            },
            onImport = {
                runCatching { openLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    .onFailure { onStatusMessage("No file picker available on this device") }
            },
        )
    }
}
