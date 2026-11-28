@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType

@Composable
internal fun FinishDialog(unfinished: Int, onDismiss: () -> Unit, onFinish: (Int?, String) -> Unit) {
    var rpe by remember { mutableStateOf<Int?>(null) }
    var notes by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finish workout") },
        text = {
            Column {
                if (unfinished > 0) {
                    Text("$unfinished unticked set(s) will be removed.", color = MaterialTheme.colorScheme.error)
                    Gap(8)
                }
                Text("Session RPE (how hard was it overall?)")
                Gap(4)
                RatingRow(rpe, { rpe = it }, 1..5)
                Gap(4)
                RatingRow(rpe, { rpe = it }, 6..10)
                Gap(8)
                TextInput(notes, { notes = it }, "Notes (optional)", singleLine = false)
            }
        },
        confirmButton = { TextButton(onClick = { onFinish(rpe, notes) }) { Text("Finish") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep going") } },
    )
}

/** Swap dialog: alternatives first, then everything else. */
@Composable
internal fun SwapDialog(exerciseId: Long, onDismiss: () -> Unit, onPick: (Exercise) -> Unit) {
    var alts by remember { mutableStateOf<List<Exercise>>(emptyList()) }
    LaunchedEffect(exerciseId) { alts = Graph.dao.alternatives(exerciseId) }
    ExercisePickerDialog(title = "Swap for…", onDismiss = onDismiss, onPick = onPick, pinned = alts)
}

/** Searchable list of exercises. [pinned] are shown first under "Suggested". */
@Composable
fun ExercisePickerDialog(
    title: String,
    onDismiss: () -> Unit,
    onPick: (Exercise) -> Unit,
    pinned: List<Exercise> = emptyList(),
) {
    val all by Graph.dao.exercises().collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    val filtered = all.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TextInput(query, { query = it }, "Search")
                Gap(8)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    if (pinned.isNotEmpty() && query.isBlank()) {
                        item { Text("Suggested", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                        items(pinned, key = { "p" + it.id }) { e -> PickRow(e, onPick) }
                        item { HorizontalDivider(Modifier.padding(vertical = 6.dp)) }
                    }
                    items(filtered, key = { it.id }) { e -> PickRow(e, onPick) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PickRow(e: Exercise, onPick: (Exercise) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onPick(e) }.padding(vertical = 10.dp)) {
        Text(e.name, style = MaterialTheme.typography.bodyLarge)
        Muted(ExerciseType.label(e.type))
    }
}
