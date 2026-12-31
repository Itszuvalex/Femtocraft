package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.research.Technologies
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.ItemStackTemplate
import net.minecraft.world.item.crafting.Ingredient
import java.util.Optional
import kotlin.math.pow

/** One stretch of an integration. At its end the integration may slip. @param kind What it is called: the translation `integration.phase.<ns>.<path>`. */
data class IntegrationPhase(val kind: Identifier, val ticks: Int) {
    val displayName: Component get() = Component.translatable("integration.phase.${kind.namespace}.${kind.path}")

    companion object {
        @JvmField
        val CODEC: Codec<IntegrationPhase> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.fieldOf("kind").forGetter(IntegrationPhase::kind),
                ExtraCodecs.POSITIVE_INT.fieldOf("ticks").forGetter(IntegrationPhase::ticks),
            ).apply(i, ::IntegrationPhase)
        }
    }
}

/**
 * Something an integration table can make (DECISIONS D30). A synced datapack entry,
 * `data/<ns>/femtocraft/integration/<path>.json`.
 *
 * @param input The item on the table; one is used.
 * @param catalysts One item on a [CatalystStandBlockEntity] for each.
 * @param microstructures Drunk from vessels nearby.
 * @param nanites Archetype id to amount.
 * @param phases Its course; the power, nanites and microstructures are spent evenly over it.
 * @param result What it makes, unless it is a [weave].
 * @param weave What it adds to the input ([Weaves]), which stays the same item otherwise.
 * @param instability Its own part of the risk, in percent ([Stability]).
 * @param technology Must be researched by the table's team.
 */
data class Integration(
    val input: Ingredient,
    val catalysts: List<Ingredient>,
    val microstructures: Map<Identifier, Int>,
    val power: Int,
    val nanites: Map<String, Int>,
    val phases: List<IntegrationPhase>,
    val result: Optional<ItemStackTemplate>,
    val weave: Optional<Identifier>,
    val instability: Int,
    val technology: Optional<Identifier>,
) {
    val ticks: Int = phases.sumOf { it.ticks }

    /** The phase that tick [tick] is in: its number and the tick at which it ends. */
    fun phaseAt(tick: Int): Pair<Int, Int> {
        var end = 0
        for ((i, phase) in phases.withIndex()) {
            end += phase.ticks
            if (tick < end) return i to end
        }
        return phases.size to end
    }

    /** Whether [stack] can be put on the table for this: not if it has the weave already. */
    fun takes(stack: ItemStack): Boolean = input.test(stack) && weave.map { !Weaves.has(stack, it) }.orElse(true)

    /** What becomes of [stack]. */
    fun make(stack: ItemStack): ItemStack = weave.map { Weaves.added(stack, it) }.orElseGet { result.map { it.create() }.orElse(ItemStack.EMPTY) }

    companion object {
        @JvmField
        val CODEC: Codec<Integration> = RecordCodecBuilder.create { i ->
            i.group(
                Ingredient.CODEC.fieldOf("input").forGetter(Integration::input),
                Ingredient.CODEC.listOf().fieldOf("catalysts").forGetter(Integration::catalysts),
                Microstructures.AMOUNTS_CODEC.optionalFieldOf("microstructures", emptyMap()).forGetter(Integration::microstructures),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("power", 0).forGetter(Integration::power),
                Codec.unboundedMap(Codec.STRING, ExtraCodecs.POSITIVE_INT).optionalFieldOf("nanites", emptyMap()).forGetter(Integration::nanites),
                IntegrationPhase.CODEC.listOf(1, 16).fieldOf("phases").forGetter(Integration::phases),
                ItemStackTemplate.CODEC.optionalFieldOf("result").forGetter(Integration::result),
                Identifier.CODEC.optionalFieldOf("weave").forGetter(Integration::weave),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("instability", 0).forGetter(Integration::instability),
                Identifier.CODEC.optionalFieldOf("technology").forGetter(Integration::technology),
            ).apply(i, ::Integration)
        }
    }
}

/**
 * How steady a table is, in percent of the chance that an integration there slips. Each part is shown to players.
 *
 * @param base The integration's own.
 * @param vessels Kinds of microstructure in vessels nearby that it has no use for.
 * @param catalysts Things on stands nearby that it has no use for.
 * @param weaves Weaves the item has already.
 * @param crystals Steadying blocks nearby ([ArtsContent.STEADIES]).
 * @param hives Founded hives of the team nearby.
 */
data class Stability(val base: Int = 0, val vessels: Int = 0, val catalysts: Int = 0, val weaves: Int = 0, val crystals: Int = 0, val hives: Int = 0) {
    val instability: Int get() = Integrations.instability(this)

    companion object {
        @JvmField
        val CODEC: Codec<Stability> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.INT.fieldOf("base").forGetter(Stability::base), Codec.INT.fieldOf("vessels").forGetter(Stability::vessels),
                Codec.INT.fieldOf("catalysts").forGetter(Stability::catalysts), Codec.INT.fieldOf("weaves").forGetter(Stability::weaves),
                Codec.INT.fieldOf("crystals").forGetter(Stability::crystals), Codec.INT.fieldOf("hives").forGetter(Stability::hives),
            ).apply(i, ::Stability)
        }
    }
}

/** Every [Integration] and their rules, which are pure. */
class Integrations(val all: Map<Identifier, Integration>) {
    operator fun get(id: Identifier): Integration? = all[id]

    /** Whether anything can be made of [stack]. */
    fun isInput(stack: ItemStack): Boolean = !stack.isEmpty && all.values.any { it.takes(stack) }

    /** What can be made of [stack] with the technologies [researched], the one [offered] fits best first. */
    fun options(stack: ItemStack, offered: List<ItemStack>, researched: (Identifier) -> Boolean): List<Identifier> {
        if (stack.isEmpty) return emptyList()
        return all.filterValues { it.takes(stack) && it.technology.map(researched).orElse(true) }
            .mapValues { (_, i) -> match(i.catalysts, offered) { ingredient, item -> ingredient.test(item) }.count { it != null } to i.catalysts.size }
            .entries.sortedWith(compareBy({ if (it.value.first == it.value.second) 0 else 1 }, { -it.value.first }, { it.key })).map { it.key }
    }

    fun problems(microstructures: Microstructures, technologies: Technologies): List<String> = all.toSortedMap().flatMap { (id, integration) ->
        buildList {
            if (integration.result.isPresent == integration.weave.isPresent) add("needs either a result or a weave")
            integration.weave.ifPresent { if (Weaves[it] == null) add("unknown weave $it") }
            for (m in integration.microstructures.keys) if (microstructures[m] == null) add("unknown microstructure $m")
            for (a in integration.nanites.keys) if (NaniteArchetypes.byId(a) == null) add("unknown archetype $a")
            integration.technology.ifPresent { if (technologies[it] == null) add("unknown technology $it") }
        }.map { "$id: $it" }
    }

    companion object {
        // AI-DESIGN: arts-risk
        const val PER_VESSEL = 2
        const val PER_CATALYST = 5
        const val PER_WEAVE = 5
        const val PER_CRYSTAL = 3
        const val MAX_CRYSTALS = 8
        const val PER_HIVE = 5
        const val MAX_HIVES = 2

        @JvmField
        val KEY: ResourceKey<Registry<Integration>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "integration"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Integration.CODEC, rules = ::Integrations, problems = { rules, access ->
            rules.problems(Microstructures.REGISTRY.of(access), TechTree.of(access))
        })

        /** How likely an integration is to slip in all, in percent: 0 for a steady one. */
        fun instability(s: Stability): Int = (s.base + s.vessels * PER_VESSEL + s.catalysts * PER_CATALYST + s.weaves * PER_WEAVE -
            minOf(s.crystals, MAX_CRYSTALS) * PER_CRYSTAL - minOf(s.hives, MAX_HIVES) * PER_HIVE).coerceIn(0, 100)

        /** The chance to slip at the end of one of [phases] phases, for a chance of [instability] percent over them all. */
        fun slipChance(instability: Int, phases: Int): Double = when {
            instability <= 0 || phases <= 0 -> 0.0
            instability >= 100 -> 1.0
            else -> 1 - (1 - instability / 100.0).pow(1.0 / phases)
        }

        /** The share of slips that destroy the item too: as shaky as the table is. */
        fun ruinShare(instability: Int): Double = instability.coerceIn(0, 100) / 100.0

        /** The chance that an integration ends by destroying the item, in percent. */
        fun ruinPercent(instability: Int): Int = Math.round(instability * ruinShare(instability)).toInt()

        /** How much of [cost] has been spent by the end of tick [tick] of [total]: evenly, and all of it by the last. */
        fun due(cost: Int, tick: Int, total: Int): Int = if (tick >= total) cost else (cost.toLong() * tick.coerceAtLeast(0) / total).toInt()

        /**
         * Gives every one of [wanted] an [offered] thing of its own that it [fits], as many as can be.
         *
         * @return For each wanted thing, the index of what it got, or null.
         */
        fun <W, O> match(wanted: List<W>, offered: List<O>, fits: (W, O) -> Boolean): List<Int?> {
            val holder = arrayOfNulls<Int>(offered.size)
            fun place(w: Int, tried: BooleanArray): Boolean {
                for (o in offered.indices) {
                    if (tried[o] || !fits(wanted[w], offered[o])) continue
                    tried[o] = true
                    val now = holder[o]
                    if (now == null || place(now, tried)) {
                        holder[o] = w
                        return true
                    }
                }
                return false
            }
            for (w in wanted.indices) place(w, BooleanArray(offered.size))
            return wanted.indices.map { w -> holder.indexOf(w).takeIf { it >= 0 } }
        }
    }
}
