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

    private fun laid(pieces: Map<Int, PieceKind>) = pieces.entries.fold(GridState(grid.id)) { s, (at, kind) -> grid.add(s, at, kind)!! }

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
        assertEquals(state.pieces.size + 3, events.size)
        assertEquals(grid.nodes.keys, done.run.nodes.toSet())
    }

    @Test
    fun Node_NeedsBothLinksAndWhatItWants() {
        val gel = Grids.CUTTING_EDGE_SOLVED.filterKeys { it in setOf(17, 16, 9, 1) }
        assertEquals(setOf(2), grid.awake(laid(gel)))
        assertTrue(grid.awake(laid(gel - 1)).isEmpty())
        assertTrue(grid.awake(laid(gel - 16)).isEmpty())
        assertNull(grid.start(laid(gel - 16)), "nothing awake, nothing to fuse")
    }

    @Test
    fun Add_OnlyWhereNothingIs() {
        val state = laid(mapOf(0 to PieceKind.CELL))
        for (taken in listOf(0, 2, grid.core, -1, 49)) assertNull(grid.add(state, taken, PieceKind.BRACE), "$taken")
        assertTrue(grid.remove(state, 0)!!.pieces.isEmpty())
        assertNull(grid.remove(state, 1))
    }

    private fun single(kind: PieceKind, at: Int, vararg others: Pair<Int, PieceKind>) = laid(mapOf(at to kind, *others))

    @Test
    fun Misbehaving_DependsOnWhatIsAround() {
        assertTrue(grid.canMisbehave(single(PieceKind.LINK, 40), 40))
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
        val first = started.run!!.left(started.pieces)!!.at
        var taken = 0
        val (stalled, events) = run(started.copy(pieces = started.pieces - first), 30, take = { _, _ -> taken++; true })
        assertTrue(stalled.pieces.values.none { it.fused })
        assertTrue(taken >= 5 && events.filterIsInstance<RunEvent.Stalled>().size >= 5)
        // What is pushed back in counts at once, whatever its number.
        val (mended, _) = run(grid.add(stalled, first, PieceKind.LINK)!!, PieceKind.LINK.need)
        assertTrue(mended.pieces.getValue(first).fused)
        assertNotNull(mended.run!!.left(mended.pieces))
    }

    @Test
    fun Fused_StaysWhereItIs() {
        val (state, _) = run(grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!, PieceKind.LINK.need)
        val at = state.pieces.entries.single { it.value.fused }.key
        assertNull(grid.remove(state, at))
    }

    @Test
    fun Nothing_FusesWithoutMaterial() {
        val (state, _) = run(grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!, 30, take = { _, _ -> false })
        assertTrue(state.pieces.values.none { it.fused })
    }
}
