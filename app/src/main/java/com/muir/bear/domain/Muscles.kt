package com.muir.bear.domain

/**
 * Which muscles an exercise works, using free-exercise-db's 17 muscle names (public domain,
 * github.com/yuhonas/free-exercise-db). Main muscles count as one set, "also works" as half a set,
 * which is the usual convention when counting weekly sets per muscle.
 */
object Muscles {
    val all = listOf(
        "chest", "shoulders", "triceps", "biceps", "forearms", "lats", "middle back", "traps",
        "lower back", "abdominals", "glutes", "quadriceps", "hamstrings", "adductors", "abductors",
        "calves", "neck",
    )

    fun label(m: String): String = when (m) {
        "quadriceps" -> "Quads"
        "abdominals" -> "Abs"
        "middle back" -> "Upper back"
        else -> m.replaceFirstChar { it.uppercase() }
    }

    /** "Quads", "upper back", "lats" as [all] spells it; null when it's none of them. */
    fun named(text: String): String? = text.trim().lowercase().let { t -> all.firstOrNull { it == t || label(it).lowercase() == t } }

    data class Worked(val primary: List<String>, val secondary: List<String> = emptyList())

    // Declared before [seeded], which uses normalize() while initialising.
    private val synonyms = mapOf(
        "db" to "dumbbell", "dumbbells" to "dumbbell", "bb" to "barbell", "kb" to "kettlebell",
        "pullup" to "pull up", "pullups" to "pull up", "chinup" to "chin up", "chinups" to "chin up",
        "pushup" to "push up", "pushups" to "push up", "rdl" to "romanian deadlift", "ohp" to "overhead press",
        "sqaut" to "squat", "skullcrusher" to "skull crusher",
    )
    private val ignored = setOf("the", "with", "on", "a", "of", "and", "to", "medium", "grip")

    /** Hand-checked muscles for the exercises Bear ships with. */
    private val seeded: Map<String, Worked> = mapOf(
        "Trap Bar Deadlift" to Worked(listOf("quadriceps", "glutes", "hamstrings"), listOf("lower back", "traps", "forearms")),
        "Bulgarian Split Squat" to Worked(listOf("quadriceps", "glutes"), listOf("hamstrings", "adductors")),
        "Goblet Squat" to Worked(listOf("quadriceps", "glutes"), listOf("adductors", "abdominals")),
        "Sled Push" to Worked(listOf("quadriceps", "glutes"), listOf("calves", "hamstrings")),
        "Step-Down Isometric" to Worked(listOf("quadriceps"), listOf("glutes")),
        "Stairmaster" to Worked(listOf("quadriceps", "glutes"), listOf("calves", "hamstrings")),
        "Seated Calf Raise" to Worked(listOf("calves")),
        "Dead Hang" to Worked(listOf("forearms"), listOf("lats")),
        "Chin-Up" to Worked(listOf("lats", "biceps"), listOf("middle back", "forearms")),
        "Horizontal Press" to Worked(listOf("chest", "triceps"), listOf("shoulders")),
        "Row" to Worked(listOf("middle back", "lats"), listOf("biceps", "shoulders")),
        "Overhead Press" to Worked(listOf("shoulders", "triceps"), listOf("traps")),
        "Face Pull" to Worked(listOf("shoulders"), listOf("traps", "middle back")),
        "Cable Crossover" to Worked(listOf("chest"), listOf("shoulders")),
        "Romanian Deadlift" to Worked(listOf("hamstrings", "glutes"), listOf("lower back", "forearms")),
        "DB Romanian Deadlift" to Worked(listOf("hamstrings", "glutes"), listOf("lower back", "forearms")),
        "Reverse Lunge" to Worked(listOf("quadriceps", "glutes"), listOf("hamstrings")),
        "DB Walking Lunge" to Worked(listOf("quadriceps", "glutes"), listOf("hamstrings", "calves")),
        "Farmer Carry" to Worked(listOf("forearms", "traps"), listOf("abdominals", "glutes")),
        "Farmer Hold" to Worked(listOf("forearms"), listOf("traps")),
        "Single-Leg Calf Raise" to Worked(listOf("calves")),
        "Lat Pulldown" to Worked(listOf("lats"), listOf("biceps", "middle back")),
        "DB Row" to Worked(listOf("middle back", "lats"), listOf("biceps")),
        "Bench Press" to Worked(listOf("chest", "triceps"), listOf("shoulders")),
        "Push-Up" to Worked(listOf("chest", "triceps"), listOf("shoulders", "abdominals")),
        "Pike Push-Up" to Worked(listOf("shoulders", "triceps"), listOf("chest")),
        "Band Face Pull" to Worked(listOf("shoulders"), listOf("traps", "middle back")),
        "Reverse Fly" to Worked(listOf("shoulders"), listOf("middle back", "traps")),
        "DB Fly" to Worked(listOf("chest"), listOf("shoulders")),
        "Back Squat" to Worked(listOf("quadriceps", "glutes"), listOf("hamstrings", "lower back", "adductors")),
        "Split Squat" to Worked(listOf("quadriceps", "glutes"), listOf("hamstrings", "adductors")),
        "Front Squat" to Worked(listOf("quadriceps"), listOf("glutes", "abdominals")),
        "Deadlift" to Worked(listOf("hamstrings", "glutes", "lower back"), listOf("quadriceps", "traps", "forearms")),
        "Hip Thrust" to Worked(listOf("glutes"), listOf("hamstrings")),
        "Pull-Up" to Worked(listOf("lats"), listOf("biceps", "middle back")),
        "Dip" to Worked(listOf("triceps", "chest"), listOf("shoulders")),
        "Nordic Curl" to Worked(listOf("hamstrings")),
        "Plank" to Worked(listOf("abdominals")),
        "Copenhagen Plank" to Worked(listOf("adductors"), listOf("abdominals")),
        "Sled Pull" to Worked(listOf("hamstrings", "glutes"), listOf("quadriceps", "calves", "forearms")),
        "Box Jump" to Worked(listOf("quadriceps", "glutes"), listOf("calves", "hamstrings")),
        "Kettlebell Swing" to Worked(listOf("glutes", "hamstrings"), listOf("lower back", "shoulders")),
    ).mapKeys { normalize(it.key) }

    fun normalize(name: String): String =
        name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().split(" ")
            .joinToString(" ") { synonyms[it] ?: it }
            .replace(Regex("s\\b"), "") // crude plural folding: "curls" -> "curl"
            .trim()

    private fun tokens(name: String): Set<String> = normalize(name).split(" ").filter { it.isNotEmpty() && it !in ignored }.toSet()

    private class Rule(all: String, any: String, val worked: Worked) {
        val all = normalize(all).split(" ").filter { it.isNotEmpty() }
        val any = normalize(any).split(" ").filter { it.isNotEmpty() }
        fun matches(words: Set<String>) = all.all { it in words } && (any.isEmpty() || any.any { it in words })
    }

    private fun rule(all: String, main: String, also: String = "", any: String = "") =
        Rule(all, any, Worked(main.split(",").map { it.trim() }, also.split(",").map { it.trim() }.filter { it.isNotEmpty() }))

    /** Stretching, balance, breathing, jumps and cardio: real work, but not hard sets for a muscle. */
    private val notStrength = listOf(
        "stretch", "stretching", "breathing", "mobility", "rock", "rockback", "rocker", "airplane", "pigeon", "couch", "balance", "switch",
        "90", "shinbox", "elephant", "needle", "cars", "foot", "toe", "steam", "sauna", "walking", "walk", "sprint", "running", "jog",
        "bike", "stairmaster", "treadmill", "rowing", "interval", "jump", "hop", "pogo", "bound", "throw", "spine", "backbend", "tib",
    ).map { normalize(it) }.toSet()

    /**
     * What a movement works, read from the words in its name, for names in no list ("Machine
     * Horizontal Press", "Split-Stance Cable Row"). The first match wins, so the narrower come first.
     * A plain "press" is left out on purpose: it could be chest or shoulders.
     */
    private val rules: List<Rule> = listOf(
        rule("reverse nordic", "quadriceps"),
        rule("nordic", "hamstrings"),
        rule("jefferson curl", "lower back, hamstrings"),
        rule("curl", "hamstrings", "calves", any = "leg hamstring"),
        rule("wrist curl", "forearms"),
        rule("curl", "biceps", "forearms"),
        rule("calf raise", "calves"),
        rule("raise", "abdominals", any = "knee leg"),
        rule("external rotation", "shoulders"),
        rule("raise", "shoulders", "traps", any = "lateral front side klokov plate"),
        rule("raise", "shoulders", "middle back", any = "rear"),
        rule("shrug", "traps", "forearms"),
        rule("", "abdominals", "shoulders", any = "pallof palloff rollout"),
        rule("roll out", "abdominals", "shoulders"),
        rule("dead bug", "abdominals"),
        rule("sit up", "abdominals"),
        rule("side bend", "abdominals"),
        rule("side bending", "abdominals"),
        rule("", "abdominals", "shoulders", any = "chop crunch"),
        rule("bear crawl", "abdominals", "shoulders, quadriceps"),
        rule("skull crusher", "triceps"),
        rule("", "triceps", any = "tricep triceps"),
        rule("pullover", "lats", "chest, triceps"),
        rule("straight arm", "lats", "triceps", any = "pushdown pulldown"),
        rule("pulldown", "lats", "biceps, middle back"),
        rule("upright row", "shoulders, traps", "biceps"),
        rule("row", "middle back, lats", "biceps, shoulders"),
        rule("pull up", "lats", "biceps, middle back"),
        rule("chin up", "lats, biceps", "middle back, forearms"),
        rule("press", "quadriceps, glutes", "hamstrings", any = "leg hack"),
        rule("press", "triceps, chest", "shoulders", any = "narrow close"),
        rule("press", "chest, triceps", "shoulders", any = "bench chest horizontal incline decline floor"),
        rule("press", "shoulders, triceps", "chest", any = "overhead shoulder military z landmine arnold"),
        rule("land mine press", "shoulders, triceps", "chest"),
        rule("", "chest", "shoulders", any = "fly crossover"),
        rule("chest pull", "chest", "shoulders"),
        rule("push up", "chest, triceps", "shoulders, abdominals"),
        rule("", "abductors", "glutes", any = "abductor abduction"),
        rule("", "adductors", any = "adductor adduction copenhagen"),
        rule("cossack squat", "quadriceps, adductors", "glutes"),
        rule("romanian deadlift", "hamstrings, glutes", "lower back, forearms"),
        rule("deadlift", "hamstrings, glutes, lower back", "quadriceps, traps, forearms"),
        rule("", "quadriceps, glutes", "hamstrings, adductors", any = "squat lunge"),
        rule("step", "quadriceps, glutes", "hamstrings", any = "up down"),
        rule("hip thrust", "glutes", "hamstrings"),
        rule("glute bridge", "glutes", "hamstrings"),
        rule("pull through", "glutes", "hamstrings, lower back"),
        rule("back extension", "lower back", "glutes, hamstrings"),
        rule("suitcase carry", "forearms, abdominals", "traps, glutes"),
        rule("overhead carry", "shoulders", "traps, abdominals"),
        rule("carry", "forearms, traps", "abdominals, glutes"),
    )

    private fun words(name: String): Set<String> = normalize(name).split(" ").filter { it.isNotEmpty() }.toSet()

    /** True for work that isn't meant to count as hard sets, so nobody is asked to tag it. */
    fun isNotStrength(name: String): Boolean = words(name).any { it in notStrength }

    private fun byMovement(name: String): Worked? =
        if (isNotStrength(name)) null else words(name).let { w -> rules.firstOrNull { it.matches(w) }?.worked }

    /**
     * Finds the muscles for an exercise name: Bear's own list first, then free-exercise-db ([db] rows
     * of name, main muscles, also-works muscles) by exact name, then the movement in the name, then
     * a close name in the database. Null when nothing matches well enough; better no data than wrong.
     */
    fun lookup(name: String, db: List<Triple<String, List<String>, List<String>>>): Worked? {
        val n = normalize(name)
        if (n.isEmpty()) return null
        return seeded[n]
            ?: db.firstOrNull { normalize(it.first) == n }?.let { Worked(it.second, it.third) }
            ?: byMovement(name)
            ?: if (isNotStrength(name)) null else closest(name, db)
    }

    /**
     * What an exercise's stored muscles should become, or null to leave them. Fills in blanks, and
     * puts right the ones Bear itself guessed from a merely similar name before it read movements
     * ("Single Arm Cable Row" was taken for a cable crossover). Anything you chose is never touched.
     */
    fun corrected(name: String, main: List<String>, also: List<String>, db: List<Triple<String, List<String>, List<String>>>): Worked? {
        val now = lookup(name, db) ?: return null
        val stored = Worked(main, also)
        if (main.isEmpty()) return now
        if (stored == now) return null
        val oldGuess = db.firstOrNull { normalize(it.first) == normalize(name) }?.let { Worked(it.second, it.third) } ?: closest(name, db)
        return if (stored == oldGuess) now else null
    }

    private fun closest(name: String, db: List<Triple<String, List<String>, List<String>>>): Worked? {
        val mine = tokens(name)
        if (mine.isEmpty()) return null
        var best: Triple<String, List<String>, List<String>>? = null
        var bestScore = 0.0
        for (row in db) {
            val theirs = tokens(row.first)
            if (theirs.isEmpty()) continue
            val score = (mine intersect theirs).size.toDouble() / (mine union theirs).size
            if (score > bestScore) { bestScore = score; best = row }
        }
        return if (best != null && bestScore >= 0.6) Worked(best.second, best.third) else null
    }
}
