package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.BuildConfig
import com.muir.bear.data.Settings

@Composable
fun MoreScreen(nav: Nav) {
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("More", style = MaterialTheme.typography.headlineMedium) }
        item { MenuGroup("Training", listOf("Insights" to Screen.Insights, "Weekly summary" to Screen.Weekly, "Training report" to Screen.Report, "Exercise library" to Screen.Exercises, "Plate calculator & bars" to Screen.PlateCalc, "Gyms & travel mode" to Screen.Venues, "Jump height test" to Screen.JumpTest), nav) }
        item {
            MenuGroup(
                "Logs",
                listOf(
                    "Morning check-in" to Screen.CheckIn, "Morning HRV" to Screen.Hrv, "Sleep" to Screen.Sleep, "Bodyweight" to Screen.Bodyweight,
                    "Fuel" to Screen.Fuel, "Protein" to Screen.Protein, "Supplements" to Screen.Supplements, "Sauna" to Screen.Sauna,
                    "NEAT · treadmill" to Screen.Neat, "Conditioning" to Screen.Activity,
                    "Niggles" to Screen.Niggle, "Gear" to Screen.Gear,
                ),
                nav,
            )
        }
        item { MenuGroup("App", listOf("Edit Today" to Screen.EditToday, "Targets & settings" to Screen.Settings, "Backup, export & import" to Screen.Data, "Error log" to Screen.Errors, "About" to Screen.About), nav) }
        item { Muted("Build ${BuildConfig.VERSION_CODE} · v${BuildConfig.VERSION_NAME}", Modifier.padding(8.dp)) }
    }
}

@Composable
private fun MenuGroup(title: String, items: List<Pair<String, Screen>>, nav: Nav) {
    SectionCard(title) {
        items.forEach { (label, screen) ->
            TextButton(onClick = { nav.go(screen) }, modifier = Modifier.fillMaxWidth()) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("›")
            }
        }
    }
}

// ---------- Plate calculator ----------
