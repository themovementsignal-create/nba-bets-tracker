package com.muir.bear.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.muir.bear.BuildConfig
import com.muir.bear.ErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ErrorLogScreen(nav: Nav) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { text = withContext(Dispatchers.IO) { ErrorLog.read() } }
    Scaffold(topBar = {
        AppTopBar("Error log", onBack = { nav.back() }) {
            TextButton(onClick = { copy(context, text) }) { Text("Copy") }
            TextButton(onClick = { ErrorLog.clear(); text = "" }) { Text("Clear") }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(12.dp).verticalScroll(rememberScrollState())) {
            Muted("Build ${BuildConfig.VERSION_CODE}. Recent crashes and errors, newest at the bottom. Copy and paste this to Claude when something breaks.")
            Gap(8)
            if (text.isBlank()) Text("No errors logged. 🎉")
            else SelectionContainer {
                Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
            Gap(16)
            OutlinedButton(onClick = { copy(context, text) }, modifier = Modifier.fillMaxWidth()) { Text("Copy all") }
        }
    }
}

fun copy(context: Context, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    cm.setPrimaryClip(ClipData.newPlainText("Bear error log", "Build ${BuildConfig.VERSION_CODE}\n$text"))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}
