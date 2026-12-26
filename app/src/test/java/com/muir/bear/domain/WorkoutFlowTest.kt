package com.muir.bear.domain

import com.muir.bear.domain.WorkoutFlow.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WorkoutFlowTest {
    private fun g(id: Long, done: Int, of: Int, letter: String = "") = Group(id, letter, List(of) { it < done })
    private fun blocks(vararg g: Group) = WorkoutFlow.blocks(g.toList())

    @Test fun theFirstUnfinishedOneIsOnTop() {
        val b = blocks(g(1, 3, 3), g(2, 1, 3), g(3, 0, 3))
        assertEquals(2L, WorkoutFlow.current(b)!!.id)
        assertEquals(3L, WorkoutFlow.current(blocks(g(1, 3, 3), g(2, 3, 3), g(3, 0, 3)))!!.id)
        assertNull(WorkoutFlow.current(blocks(g(1, 3, 3))))
        assertNull(WorkoutFlow.current(emptyList()))
    }

    @Test fun doThisNowKeepsAHalfDoneOneNextInLine() {
        val b = blocks(g(1, 3, 3), g(2, 1, 3), g(3, 0, 3), g(4, 0, 3))
        val order = WorkoutFlow.doNow(b, 4)
        assertEquals(listOf(1L, 4L, 2L, 3L), order)
        assertEquals("already on it", listOf(1L, 2L, 3L, 4L), WorkoutFlow.doNow(b, 2))
        assertEquals("finished ones aren't moved", listOf(1L, 2L, 3L, 4L), WorkoutFlow.doNow(b, 1))
        assertEquals("unknown: nothing changes", listOf(1L, 2L, 3L, 4L), WorkoutFlow.doNow(b, 99))
    }

    @Test fun aSupersetMovesAsOne() {
        val b = blocks(g(1, 0, 3), g(2, 0, 3, "A"), g(3, 0, 3), g(4, 0, 3, "A"))
        assertEquals(listOf(listOf(1L), listOf(2L, 4L), listOf(3L)), b.map { it.ids })
        assertEquals(listOf(2L, 4L, 1L, 3L), WorkoutFlow.doNow(b, 4))
        assertEquals(listOf(1L, 3L, 2L, 4L), WorkoutFlow.reorder(b, listOf(3L, 2L)))
        assertEquals(listOf(1L, 3L, 2L, 4L), WorkoutFlow.joined(b, b[0], b[2]))
    }

    @Test fun roundsGoRoundAndRestAtTheEnd() {
        var b = blocks(g(1, 0, 2, "A"), g(2, 0, 2, "A"), g(3, 0, 1, "A")).single()
        assertEquals(WorkoutFlow.Turn(0, 1), WorkoutFlow.next(b))
        assertFalse(WorkoutFlow.restsAfter(b, 1, 0))
        b = blocks(g(1, 1, 2, "A"), g(2, 1, 2, "A"), g(3, 0, 1, "A")).single()
        assertEquals(WorkoutFlow.Turn(0, 3), WorkoutFlow.next(b))
        assertTrue(WorkoutFlow.restsAfter(b, 3, 0))
        // The third has only one set, so the second round ends at the second.
        b = blocks(g(1, 1, 2, "A"), g(2, 1, 2, "A"), g(3, 1, 1, "A")).single()
        assertEquals(WorkoutFlow.Turn(1, 1), WorkoutFlow.next(b))
        b = blocks(g(1, 2, 2, "A"), g(2, 1, 2, "A"), g(3, 1, 1, "A")).single()
        assertTrue(WorkoutFlow.restsAfter(b, 2, 1))
    }

    @Test fun doneOutOfOrderTheRoundStillWaitsForEveryone() {
        // The second was done first: no rest, back to the first, then rest.
        val b = blocks(g(1, 0, 2, "A"), g(2, 0, 2, "A")).single()
        assertFalse(WorkoutFlow.restsAfter(b, 2, 0))
        val after = blocks(g(1, 0, 2, "A"), g(2, 1, 2, "A")).single()
        assertEquals(WorkoutFlow.Turn(0, 1), WorkoutFlow.next(after))
        assertTrue(WorkoutFlow.restsAfter(after, 1, 0))
    }

    @Test fun oneExerciseRestsAfterEverySet() {
        val b = blocks(g(1, 1, 3)).single()
        assertTrue(WorkoutFlow.restsAfter(b, 1, 1))
        assertTrue(WorkoutFlow.restsAfter(b, 1, 2))
    }

    @Test fun doLaterGoesBehindTheRest() {
        val b = blocks(g(1, 3, 3), g(2, 1, 3, "A"), g(3, 0, 3, "A"), g(4, 0, 3), g(5, 2, 2), g(6, 0, 1))
        assertEquals(listOf(1L, 4L, 6L, 5L, 2L, 3L), WorkoutFlow.doLater(b, 2))
        assertEquals("finished: stays", listOf(1L, 2L, 3L, 4L, 5L, 6L), WorkoutFlow.doLater(b, 1))
    }

    /** Whatever is tapped, in whatever order, nothing goes missing and the one picked is on top. */
    @Test fun hundredsOfMadeUpSessions() {
        val r = Random(7)
        repeat(500) {
            val groups = List(r.nextInt(1, 9)) { i -> val of = r.nextInt(1, 5); g(i + 1L, r.nextInt(0, of + 1), of, listOf("", "", "A", "B").random(r)) }
            val b = WorkoutFlow.blocks(groups)
            val all = groups.map { it.id }.toSet()
            val open = b.filter { !it.finished }
            for (pick in open) {
                val order = WorkoutFlow.doNow(b, pick.id)
                assertEquals(all, order.toSet()); assertEquals(all.size, order.size)
                val now = WorkoutFlow.blocks(order.map { id -> groups.first { it.id == id } })
                assertEquals(pick.ids, WorkoutFlow.current(now)!!.ids)
                assertEquals("the others keep their order", (open - pick).map { it.ids }, now.filter { !it.finished }.drop(1).map { it.ids })
            }
            val shuffled = open.drop(1).map { it.id }.shuffled(r)
            val order = WorkoutFlow.reorder(b, shuffled)
            assertEquals(all, order.toSet()); assertEquals(all.size, order.size)
            assertEquals(shuffled, WorkoutFlow.blocks(order.map { id -> groups.first { it.id == id } }).filter { !it.finished }.drop(1).map { it.id })
            // Doing every next set in turn always reaches the end.
            for (block in open) {
                var x = block; var steps = 0
                while (true) {
                    val t = WorkoutFlow.next(x) ?: break
                    x = WorkoutFlow.Block(x.groups.map { gr -> if (gr.id == t.groupId) gr.copy(done = gr.done.mapIndexed { i, d -> d || i == t.round }) else gr })
                    assertTrue(steps++ < 50)
                }
                assertTrue(x.finished); assertEquals(block.setsLeft, steps)
            }
        }
    }

    @Test fun lettersAreNotReused() {
        assertEquals("A", WorkoutFlow.freeLetter(listOf("")))
        assertEquals("B", WorkoutFlow.freeLetter(listOf("", "A", "C")))
    }
}
