package com.muir.bear.data

import androidx.room.withTransaction
import com.muir.bear.ErrorLog
import com.muir.bear.Graph
import com.muir.bear.domain.ExerciseFixes

/** Puts exercises in order without losing a set: joins ones kept under two names, and corrects how they're logged. */
object ExerciseTidy {
    private const val DONE = "exercises_corrected_v2"

    /**
     * Once: what [ExerciseFixes] is sure of, after [backup] has saved everything as it was. If that
     * fails nothing is changed, and it's tried again at the next start. Changes made afterwards stay.
     */
    suspend fun tidyOnce(backup: () -> Unit) {
        val dao = Graph.dao
        if (dao.setting(DONE) != null) return
        val planned = dao.allTemplateExercises()
        val all = dao.allExercises()
        val ticked = dao.allSets().filter { it.completed }.groupBy { it.exerciseId }
        val joins = ExerciseFixes.joins(all, ticked, planned.map { it.exerciseId }.toSet())
        val gone = joins.associate { it.gone.id to it.keep.id }
        // Judged together once joined: 16 sets under one name and 33 under the other are 49.
        val sets = ticked.entries.groupBy({ gone[it.key] ?: it.key }, { it.value }).mapValues { it.value.flatten() }
        val targets = (planned.map { (gone[it.exerciseId] ?: it.exerciseId) to it.target } + sets.flatMap { (id, s) -> s.map { id to it.target } })
            .groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() }
        val types = all.filter { it.id !in gone }.mapNotNull { e ->
            ExerciseFixes.betterType(e.name, e.type, sets[e.id].orEmpty(), targets[e.id].orEmpty())?.let { e.id to it }
        }.toMap()
        if (joins.isNotEmpty() || types.isNotEmpty()) {
            try { backup() } catch (e: Exception) {
                ErrorLog.log("TIDY", "No safety backup, so exercises were left as they are", e)
                return
            }
        }
        Graph.db.withTransaction {
            joins.forEach { join(it.keep.id, it.gone.id) }
            for ((id, type) in types) {
                dao.exercise(id)?.let { dao.updateExercise(it.copy(type = type)) }
                if (type == ExerciseType.LOAD_DISTANCE) sets[id].orEmpty().mapNotNull(ExerciseFixes::repsWereMetres).forEach { dao.updateSet(it.copy(exerciseId = id)) }
            }
            dao.putSetting(Setting(DONE, "1"))
        }
    }

    /**
     * [goneId] is the same exercise as [keepId]: every set, template and alternative moves over, then
     * the empty name goes. Gaps in the one that stays (notes, muscles, bar) are filled from the other.
     */
    suspend fun join(keepId: Long, goneId: Long) {
        if (keepId == goneId) return
        val dao = Graph.dao
        Graph.db.withTransaction {
            val keep = dao.exercise(keepId) ?: return@withTransaction
            val gone = dao.exercise(goneId) ?: return@withTransaction
            dao.moveSets(goneId, keepId)
            dao.moveTemplateExercises(goneId, keepId)
            for (a in dao.allAlts().filter { it.exerciseId == goneId || it.altExerciseId == goneId }) {
                dao.deleteAlt(a.exerciseId, a.altExerciseId)
                val moved = a.copy(
                    exerciseId = if (a.exerciseId == goneId) keepId else a.exerciseId,
                    altExerciseId = if (a.altExerciseId == goneId) keepId else a.altExerciseId,
                )
                if (moved.exerciseId != moved.altExerciseId && dao.alternatives(moved.exerciseId).none { it.id == moved.altExerciseId }) dao.insertAlt(moved)
            }
            // Settings that name exercises: the main lifts, and sets waiting for the next workout.
            dao.put(Prefs.MAIN_LIFTS, dao.get(Prefs.MAIN_LIFTS).map { if (it == goneId) keepId else it }.distinct())
            dao.put(Prefs.NEXT_EXTRAS, dao.get(Prefs.NEXT_EXTRAS).map { if (it.exerciseId == goneId) it.copy(exerciseId = keepId) else it })
            dao.updateExercise(
                keep.copy(
                    notes = keep.notes.ifBlank { gone.notes }, equipment = keep.equipment.ifBlank { gone.equipment }, barId = keep.barId ?: gone.barId,
                    muscles = keep.muscles.ifBlank { gone.muscles },
                    secondaryMuscles = if (keep.muscles.isBlank()) gone.secondaryMuscles else keep.secondaryMuscles,
                    archived = keep.archived && gone.archived,
                ),
            )
            dao.deleteExercise(goneId)
        }
    }
}
