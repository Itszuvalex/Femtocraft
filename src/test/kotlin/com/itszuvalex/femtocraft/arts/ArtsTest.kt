package com.itszuvalex.femtocraft.arts

import net.minecraft.resources.Identifier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.pow

/** The pure rules of the nanite arts: tanks, risk, spending and matching catalysts. */
class ArtsTest {
    private val a = Identifier.fromNamespaceAndPath("test", "a")
    private val b = Identifier.fromNamespaceAndPath("test", "b")

    @Test
    fun MicrostructureTank_KindsShareTheCapacity() {
        var changes = 0
        val tank = MicrostructureTank(10) { changes++ }
        assertEquals(7, tank.fill(a, 7))
        assertEquals(3, tank.fill(b, 5))
        assertEquals(0, tank.fill(a, 1))
        assertEquals(2, tank.drain(b, 2))
        assertEquals(7, tank.drain(a, 100))
        assertEquals(mapOf(b to 1), tank.contents())
        assertEquals(4, changes, "only real changes are reported")
    }

    @Test
    fun VesselTank_TakesOneKindAndItsLabel() {
        val tank = VesselTank(10)
        assertTrue(tank.accepts(a) && tank.accepts(b))
        tank.fill(a, 1)
        assertFalse(tank.accepts(b))
        assertFalse(tank.label(b), "not while it holds something")
        tank.drain(a, 1)
        assertTrue(tank.accepts(b), "emptied, it takes anything again")
        assertTrue(tank.label(b))
        assertFalse(tank.accepts(a))
        assertFalse(tank.isBlank, "a label is worth keeping")
        assertTrue(tank.label(null) && tank.isBlank)
    }

    @Test
    fun Instability_IsSteadiedToNothing() {
        assertEquals(20, Integrations.instability(Stability(base = 20)))
        assertEquals(20 + Integrations.PER_CATALYST + Integrations.PER_WEAVE, Integrations.instability(Stability(20, 1, 1)))
        assertEquals(20 - 3 * Integrations.PER_CRYSTAL - Integrations.PER_HIVE, Integrations.instability(Stability(20, crystals = 3, hives = 1)))
        assertEquals(0, Integrations.instability(Stability(20, crystals = 100)))
        assertEquals(100 - Integrations.MAX_CRYSTALS * Integrations.PER_CRYSTAL, Integrations.instability(Stability(100, crystals = 100)), "only so many crystals help")
        assertEquals(100, Integrations.instability(Stability(90, catalysts = 10)))
    }

    @Test
    fun SlipChance_OverAllPhasesIsTheInstability() {
        for (phases in 1..5) for (percent in listOf(1, 20, 60, 99)) {
            val each = Integrations.slipChance(percent, phases)
            assertEquals(percent / 100.0, 1 - (1 - each).pow(phases), 1e-9)
        }
        assertEquals(0.0, Integrations.slipChance(0, 3), "a steady table never slips")
        assertEquals(1.0, Integrations.slipChance(100, 3))
        assertEquals(4, Integrations.ruinPercent(20))
        assertEquals(0, Integrations.ruinPercent(0))
    }

    @Test
    fun Due_SpendsEverythingEvenly() {
        for (cost in listOf(0, 1, 7, 5000)) {
            val steps = (1..280).map { Integrations.due(cost, it, 280) - Integrations.due(cost, it - 1, 280) }
            assertEquals(cost, steps.sum())
            assertTrue(steps.max() - steps.min() <= 1)
        }
    }

    @Test
    fun Match_FindsRoomForEveryCatalyst() {
        fun match(wanted: List<String>, offered: List<Char>) = Integrations.match(wanted, offered) { w, o -> o in w }
        // "ab" must leave a to "a".
        assertEquals(listOf(1, 0), match(listOf("ab", "a"), listOf('a', 'b')))
        assertEquals(listOf(0, null), match(listOf("a", "a"), listOf('a')))
        assertEquals(listOf(null), match(listOf("a"), listOf('x')))
        assertEquals(emptyList<Int?>(), match(emptyList(), listOf('x')))
    }

    @Test
    fun Grip_ClimbsHangsOrLetsGo() {
        assertEquals(WallGripWeave.CLIMB_SPEED, WallGripWeave.grip(-.5, onGround = false, pushing = true, beside = false, sneaking = false))
        assertEquals(.4, WallGripWeave.grip(.4, onGround = false, pushing = true, beside = false, sneaking = false), "a jump is not slowed")
        assertEquals(0.0, WallGripWeave.grip(-.5, onGround = false, pushing = false, beside = true, sneaking = true))
        assertNull(WallGripWeave.grip(-.5, onGround = false, pushing = false, beside = true, sneaking = false), "falling past a wall")
        assertNull(WallGripWeave.grip(0.0, onGround = true, pushing = false, beside = true, sneaking = true), "sneaking on the ground")
    }

    private fun strains(vararg s: Pair<Strain, Int>) = mapOf(*s)
    private val support = LatticeNode(a, a, emptyList(), emptyMap(), strains(Strain.HEAT to 2))
    private val ability = LatticeNode(b, b, listOf(a), strains(Strain.HEAT to 2, Strain.TENSION to 1), emptyMap(), weave = b)

    /** [state] with everything picked drawn in. */
    private fun all(lattice: Lattice, state: LatticeState): LatticeState =
        generateSequence(state) { s -> lattice.infuse(s, Materials.NONE) { _, _ -> true }.takeIf { it != s } }.last()

    @Test
    fun Lattice_HoldsWhatItsSupportsHold() {
        val lattice = Lattice(listOf(support, ability), room = 2)
        val open = LatticeState(open = true)
        assertEquals(Added.NOT_POSSIBLE, lattice.add(open, b).first, "it needs the other first")
        val one = all(lattice, lattice.add(open, a).second)
        val two = lattice.add(one, b).let { it.first to all(lattice, it.second) }
        assertEquals(Added.STEADY, two.first)
        assertEquals(0, lattice.unheld(two.second, Strain.HEAT))
        assertEquals(1, lattice.unheld(two.second, Strain.TENSION))
        assertFalse(lattice.isSound(two.second))
        assertEquals(listOf(b), lattice.weaves(two.second))
        assertFalse(lattice.canAdd(one.copy(open = false), b), "a closed item takes nothing")
        assertFalse(Lattice(listOf(support, ability), room = 1).canAdd(one, b), "no room")
    }

    @Test
    fun Lattice_RushingLeavesHeatThenShatters() {
        val nodes = (0..4).map { LatticeNode(Identifier.fromNamespaceAndPath("test", "n$it"), a, emptyList(), emptyMap(), emptyMap()) }
        val lattice = Lattice(nodes, 5)
        var state = LatticeState(open = true)
        val came = nodes.take(4).map { n -> lattice.add(state, n.id).also { state = it.second }.first }
        assertEquals(listOf(Added.STEADY, Added.RUSHED, Added.RUSHED, Added.SHATTERED), came)
        assertEquals(2, state.rushed)
        assertEquals(3, state.infusing.size)
        assertEquals(LatticeState(rushed = 5), lattice.close(state), "closing loses what is not in yet, and leaves its heat")
        assertEquals(2, lattice.close(all(lattice, state)).rushed)
    }

    @Test
    fun Lattice_CostsMoreToHoldOpenWithMoreInIt() {
        val nodes = (0..5).map { LatticeNode(Identifier.fromNamespaceAndPath("test", "n$it"), a, emptyList(), emptyMap(), emptyMap()) }
        val lattice = Lattice(nodes, 6)
        assertEquals(0, lattice.upkeep(LatticeState(open = true), 0), "looking")
        val states = nodes.runningFold(LatticeState(open = true)) { s, n -> all(lattice, lattice.add(s, n.id).second) }.drop(1)
        assertEquals(listOf(1, 1, 2, 2, 2, 3), states.map { lattice.upkeep(it, 0) })
        assertEquals(listOf(0, 0, 1, 1, 1, 2), states.map { lattice.upkeep(it, Lattice.STEADIED_PER_UPKEEP) })
        assertEquals(0, lattice.upkeep(lattice.add(LatticeState(open = true), nodes[0].id, free = true).second, 0), "creative")
        val starved = generateSequence(states[0]) { lattice.hold(it, false).takeIf { s -> s != it } }.toList()
        assertEquals(Lattice.STARVES_AT, starved.count { it.open }, "then it closes")
        assertEquals(LatticeState(listOf(nodes[0].id), rushed = Lattice.STARVES_AT), starved.last())
    }

    @Test
    fun Lattice_DrawsOneThingAtATimeAndWaits() {
        val cost = Materials(mapOf(a to 4), mapOf("Industry" to 2))
        val lattice = Lattice(listOf(LatticeNode(b, b, emptyList(), emptyMap(), emptyMap(), cost = cost)), 1)
        var state = lattice.add(LatticeState(open = true), b).second
        val drawn = ArrayList<Materials>()
        fun step(available: Materials) = lattice.infuse(state, available) { unit, _ -> drawn.add(unit) }.also { state = it }
        repeat(3) { step(cost) }
        assertEquals(3, state.infusing.single().got.total)
        assertEquals(1, state.infusing.single().got.nanites["Industry"], "every kind comes evenly")
        val waiting = step(Materials.NONE)
        assertEquals(waiting, step(Materials.NONE))
        assertEquals(3, drawn.size, "nothing comes when there is nothing")
        repeat(3) { step(cost) }
        assertEquals(listOf(b), state.nodes)
        assertEquals(cost, drawn.reduce(Materials::plus))
        assertFalse(lattice.canAdd(state, b))
    }

    /** Every set of nodes the pickaxe can end up with, by what it gives. */
    @Test
    fun PickaxeLattice_EveryAbilityCanBeHadWithoutFlawsButNotAll() {
        val lattice = Lattices.PICKAXE
        val seen = HashSet<Set<Identifier>>()
        val sound = HashMap<Set<Identifier>, Int>()
        fun walk(state: LatticeState) {
            if (!seen.add(state.nodes.toSet())) return
            if (lattice.isSound(state)) sound.merge(lattice.weaves(state).toSet(), state.nodes.size, ::minOf)
            for (id in lattice.nodes.keys) if (lattice.canAdd(state, id)) walk(state.copy(nodes = state.nodes + id))
        }
        walk(LatticeState(open = true))
        val swift = Lattices.SWIFT_EDGE.id
        val mending = SelfMendingWeave.id
        val keen = Lattices.KEEN_EDGE.id
        assertEquals(mapOf(emptySet<Identifier>() to 0, setOf(swift) to 4, setOf(mending) to 4, setOf(swift, mending) to 6, setOf(swift, keen) to 7), sound)
    }
}
