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
        assertEquals(20 + 2 * Integrations.PER_VESSEL + Integrations.PER_CATALYST + Integrations.PER_WEAVE, Integrations.instability(Stability(20, 2, 1, 1)))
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

    @Test
    fun Lattice_HoldsWhatItsSupportsHold() {
        val lattice = Lattice(listOf(support, ability), room = 2)
        val open = LatticeState(open = true)
        assertEquals(Added.NOT_POSSIBLE, lattice.add(open, b, 0).first, "it needs the other first")
        val one = lattice.add(open, a, 0).second
        val two = lattice.add(one, b, Lattice.SETTLE.toLong())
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
        val came = nodes.take(4).map { n -> lattice.add(state, n.id, 10).also { state = it.second }.first }
        assertEquals(listOf(Added.STEADY, Added.RUSHED, Added.RUSHED, Added.SHATTERED), came)
        assertEquals(2, state.rushed)
        assertEquals(3, Lattice.settling(state, 10))
        assertEquals(1, Lattice.settling(state, 10 + 2L * Lattice.SETTLE))
        assertEquals(0, Lattice.settling(state, 10 + 3L * Lattice.SETTLE))
        assertEquals(5, lattice.close(state, 10).rushed, "closing leaves the heat of what has not settled")
        assertEquals(2, lattice.close(state, 1000).rushed)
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
