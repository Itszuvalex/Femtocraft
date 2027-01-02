package com.itszuvalex.femtocraft.arts

import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.Identifier
import net.minecraft.world.level.Level
import java.util.WeakHashMap

/**
 * The microstructure tanks of a block, for what touches it (DECISIONS D40): logistics chips and cartridges. A vessel, a cartridge, a plate or a machine
 * has one, drawers have their slots, and a drawer port all of its wall's.
 */
object MicrostructureAccess {
    /** How long a port's wall is taken to be the same: conduits ask every tick, and a wall has up to [DrawerWalls.MAX_BLOCKS] blocks. */
    private const val KEEP_TICKS = 20L

    private class Wall(val until: Long, val drawers: List<DrawersBlockEntity>) {
        val tanks: List<MicrostructureTank> = drawers.flatMap { it.tanks }

        /** For each kind asked about, a tank that had room for it; null for none, which holds until the wall is looked up again. */
        private val room = HashMap<Identifier, MicrostructureTank?>()

        fun accepts(kind: Identifier): Boolean {
            val known = room[kind]
            if (if (known == null) kind in room else known.hasRoom(kind)) return known != null
            return tanks.firstOrNull { it.hasRoom(kind) }.also { room[kind] = it } != null
        }
    }

    private val walls = WeakHashMap<Level, Long2ObjectOpenHashMap<Wall>>()

    fun tanks(level: Level, pos: BlockPos, side: Direction?): List<MicrostructureTank> {
        if (!level.isLoaded(pos)) return emptyList()
        val be = level.getBlockEntity(pos)
        return when {
            be is DrawersBlockEntity -> be.tanks
            be != null -> IBlockEntity.of(be)?.getModule(Microstructures.TANK, side)?.let(::listOf) ?: emptyList()
            level.getBlockState(pos).`is`(ArtsContent.DRAWER_PORT) -> if (level.isClientSide) DrawerWalls.drawers(level, pos).flatMap { it.tanks } else wall(level, pos).tanks
            else -> emptyList()
        }
    }

    private fun wall(level: Level, port: BlockPos): Wall {
        val known = walls.getOrPut(level) { Long2ObjectOpenHashMap() }
        val now = level.gameTime
        known[port.asLong()]?.let { if (now < it.until && it.until < now + 2 * KEEP_TICKS && it.drawers.none { be -> be.isRemoved }) return it }
        known.values.removeIf { it.until <= now }
        // Not every port in the same tick.
        val until = now + KEEP_TICKS + Math.floorMod(port.hashCode(), KEEP_TICKS.toInt())
        return Wall(until, DrawerWalls.drawers(level, port)).also { known.put(port.asLong(), it) }
    }

    /** Whether something that passes microstructures on can join the block at [pos]. */
    fun isStore(level: Level, pos: BlockPos, side: Direction): Boolean = level.getBlockState(pos).`is`(ArtsContent.DRAWER_PORT) || tanks(level, pos, side).isNotEmpty()

    private fun MicrostructureTank.hasRoom(kind: Identifier) = !givesOnly && roomFor(kind) > 0

    /** Whether the block at [pos] has room for [kind]; that a full wall of drawers has some again shows within two seconds. Cheap enough to ask many times a tick. */
    fun canAccept(level: Level, pos: BlockPos, side: Direction, kind: Identifier): Boolean =
        if (!level.isClientSide && level.isLoaded(pos) && level.getBlockState(pos).`is`(ArtsContent.DRAWER_PORT)) wall(level, pos).accepts(kind)
        else tanks(level, pos, side).any { it.hasRoom(kind) }

    /** Puts up to [n] of [kind] into [tanks]: those that hold it already first, then those labelled for it, then empty ones. @return How much went in. */
    fun fill(tanks: List<MicrostructureTank>, kind: Identifier, n: Int): Int {
        var left = n
        for (tank in tanks.filter { it.hasRoom(kind) }.sortedBy { it.fillOrder })
            if (left > 0) left -= tank.fill(kind, left)
        return n - left
    }

    fun drain(tanks: List<MicrostructureTank>, kind: Identifier, n: Int): Int {
        var left = n
        for (tank in tanks) if (left > 0) left -= tank.drain(kind, left)
        return n - left
    }
}
