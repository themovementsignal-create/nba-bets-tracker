package com.muir.bear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.muir.bear.ErrorLog
import com.muir.bear.data.Settings
import com.muir.bear.domain.Backups
import com.muir.bear.io.DataIO
import com.muir.bear.sleep.SleepTracker
import com.muir.bear.sleep.WakeAlarm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun DataScreen(nav: Nav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var autoBackups by remember { mutableStateOf(DataIO.autoBackups(context)) }

    fun run(label: String, block: suspend () -> String) {
        busy = true
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                ErrorLog.log("DATA", "$label failed", e)
                "$label failed: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = false
            autoBackups = DataIO.autoBackups(context)
        }
    }

    val importStrong = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) run("Strong import") {
            val r = DataIO.importStrong(DataIO.readUri(context, uri))
            buildString {
                append("Imported ${r.workouts} workouts (${r.sets} sets).")
                if (r.duplicates > 0) append("\nSkipped ${r.duplicates} already imported.")
                if (r.newExercises.isNotEmpty()) append("\nNew exercises: ${r.newExercises.joinToString()}")
                if (r.skippedRows > 0) append("\nSkipped ${r.skippedRows} unreadable/rest-timer rows.")
                if (r.problems.isNotEmpty()) append("\n" + r.problems.take(5).joinToString("\n"))
            }
        }
    }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) run("Backup") {
            DataIO.writeToUri(context, uri, DataIO.backupJson())
            "Backup saved."
        }
    }
    val pickRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            pendingRestore = try { withContext(Dispatchers.IO) { DataIO.readUri(context, uri) } } catch (e: Exception) { message = "Couldn't read file"; null }
        }
    }

    LogScaffold("Backup, export & import", nav) {
        item {
            SectionCard("Export / share") {
                Muted("Creates a full JSON backup plus a workouts CSV and opens the share sheet (Drive, email, Files…).")
                Gap(8)
                BigButton("Share backup + CSV", enabled = !busy, onClick = {
                    scope.launch {
                        try {
                            val intent = withContext(Dispatchers.IO) { DataIO.shareExport(context) }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            ErrorLog.log("DATA", "Share failed", e); message = "Share failed: ${e.message}"
                        }
                    }
                })
                Gap(8)
                BigButton("Save backup file…", secondary = true, enabled = !busy, onClick = { saveBackup.launch("training-backup-${LocalDate.now()}.json") })
            }
        }
        item {
            SectionCard("Import from Strong") {
                Muted("In Strong: Settings → Export data. Then pick the CSV here. Re-importing the same file skips workouts already imported.")
                Gap(8)
                BigButton("Choose Strong CSV…", enabled = !busy, onClick = { importStrong.launch(arrayOf("text/*", "application/*", "*/*")) })
            }
        }
        item {
            SectionCard("Import training templates", onClick = { nav.go(Screen.ImportTemplates) }) {
                Muted("Add new sessions from a CSV or JSON file (a spreadsheet, or a plan written by an AI chat). Nothing already here is changed.")
            }
        }
        item {
            SectionCard("Restore") {
                Muted("Replaces ALL current data with a backup file. A safety backup of the current data is made first.")
                Gap(8)
                BigButton("Restore from backup file…", secondary = true, enabled = !busy, onClick = { pickRestore.launch(arrayOf("application/json", "text/*", "*/*")) })
                if (autoBackups.isNotEmpty()) {
                    Gap(8)
                    Muted("Daily backups on this phone (also in Android's own backup). Tap one to restore it:")
                    autoBackups.forEach { f ->
                        val what = when {
                            f.name.startsWith(Backups.BEFORE_RESTORE) -> "Undo the last restore: "
                            f.name.startsWith(Backups.BEFORE_TIDY) -> "Before exercises were joined or corrected: "
                            else -> ""
                        }
                        TextButton(enabled = !busy, onClick = {
                            scope.launch {
                                pendingRestore = try { withContext(Dispatchers.IO) { DataIO.readBackup(f) } } catch (e: Exception) {
                                    ErrorLog.log("DATA", "Couldn't read ${f.name}", e); message = "Couldn't read that backup."; null
                                }
                            }
                        }) {
                            Text(what + "${fmtDateTime(f.lastModified())} (${"%.1f".format(f.length() / 1_048_576.0)} MB)")
                        }
                    }
                }
            }
        }
        if (busy) item { CircularProgressIndicator() }
        message?.let { item { SectionCard { SelectionContainer { Text(it) } } } }
    }

    pendingRestore?.let { text ->
        ConfirmDialog("Replace all data?", "Everything currently in the app will be replaced by this backup.", confirm = "Restore", onConfirm = {
            run("Restore") {
                DataIO.backupBeforeRestore(context)
                val r = DataIO.restoreJson(text)
                WakeAlarm.sync(context) // the backup has its own alarm settings
                SleepTracker.remeasureNights()
                "Restored ${r.rows} rows across ${r.tables} tables."
            }
        }, onDismiss = { pendingRestore = null })
    }
}
