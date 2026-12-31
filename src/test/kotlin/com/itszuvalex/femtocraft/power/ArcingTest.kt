package com.itszuvalex.femtocraft.power

import net.minecraft.core.BlockPos
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ArcingTest {
    @Test
    fun InRange_SixBlocksAnyWay() {
        val a = BlockPos(0, 10, 0)
        assertTrue(Arcing.inRange(a, BlockPos(6, 10, 0)))
        assertTrue(Arcing.inRange(a, BlockPos(3, 12, 3)))
        assertFalse(Arcing.inRange(a, BlockPos(7, 10, 0)))
        assertFalse(Arcing.inRange(a, BlockPos(5, 14, 0)))
        assertFalse(Arcing.inRange(a, BlockPos(0, 14, 0)), "a pole above another")
    }

    @Test
    fun Climb_StartsOverUntilTheArcEnds() {
        assertEquals(0f, Arcing.climb(0f))
        assertEquals(.5f, Arcing.climb(Arcing.CLIMB * 1.5f))
        assertTrue(Arcing.burning(100, 100))
        assertTrue(Arcing.burning(100, 99L + Arcing.DURATION))
        assertFalse(Arcing.burning(100, 100L + Arcing.DURATION))
        assertFalse(Arcing.burning(100, 99))
    }

    @Test
    fun Interval_ShorterInWorseWeatherOutside() {
        assertTrue(Arcing.interval(true, true) < Arcing.interval(true, false))
        assertTrue(Arcing.interval(true, false) < Arcing.interval(false, false))
        assertEquals(Arcing.INTERVAL, Arcing.interval(false, true), "under a roof")
    }
}
