package com.itszuvalex.femtocraft.logistics

import com.itszuvalex.femtocraft.arts.CartridgeItem
import com.itszuvalex.femtocraft.arts.Microstructure
import com.itszuvalex.femtocraft.arts.MicrostructureAccess
import com.itszuvalex.itszulib.api.filter.FilterKind
import com.itszuvalex.itszulib.api.filter.ResourceFilter
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import kotlin.math.min

/** [amount] of one microstructure, on its way through a conduit. */
data class MicrostructureStack(val kind: Identifier, val amount: Int) {
    val isEmpty: Boolean get() = amount <= 0

    companion object {
        @JvmField
        val EMPTY = MicrostructureStack(Identifier.withDefaultNamespace("empty"), 0)

        @JvmField
        val CODEC: Codec<MicrostructureStack> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.optionalFieldOf("kind", EMPTY.kind).forGetter(MicrostructureStack::kind),
                Codec.INT.optionalFieldOf("amount", 0).forGetter(MicrostructureStack::amount),
            ).apply(i) { kind, amount -> if (amount <= 0) EMPTY else MicrostructureStack(kind, amount) }
        }
    }
}

// AI-DESIGN: microstructure-transport
/**
 * Microstructure chips (DECISIONS D40): 4 per operation and a buffer of 16 of one kind, between whatever [MicrostructureAccess] finds tanks in:
 * vessels, cartridges, drawers and their ports, plates and machines.
 */
object MicrostructureChipKind : ChipKind<MicrostructureStack>("microstructure", MicrostructureStack.CODEC, MicrostructureStack.EMPTY, 4, 16) {
    override fun matches(a: MicrostructureStack, b: MicrostructureStack) = (a.isEmpty && b.isEmpty) || a == b
    override fun hash(b: MicrostructureStack) = if (b.isEmpty) 0 else b.hashCode()
    override fun sameType(a: MicrostructureStack, b: MicrostructureStack) = a.kind == b.kind
    override fun amount(b: MicrostructureStack) = b.amount
    override fun withAmount(b: MicrostructureStack, amount: Int) = if (amount <= 0) empty else b.copy(amount = amount)
    override fun describe(b: MicrostructureStack): Component = Component.literal("${b.amount} ").append(typeName(b))
    override fun typeName(b: MicrostructureStack): Component = Component.translatable(Microstructure.translationKey(b.kind))
    override fun sortKey(b: MicrostructureStack) = b.kind.toString()

    override val filterKind: FilterKind<MicrostructureStack> get() = MicrostructureFilterKind
    override val filterable: Boolean get() = true

    override fun isStore(level: Level, pos: BlockPos, side: Direction): Boolean = MicrostructureAccess.isStore(level, pos, side)

    override fun canAccept(level: Level, pos: BlockPos, side: Direction, offer: MicrostructureStack): Boolean =
        MicrostructureAccess.canAccept(level, pos, side, offer.kind)

    override fun pull(level: Level, pos: BlockPos, side: Direction, buffer: MicrostructureStack, max: Int, filter: ResourceFilter<MicrostructureStack>): MicrostructureStack {
        val tanks = MicrostructureAccess.tanks(level, pos, side)
        val kind = if (!buffer.isEmpty) buffer.kind
        else tanks.firstNotNullOfOrNull { tank -> tank.kinds.firstOrNull { filter.test(MicrostructureStack(it, 1)) } } ?: return buffer
        val got = MicrostructureAccess.drain(tanks, kind, max)
        return if (got <= 0) buffer else MicrostructureStack(kind, buffer.amount + got)
    }

    override fun push(level: Level, pos: BlockPos, side: Direction, buffer: MicrostructureStack, max: Int): Int =
        MicrostructureAccess.fill(MicrostructureAccess.tanks(level, pos, side), buffer.kind, min(max, buffer.amount))
}

/** Microstructure filter entries: a kind, set by clicking with a cartridge that holds some. */
object MicrostructureFilterKind : FilterKind<MicrostructureStack> {
    override val empty: MicrostructureStack get() = MicrostructureStack.EMPTY
    override val codec: Codec<MicrostructureStack> get() = MicrostructureStack.CODEC
    override fun isEmpty(t: MicrostructureStack) = t.isEmpty
    override fun same(a: MicrostructureStack, b: MicrostructureStack, components: Boolean) = a.kind == b.kind
    override fun entryOf(t: MicrostructureStack) = t.copy(amount = 1)
    override fun fromHeld(held: ItemStack): MicrostructureStack? = when {
        held.isEmpty -> empty
        held.item is CartridgeItem -> CartridgeItem.contents(held)?.let { MicrostructureStack(it.first, 1) }
        else -> null
    }
    override fun equal(a: MicrostructureStack, b: MicrostructureStack) = (a.isEmpty && b.isEmpty) || a == b
    override fun hash(t: MicrostructureStack) = if (t.isEmpty) 0 else t.hashCode()
}
