package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.api.match.MatcherIndex
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.item.ItemStack

/**
 * Items a hive breeds nanites from (DECISIONS D29). A synced datapack entry, `data/<ns>/femtocraft/hive_food/<path>.json`.
 * Energy hives eat none: they draw power ([HiveBlockEntity.POWER_PER_NANITE]).
 *
 * @param archetype The archetype whose hives eat it.
 * @param match The items it is about.
 * @param nanites How many nanites one item makes.
 */
data class HiveFood(val archetype: String, val match: Matcher, val nanites: Int) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveFood> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.STRING.fieldOf("archetype").forGetter(HiveFood::archetype),
                Matcher.CODEC.fieldOf("match").forGetter(HiveFood::match),
                ExtraCodecs.POSITIVE_INT.fieldOf("nanites").forGetter(HiveFood::nanites),
            ).apply(i, ::HiveFood)
        }
    }
}

/** What each archetype's hives eat. Two archetypes may eat the same item. */
class HiveFoods(val all: Map<Identifier, HiveFood>) {
    private val byArchetype = all.entries.groupBy { it.value.archetype.lowercase() }
        .mapValues { (_, entries) -> MatcherIndex(entries.associate { it.key to it.value }, HiveFood::match) }

    /** How many nanites one of [stack] makes in a hive of [archetype]; 0 if it does not eat it. */
    fun nanites(archetype: String, stack: ItemStack): Int = byArchetype[archetype.lowercase()]?.forItem(stack)?.entry?.nanites ?: 0

    fun problems(): List<String> = all.toSortedMap().flatMap { (id, food) ->
        food.match.problems().map { "$id: $it" } + if (NaniteArchetypes.byId(food.archetype) == null) listOf("$id: unknown archetype ${food.archetype}") else emptyList()
    } + byArchetype.values.flatMap { it.ties() }

    companion object {
        @JvmField
        val KEY: ResourceKey<Registry<HiveFood>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "hive_food"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, HiveFood.CODEC, rules = ::HiveFoods, problems = { foods, _ -> foods.problems() })
    }
}
