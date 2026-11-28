package com.muir.bear

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.muir.bear.data.BodyWeight
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetKind
import com.muir.bear.data.Setting
import com.muir.bear.data.TemplateKind
import com.muir.bear.data.Workout
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.seedFuel
import com.muir.bear.data.seedIfNeeded
import com.muir.bear.io.DataIO
import com.muir.bear.ui.Actions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * The flows where data is at stake, on the real database: backup and restore, Strong import,
 * and a workout from template to finish. Each test leaves the database as it found it (it's
 * restored from a backup taken first), so the UI tour that runs afterwards sees the same app.
 */
@RunWith(AndroidJUnit4::class)
class DataFlowsTest {
    private val dao get() = Graph.dao
    private lateinit var original: String

    @Before fun snapshot() = runBlocking {
        seedIfNeeded(Graph.db)
        seedFuel(Graph.db)
        original = DataIO.backupJson()
    }

    @After fun putBack() = runBlocking {
        DataIO.restoreJson(original)
        Unit
    }

    private fun rowCounts(backup: String): Map<String, Int> {
        val tables = JSONObject(backup).getJSONObject("tables")
        return tables.keys().asSequence().associateWith { tables.getJSONArray(it).length() }
    }

    @Test fun backupThenRestoreBringsEverythingBack() = runBlocking {
        val day = LocalDate.of(2026, 1, 5).toEpochDay()
        val wid = dao.insertWorkout(Workout(name = "Round trip", startedAt = 1_000_000L, endedAt = 4_600_000L, rpe = 7, notes = "comma, \"quote\"\nnew line"))
        val exerciseId = dao.allExercises().first().id
        dao.insertSet(WorkoutSet(workoutId = wid, exerciseId = exerciseId, exerciseOrder = 0, setIndex = 0, weightKg = 102.5, reps = 5, completed = true, rpe = 8.5, kind = SetKind.DROP))
        dao.upsertBodyweight(BodyWeight(day = day, kg = 97.3))
        dao.putSetting(Setting("round_trip_test", "ä ✓"))
        val backup = DataIO.backupJson()
        val before = rowCounts(backup)

        // Change things, then restore.
        Actions.deleteWorkout(wid)
        dao.upsertBodyweight(BodyWeight(day = day + 1, kg = 120.0))
        dao.putSetting(Setting("round_trip_test", "changed"))
        val result = DataIO.restoreJson(backup)

        assertEquals(before.values.sum(), result.rows)
        assertEquals(before, rowCounts(DataIO.backupJson()))
        val w = dao.workout(wid)
        assertNotNull(w)
        assertEquals("comma, \"quote\"\nnew line", w!!.notes)
        val s = dao.sets(wid).single()
        assertEquals(102.5, s.weightKg!!, 1e-9)
        assertEquals(8.5, s.rpe!!, 1e-9)
        assertEquals(SetKind.DROP, s.kind)
        assertEquals(listOf(97.3), dao.allBodyweights().filter { it.day >= day }.map { it.kg })
        assertEquals("ä ✓", dao.setting("round_trip_test"))
    }

    @Test fun restoreRefusesAFileThatIsNotABackup() = runBlocking {
        val failed = runCatching { DataIO.restoreJson("""{"app":"something else","tables":{}}""") }.isFailure
        assertTrue(failed)
        assertEquals(rowCounts(original), rowCounts(DataIO.backupJson()))
    }

    @Test fun strongImportAddsWorkoutsOnceAndKeepsWarmups() = runBlocking {
        val csv = listOf(
            "Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE",
            "2024-03-04 07:30:00,Import test A,1h 5m,Zercher Squat Import Test,W,60,5,0,0,,,",
            "2024-03-04 07:30:00,Import test A,1h 5m,Zercher Squat Import Test,1,100,5,0,0,,,8",
            "2024-03-04 07:30:00,Import test A,1h 5m,Dead Hang,1,0,0,0,45,,,",
            "2024-03-06 18:00:00,Import test B,45m,Assisted Dip Import Test,1,20,8,0,0,,,",
            "2024-03-06 18:00:00,Import test B,45m,Assisted Dip Import Test,Rest Timer,0,0,0,90,,,",
        ).joinToString("\n")

        val first = DataIO.importStrong(csv)
        assertEquals(2, first.workouts)
        assertEquals(4, first.sets)
        assertEquals(0, first.duplicates)
        assertTrue(first.newExercises.toString(), "Zercher Squat Import Test" in first.newExercises)

        val again = DataIO.importStrong(csv)
        assertEquals(0, again.workouts)
        assertEquals(2, again.duplicates)

        val a = dao.allWorkouts().single { it.name == "Import test A" }
        assertEquals(65L * 60_000, a.endedAt!! - a.startedAt)
        val sets = dao.sets(a.id)
        assertEquals(listOf(SetKind.WARMUP, SetKind.NORMAL), sets.filter { it.exerciseOrder == 0 }.map { it.kind })
        assertEquals(45, sets.single { it.exerciseOrder == 1 }.seconds)
        // "Assisted" weights are stored as negative (help, not load).
        val b = dao.allWorkouts().single { it.name == "Import test B" }
        assertEquals(-20.0, dao.sets(b.id).single().weightKg!!, 1e-9)
    }

    @Test fun quickExerciseCreatesOnceAndBringsBackArchived() = runBlocking {
        val made = Actions.quickExercise("  Assault   Bike ", ExerciseType.TIMED, 45)
        assertEquals("Assault Bike", made.name)
        assertEquals(ExerciseType.TIMED, made.type)
        assertEquals(45, made.restSeconds)
        assertTrue(made.isCustom)
        // Same name again (any case): the same exercise, not a duplicate or a crash.
        assertEquals(made.id, Actions.quickExercise("assault bike", ExerciseType.WEIGHT_REPS, 120).id)
        // An archived one comes back instead of failing on the unique name.
        dao.updateExercise(made.copy(archived = true))
        val back = Actions.quickExercise("Assault Bike", ExerciseType.TIMED, 45)
        assertEquals(made.id, back.id)
        assertTrue(!back.archived && dao.exercise(made.id)?.archived == false)
    }

    @Test fun workoutFromTemplateToFinish() = runBlocking {
        val items = dao.allTemplateExercises().groupBy { it.templateId }
        val template = dao.allTemplates().first { it.kind == TemplateKind.STRENGTH && items[it.id].orEmpty().isNotEmpty() }
        val planned = items.getValue(template.id).sumOf { it.sets }

        val wid = Actions.startWorkout(template.id)
        val workout = dao.workout(wid)!!
        assertEquals(template.name, workout.name)
        assertNull(workout.endedAt)
        val sets = dao.sets(wid)
        assertEquals(planned, sets.size)

        // Tick two sets; the rest are left undone and removed at the finish.
        sets.take(2).forEach { dao.updateSet(it.copy(completed = true, completedAt = System.currentTimeMillis(), reps = it.reps ?: 5)) }
        Actions.finishWorkout(wid, rpe = 8, notes = "test")

        val done = dao.workout(wid)!!
        assertNotNull(done.endedAt)
        assertEquals(8, done.rpe)
        assertEquals(2, dao.sets(wid).size)
        assertTrue(dao.sets(wid).all { it.completed })
    }
}
