package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.hive.Aspect
import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.itszulib.api.adapters.IModule
import com.itszuvalex.itszulib.api.adapters.Module
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.IBreakContents
import com.itszuvalex.itszulib.core.frag.BlockEntityFragment
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Direction
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import java.util.Optional

/**
 * A tiny pattern that things are made of (capillaries, crystal grains; DECISIONS D30): what a dismantling plate leaves of what
 * dissolves in it ([Dissolution]) and what integrations weave into an item ([Integration]). A synced datapack entry,
 * `data/<ns>/femtocraft/microstructure/<path>.json`.
 *
 * @param color RGB, for clouds, motes and screens; `"#RRGGBB"` in data.
 * @param name Defaults to the translation `microstructure.<ns>.<path>` (slashes as dots), the description to `...desc`.
 */
data class Microstructure @JvmOverloads constructor(
    val color: Int,
    val icon: Item = Items.AMETHYST_SHARD,
    val name: Optional<Component> = Optional.empty(),
    val description: Optional<Component> = Optional.empty(),
) {
    fun iconStack(): ItemStack = ItemStack(icon)

    fun displayName(id: Identifier): Component = name.orElseGet { Component.translatable(translationKey(id)) }

    fun displayDescription(id: Identifier): Component = description.orElseGet { Component.translatable(translationKey(id) + ".desc") }

    companion object {
        @JvmStatic
        fun translationKey(id: Identifier): String = "microstructure.${id.namespace}.${id.path.replace('/', '.')}"

        @JvmField
        val CODEC: Codec<Microstructure> = RecordCodecBuilder.create { i ->
            i.group(
                Aspect.RGB_CODEC.fieldOf("color").forGetter(Microstructure::color),
                BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("icon", Items.AMETHYST_SHARD).forGetter(Microstructure::icon),
                ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(Microstructure::name),
                ComponentSerialization.CODEC.optionalFieldOf("description").forGetter(Microstructure::description),
            ).apply(i, ::Microstructure)
        }
    }
}

/** The microstructures, usually every one in the [KEY] registry (`Microstructures.REGISTRY.of(registryAccess)`). */
class Microstructures(val all: Map<Identifier, Microstructure>) {
    operator fun get(id: Identifier): Microstructure? = all[id]

    fun color(id: Identifier): Int = all[id]?.color ?: 0xFFFFFF

    /** The microstructure's name in its colour, or its id if there is none. */
    fun displayName(id: Identifier): Component = (all[id]?.displayName(id) ?: Component.literal(id.toString())).copy().withColor(color(id))

    /** [amounts] as "Capillaries 3, Gel Matrix 1". */
    fun describe(amounts: Map<Identifier, Int>): Component {
        val out = Component.empty()
        amounts.entries.sortedWith(compareBy({ -it.value }, { it.key })).forEachIndexed { i, (kind, n) ->
            if (i > 0) out.append(", ")
            out.append(displayName(kind).copy().append(" $n"))
        }
        return out
    }

    /** The colours of [amounts] mixed by how much there is of each; [empty] for none. */
    fun mix(amounts: Map<Identifier, Int>, empty: Int): Int {
        val total = amounts.values.sum()
        if (total <= 0) return empty
        fun channel(shift: Int) = amounts.entries.sumOf { (kind, n) -> (color(kind) shr shift and 0xFF) * n } / total
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    companion object {
        @JvmField
        val KEY: ResourceKey<Registry<Microstructure>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "microstructure"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Microstructure.CODEC, rules = ::Microstructures)

        /** Amounts by id: whole numbers above 0. */
        @JvmField
        val AMOUNTS_CODEC: Codec<Map<Identifier, Int>> = Aspects.AMOUNTS_CODEC

        /** The tank a block holds microstructures in. */
        @JvmField
        val TANK: IModule<MicrostructureTank> = Module.registerModule(Identifier.fromNamespaceAndPath(Femtocraft.ID, "microstructure_tank"), null)

        fun init() {}
    }
}

/**
 * Amounts of microstructures sharing one [capacity]. Pure but for saving.
 *
 * @param givesOnly Conduits and cartridges take from it, and never put anything in: what a block made.
 */
open class MicrostructureTank(val capacity: Int, val givesOnly: Boolean = false, private val onChanged: Runnable = Runnable {}) {
    private val held = sortedMapOf<Identifier, Int>()

    val amount: Int get() = held.values.sum()
    val room: Int get() = (capacity - amount).coerceAtLeast(0)

    fun contents(): Map<Identifier, Int> = held.toMap()

    /** What it holds some of, in order; a view. */
    val kinds: Set<Identifier> get() = held.keys

    operator fun get(kind: Identifier): Int = held[kind] ?: 0

    /** Nothing about it is worth keeping. */
    open val isBlank: Boolean get() = amount <= 0

    open fun accepts(kind: Identifier): Boolean = true

    /** How much more of [kind] goes in. */
    open fun roomFor(kind: Identifier): Int = if (accepts(kind)) room else 0

    /** Which of several tanks to fill first: the lowest. */
    open val fillOrder: Int get() = 0

    /** Puts up to [n] of [kind] in. @return How much went in. */
    fun fill(kind: Identifier, n: Int): Int {
        val added = minOf(n, roomFor(kind))
        if (added <= 0) return 0
        held.merge(kind, added, Int::plus)
        onChanged.run()
        return added
    }

    /** Takes up to [n] of [kind] out. @return How much came out. */
    fun drain(kind: Identifier, n: Int): Int {
        val taken = minOf(n, this[kind])
        if (taken <= 0) return 0
        if (taken == held[kind]) held.remove(kind) else held[kind] = held.getValue(kind) - taken
        onChanged.run()
        return taken
    }

    open fun serialize(output: ValueOutput) {
        if (held.isNotEmpty()) output.store("Microstructures", Microstructures.AMOUNTS_CODEC, contents())
    }

    open fun deserialize(input: ValueInput) {
        held.clear()
        held.putAll(input.read("Microstructures", Microstructures.AMOUNTS_CODEC).orElse(emptyMap()))
    }
}

/** Exposes a [MicrostructureTank] as [Microstructures.TANK], saves it and sends it to clients. */
class FragMicrostructureTank(val tank: MicrostructureTank, override val breakBehavior: BreakBehavior) : BlockEntityFragment<MicrostructureTank>(), IBreakContents {
    init {
        require(breakBehavior != BreakBehavior.DROP) { "Microstructures cannot be dropped; use KEEP or DISCARD" }
    }

    override fun isContentEmpty(): Boolean = tank.isBlank

    override fun describe(): List<Component> = listOf(Component.translatable("tooltip.femtocraft.contents.microstructures", tank.amount, tank.capacity))

    override fun name(): String = "MicrostructureTank"
    override fun module(): IModule<MicrostructureTank> = Microstructures.TANK
    override fun faceToModuleMapper(be: IBlockEntity): (Direction?) -> MicrostructureTank? = { tank }
    override fun handlesScope(scope: NBTSerializationScope): Boolean = scope != NBTSerializationScope.ITEM || breakBehavior == BreakBehavior.KEEP
    override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) = tank.serialize(output)
    override fun deserialize(input: ValueInput, scope: NBTSerializationScope) = tank.deserialize(input)
}
