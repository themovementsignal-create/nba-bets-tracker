package com.muir.bear.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.BuildConfig
import com.muir.bear.data.Settings

@Composable
fun MoreScreen(nav: Nav) {
    PageList {
        item { TabTitle("More") }
        item { MenuGroup("Training", listOf("This block" to Screen.Block, "Insights" to Screen.Insights, "Weekly summary" to Screen.Weekly, "Training report" to Screen.Report, "Exercise library" to Screen.Exercises, "Plate calculator & bars" to Screen.PlateCalc, "Gyms & travel mode" to Screen.Venues, "Jump height test" to Screen.JumpTest), nav) }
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
        item { FinePrint("Build ${BuildConfig.VERSION_CODE} · v${BuildConfig.VERSION_NAME}") }
    }
}

@Composable
private fun MenuGroup(title: String, items: List<Pair<String, Screen>>, nav: Nav) {
    SectionCard(title) {
        items.forEach { (label, screen) ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { nav.go(screen) }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f))
                Chevron()
            }
        }
    }
}
