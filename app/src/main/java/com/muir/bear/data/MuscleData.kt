package com.muir.bear.data

import com.muir.bear.Graph
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.isReallyBodyweight
import org.json.JSONArray

/** Fills in muscles worked from Bear's own list and the bundled free-exercise-db lookup. */
object MuscleData {
    @Volatile private var rows: List<Triple<String, List<String>, List<String>>>? = null

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun db(): List<Triple<String, List<String>, List<String>>> = rows ?: runCatching {
        val a = JSONArray(Graph.app.assets.open("exercise-muscles.json").bufferedReader().use { it.readText() })
        (0 until a.length()).map { i ->
            val r = a.getJSONArray(i)
            Triple(r.getString(0), r.getJSONArray(1).strings(), r.getJSONArray(2).strings())
        }
    }.getOrDefault(emptyList()).also { rows = it }

    fun lookup(name: String): Muscles.Worked? = Muscles.lookup(name, db())

    /** For every exercise without muscles, fill them in when the name is recognised. */
    suspend fun fillMissing() {
        val dao = Graph.dao
        for (e in dao.allExercises()) {
            if (e.muscles.isNotEmpty()) continue
            val w = lookup(e.name) ?: continue
            dao.updateExercise(e.copy(muscles = w.primary.joinToString(","), secondaryMuscles = w.secondary.joinToString(",")))
        }
    }

    private const val CORRECTED = "exercises_corrected_v1"

    /**
     * Puts right, once, what Bear itself got wrong about exercises: muscles guessed from a merely
     * similar name, and imported bodyweight moves typed as weight × reps (which scored nothing, so
     * they had no PRs or progress). Once only, so anything changed afterwards stays as it was set.
     * A restored backup from before this runs it again at the next start, as the mark is a setting.
     */
    suspend fun correctOnce() {
        val dao = Graph.dao
        if (dao.setting(CORRECTED) != null) return
        val sets = dao.allSets().filter { it.completed }.groupBy { it.exerciseId }
        for (e in dao.allExercises()) {
            val w = Muscles.corrected(e.name, Calc.tags(e.muscles).toList(), Calc.tags(e.secondaryMuscles).toList(), db())
            val new = e.copy(
                muscles = w?.primary?.joinToString(",") ?: e.muscles,
                secondaryMuscles = w?.secondary?.joinToString(",") ?: e.secondaryMuscles,
                type = if (isReallyBodyweight(e.name, e.type, sets[e.id].orEmpty())) ExerciseType.BODYWEIGHT else e.type,
            )
            if (new != e) dao.updateExercise(new)
        }
        dao.putSetting(Setting(CORRECTED, "1"))
    }
}
