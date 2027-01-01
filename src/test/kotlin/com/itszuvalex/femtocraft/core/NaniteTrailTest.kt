package com.itszuvalex.femtocraft.core

import net.minecraft.world.phys.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NaniteTrailTest {
    private val from = Vec3(1.0, 2.0, 3.0)

    @Test
    fun Path_GoesFromStartToTarget() = listOf(Vec3(6.0, 3.0, 3.0), Vec3(1.0, 9.0, 3.0), Vec3(1.2, 2.0, 3.0)).forEach { to ->
        val path = NaniteTrail.Path(from, to)
        for (strand in 0..1) {
            assertEquals(0.0, path.place(0, strand).distanceTo(from), 1e-9)
            assertEquals(0.0, path.place(path.steps - 1, strand).distanceTo(to), 1e-9)
        }
    }

    @Test
    fun Path_StrandsWindApartAndStayClose() {
        val path = NaniteTrail.Path(from, from.add(5.0, 0.0, 0.0))
        val gaps = (0 until path.steps).map { path.place(it, 0).distanceTo(path.place(it, 1)) }
        assertTrue(gaps.max() in .2..0.4, "widest gap ${gaps.max()}")
    }

    @Test
    fun Path_ShowsEveryPlaceInOrder() = listOf(0.0, .3, 5.0, 300.0).forEach { length ->
        val path = NaniteTrail.Path(from, from.add(0.0, 0.0, length))
        val shown = (0..path.ticks).map(path::shown)
        assertEquals(shown.sorted(), shown)
        assertEquals(path.steps, shown.last())
        for (step in 0 until path.steps) assertTrue(path.place(step, 1).let { it.x.isFinite() && it.y.isFinite() && it.z.isFinite() })
    }
}
