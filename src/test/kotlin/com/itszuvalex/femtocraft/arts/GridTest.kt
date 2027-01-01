package com.itszuvalex.femtocraft.arts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class GridTest {
    private val grid = Grids.CUTTING_EDGE

    private fun laid(pieces: Map<Int, PieceKind>) = pieces.entries.fold(GridState(grid.id, catalysts = setOf(46))) { s, (at, kind) -> grid.add(s, at, kind)!! }

    /** Runs [state] for [beats] with nobody helping; what happened. */
    private fun run(state: GridState, beats: Int, random: Random = Random(1), take: (Materials, Int) -> Boolean = { _, _ -> true }): Pair<GridState, List<RunEvent>> {
        val events = ArrayList<RunEvent>()
        var now = state
        repeat(beats) { if (now.run!!.left(now.pieces) != null) now = grid.beat(now, random::nextInt, take, events::add) }
        return now to events
    }

    @Test
    fun Solved_WakesAllAndNothingGoesWrong() {
        val state = laid(Grids.CUTTING_EDGE_SOLVED)
        assertEquals(grid.nodes.keys, grid.awake(state))
        assertTrue(state.pieces.keys.none { grid.canMisbehave(state, it) })
        val cost = grid.cost(state)
        assertEquals(mapOf("Industry" to 4), cost.nanites)
        var taken = Materials.NONE
        val (done, events) = run(grid.start(state)!!, 200, take = { unit, _ -> taken += unit; true })
        assertEquals(cost, taken)
        assertEquals(Materials.NONE, grid.cost(done))
        assertNull(done.run!!.left(done.pieces))
        assertEquals(state.pieces.size + 4, events.size)
        assertEquals(grid.nodes.keys, done.run.nodes.toSet())
    }

    @Test
    fun Node_WakesOnceEnoughPressureReachesIt() {
        val links = mapOf(17 to PieceKind.LINK, 16 to PieceKind.LINK, 9 to PieceKind.LINK)
        assertEquals(setOf(2), grid.awake(laid(links)))
        assertTrue(grid.awake(laid(links - 16)).isEmpty())
        assertNull(grid.start(laid(links)), "the slot is not awake")
        // Two straight links in the open leave 6; a seed adds to the node, a crack takes more.
        val east = mapOf(25 to PieceKind.LINK, 26 to PieceKind.LINK)
        assertEquals(mapOf(25 to 8, 26 to 6, 27 to 6), grid.pressure(laid(east)))
        assertEquals(9, grid.pressure(laid(east + (20 to PieceKind.SEED)))[27])
        assertEquals(7, grid.pressure(laid(mapOf(31 to PieceKind.LINK)))[31])
    }

    @Test
    fun Leak_StopsWhereSidesAreClosed() {
        fun at(vararg others: Pair<Int, PieceKind>) = grid.leak(laid(mapOf(25 to PieceKind.LINK, *others)), 25)
        assertEquals(2, at())
        assertEquals(1, at(18 to PieceKind.BRACE))
        assertEquals(0, at(18 to PieceKind.BRACE, 32 to PieceKind.SEED))
        assertEquals(0, at(18 to PieceKind.CELL), "gel seals all of it")
        assertEquals(2, at(18 to PieceKind.LINK, 32 to PieceKind.CHANNEL), "a branch is an open side")
        assertEquals(0, grid.leak(laid(mapOf(25 to PieceKind.CHANNEL)), 25))
    }

    @Test
    fun Slot_HoldsTheRunUpUntilFilled() {
        val empty = Grids.CUTTING_EDGE_SOLVED.entries.fold(GridState(grid.id)) { s, (at, kind) -> grid.add(s, at, kind)!! }
        assertEquals(setOf(46), grid.waiting(empty))
        assertNull(grid.start(empty))
        val full = grid.fill(empty, 46)!!
        assertNull(grid.fill(full, 46))
        assertNull(grid.fill(full, 2), "not a slot")
        assertNull(grid.fill(grid.start(full)!!, 46, false), "not while it runs")
        assertEquals(empty, grid.fill(full, 46, false))
    }

    @Test
    fun Add_OnlyWhereNothingIs() {
        val state = laid(mapOf(0 to PieceKind.CELL))
        for (taken in listOf(0, 2, 5, 12, grid.core, -1, 49)) assertNull(grid.add(state, taken, PieceKind.BRACE), "$taken")
        assertTrue(grid.remove(state, 0)!!.pieces.isEmpty())
        assertNull(grid.remove(state, 1))
    }

    private fun single(kind: PieceKind, at: Int, vararg others: Pair<Int, PieceKind>) = laid(mapOf(at to kind, *others))

    @Test
    fun Misbehaving_DependsOnWhatIsAround() {
        assertTrue(grid.canMisbehave(single(PieceKind.LINK, 48), 48))
        assertTrue(grid.canMisbehave(single(PieceKind.CHANNEL, 42), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.CHANNEL, 42, 43 to PieceKind.BRACE), 42))
        assertTrue(grid.canMisbehave(single(PieceKind.CELL, 42), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.CELL, 42, 43 to PieceKind.BRACE, 35 to PieceKind.BRACE), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.SEED, 42, 43 to PieceKind.CELL), 42))
        assertTrue(grid.canMisbehave(single(PieceKind.SEED, 42, 43 to PieceKind.CELL, 35 to PieceKind.BRACE), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.BRACE, 42), 42))
    }

    /** What is laid out with a run under way in which [at] goes wrong next. */
    private fun troubled(pieces: Map<Int, PieceKind>, at: Int) = laid(pieces).let { it.copy(run = Run(it.pieces.map { (k, v) -> Step(k, v.kind) }, trouble = at, wait = 0)) }

    @Test
    fun Trouble_GelCreepsGrainsPushAndCapillariesBurst() {
        val (crept, creeping) = run(troubled(mapOf(42 to PieceKind.CELL, 43 to PieceKind.BRACE), 42), 1)
        assertEquals(RunEvent.Crept(42, 35), creeping.single())
        assertEquals(setOf(35, 43), crept.pieces.keys)

        val (grown, growing) = run(troubled(mapOf(42 to PieceKind.SEED, 43 to PieceKind.CELL, 35 to PieceKind.BRACE), 42), 1)
        assertEquals(RunEvent.Popped(42, 43, PieceKind.CELL), growing.single())
        assertEquals(setOf(42, 35), grown.pieces.keys)

        val (burst, _) = run(troubled(mapOf(42 to PieceKind.CHANNEL), 42), 1)
        assertTrue(burst.pieces.getValue(42).burst)
        assertFalse(grid.press(burst, 42)!!.pieces.getValue(42).burst)
    }

    @Test
    fun Press_StopsTroubleInTime() {
        val state = troubled(mapOf(42 to PieceKind.CELL), 42)
        assertNull(grid.press(state, 0))
        assertNull(grid.press(state, 42)!!.run!!.trouble)
    }

    @Test
    fun Gap_StallsAndDrainsUntilFilled() {
        val started = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val (first, kind) = started.run!!.left(started.pieces)!!
        var taken = 0
        val (stalled, events) = run(started.copy(pieces = started.pieces - first), 30, take = { _, _ -> taken++; true })
        assertTrue(stalled.pieces.values.none { it.fused })
        assertTrue(taken >= 5 && events.filterIsInstance<RunEvent.Stalled>().size >= 5)
        // What is pushed back in counts at once, whatever its number.
        val (mended, _) = run(grid.add(stalled, first, kind!!)!!, kind.need)
        assertTrue(mended.pieces.getValue(first).fused)
        assertNotNull(mended.run!!.left(mended.pieces))
    }

    @Test
    fun Heads_FillSideBySide() {
        val started = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        fun beats(vararg heads: Int): Int {
            var now = started
            var beats = 0
            while (now.run!!.left(now.pieces) != null && beats++ < 500) now = grid.beat(now, { 0 }, { _, _ -> true }, {}, heads.toList())
            return beats
        }
        assertTrue(beats(1, 1) <= beats(1) * .6)
        assertTrue(beats(1, 1, 1, 1) < beats(1, 1))
        assertTrue(beats(2) <= beats(1) * .6, "a faster head")
    }

    @Test
    fun Head_StaysWithItsSpot() {
        var now = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        fun beat() { now = grid.beat(now, { 0 }, { _, _ -> true }, {}, listOf(3, 1)) }
        beat()
        val slow = now.run!!.heads[1]
        while (now.run!!.done.isEmpty() && now.pieces.values.none { it.fused }) beat()
        assertEquals(slow, now.run!!.heads[1])
        assertTrue(now.run!!.heads[0] != slow)
    }

    @Test
    fun Fused_StaysWhereItIs() {
        val started = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val (state, _) = run(started, started.run!!.left(started.pieces)!!.kind!!.need)
        val at = state.pieces.entries.single { it.value.fused }.key
        assertNull(grid.remove(state, at))
    }

    @Test
    fun Nothing_FusesWithoutMaterial() {
        val (state, _) = run(grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!, 30, take = { _, _ -> false })
        assertTrue(state.pieces.values.none { it.fused })
    }
}
