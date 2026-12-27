package com.muir.bear

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every page uses the text sizes, spaces and shared pieces set out in `ui/Look.kt`. This reads the screens' code and
 * fails when one goes its own way, so a new page can't drift from the others unnoticed.
 */
class LookTest {
    private data class Line(val file: String, val number: Int, val text: String)

    private val lines = File("src/main/java/com/muir/bear/ui").walk().filter { it.extension == "kt" && it.name != "Theme.kt" }
        .flatMap { f -> f.readLines().mapIndexed { i, l -> Line(f.name, i + 1, l) } }
        .filterNot { it.text.trim().startsWith("*") || it.text.trim().startsWith("/*") || it.text.trim().startsWith("//") || it.text.startsWith("import ") }
        .toList()

    private fun none(why: String, pattern: String, except: (Line) -> Boolean = { false }) {
        val bad = lines.filter { Regex(pattern).containsMatchIn(it.text) && !except(it) }
        assertTrue(bad.joinToString("\n", "$why\n") { "${it.file}:${it.number}  ${it.text.trim().take(120)}" }, bad.isEmpty())
    }

    @Test fun screensAreRead() = assertTrue("only ${lines.size} lines found", lines.size > 5_000)

    @Test fun onlyTheSetTextSizes() {
        none("Use a size from ui/Look.kt:", """typography\.(displayLarge|headlineLarge|headlineMedium|bodyLarge)\b""") { it.file == "RestClock.kt" }
        none("Sizes are set in Theme.kt, not in a screen:", """\d\.sp\b""") { l -> l.file == "BearWordmark.kt" || listOf("BearWordmark(", "BearMotto(", "96.sp", "Monospace").any { it in l.text } }
        none("titleLarge is for a page's title and what you're on now:", """style = MaterialTheme\.typography\.titleLarge""") { it.file in setOf("Look.kt", "HomeScreen.kt", "TrainScreen.kt", "WorkoutCards.kt", "RestClock.kt") }
    }

    @Test fun noBold() = none("Weight is part of the text style:", """FontWeight\.(SemiBold|Bold|ExtraBold|Black)\b""") { it.file == "BearWordmark.kt" }

    @Test fun onePageLayout() {
        // A list inside a dialog has a height of its own.
        none("Pages are a PageList (ui/Look.kt):", """\bLazyColumn\(""") { it.file == "Look.kt" || "heightIn(max" in it.text }
        none("Cards use Space.card inside:", """bentoSurface\(.*\)\.padding\(\d""")
        none("Dialogs use DialogTitle:", """title = \{ Text\(""") { "maxLines" in it.text }
        none("Progress is a GoalBar:", """LinearProgressIndicator\(""")
    }

    @Test fun drawnMarksNotEmoji() = none("No emoji:", "[\\x{1F300}-\\x{1FAFF}\\x{231A}\\x{231B}\\x{23E9}-\\x{23FA}\\x{2600}-\\x{2604}\\x{2614}-\\x{26FF}\\x{2700}-\\x{2712}\\x{2728}\\x{2B50}\\x{FE0F}]")
}
