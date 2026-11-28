@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.domain.Calc
import java.time.LocalDate

@Composable
fun LogScaffold(title: String, nav: Nav, content: LazyListScope.() -> Unit) {
    Scaffold(topBar = { AppTopBar(title, onBack = { nav.back() }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** − value + stepper with big buttons. */
@Composable
fun Stepper(label: String, value: Int, onChange: (Int) -> Unit, step: Int = 1, range: IntRange = 0..999, suffix: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        SmallSquareButton("−") { onChange((value - step).coerceIn(range)) }
        Text("$value$suffix", Modifier.width(84.dp), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        SmallSquareButton("+") { onChange((value + step).coerceIn(range)) }
    }
}

internal fun weekStartMillis(): Long =
    Calc.mondayOf(LocalDate.now()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

// ---------- Sauna ----------

@Composable
fun DeletableRow(title: String, subtitle: String, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Muted(subtitle)
            }
            TextButton(onClick = { confirm = true }) { Text("✕", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirm) ConfirmDialog("Delete entry?", title, onConfirm = onDelete, onDismiss = { confirm = false })
}

// ---------- NEAT / treadmill ----------
