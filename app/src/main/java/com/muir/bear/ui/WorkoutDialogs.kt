@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.domain.ExerciseGuess
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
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
    // Non-null while the quick "new exercise" form is open (holds the name to start from).
    var creating by remember { mutableStateOf<String?>(null) }
    creating?.let { start ->
        CreateExerciseDialog(start, onDismiss = { creating = null }, onCreated = { e -> creating = null; onPick(e) })
        return
    }
    val q = query.trim()
    val filtered = all.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
    val exact = q.isNotEmpty() && all.any { it.name.equals(q, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                TextInput(query, { query = it }, "Search")
                Gap(8)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    // Not in the library? Make it here, without leaving the workout.
                    if (!exact) item(key = "create") {
                        Row(
                            Modifier.fillMaxWidth().clickable { creating = q }.padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("＋", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                            HGap(12)
                            Column {
                                Text(if (q.isEmpty()) "New exercise" else "Create \u201c$q\u201d", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                                Muted(if (q.isEmpty()) "Not in your library yet" else "Adds it to your library and here")
                            }
                        }
                    }
                    if (pinned.isNotEmpty() && q.isEmpty()) {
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

/**
 * The quick way to add an exercise that isn't in the library: name, type and rest. The type and
 * rest are guessed from the name; muscles, equipment and alternatives can be set later in the
 * exercise library.
 */
@Composable
private fun CreateExerciseDialog(startName: String, onDismiss: () -> Unit, onCreated: (Exercise) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(startName) }
    var typeTouched by remember { mutableStateOf(false) }
    var type by remember { mutableStateOf(ExerciseGuess.type(startName)) }
    var restTouched by remember { mutableStateOf(false) }
    var rest by remember { mutableStateOf(ExerciseGuess.rest(type)) }
    var saving by remember { mutableStateOf(false) }
    // Until you choose, the type and rest follow what you type.
    LaunchedEffect(name) {
        if (!typeTouched) type = ExerciseGuess.type(name)
        if (!restTouched) rest = ExerciseGuess.rest(type)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New exercise") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextInput(name, { name = it }, "Name")
                Gap(12)
                Text("Type", style = MaterialTheme.typography.labelLarge)
                ExerciseType.all.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { type = t; typeTouched = true }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = type == t, onClick = { type = t; typeTouched = true })
                        Text(ExerciseType.label(t))
                    }
                }
                Gap(8)
                Text("Rest between sets", style = MaterialTheme.typography.labelLarge)
                Gap(4)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 30, 45, 60, 90, 120, 180).forEach { s ->
                        FilterChip(
                            selected = rest == s,
                            onClick = { rest = s; restTouched = true },
                            label = { Text(if (s == 0) "None" else fmtClock(s.toLong())) },
                        )
                    }
                }
                Gap(8)
                Muted("Muscles and equipment can be added later in the exercise library.")
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !saving, onClick = {
                saving = true
                scope.launch {
                    val e = Actions.quickExercise(name, type, rest)
                    onCreated(e)
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Back") } },
    )
}

@Composable
private fun PickRow(e: Exercise, onPick: (Exercise) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable { onPick(e) }.padding(vertical = 10.dp)) {
        Text(e.name, style = MaterialTheme.typography.bodyLarge)
        Muted(ExerciseType.label(e.type))
    }
}
