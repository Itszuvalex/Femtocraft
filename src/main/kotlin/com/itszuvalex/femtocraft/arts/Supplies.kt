package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.INaniteTank
import com.itszuvalex.femtocraft.nanite.NaniteModules
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

/** Microstructures by id and nanites by archetype: what something costs, or what there is of it. */
data class Materials(val microstructures: Map<Identifier, Int> = emptyMap(), val nanites: Map<String, Int> = emptyMap()) {
    fun covers(cost: Materials): Boolean =
        cost.microstructures.all { (kind, n) -> (microstructures[kind] ?: 0) >= n } && cost.nanites.all { (archetype, n) -> (nanites[archetype] ?: 0) >= n }

    val total: Int get() = microstructures.values.sum() + nanites.values.sum()

    operator fun plus(other: Materials) = Materials(sum(microstructures, other.microstructures), sum(nanites, other.nanites))

    /** Every single thing in it, one of each kind. */
    fun units(): List<Materials> = microstructures.filterValues { it > 0 }.keys.map { Materials(mapOf(it to 1)) } + nanites.filterValues { it > 0 }.keys.map { Materials(nanites = mapOf(it to 1)) }

    /** How much there is of the one kind in [unit]. */
    fun of(unit: Materials): Int = unit.microstructures.keys.sumOf { microstructures[it] ?: 0 } + unit.nanites.keys.sumOf { nanites[it] ?: 0 }

    private fun <K> sum(a: Map<K, Int>, b: Map<K, Int>): Map<K, Int> = (a.keys + b.keys).associateWith { (a[it] ?: 0) + (b[it] ?: 0) }

    companion object {
        @JvmField val NONE = Materials()

        @JvmField
        val CODEC: Codec<Materials> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.unboundedMap(Identifier.CODEC, Codec.INT).fieldOf("microstructures").forGetter(Materials::microstructures),
                Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("nanites").forGetter(Materials::nanites),
            ).apply(i, ::Materials)
        }
    }
}

/** The nanite tanks touching a [NanitePortBlock] at [pos]. */
class NaniteStore(val pos: BlockPos, val tanks: List<INaniteTank>) {
    companion object {
        /** By the face each turns to the port, so a tank's side configuration can shut the port out. */
        fun at(level: Level, pos: BlockPos): NaniteStore = NaniteStore(pos.immutable(), Direction.entries.mapNotNull { d ->
            val at = pos.relative(d)
            if (level.isLoaded(at)) level.getBlockEntity(at)?.let(IBlockEntity::of)?.getModule(NaniteModules.NANITE_TANK, d.opposite) else null
        }.distinct())
    }
}

/** What an integration bench can draw on: the vessels, drawer ports and nanite ports around it. Good for the tick it was looked up in. */
class Supply(private val stores: List<MicrostructureStore>, private val nanites: List<NaniteStore>) {
    val available: Materials get() = Materials(
        // Each tank once, also when two ports reach it.
        stores.flatMap { it.slots }.distinctBy { it.tank }.flatMap { it.tank.contents().entries }.groupingBy { it.key }.fold(0) { sum, e -> sum + e.value },
        nanites.flatMap { it.tanks }.distinct().flatMap { it.contents() }.groupingBy { it.archetype }.fold(0) { sum, s -> sum + s.amount },
    )

    /** Takes [cost], shown flowing [to] where it is used. @return Whether there was enough; if not, nothing is taken. */
    fun take(level: ServerLevel, cost: Materials, to: Vec3): Boolean {
        if (!available.covers(cost)) return false
        val microstructures = Microstructures.REGISTRY.of(level.registryAccess())
        for ((kind, n) in cost.microstructures) {
            var left = n
            for (store in stores) {
                val taken = store.slots.sumOf { slot -> slot.tank.drain(kind, left).also { left -= it } }
                if (taken > 0) FemtoParticles.naniteFlow(level, store.pos.center, to, microstructures.color(kind), 4 + taken)
            }
        }
        for ((archetype, n) in cost.nanites) {
            var left = n
            for (store in nanites) {
                val taken = store.tanks.sumOf { tank -> tank.drain(NaniteStack(archetype, left), true).amount.also { left -= it } }
                if (taken > 0) FemtoParticles.naniteFlow(level, store.pos.center, to, NaniteArchetypes.byId(archetype)?.color ?: 0xFFFFFF, 4 + 2 * taken)
            }
        }
        return true
    }

    /**
     * Takes [amount] nanites to hold an item open, shown flowing [to] it: any kind, always from the one there is most of, so that rare ones
     * last. The one place that says what holding costs. @return Whether there were enough; if not, nothing is taken.
     */
    // AI-DESIGN: arts-lattice
    fun hold(level: ServerLevel, amount: Int, to: Vec3): Boolean {
        if (!canHold(available, amount)) return false
        repeat(amount) { take(level, Materials(nanites = mapOf(available.nanites.maxBy { it.value }.key to 1)), to) }
        return true
    }

    /** Shows [cost] flowing [to] where it is used from wherever there is some, without taking any. */
    fun show(level: ServerLevel, cost: Materials, to: Vec3) {
        val microstructures = Microstructures.REGISTRY.of(level.registryAccess())
        for ((kind, n) in cost.microstructures) stores.firstOrNull { store -> store.slots.any { (it.tank.contents()[kind] ?: 0) > 0 } }
            ?.let { FemtoParticles.naniteFlow(level, it.pos.center, to, microstructures.color(kind), 4 + n) }
        for ((archetype, n) in cost.nanites) nanites.firstOrNull { store -> store.tanks.any { tank -> tank.contents().any { it.archetype == archetype } } }
            ?.let { FemtoParticles.naniteFlow(level, it.pos.center, to, NaniteArchetypes.byId(archetype)?.color ?: 0xFFFFFF, 4 + 2 * n) }
    }

    companion object {
        /** Whether [available] is enough to hold an item open for [amount]. */
        fun canHold(available: Materials, amount: Int): Boolean = available.nanites.values.sum() >= amount

        /** Where there is something to draw on within [radius] blocks of [center], the nearest first: to keep for a while, as looking through that many blocks takes time. */
        fun sites(level: Level, center: BlockPos, radius: Int): List<BlockPos> =
            BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius)).mapNotNull { pos ->
                pos.immutable().takeIf { level.isLoaded(it) && level.getBlockState(it).let { s -> s.`is`(ArtsContent.NANITE_PORT) || s.`is`(ArtsContent.DRAWER_PORT) || s.`is`(ArtsContent.VESSEL) } }
            }.sortedBy { it.distSqr(center) }

        /** What there is at [sites] now. */
        fun at(level: Level, sites: List<BlockPos>): Supply = sites.filter(level::isLoaded).let { there ->
            Supply(there.mapNotNull { MicrostructureStore.at(level, it, level.getBlockState(it)) }, there.filter { level.getBlockState(it).`is`(ArtsContent.NANITE_PORT) }.map { NaniteStore.at(level, it) })
        }

        /** What is within [radius] blocks of [center] in every direction. */
        fun near(level: Level, center: BlockPos, radius: Int): Supply = Supply(
            MicrostructureStore.near(level, center, radius),
            BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))
                .mapNotNull { if (level.isLoaded(it) && level.getBlockState(it).`is`(ArtsContent.NANITE_PORT)) NaniteStore.at(level, it) else null }.sortedBy { it.pos.distSqr(center) })
    }
}

/** Lets integration benches nearby draw nanites from the tanks and hives that touch it (DECISIONS D30). A click says what is in them. */
class NanitePortBlock(properties: BlockBehaviour.Properties) : Block(properties) {
    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val tanks = NaniteStore.at(level, pos).tanks
        val held = tanks.flatMap { it.contents() }.groupingBy { it.archetype }.fold(0) { sum, s -> sum + s.amount }
        player.sendOverlayMessage(when {
            tanks.isEmpty() -> Component.translatable("message.femtocraft.nanite_port.alone")
            held.isEmpty() -> Component.translatable("message.femtocraft.nanite_port.empty", tanks.size)
            else -> held.entries.foldIndexed(Component.empty()) { i, out, (archetype, n) ->
                val kind = NaniteArchetypes.byId(archetype)
                (if (i > 0) out.append(", ") else out).append((kind?.displayName ?: Component.literal(archetype)).copy().withColor(kind?.color ?: 0xFFFFFF).append(" $n"))
            }
        })
        return InteractionResult.SUCCESS
    }
}
