package com.muir.bear.ui

import com.muir.bear.data.isWarmup
import com.muir.bear.data.SetKind
import androidx.room.withTransaction
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.GearUsage
import com.muir.bear.data.SessionType
import com.muir.bear.data.Prefs
import com.muir.bear.data.Settings
import com.muir.bear.data.get
import com.muir.bear.data.put
import com.muir.bear.data.Venue
import com.muir.bear.data.Workout
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Calc
import com.muir.bear.domain.ExerciseNames
import com.muir.bear.domain.WeekPlan

/** Database actions shared by several screens. All are suspend and run off the main thread via Room. */
object Actions {
    private val dao get() = Graph.dao

    suspend fun activeVenue(): Venue? {
        val id = dao.setting(Settings.ACTIVE_VENUE)?.toLongOrNull() ?: return null
        return dao.venue(id)
    }

    /** Creates a workout from a template (or empty when [templateId] is null) and returns its id. */
    suspend fun startWorkout(templateId: Long?): Long = Graph.db.withTransaction {
        val template = templateId?.let { dao.template(it) }
        val venue = activeVenue()
        val equipment = venue?.let { Calc.tags(it.equipment) }
        val name = buildString {
            append(template?.name ?: "Workout")
            if (venue?.isTravel == true) append(" · ").append(venue.name)
        }
        val wid = dao.insertWorkout(
            Workout(templateId = templateId, name = name, startedAt = System.currentTimeMillis(), venueId = venue?.id)
        )
        if (template != null) {
            val items = dao.templateExercisesList(template.id)
            val sets = mutableListOf<WorkoutSet>()
            items.forEachIndexed { order, te ->
                val ex = dao.exercise(te.exerciseId) ?: return@forEachIndexed
                val chosen = if (equipment != null) {
                    Calc.substitute(ex, dao.alternatives(ex.id), { it.equipment }, equipment)
                } else ex
                for (i in 0 until te.sets.coerceAtLeast(1)) {
                    sets += WorkoutSet(
                        workoutId = wid, exerciseId = chosen.id, exerciseOrder = order, setIndex = i, target = te.target,
                        // Warm-up exercises: their sets are warm-ups (not counted for progress or PRs).
                        kind = if (te.warmup) SetKind.WARMUP else SetKind.NORMAL,
                        superset = te.superset,
                    )
                }
            }
            dao.insertSets(sets)
        }
        // Sets you put aside for this session, from Today or the block's page.
        for (extra in dao.get(Prefs.NEXT_EXTRAS)) {
            val ex = dao.exercise(extra.exerciseId) ?: continue
            topUp(wid, if (equipment != null) Calc.substitute(ex, dao.alternatives(ex.id), { it.equipment }, equipment) else ex, extra.sets)
        }
        dao.put(Prefs.NEXT_EXTRAS, emptyList())
        wid
    }

    /** [sets] more of an exercise: on top of its own sets when the workout has it, else as a new one at the end. */
    private suspend fun topUp(workoutId: Long, exercise: Exercise, sets: Int) {
        val own = dao.sets(workoutId).filter { it.exerciseId == exercise.id && !it.isWarmup }.maxByOrNull { it.exerciseOrder }
        if (own != null) repeat(sets) { addSet(workoutId, own.exerciseOrder) } else addExercise(workoutId, exercise, sets)
    }

    /** Puts more sets of an exercise in the workout you're in, or keeps them for the next one you start. */
    suspend fun addToNext(exerciseId: Long, sets: Int) = Graph.db.withTransaction {
        val active = dao.workoutInProgress()
        if (active != null) dao.exercise(exerciseId)?.let { topUp(active.id, it, sets) }
        else dao.put(Prefs.NEXT_EXTRAS, WeekPlan.parse(WeekPlan.format(dao.get(Prefs.NEXT_EXTRAS) + WeekPlan.Sets(exerciseId, sets))))
    }

    suspend fun dropFromNext(exerciseId: Long) = Graph.db.withTransaction {
        dao.put(Prefs.NEXT_EXTRAS, dao.get(Prefs.NEXT_EXTRAS).filter { it.exerciseId != exerciseId })
    }

    /** The count starts again from today. */
    suspend fun startNewBlock() = Graph.db.withTransaction {
        dao.put(Prefs.PROGRAM_START, today())
        dao.put(Prefs.PROGRAM_REVIEW_SNOOZE, null)
    }

    /**
     * A new exercise made from a picker (e.g. mid-session). If one with that name already exists
     * it's reused (and brought back if archived), so a typo-free re-create never fails. Muscles
     * are filled in from the name when it's a known exercise; details can be edited later.
     */
    suspend fun quickExercise(name: String, type: String, restSeconds: Int): Exercise {
        val trimmed = name.trim().replace(Regex("\\s+"), " ")
        // "DB Row" is the "Dumbbell Row" you already have: a second one would split its history.
        ExerciseNames.Index(dao.allExercises()).find(trimmed)?.let { e ->
            return if (e.archived) e.copy(archived = false).also { dao.updateExercise(it) } else e
        }
        val guess = com.muir.bear.data.MuscleData.lookup(trimmed)
        val e = Exercise(
            name = trimmed, type = type, restSeconds = restSeconds, isCustom = true,
            muscles = guess?.primary?.joinToString(",").orEmpty(),
            secondaryMuscles = guess?.secondary?.joinToString(",").orEmpty(),
        )
        return e.copy(id = dao.insertExercise(e))
    }

    suspend fun addExercise(workoutId: Long, exercise: Exercise, sets: Int = if (exercise.type == ExerciseType.FLOORS) 1 else 3) {
        val existing = dao.sets(workoutId)
        val order = (existing.maxOfOrNull { it.exerciseOrder } ?: -1) + 1
        dao.insertSets((0 until sets).map { WorkoutSet(workoutId = workoutId, exerciseId = exercise.id, exerciseOrder = order, setIndex = it) })
    }

    suspend fun addSet(workoutId: Long, exerciseOrder: Int) {
        val group = dao.sets(workoutId).filter { it.exerciseOrder == exerciseOrder }
        val last = group.maxByOrNull { it.setIndex } ?: return
        dao.insertSet(
            WorkoutSet(
                workoutId = workoutId, exerciseId = last.exerciseId, exerciseOrder = exerciseOrder,
                setIndex = last.setIndex + 1, target = last.target, superset = last.superset,
                kind = if (group.all { it.isWarmup }) SetKind.WARMUP else SetKind.NORMAL,
            )
        )
    }

    suspend fun removeExercise(workoutId: Long, exerciseOrder: Int) {
        dao.sets(workoutId).filter { it.exerciseOrder == exerciseOrder }.forEach { dao.deleteSet(it) }
    }

    suspend fun swapExercise(workoutId: Long, exerciseOrder: Int, newExerciseId: Long) {
        dao.sets(workoutId).filter { it.exerciseOrder == exerciseOrder }.forEach {
            dao.updateSet(it.copy(exerciseId = newExerciseId))
        }
    }

    /** One more set of each of these exercises. */
    suspend fun addRound(workoutId: Long, exerciseOrders: List<Int>) = Graph.db.withTransaction { exerciseOrders.forEach { addSet(workoutId, it) } }

    /**
     * Puts exercises together to go round ([letter]), or takes them apart (""), and saves the order
     * they're then in. [groupIds] as in [reorderExercises]. Only this workout changes, never its template.
     */
    suspend fun setSuperset(workoutId: Long, groupIds: Collection<Long>, letter: String, order: List<Long>? = null) = Graph.db.withTransaction {
        dao.sets(workoutId).groupBy { it.exerciseOrder }.values.filter { g -> g.minOf { it.id } in groupIds }.flatten()
            .filter { it.superset != letter }.forEach { dao.updateSet(it.copy(superset = letter)) }
        if (order != null) reorderExercises(workoutId, order)
    }

    /** Saves a new exercise order. [groupIds] identify each exercise group by its first set id. */
    suspend fun reorderExercises(workoutId: Long, groupIds: List<Long>) {
        Graph.db.withTransaction {
            val sets = dao.sets(workoutId)
            val groups = sets.groupBy { it.exerciseOrder }.toSortedMap()
            val idOf = groups.mapValues { (_, g) -> g.minOf { it.id } }
            val ordered = groupIds.mapNotNull { id -> idOf.entries.firstOrNull { it.value == id }?.key } +
                groups.keys.filter { k -> idOf[k] !in groupIds }
            val newIndex = ordered.withIndex().associate { (i, oldOrder) -> oldOrder to i }
            sets.forEach { s ->
                val n = newIndex[s.exerciseOrder] ?: return@forEach
                if (n != s.exerciseOrder) dao.updateSet(s.copy(exerciseOrder = n))
            }
        }
    }

    suspend fun finishWorkout(workoutId: Long, rpe: Int?, notes: String) {
        Graph.db.withTransaction {
            val w = dao.workout(workoutId) ?: return@withTransaction
            dao.deleteIncompleteSets(workoutId)
            val now = System.currentTimeMillis()
            dao.updateWorkout(w.copy(endedAt = now, rpe = rpe, notes = notes))
            recordGearUsage(SessionType.STRENGTH, workoutId, now)
        }
        // Fuel: "Shake after training" ticks itself (unless you've set it by hand today).
        com.muir.bear.fuel.FuelStore.onWorkoutFinished()
    }

    suspend fun discardWorkout(workoutId: Long) = deleteWorkout(workoutId)

    suspend fun deleteWorkout(workoutId: Long) {
        Graph.db.withTransaction {
            dao.deleteSetsForWorkout(workoutId)
            dao.deleteWorkoutRow(workoutId)
            dao.deleteGearUsageForSession(SessionType.STRENGTH, workoutId)
        }
    }

    /** Counts a session against every active gear item that defaults to this session type. */
    suspend fun recordGearUsage(sessionType: String, sessionId: Long, at: Long) {
        dao.allGear()
            .filter { !it.retired && sessionType in Calc.tags(it.defaultFor) }
            .forEach { dao.insertGearUsage(GearUsage(gearId = it.id, sessionType = sessionType, sessionId = sessionId, at = at)) }
    }
}
