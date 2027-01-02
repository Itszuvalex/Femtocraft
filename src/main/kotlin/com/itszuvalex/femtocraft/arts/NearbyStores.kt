package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoParticles
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.phys.Vec3

/**
 * Microstructures for machines, out of and into the vessels and drawer ports around them ([MicrostructureStore]). Each call
 * looks at every block in reach, so ask when a job starts or ends, and now and then while one waits; never every tick.
 */
object NearbyStores {
    // AI-DESIGN: infusion
    /** How far a machine reaches, in blocks: as far as a plate. */
    const val RADIUS = 3

    /**
     * Takes all of [amounts], or nothing: from the machine's [own] tank first, and from the stores only for the rest.
     *
     * @return What there is too little of, or null if it was taken.
     */
    fun take(level: ServerLevel, machine: BlockPos, amounts: Map<Identifier, Int>, own: MicrostructureTank? = null): Identifier? {
        fun owned(kind: Identifier) = own?.get(kind) ?: 0
        val stores = if (amounts.all { (kind, n) -> owned(kind) >= n }) emptyList() else MicrostructureStore.near(level, machine, RADIUS)
        amounts.entries.firstOrNull { (kind, n) -> owned(kind) + stores.sumOf { store -> store.slots.sumOf { it.tank[kind] } } < n }?.let { return it.key }
        for ((kind, n) in amounts) {
            var left = n - (own?.drain(kind, n) ?: 0)
            for (store in stores) {
                if (left <= 0) break
                var taken = 0
                for (slot in store.slots) taken += slot.tank.drain(kind, left - taken)
                if (taken > 0) flow(level, store.pos.center, machine.center, kind, taken)
                left -= taken
            }
        }
        return null
    }

    /**
     * Pours up to [n] of [kind] into [stores]: slots that hold it already first, then those labelled for it, then empty ones,
     * the nearest first.
     *
     * @return How much went in.
     */
    fun put(level: ServerLevel, from: Vec3, stores: List<MicrostructureStore>, kind: Identifier, n: Int): Int {
        var left = n
        val slots = stores.flatMap { store -> store.slots.map { store to it.tank } }.filter { (_, t) -> t.accepts(kind) && t.room > 0 }
        for ((store, slot) in slots.sortedBy { (_, t) -> t.fillOrder }) {
            if (left <= 0) break
            val moved = slot.fill(kind, left)
            if (moved > 0) flow(level, from, store.pos.center, kind, moved)
            left -= moved
        }
        return n - left
    }

    private fun flow(level: ServerLevel, from: Vec3, to: Vec3, kind: Identifier, n: Int) =
        FemtoParticles.naniteFlow(level, from, to, Microstructures.REGISTRY.of(level.registryAccess()).color(kind), 2 + n / 4)
}
