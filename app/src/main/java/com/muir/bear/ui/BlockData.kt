package com.muir.bear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.muir.bear.ErrorLog
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.Prefs
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.TemplateKind
import com.muir.bear.data.get
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Dashboard
import com.muir.bear.domain.Insights
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.MainLifts
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.ProgramReview
import com.muir.bear.domain.TrainingLoad
import com.muir.bear.domain.WeekPlan
import com.muir.bear.domain.bodyKg
import com.muir.bear.domain.scoreText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * A main lift. [trend]: its last 12 weeks, as on its own page. [inBlock] and [move]: this block.
 * [inNext]: already in the coming session. [sets]: how many it usually gets.
 */
class BlockLift(
    val exercise: Exercise, val trend: LiftTrend.View, val inBlock: List<Pair<Long, Double>>, val move: LiftTrend.Move?,
    val turn: MainLifts.Turn, val inNext: Boolean, val sets: Int,
) {
    val value: String? get() = (trend.recent ?: trend.points.lastOrNull()?.second)?.let { scoreText(exercise.type, it) }
}

/** This block's main lifts and this week's hard sets, worked out once for Today, the block's page and the workout. */
class Block(
    /** First day looked at: the block's start, or 12 weeks ago for a longer one. */
    val start: Long,
    val status: ProgramReview.Status?,
    val sessions: Int,
    /** False: no main lifts chosen yet, and [lifts] are just the two trained most. */
    val picked: Boolean,
    val lifts: List<BlockLift>,
    val suggested: List<Exercise>,
    /** How many sessions each exercise was in over 12 weeks, and the ones in your templates. */
    val times: Map<Long, Int>,
    val inProgram: Set<Long>,
    val muscles: List<WeekPlan.Muscle>,
    /** Hard sets a week per muscle over the 4 weeks before this one. */
    val usualSets: Map<String, Double>,
    val sessionsLeft: Int,
    /** The session sets would be added to: the one you're in, else the next in line. Null without templates. */
    val next: String?,
    val inSession: Boolean,
    val extras: List<Pair<Exercise, Int>>,
    val exercises: Map<Long, Exercise>,
    val minutesPerSet: Double?,
)

/** Null while it's being worked out; follows new workouts, choices and templates. */
@Composable
fun rememberBlock(): Block? {
    val dao = Graph.dao
    val finished by dao.finishedWorkouts().collectAsState(initial = emptyList())
    val active by dao.activeWorkout().collectAsState(initial = null)
    val templates by dao.templates().collectAsState(initial = emptyList())
    val exercises by dao.exercises().collectAsState(initial = emptyList())
    val choices = listOf(Prefs.MAIN_LIFTS.state(), Prefs.PUSH_MUSCLES.state(), Prefs.PUSH_SETS.state(), Prefs.NEXT_EXTRAS.state(), Prefs.PROGRAM_START.state(), Prefs.PROGRAM_REVIEW_WEEKS.state())
    val today = today()
    val block by produceState<Block?>(null, finished.size, active?.id, templates, exercises, choices, today) {
        try {
            value = withContext(Dispatchers.IO) { loadBlock(today) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ErrorLog.log("BLOCK", "Couldn't work out the block", e)
        }
    }
    return block
}

suspend fun loadBlock(today: Long): Block {
    val dao = Graph.dao
    fun day(at: Long) = at.toLocalDate().toEpochDay()
    val exercises = dao.allExercises().associateBy { it.id }
    val allDone = dao.allWorkouts().filter { it.endedAt != null }
    val status = ProgramReview.status(dao.get(Prefs.PROGRAM_START), allDone.firstOrNull()?.let { day(it.startedAt) }, today, dao.get(Prefs.PROGRAM_REVIEW_WEEKS), null)
    val from = today - LiftTrend.WEEKS * 7
    val start = maxOf(status?.startDay ?: from, from)

    // The last 12 weeks of training.
    val fromMs = LocalDate.ofEpochDay(from).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val workouts = allDone.filter { it.startedAt >= fromMs }.associateBy { it.id }
    val sets = dao.completedSetsBetween(fromMs, Long.MAX_VALUE)
    val working = sets.filter { !it.isWarmup }.groupBy { it.workoutId }
    val sessions = workouts.values.sortedBy { it.startedAt }.map { w -> MainLifts.Session(day(w.startedAt), w.templateId, w.name, working[w.id].orEmpty().map { it.exerciseId }.toSet()) }
    val times = sessions.flatMap { it.exercises }.groupingBy { it }.eachCount()

    // Your templates, and the sessions still to come this week.
    val templates = dao.allTemplates().filter { it.kind == TemplateKind.STRENGTH }
    val items = dao.allTemplateExercises().filter { !it.warmup }.groupBy { it.templateId }
    val rotation = templates.filter { !items[it.id].isNullOrEmpty() }
    val inTemplates = rotation.flatMap { t -> items.getValue(t.id).map { it.exerciseId to t.id } }.groupBy({ it.first }, { it.second })
    val active = dao.workoutInProgress()
    val extras = dao.get(Prefs.NEXT_EXTRAS).filter { it.exerciseId in exercises }
    val nextId = Dashboard.nextTemplate(
        templates.map { it.id },
        allDone.filter { it.templateId != null }.map { it.templateId!! to it.endedAt!! } + listOfNotNull(active?.templateId?.let { it to Long.MAX_VALUE }),
    )
    val order = templates.map { it.id }.let { ids -> val i = ids.indexOf(nextId).coerceAtLeast(0); ids.drop(i) + ids.take(i) }
    fun planned(template: Long) = items[template].orEmpty().map { WeekPlan.Sets(it.exerciseId, it.sets) }
    val monday = Calc.mondayOf(LocalDate.ofEpochDay(today)).toEpochDay()
    val days = allDone.map { day(it.startedAt) }
    val left = WeekPlan.sessionsLeft((today - monday).toInt() + 1, today in days, days.count { it in monday..today }, WeekPlan.perWeek(days, monday))
        .coerceAtLeast(if (active != null) 1 else 0)
    val rest = generateSequence(0) { it + 1 }.map { i -> if (order.isEmpty()) emptyList() else planned(order[i % order.size]) }
    val now = active?.let { w -> dao.sets(w.id).filter { !it.isWarmup }.groupBy { it.exerciseId }.map { (id, l) -> WeekPlan.Sets(id, l.size) } }
    val coming = ((if (now != null) sequenceOf(now) else emptySequence()) + rest).take(left).toList()
        .mapIndexed { i, s -> if (i == 0 && active == null) s + extras else s }
    // What the very next session holds, even when this week has no day left for it.
    val nextOne = now ?: (nextId?.let(::planned).orEmpty() + extras)

    // Main lifts: how each is going, and whether its turn was missed.
    val body = bodyKg(dao.allBodyweights().asReversed().map { it.kg })
    val round = MainLifts.round(rotation.size, sessions, today)
    val chosen = dao.get(Prefs.MAIN_LIFTS).filter { it in exercises }
    val history = sets.groupBy { it.exerciseId }
    fun lift(id: Long): BlockLift {
        val e = exercises.getValue(id)
        val all = history[id].orEmpty().map { SetWithTime(it, workouts.getValue(it.workoutId).startedAt, "") }
        val (inBlock, move) = LiftTrend.block(e.type, all, start - 1, body, ::day)
        val last = working.values.map { l -> l.filter { it.exerciseId == id } }.filter { it.isNotEmpty() }.maxByOrNull { workouts.getValue(it.first().workoutId).startedAt }
        return BlockLift(
            e, LiftTrend.of(e.type, all, today, body, ::day), inBlock, move,
            MainLifts.turn(id, sessions, inTemplates[id].orEmpty().toSet(), round, start),
            inNext = nextOne.any { it.exerciseId == id },
            sets = rotation.firstNotNullOfOrNull { t -> items.getValue(t.id).firstOrNull { it.exerciseId == id }?.sets } ?: last?.size?.coerceIn(1, 5) ?: 3,
        )
    }
    val most = times.entries.filter { exercises[it.key]?.type == ExerciseType.WEIGHT_REPS }.sortedByDescending { it.value }.take(2).map { it.key }
    val lifts = (chosen.ifEmpty { most }).map(::lift)
    val missed = if (chosen.isEmpty()) emptySet() else lifts.filter { it.turn.missed != null }.map { it.exercise.id }.toSet()
    val strength = exercises.values.filter { !it.archived && !Muscles.isNotStrength(it.name) }

    val volume = volumeSets(sets, exercises, workouts)
    return Block(
        start = start, status = status, sessions = sessions.count { it.day >= start },
        picked = chosen.isNotEmpty(), lifts = lifts,
        suggested = MainLifts.suggest(
            strength.filter { it.type == ExerciseType.WEIGHT_REPS || it.type == ExerciseType.BODYWEIGHT }.map { e ->
                val place = rotation.mapNotNull { t -> items.getValue(t.id).sortedBy { it.position }.indexOfFirst { it.exerciseId == e.id }.takeIf { it >= 0 } }.minOrNull()
                MainLifts.Candidate(e.id, Calc.tags(e.muscles), Calc.tags(e.secondaryMuscles), times[e.id] ?: 0, place)
            },
        ).map { exercises.getValue(it) },
        times = times, inProgram = inTemplates.keys,
        muscles = WeekPlan.of(
            dao.get(Prefs.PUSH_MUSCLES), dao.get(Prefs.PUSH_SETS), Insights.setsPerMuscle(volume, monday, today), coming,
            exercises.values.associate { e ->
                e.id to WeekPlan.Lift(e.id, e.name, Calc.tags(e.muscles), Calc.tags(e.secondaryMuscles), times[e.id] ?: 0, e.id in chosen, e.id in missed, offer = e in strength)
            },
        ),
        usualSets = Insights.setsPerMuscle(volume, monday - 28, monday - 1).mapValues { it.value / 4 },
        sessionsLeft = coming.size, next = active?.name ?: templates.firstOrNull { it.id == nextId }?.name, inSession = active != null,
        extras = extras.map { exercises.getValue(it.exerciseId) to it.sets }, exercises = exercises,
        minutesPerSet = WeekPlan.minutesPerSet(workouts.values.map { w ->
            val done = sets.filter { it.workoutId == w.id }
            TrainingLoad.minutes(w.startedAt, w.endedAt!!, done.mapNotNull { it.completedAt }.maxOrNull()) to done.size
        }),
    )
}
