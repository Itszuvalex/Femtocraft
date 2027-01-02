package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.hive.HiveSubjects
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.api.match.MatcherIndex
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.OwnableEntity
import net.minecraft.world.entity.animal.Bucketable
import net.minecraft.world.entity.animal.equine.AbstractHorse
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player

/**
 * What a dismantling plate makes of an item or a creature (DECISIONS D30). A synced datapack entry,
 * `data/<ns>/femtocraft/dissolution/<path>.json`.
 *
 * @param match The items and entity types it is about; the most specific entry applies.
 * @param microstructures What one of them leaves.
 * @param subjects The hive subjects it belongs to: a team knows how to take it apart once its hives have discovered any of
 * them. A plate leaves alone what its team does not know.
 * @param ticks How long one takes.
 */
data class Dissolution @JvmOverloads constructor(
    val match: Matcher,
    val microstructures: Map<Identifier, Int>,
    val subjects: List<Identifier>,
    val ticks: Int = DEFAULT_TICKS,
) {
    /** All that one of them leaves together. */
    val size: Int = microstructures.values.sum()

    fun isKnown(discovered: Set<Identifier>): Boolean = subjects.any { it in discovered }

    companion object {
        // AI-DESIGN: arts-numbers
        const val DEFAULT_TICKS = 40

        @JvmField
        val CODEC: Codec<Dissolution> = RecordCodecBuilder.create { i ->
            i.group(
                Matcher.CODEC.fieldOf("match").forGetter(Dissolution::match),
                Microstructures.AMOUNTS_CODEC.fieldOf("microstructures").forGetter(Dissolution::microstructures),
                Identifier.CODEC.listOf().fieldOf("subjects").forGetter(Dissolution::subjects),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("ticks", DEFAULT_TICKS).forGetter(Dissolution::ticks),
            ).apply(i, ::Dissolution)
        }
    }
}

/** Every [Dissolution], and which one something in a plate has. */
class Dissolutions(val all: Map<Identifier, Dissolution>) {
    val index = MatcherIndex(all, Dissolution::match)

    /** What [entity] would leave, or null if it leaves nothing or must not be harmed ([isSpared]). */
    fun of(entity: Entity): Dissolution? = when {
        !entity.isAlive || isSpared(entity) -> null
        entity is ItemEntity -> index.forItem(entity.item)?.entry
        entity is LivingEntity -> index.forEntity(entity.type)?.entry
        else -> null
    }

    fun problems(subjects: HiveSubjects, microstructures: Microstructures): List<String> = all.toSortedMap().flatMap { (id, d) ->
        buildList {
            addAll(d.match.problems())
            if (d.match.blocks.isNotEmpty() || d.match.blockTags.isNotEmpty()) add("matches blocks, which cannot fall into a plate: name their items")
            if (d.microstructures.isEmpty()) add("leaves nothing")
            if (d.size > DismantlingPlateBlockEntity.CAPACITY) add("leaves more than a plate holds")
            for (m in d.microstructures.keys) if (microstructures[m] == null) add("unknown microstructure $m")
            if (d.subjects.isEmpty()) add("no subject makes it known")
            for (s in d.subjects) if (subjects[s] == null) add("unknown hive subject $s")
        }.map { "$id: $it" }
    } + index.ties()

    companion object {
        @JvmField
        val KEY: ResourceKey<Registry<Dissolution>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "dissolution"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Dissolution.CODEC, rules = ::Dissolutions, problems = { d, access ->
            d.problems(HiveSubjects.REGISTRY.of(access), Microstructures.REGISTRY.of(access))
        })

        /** Whatever the data says, a plate never takes players, anyone's animal, a named one, one kept in a bucket, or what carries a player. */
        @JvmStatic
        fun isSpared(entity: Entity): Boolean =
            entity is Player || entity.hasCustomName() && entity !is ItemEntity || entity is OwnableEntity && entity.ownerReference != null ||
                entity is AbstractHorse && entity.isTamed || entity is Bucketable && entity.fromBucket() || entity.indirectPassengers.any { it is Player }
    }
}
