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

    private fun laid(pieces: Map<Int, PieceKind>) = pieces.entries.fold(GridState(grid.id)) { s, (at, kind) -> grid.add(s, at, kind, built = true)!! }

    /** Runs [state] for [beats] with nobody helping; what happened. */
    private fun run(state: GridState, beats: Int, random: Random = Random(1), take: (PieceKind, Int) -> Boolean = { _, _ -> true }): Pair<GridState, List<RunEvent>> {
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
        val (done, events) = run(grid.start(state)!!, 200)
        assertNull(done.run!!.left(done.pieces))
        assertEquals(state.pieces.size, events.size)
        assertEquals(3, done.run.awake)
    }

    @Test
    fun Node_NeedsBothFilamentsAndWhatItWants() {
        val gel = Grids.CUTTING_EDGE_SOLVED.filterKeys { it in setOf(17, 16, 9, 1) }
        assertEquals(setOf(2), grid.awake(laid(gel)))
        assertTrue(grid.awake(laid(gel - 1)).isEmpty())
        assertTrue(grid.awake(laid(gel - 16)).isEmpty())
        assertNull(grid.start(laid(gel - 16)), "nothing awake, nothing to fuse")
    }

    @Test
    fun Slide_GoesAroundOthersAndKeepsThePiece() {
        // A wall across the top corner.
        var state = laid(mapOf(7 to PieceKind.MESH, 8 to PieceKind.MESH, 0 to PieceKind.GEL, 9 to PieceKind.MESH))
        assertNull(grid.path(state, 0, 14), "walled in by mesh and the node")
        assertNull(grid.slide(state, 0, 14))
        val id = state.pieces.getValue(0).id
        state = grid.remove(state, 7)!!
        assertEquals(listOf(0, 7, 14), grid.path(state, 0, 14))
        state = grid.slide(state, 0, 14)!!
        assertEquals(id, state.pieces.getValue(14).id)
        assertNull(grid.slide(state, 14, grid.core))
        assertNull(grid.add(state, 2, PieceKind.MESH), "a node is there")
    }

    private fun single(kind: PieceKind, at: Int, vararg others: Pair<Int, PieceKind>) = laid(mapOf(at to kind, *others))

    @Test
    fun Misbehaving_DependsOnWhatIsAround() {
        assertTrue(grid.canMisbehave(single(PieceKind.FILAMENTS, 40), 40))
        assertTrue(grid.canMisbehave(single(PieceKind.CAPILLARIES, 42), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.CAPILLARIES, 42, 43 to PieceKind.MESH), 42))
        assertTrue(grid.canMisbehave(single(PieceKind.GEL, 42), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.GEL, 42, 43 to PieceKind.MESH, 35 to PieceKind.MESH), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.GRAINS, 42, 43 to PieceKind.GEL), 42))
        assertTrue(grid.canMisbehave(single(PieceKind.GRAINS, 42, 43 to PieceKind.GEL, 35 to PieceKind.MESH), 42))
        assertFalse(grid.canMisbehave(single(PieceKind.MESH, 42), 42))
    }

    /** What is laid out with a run under way in which [at] goes wrong next. */
    private fun troubled(pieces: Map<Int, PieceKind>, at: Int) = laid(pieces).let { it.copy(run = Run(it.pieces.map { (k, v) -> k to v.kind }, 1, trouble = at, wait = 0)) }

    @Test
    fun Trouble_GelCreepsGrainsPushAndCapillariesBurst() {
        val (crept, creeping) = run(troubled(mapOf(42 to PieceKind.GEL, 43 to PieceKind.MESH), 42), 1)
        assertEquals(RunEvent.Crept(42, 35), creeping.single())
        assertEquals(setOf(35, 43), crept.pieces.keys)

        val (grown, growing) = run(troubled(mapOf(42 to PieceKind.GRAINS, 43 to PieceKind.GEL, 35 to PieceKind.MESH), 42), 1)
        assertEquals(RunEvent.Popped(42, 43, PieceKind.GEL), growing.single())
        assertEquals(setOf(42, 35), grown.pieces.keys)

        val (burst, _) = run(troubled(mapOf(42 to PieceKind.CAPILLARIES), 42), 1)
        assertTrue(burst.pieces.getValue(42).burst)
        assertFalse(grid.press(burst, 42)!!.pieces.getValue(42).burst)
    }

    @Test
    fun Press_StopsTroubleInTime() {
        val state = troubled(mapOf(42 to PieceKind.GEL), 42)
        assertNull(grid.press(state, 0))
        assertNull(grid.press(state, 42)!!.run!!.trouble)
    }

    @Test
    fun Gap_StallsAndDrainsUntilFilled() {
        val started = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val first = started.run!!.left(started.pieces)!!.first
        var taken = 0
        val (stalled, events) = run(started.copy(pieces = started.pieces - first), 30, take = { _, _ -> taken++; true })
        assertTrue(stalled.pieces.values.none { it.fused })
        assertTrue(taken >= 5 && events.filterIsInstance<RunEvent.Stalled>().size >= 5)
        // What is pushed back in counts at once, whatever its number.
        val (mended, _) = run(grid.add(stalled, first, PieceKind.FILAMENTS, built = true)!!, 3)
        assertTrue(mended.pieces.getValue(first).fused)
        assertNotNull(mended.run!!.left(mended.pieces))
    }

    @Test
    fun Fused_StaysWhereItIs() {
        val (state, _) = run(grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!, 3)
        val at = state.pieces.entries.single { it.value.fused }.key
        assertNull(grid.remove(state, at))
        assertNull(grid.slide(state, at, 48))
    }

    @Test
    fun Nothing_FusesWithoutMaterial() {
        val (state, _) = run(grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!, 30, take = { _, _ -> false })
        assertTrue(state.pieces.values.none { it.fused })
    }
}
