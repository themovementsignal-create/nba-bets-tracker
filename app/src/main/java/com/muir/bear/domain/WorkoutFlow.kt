package com.muir.bear.domain

/**
 * The order of a session: what's on top, what's next, and when to rest. All of it follows from the
 * saved sets and their order, so leaving the page (or the phone closing the app) can't lose your place.
 */
object WorkoutFlow {
    /** One exercise: [id] is its first set's id, [letter] its superset ("" for none), [done] each set in order. */
    data class Group(val id: Long, val letter: String, val done: List<Boolean>)

    /** What's done together: one exercise, or a superset going round. */
    data class Block(val groups: List<Group>) {
        val id: Long get() = groups.first().id
        val ids: List<Long> get() = groups.map { it.id }
        val isRound: Boolean get() = groups.size > 1
        val finished: Boolean get() = groups.all { g -> g.done.all { it } }
        val started: Boolean get() = groups.any { g -> g.done.any { it } }
        val setsLeft: Int get() = groups.sumOf { g -> g.done.count { !it } }
        val rounds: Int get() = groups.maxOf { it.done.size }
    }

    /** Exercises sharing a letter go together, at the place of the first of them. */
    fun blocks(groups: List<Group>): List<Block> =
        groups.groupBy { it.letter.ifEmpty { "#${it.id}" } }.values.map { Block(it) }

    /** The one you're on: the first with a set still to do. */
    fun current(blocks: List<Block>): Block? = blocks.firstOrNull { !it.finished }

    data class Turn(val round: Int, val groupId: Long)

    /** The next set to do: the first round with one open, and the first exercise in it still to go. */
    fun next(block: Block): Turn? = (0 until block.rounds).firstNotNullOfOrNull { r ->
        block.groups.firstOrNull { it.done.getOrNull(r) == false }?.let { Turn(r, it.id) }
    }

    /** The rest comes after the round: when no one else has a set to do in [round]. */
    fun restsAfter(block: Block, groupId: Long, round: Int): Boolean =
        block.groups.none { it.id != groupId && it.done.getOrNull(round) == false }

    /**
     * "Do this now": [id]'s block goes ahead of everything unfinished. A half-done one it passes is
     * then next in line by itself. Returns every exercise in the new order.
     */
    fun doNow(blocks: List<Block>, id: Long): List<Long> {
        val at = blocks.indexOfFirst { !it.finished }
        val picked = blocks.firstOrNull { id in it.ids }
        if (picked == null || at < 0 || blocks.indexOf(picked) <= at) return blocks.flatMap { it.ids }
        return ((blocks - picked).toMutableList().apply { add(at, picked) }).flatMap { it.ids }
    }

    /** Some blocks dragged into a new order ([moved], by block id); the rest stay where they are. */
    fun reorder(blocks: List<Block>, moved: List<Long>): List<Long> {
        val byId = blocks.associateBy { it.id }
        val queue = ArrayDeque(moved.mapNotNull { byId[it] })
        return blocks.flatMap { b -> (if (b.id in moved) queue.removeFirst() else b).ids }
    }

    /** "Do later": [id]'s block goes behind everything else still to do. */
    fun doLater(blocks: List<Block>, id: Long): List<Long> {
        val open = blocks.filter { !it.finished }.map { it.id }
        return reorder(blocks, if (id in open) open - id + id else open)
    }

    /** A letter for a new superset. */
    fun freeLetter(used: Collection<String>): String = ('A'..'Z').map { "$it" }.firstOrNull { it !in used } ?: "Z${used.size}"

    /** [add]'s exercises straight after [to]'s, so the round reads in the order it was put together. */
    fun joined(blocks: List<Block>, to: Block, add: Block): List<Long> =
        blocks.filter { it.id != add.id }.flatMap { if (it.id == to.id) it.ids + add.ids else it.ids }
}
