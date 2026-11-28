package com.muir.bear.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.BuildConfig
import com.muir.bear.data.Settings

@Composable
fun AboutScreen(nav: Nav) {
    LogScaffold("About", nav) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BearWordmark(fontSize = 44.sp)
                Gap(4)
                BearMotto(fontSize = 15.sp)
            }
        }
        item { Muted("Build ${BuildConfig.VERSION_CODE} · v${BuildConfig.VERSION_NAME}") }
        item { Muted("Everything you log stays on this phone. Keep a backup from Backup, export & import.") }
        item { Muted("Snore detection uses Google's YAMNet sound model, Apache License 2.0.") }
        item { Muted("Typefaces: Archivo, Archivo Black and Cormorant Garamond, SIL Open Font License 1.1.") }
        item { Muted("Muscles-worked data from free-exercise-db (public domain).") }
    }
}

// ---------- Settings / targets ----------
