package com.itszuvalex.femtocraft.nanite

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.itszulib.api.adapters.IModule
import com.itszuvalex.itszulib.api.adapters.Module
import com.itszuvalex.itszulib.core.SidedStorageConfiguration
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Direction
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.resources.Identifier
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.neoforged.neoforge.common.util.ValueIOSerializable

/**
 * An amount of one archetype of nanites (saved as `arch` and `amount`): a plain shell. Nanites carry no strain, version
 * or talents of their own; what they do is decided by whoever programs them, the host feeding a machine
 * ([com.itszuvalex.femtocraft.host.HostStrains.linkStat]) or the hive it is linked to ([com.itszuvalex.femtocraft.hive.HiveLinks]) (DECISIONS D28, D29).
 * [NaniteRegistry] knows which archetypes exist.
 *
 * Older saves also hold `strain`, `v` and `talents`; they are ignored, and [NaniteTank.setContents] merges the stacks
 * that differed only in them.
 */
data class NaniteStack(val archetype: String, val amount: Int) {
    val isEmpty: Boolean get() = amount <= 0

    fun withAmount(amount: Int): NaniteStack = if (amount <= 0) EMPTY else copy(amount = amount)

    /**
     * Same archetype (case-insensitive, as v3): nanites that stack.
     */
    fun isSameNanite(other: NaniteStack): Boolean = archetype.equals(other.archetype, ignoreCase = true)

    companion object {
        @JvmField
        val EMPTY = NaniteStack("Empty", 0)

        @JvmField
        val CODEC: Codec<NaniteStack> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.STRING.fieldOf("arch").forGetter(NaniteStack::archetype),
                Codec.INT.fieldOf("amount").forGetter(NaniteStack::amount),
            ).apply(i, ::NaniteStack)
        }

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, NaniteStack> = ByteBufCodecs.fromCodecWithRegistries(CODEC)
    }
}

/**
 * The known archetypes. Port of v3's `NaniteRegistry`, without its strains (DECISIONS D29). v3's only real nanites were
 * the old API's "Dumb" strain, which becomes archetype `Dumb` (DECISIONS D5).
 */
object NaniteRegistry {
    const val DUMB = "Dumb"

    /**
     * Tier 0: the stranded Archive's own nanites, carried by a nanite host (see
     * [com.itszuvalex.femtocraft.archive.NaniteHost]).
     */
    const val ARCHIVE = "Archive"

    private val archetypes = linkedSetOf(DUMB, ARCHIVE)

    fun addArchetype(name: String) {
        archetypes += name
    }

    fun isKnown(stack: NaniteStack): Boolean = stack.archetype in archetypes

    fun dumb(amount: Int): NaniteStack = NaniteStack(DUMB, amount)

    fun archive(amount: Int): NaniteStack = NaniteStack(ARCHIVE, amount)
}

/**
 * Nanite storage. Port of v3's `INaniteTank`: [fill] returns what did not fit, [drain] what was drained.
 */
interface INaniteTank : ValueIOSerializable {
    val capacity: Int
    val amount: Int
    val room: Int get() = capacity - amount
    fun contents(): List<NaniteStack>
    fun canFill(stack: NaniteStack): Boolean
    fun canDrain(stack: NaniteStack): Boolean
    fun fill(stack: NaniteStack, doFill: Boolean): NaniteStack
    fun drain(stack: NaniteStack, doDrain: Boolean): NaniteStack

    companion object {
        @JvmField
        val EMPTY: INaniteTank = object : INaniteTank {
            override val capacity = 0
            override val amount = 0
            override fun contents(): List<NaniteStack> = listOf()
            override fun canFill(stack: NaniteStack) = false
            override fun canDrain(stack: NaniteStack) = false
            override fun fill(stack: NaniteStack, doFill: Boolean) = stack
            override fun drain(stack: NaniteStack, doDrain: Boolean) = NaniteStack.EMPTY
            override fun serialize(output: ValueOutput) {}
            override fun deserialize(input: ValueInput) {}
        }
    }
}

/**
 * A tank holding any number of archetypes up to a shared [capacity]. Port of v3's `NaniteTank` (saved as a list under
 * `Nanites`).
 *
 * @param accepts Extra filter on what may be filled (the nanite repository only takes the archetype it already holds).
 */
open class NaniteTank @JvmOverloads constructor(
    override val capacity: Int,
    private val onChanged: Runnable = Runnable {},
    private val accepts: (NaniteTank, NaniteStack) -> Boolean = { _, _ -> true },
) : INaniteTank {
    private val nanites = ArrayList<NaniteStack>()

    override val amount: Int get() = nanites.sumOf { it.amount }

    override fun contents(): List<NaniteStack> = nanites.toList()

    override fun canFill(stack: NaniteStack): Boolean = !stack.isEmpty && accepts(this, stack)

    override fun canDrain(stack: NaniteStack): Boolean = nanites.any { it.isSameNanite(stack) }

    override fun fill(stack: NaniteStack, doFill: Boolean): NaniteStack {
        if (!canFill(stack)) return stack
        val toFill = minOf(stack.amount, room)
        if (toFill <= 0) return stack
        if (doFill) {
            val index = nanites.indexOfFirst { it.isSameNanite(stack) }
            if (index >= 0) nanites[index] = nanites[index].withAmount(nanites[index].amount + toFill) else nanites += stack.withAmount(toFill)
            onChanged.run()
        }
        return stack.withAmount(stack.amount - toFill)
    }

    override fun drain(stack: NaniteStack, doDrain: Boolean): NaniteStack {
        val index = nanites.indexOfFirst { it.isSameNanite(stack) }
        if (index < 0 || stack.amount <= 0) return NaniteStack.EMPTY
        val held = nanites[index]
        val drained = minOf(held.amount, stack.amount)
        if (doDrain) {
            if (held.amount - drained <= 0) nanites.removeAt(index) else nanites[index] = held.withAmount(held.amount - drained)
            onChanged.run()
        }
        return held.withAmount(drained)
    }

    /**
     * Replaces the contents with [stacks], merging those of one archetype (an older save may hold several, which
     * differed in strain, version or talents). Nothing is dropped, even over [capacity].
     */
    fun setContents(stacks: List<NaniteStack>) {
        nanites.clear()
        for (stack in stacks) {
            if (stack.isEmpty) continue
            val index = nanites.indexOfFirst { it.isSameNanite(stack) }
            if (index >= 0) nanites[index] = nanites[index].withAmount(nanites[index].amount + stack.amount) else nanites += stack
        }
    }

    override fun serialize(output: ValueOutput) = output.store(NANITES_KEY, LIST, nanites.toList())

    override fun deserialize(input: ValueInput) = setContents(input.read(NANITES_KEY, LIST).orElse(listOf()))

    companion object {
        const val NANITES_KEY = "Nanites"

        @JvmField
        val LIST: Codec<List<NaniteStack>> = NaniteStack.CODEC.listOf()
    }
}

/**
 * Which nanite tank each face uses. Port of v3's `SidedNaniteStorageConfiguration`.
 */
open class SidedNaniteStorageConfiguration(
    defaults: (Direction) -> String,
    storages: Map<String, INaniteTank>,
    front: () -> Direction,
) : SidedStorageConfiguration<INaniteTank>(defaults, storages, front)

object NaniteModules {
    @JvmField
    val NANITE_TANK: IModule<INaniteTank> = Module.registerModule(id("nanite_tank"), null)

    @JvmField
    val NANITE_STORAGE_CONFIGURABLE: IModule<SidedNaniteStorageConfiguration> = Module.registerModule(id("nanite_storage_configurable"), null)

    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    fun init() {}
}
