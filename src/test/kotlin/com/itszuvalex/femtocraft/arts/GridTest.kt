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

    private fun laid(pieces: Map<Int, PieceKind>, push: Int = Grids.SOLVED_PUSH) = pieces.entries.fold(GridState(grid.id, catalysts = setOf(46), push = push)) { s, (at, kind) -> grid.add(s, at, kind)!! }

    /** Runs [state] for [beats] with nobody helping; what happened. */
    private fun run(state: GridState, beats: Int, random: Random = Random(1), holds: Int = Grid.MOST, kept: Set<Int> = emptySet(), take: (Materials, Int) -> Boolean = { _, _ -> true }): Pair<GridState, List<RunEvent>> {
        val events = ArrayList<RunEvent>()
        var now = state
        repeat(beats) { if (now.run!!.left(now.pieces) != null) now = grid.beat(now, random::nextInt, take, events::add, holds = holds, kept = kept) }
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
        val (done, events) = run(grid.start(state)!!, 300, take = { unit, _ -> taken += unit; true })
        assertEquals(cost, taken)
        assertEquals(Materials.NONE, grid.cost(done))
        assertNull(done.run!!.left(done.pieces))
        assertEquals(state.pieces.size + 4, events.size)
        assertEquals(grid.nodes.keys, done.run.nodes.toSet())
    }

    @Test
    fun Swarmweave_CanBeSolvedAndStartedCalmly() {
        for (solved in SwarmweaveGrids.ALL) {
            val grid = solved.grid
            val slot = grid.nodes.entries.single { it.value.catalyst != null }.key
            fun laid(pieces: Map<Int, PieceKind>, push: Int) = pieces.entries.fold(GridState(grid.id, catalysts = setOf(slot), push = push)) { s, (at, kind) -> grid.add(s, at, kind)!! }
            val all = laid(solved.pieces, solved.push)
            assertEquals(grid.nodes.keys, grid.awake(all), "${grid.id}")
            // What any pit holds is enough for a first effect, but not for all of them in that layout.
            val calm = laid(solved.calm, Grid.CALM)
            assertTrue(slot in grid.awake(calm) && grid.awake(calm).size > 1, "${grid.id} calmly")
            assertTrue(grid.awake(laid(solved.pieces, Grid.CALM)).size < grid.nodes.size, "${grid.id} takes pushing")
            for (state in listOf(all, calm)) assertTrue(state.pieces.keys.none { grid.canMisbehave(state, it) }, "${grid.id} has nothing loose")
        }
    }

    @Test
    fun Core_CanBeSolvedAndWakesItsFirstNodeCalmly() {
        val core = Grids.MACHINE_CORE
        fun laid(pieces: Map<Int, PieceKind>, push: Int) = pieces.entries.fold(GridState(core.id, catalysts = setOf(43), push = push)) { s, (at, kind) -> core.add(s, at, kind)!! }
        val all = laid(Grids.MACHINE_CORE_SOLVED, Grids.CORE_PUSH)
        assertEquals(core.nodes.keys, core.awake(all))
        assertTrue(all.pieces.keys.none { core.canMisbehave(all, it) })
        // What any pit holds is enough for a plain core.
        val links = listOf(2, 9, 16, 22, 23, 28, 35, 42).associateWith { PieceKind.LINK } + mapOf(15 to PieceKind.CELL, 8 to PieceKind.SEED, 10 to PieceKind.SEED)
        val calm = laid(links, Grid.CALM)
        assertEquals(setOf(3, 43), core.awake(calm))
        assertTrue(calm.pieces.keys.none { core.canMisbehave(calm, it) })
    }

    @Test
    fun Node_WakesBetweenItsPressures() {
        val links = mapOf(17 to PieceKind.LINK, 16 to PieceKind.LINK, 9 to PieceKind.LINK)
        fun at(push: Int) = grid.awake(laid(links, push))
        // 17 loses 2, 16 loses 1 beside an inclusion, 9 loses 2.
        assertEquals(listOf(emptySet(), setOf(2), setOf(2), emptySet<Int>()), listOf(9, 10, 11, 12).map(::at))
        assertNull(grid.start(laid(links)), "the slot is not awake")
        val east = mapOf(25 to PieceKind.LINK, 26 to PieceKind.LINK)
        assertEquals(mapOf(25 to 8, 26 to 6, 27 to 6), grid.pressure(laid(east, 10)))
        assertEquals(7, grid.pressure(laid(east + (20 to PieceKind.SEED), 10))[27], "a seed adds to the node")
        assertEquals(7, grid.pressure(laid(mapOf(31 to PieceKind.LINK), 10))[31], "a crack takes more")
        assertEquals(mapOf(25 to 7, 26 to 5, 27 to 5), grid.pressure(laid(east + (0 to PieceKind.BRACE), 10)), "a brace takes from all")
    }

    @Test
    fun Push_ChangesWhatARunGoesFor() {
        val solved = laid(Grids.CUTTING_EDGE_SOLVED)
        assertNull(grid.push(solved, solved.push))
        assertNull(grid.push(solved, Grid.MOST + 1))
        assertNull(grid.push(solved, Grid.LEAST - 1))
        val started = grid.start(solved)!!
        val lower = grid.push(started, 10)!!
        assertFalse(27 in lower.run!!.nodes, "not enough for crystalline")
        assertTrue(46 in lower.run!!.nodes, "the slot stays")
        assertEquals(started.run, grid.push(lower, 11)!!.run)
        // What is locked in stays, whatever the pressure is then.
        val locked = started.copy(run = started.run!!.copy(done = setOf(27)))
        assertTrue(27 in grid.push(locked, 6)!!.run!!.nodes)
        // A piece knocked out does not change the plan.
        assertEquals(started.run, grid.push(grid.push(started.copy(pieces = started.pieces - 26), 10)!!, 11)!!.run)
    }

    /** A fused, calm layout in which [done] is locked in and the link at 9 goes wrong next. */
    private fun strained(done: Set<Int>, lost: Int = 0, push: Int = Grid.MOST): GridState {
        val s = laid(Grids.CUTTING_EDGE_SOLVED)
        val run = grid.start(s)!!.run!!
        return s.copy(pieces = s.pieces.mapValues { it.value.copy(fused = true) }, push = push, run = run.copy(done = done, lost = lost, trouble = 9, wait = 0))
    }

    private fun failed(state: GridState, holds: Int, roll: Int, kept: Set<Int> = emptySet()): Pair<GridState, List<RunEvent>> {
        val events = ArrayList<RunEvent>()
        return grid.beat(state, { minOf(roll, it - 1) }, { _, _ -> false }, events::add, holds = holds, kept = kept) to events
    }

    @Test
    fun Strain_CostsMaterialsThenEffectsThenTheItem() {
        val (loose, first) = failed(strained(setOf(2, 27), push = 12), 6, roll = 7)
        assertEquals(RunEvent.Loosened(9), first.first())
        assertFalse(loose.pieces.getValue(9).fused, "has to be filled again")
        assertEquals(listOf(2, 27), grid.locked(loose), "only materials")

        val (worse, second) = failed(strained(setOf(2, 27)), 6, roll = 0)
        assertTrue(RunEvent.Lost(27) in second, "the last one locked in")
        assertEquals(listOf(2), grid.locked(worse))
        assertEquals(1, worse.run!!.lost)

        assertFalse(RunEvent.Shattered in failed(strained(emptySet()), 6, roll = 0).second, "nothing was lost yet")
        // A last moment to save it.
        val (last, third) = failed(strained(emptySet(), lost = 1), 6, roll = 7)
        assertTrue(third.any { it is RunEvent.LastChance } && RunEvent.Shattered !in third)
        assertNull(grid.push(last, 6), "nothing else can be done then")
        var now = last
        val late = ArrayList<RunEvent>()
        repeat(Chance.BEATS) { now = failed(now, 6, 7).also { late += it.second }.first }
        assertEquals(listOf<RunEvent>(RunEvent.Shattered), late)
        val chance = last.run!!.chance!!
        assertTrue(chance.risen.size in 1..Chance.PARTS)
        val (saved, events) = failed(chance.risen.fold(last) { s, at -> grid.press(s, at)!! }, 6, 7)
        assertEquals(listOf<RunEvent>(RunEvent.Saved(chance.node!!)), events)
        assertEquals(listOf(chance.node), grid.locked(saved))
        assertEquals(Chance.BEATS - 1, failed(saved.copy(run = saved.run!!.copy(done = emptySet(), trouble = 9, wait = 0), pieces = last.pieces), 6, 7).first.run!!.chance!!.beats, "less time the next time")
        assertTrue(RunEvent.Lost(36) in failed(strained(emptySet(), lost = 1), 6, roll = 0, kept = setOf(36)).second, "what it had before goes first")
    }

    @Test
    fun Strain_IsGoneOnceThePitHolds() {
        val (calm, events) = failed(strained(setOf(2), lost = 1), Grid.MOST, roll = 0)
        assertNull(calm.run!!.trouble)
        assertTrue(events.none { it is RunEvent.Loosened || it is RunEvent.Lost || it == RunEvent.Shattered })
        val start = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        assertTrue(run(start, 100, holds = Grid.MOST).second.none { it is RunEvent.Warned })
        assertTrue(run(start, 100, holds = 6).second.count { it is RunEvent.Warned } > 5, "a sound layout is no help against strain")
    }

    @Test
    fun Ending_WakesNodesThatArePressedDownInTime() {
        // One too little for crystalline.
        val near = strained(setOf(2, 36, 46), push = 10)
        assertEquals(setOf(27), grid.nearly(near).keys)
        val ending = grid.ending(near, emptySet())!!
        val risen = ending.run!!.chance!!.risen
        assertTrue(27 in risen && risen.size <= Chance.PARTS)
        val units = ArrayList<Int>()
        fun over(s: GridState, pays: Boolean = true, kept: Set<Int> = emptySet()): GridState {
            var now = s
            repeat(Chance.BEATS) { if (now.run!!.chance != null) now = grid.beat(now, { 0 }, { _, at -> pays.also { units += at } }, {}, kept = kept) }
            return now
        }
        val down = over(risen.fold(ending) { s, at -> grid.press(s, at)!! })
        assertTrue(27 in grid.locked(down) && down.run!!.ended)
        assertEquals(4, units.size, "it takes what it always does")
        assertNull(grid.ending(down, emptySet()), "once only")
        assertFalse(27 in grid.locked(over(grid.press(ending, 27)!!)), "what leads to it has to be down too")
        assertFalse(27 in grid.locked(over(risen.fold(ending) { s, at -> grid.press(s, at)!! }, false)))
        for (none in listOf(grid.ending(near, setOf(27))!!, grid.ending(strained(setOf(2, 27, 36, 46), push = 11), emptySet())!!)) {
            assertEquals(Chance(Chance.LEAST, Chance.LEAST, emptySet()), none.run!!.chance, "nothing to wake, and nothing the item has already")
            assertEquals(none.run!!.done, over(none, kept = setOf(27)).run!!.done)
        }
    }

    @Test
    fun Setting_TakesTimeHoweverFastTheHead() {
        val state = strained(emptySet(), push = 11).let { it.copy(run = it.run!!.copy(trouble = null, wait = 1000)) }
        var now = state
        var beats = 0
        while (now.run!!.left(now.pieces) != null && beats++ < 200) now = grid.beat(now, { 0 }, { _, _ -> true }, {}, listOf(9, 9, 9, 9))
        assertTrue(beats in Run.SETTING..Run.SETTING + 2, "$beats")
        // Without the pressure it waits.
        now = state.copy(pieces = state.pieces - 26)
        repeat(100) { now = grid.beat(now, { 0 }, { _, _ -> true }, {}, listOf(1, 1)) }
        assertEquals(setOf(2, 36), grid.locked(now).toSet())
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
        val empty = Grids.CUTTING_EDGE_SOLVED.entries.fold(GridState(grid.id, push = Grids.SOLVED_PUSH)) { s, (at, kind) -> grid.add(s, at, kind)!! }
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
        val (mended, _) = run(grid.press(stalled, first)!!, kind!!.need)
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
        assertTrue(beats(2) <= beats(1) * .75, "a faster head")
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

    @Test
    fun Missing_TellsWhatCameOutFromWhatWaitsToBeFilled() {
        val state = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val run = state.run!!
        assertTrue(run.missing(state.pieces).isEmpty())
        val (at, piece) = state.pieces.entries.first()
        val spare = (0 until grid.size * grid.size).first { grid.canAdd(state, it) }
        val moved = state.pieces - at + (spare to piece)
        assertEquals(mapOf(at to piece.kind), run.missing(moved))
        assertTrue(run.isStray(moved, spare))
        assertFalse(run.isStray(state.pieces, at))
    }

    @Test
    fun Run_LocksTheLayoutAndPressingPutsBackWhatCameOut() {
        val state = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val (at, piece) = state.pieces.entries.first()
        val spare = (0 until grid.size * grid.size).first { grid.canAdd(state, it) }
        assertNull(grid.remove(state, at), "in its place")
        assertNull(grid.add(state, spare, PieceKind.LINK), "not in the plan")
        assertNull(grid.press(state, at), "nothing wrong with it")
        assertNull(grid.press(state, spare))
        val popped = state.copy(pieces = state.pieces - at)
        assertEquals(listOf(piece.kind), popped.out())
        assertNull(grid.add(popped, at, piece.kind), "not by hand")
        assertEquals(piece.kind, grid.press(popped, at)!!.pieces.getValue(at).kind)
        // One that crept off goes home, wherever it is pressed.
        val crept = state.copy(pieces = state.pieces - at + (spare to piece))
        assertTrue(crept.out().isEmpty())
        for (pressed in listOf(at, spare)) assertEquals(state.pieces, grid.press(crept, pressed)!!.pieces)
    }

    @Test
    fun Press_SendsWhatCreptIntoAGapHomeFirst() {
        val state = grid.start(laid(Grids.CUTTING_EDGE_SOLVED))!!
        val (gel, cell) = state.pieces.entries.first { it.value.kind == PieceKind.CELL }
        val (gap, other) = state.pieces.entries.first { it.value.kind != PieceKind.CELL }
        val mess = state.copy(pieces = state.pieces - gel + (gap to cell))
        assertEquals(listOf(other.kind), mess.out())
        val tidy = grid.press(mess, gap)!!
        assertEquals(cell, tidy.pieces[gel])
        assertEquals(other.kind, tidy.pieces.getValue(gap).kind)
        assertTrue(tidy.run!!.missing(tidy.pieces).isEmpty())
    }

    @Test
    fun Shown_SaysTheSameAsTheSaveInAFractionOfTheSize() {
        val laid = laid(Grids.CUTTING_EDGE_SOLVED).let { s ->
            s.copy(pieces = s.pieces.mapValues { (at, p) -> if (at % 3 == 0) p.copy(fused = true) else if (at % 5 == 0) p.copy(burst = true) else p })
        }
        val running = laid.copy(run = Run(laid.pieces.map { (at, p) -> Step(at, p.kind) } + grid.nodes.keys.map { Step(it, null) }, true, setOf(3, 9), mapOf(4 to 2, 7 to 1), 40, 5, 3, listOf(4, Run.IDLE, 7), 1, 2, Chance(2, 3, setOf(4, 9), 27), true))
        fun size(codec: com.mojang.serialization.Codec<GridState>, state: GridState) = net.minecraft.nbt.CompoundTag().apply { put("g", codec.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, state).getOrThrow()) }.sizeOnWire()
        for (state in listOf(GridState(grid.id), laid, running, running.copy(run = running.run!!.copy(trouble = null, free = false, chance = Chance(4, 4, setOf(1)))), running.copy(run = running.run.copy(chance = null)))) {
            assertEquals(state, GridState.SHOWN.parse(net.minecraft.nbt.NbtOps.INSTANCE, GridState.SHOWN.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, state).getOrThrow()).getOrThrow())
        }
        assertTrue(size(GridState.SHOWN, running) * 4 < size(GridState.CODEC, running))
    }

    private fun net.minecraft.nbt.CompoundTag.sizeOnWire() = java.io.ByteArrayOutputStream().also { net.minecraft.nbt.NbtIo.write(this, java.io.DataOutputStream(it)) }.size()
}
