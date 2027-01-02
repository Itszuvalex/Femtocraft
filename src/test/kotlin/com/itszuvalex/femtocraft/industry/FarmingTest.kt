package com.itszuvalex.femtocraft.industry

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FarmingTest {
    @Test
    fun Part_EverySize_NineEqualSquaresFromTheNorthWest() {
        for (size in listOf(9, 15)) {
            val r = size / 2
            val parts = (-r..r).flatMap { dz -> (-r..r).map { dx -> Farming.part(dx, dz, size) } }
            assertEquals((0 until 9).associateWith { size * size / 9 }, parts.groupingBy { it }.eachCount().toSortedMap())
            assertEquals(listOf(0, 2, 4, 6, 8), listOf(-r to -r, r to -r, 0 to 0, -r to r, r to r).map { (x, z) -> Farming.part(x, z, size) })
        }
    }
}
