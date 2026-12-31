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
}
