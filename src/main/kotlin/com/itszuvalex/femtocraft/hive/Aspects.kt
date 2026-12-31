package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Optional

/**
 * Something living and made things are made of (Growth, Thorn, Heat; DECISIONS D29): what a team learns from the
 * subjects its hives study ([Discoveries]), and what talents need. A synced datapack entry,
 * `data/<ns>/femtocraft/aspect/<path>.json`.
 *
 * @param color RGB, for particles and screens; `"#RRGGBB"` in data.
 * @param name Defaults to the translation `aspect.<ns>.<path>` (slashes as dots), the description to `...desc`.
 */
data class Aspect @JvmOverloads constructor(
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
        fun translationKey(id: Identifier): String = "aspect.${id.namespace}.${id.path.replace('/', '.')}"

        /** Vanilla reads `"#RRGGBB"` as an opaque colour; without the alpha here, as [Aspect.color] says. */
        @JvmField
        val RGB_CODEC: Codec<Int> = ExtraCodecs.STRING_RGB_COLOR.xmap({ it and 0xFFFFFF }, { it })

        @JvmField
        val CODEC: Codec<Aspect> = RecordCodecBuilder.create { i ->
            i.group(
                RGB_CODEC.fieldOf("color").forGetter(Aspect::color),
                BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("icon", Items.AMETHYST_SHARD).forGetter(Aspect::icon),
                ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(Aspect::name),
                ComponentSerialization.CODEC.optionalFieldOf("description").forGetter(Aspect::description),
            ).apply(i, ::Aspect)
        }
    }
}

/** The aspects, usually every one in the [Aspects.KEY] registry (`Aspects.REGISTRY.of(registryAccess)`). */
class Aspects(val all: Map<Identifier, Aspect>) {
    operator fun get(id: Identifier): Aspect? = all[id]

    /** The aspect's name, or its id if there is no such aspect. */
    fun displayName(id: Identifier): Component = all[id]?.displayName(id) ?: Component.literal(id.toString())

    companion object {
        @JvmField
        val KEY: ResourceKey<Registry<Aspect>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "aspect"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Aspect.CODEC, rules = ::Aspects)

        /** Amounts of aspects by id, in data: whole numbers above 0. */
        @JvmField
        val AMOUNTS_CODEC: Codec<Map<Identifier, Int>> = Codec.unboundedMap(Identifier.CODEC, ExtraCodecs.POSITIVE_INT)

        /** The amounts of each aspect in all of [amounts] together. */
        @JvmStatic
        fun sum(amounts: Iterable<Map<Identifier, Int>>): Map<Identifier, Int> {
            val out = sortedMapOf<Identifier, Int>()
            for (map in amounts) for ((aspect, n) in map) out.merge(aspect, n, Int::plus)
            return out
        }

        /** What of [needed] is more than [available] has: how much is missing, by aspect. Empty if all of it is there. */
        @JvmStatic
        fun missing(needed: Map<Identifier, Int>, available: Map<Identifier, Int>): Map<Identifier, Int> =
            needed.mapValues { (aspect, n) -> n - (available[aspect] ?: 0) }.filterValues { it > 0 }
    }
}
