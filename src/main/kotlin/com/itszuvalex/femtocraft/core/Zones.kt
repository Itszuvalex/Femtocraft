package com.itszuvalex.femtocraft.core

import net.minecraft.core.BlockPos
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB

/** Where the markers of a machine's zone stand, and since when, as its home block keeps it on a client (`client/ZoneMarkers` draws them). */
class ZoneView {
    /** The game time at which they came up, or 0 while they are not shown. */
    var since = 0L
    var corners: List<BlockPos> = emptyList()

    /** The game time at which to look again at where the ground is. */
    var until = 0L

    /** Call when the zone changes. */
    fun changed() {
        until = 0
    }
}

object Zones {
    /** How far up or down the ground may be from a machine's foot. */
    const val GROUND = 12

    /** The top of the ground at [x], [z], up through what [y] stands in or down to what is below it; [y] if there is none near. */
    fun ground(level: Level, x: Int, y: Int, z: Int): Int {
        val at = BlockPos.MutableBlockPos(x, y, z)
        if (!level.isLoaded(at)) return y
        fun open(h: Int) = at.setY(h).let { level.getBlockState(it).getCollisionShape(level, it).isEmpty }
        return if (open(y)) (y downTo y - GROUND + 1).firstOrNull { !open(it - 1) } ?: y
        else (y + 1..y + GROUND).firstOrNull(::open) ?: y
    }

    /** Just outside the four corners of [zone], in a ring, on the ground near [y]. */
    fun corners(level: Level, zone: AABB, y: Int): List<BlockPos> {
        val (x0, z0) = zone.minX.toInt() - 1 to zone.minZ.toInt() - 1
        val (x1, z1) = zone.maxX.toInt() to zone.maxZ.toInt()
        return listOf(x0 to z0, x1 to z0, x1 to z1, x0 to z1).map { (x, z) -> BlockPos(x, ground(level, x, y, z), z) }
    }
}
