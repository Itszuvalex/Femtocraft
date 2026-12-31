package com.itszuvalex.femtocraft.host

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.research.TechTreeLayout
import com.mojang.serialization.Codec
import com.mojang.serialization.DataResult
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Optional

/**
 * A talent in one archetype's tree. Hosts unlock those of the Archive tree with talent points ([HostStrains]); those of
 * the other trees belong to hive cores, which gain them by swarming when their team has the [aspects] (DECISIONS D29).
 * A synced datapack entry, `data/<ns>/femtocraft/talent/<path>.json`.
 *
 * @param archetype The tree it is in ([NaniteArchetypes]).
 * @param prerequisites Talents of the same tree to unlock first.
 * @param cost Talent points it takes a host (points come from the team's research, [HostStrains.earned]). Hive cores do not use it.
 * @param aspects The aspects a hive core needs to hold it ([Talents.affordable]). Hosts do not use them.
 * @param exclusiveGroup A strain can have only one talent of a group: a fork, or a row to pick from.
 * @param taught Learned only by studying a rare subject that teaches it ([Talents.learn]), never by swarming or from points.
 * @param name Defaults to the translation `talent.<ns>.<path>` (slashes as dots), the description to `...desc`.
 * @param position Where to draw it in its tree, in layout cells; unset to place it automatically.
 * @param effects What it adds to [TalentStat]s, by stat id (e.g. `"femtocraft:regen_cap": 10`).
 */
data class Talent @JvmOverloads constructor(
    val archetype: String,
    val prerequisites: List<Identifier> = emptyList(),
    val cost: Int = 1,
    val icon: Item = Items.AMETHYST_SHARD,
    val name: Optional<Component> = Optional.empty(),
    val description: Optional<Component> = Optional.empty(),
    val position: Optional<TechTreeLayout.Point> = Optional.empty(),
    val effects: Map<Identifier, Double> = emptyMap(),
    val aspects: Map<Identifier, Int> = emptyMap(),
    val exclusiveGroup: Optional<String> = Optional.empty(),
    val taught: Boolean = false,
) {
    init {
        require(cost >= 0) { "Talent cost must not be negative: $cost" }
    }

    fun iconStack(): ItemStack = ItemStack(icon)

    fun displayName(id: Identifier): Component = name.orElseGet { Component.translatable(translationKey(id)) }

    fun displayDescription(id: Identifier): Component = description.orElseGet { Component.translatable(translationKey(id) + ".desc") }

    companion object {
        @JvmStatic
        fun translationKey(id: Identifier): String = "talent.${id.namespace}.${id.path.replace('/', '.')}"

        private val POINT_CODEC: Codec<TechTreeLayout.Point> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.FLOAT.fieldOf("x").forGetter(TechTreeLayout.Point::x),
                Codec.FLOAT.fieldOf("y").forGetter(TechTreeLayout.Point::y),
            ).apply(i, TechTreeLayout::Point)
        }

        @JvmField
        val CODEC: Codec<Talent> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.STRING.fieldOf("archetype").forGetter(Talent::archetype),
                Identifier.CODEC.listOf().optionalFieldOf("prerequisites", emptyList()).forGetter(Talent::prerequisites),
                Codec.INT.validate { if (it >= 0) DataResult.success(it) else DataResult.error { "cost must not be negative: $it" } }
                    .optionalFieldOf("cost", 1).forGetter(Talent::cost),
                BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("icon", Items.AMETHYST_SHARD).forGetter(Talent::icon),
                ComponentSerialization.CODEC.optionalFieldOf("name").forGetter(Talent::name),
                ComponentSerialization.CODEC.optionalFieldOf("description").forGetter(Talent::description),
                POINT_CODEC.optionalFieldOf("position").forGetter(Talent::position),
                Codec.unboundedMap(Identifier.CODEC, Codec.DOUBLE).optionalFieldOf("effects", emptyMap()).forGetter(Talent::effects),
                Aspects.AMOUNTS_CODEC.optionalFieldOf("aspects", emptyMap()).forGetter(Talent::aspects),
                Codec.STRING.optionalFieldOf("exclusive_group").forGetter(Talent::exclusiveGroup),
                Codec.BOOL.optionalFieldOf("taught", false).forGetter(Talent::taught),
            ).apply(i, ::Talent)
        }
    }
}

/**
 * A number talents change: [base] plus what each counted talent adds ([Talents.stat]). A [TalentStat.Scope.HOST] stat
 * describes the host's body and counts every talent the host has unlocked, in any tree ([HostStats]); a
 * [TalentStat.Scope.LINK] stat describes what a machine makes of its nanites and counts the talents of whoever programs
 * them for it: the strain of the host feeding it ([HostStrains.linkStat]), later the hive it is linked to; a
 * [TalentStat.Scope.HIVE] stat describes a hive and counts its core's talents. Values never go below [min].
 *
 * @param percent Shown as a percentage of 1 (a multiplier) rather than a plain number.
 */
data class TalentStat @JvmOverloads constructor(
    val id: Identifier,
    val scope: Scope,
    val base: Double,
    val min: Double = 0.0,
    val percent: Boolean = false,
) {
    enum class Scope { HOST, LINK, HIVE }

    val displayName: Component get() = Component.translatable("stat.${id.namespace}.${id.path}")

    /** [value] as the stat shows it: a percentage for multipliers, else the number. */
    fun format(value: Double): String = if (percent) "${Math.round(value * 100)}%" else if (value == Math.floor(value)) value.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, value)

    /** What a talent adds, as the stat shows it ("+10", "+25%"). */
    fun formatEffect(amount: Double): String = (if (amount >= 0) "+" else "") + format(amount)
}

/**
 * The stats talents can change, registered in code (talents name them in data). Mods and later features add their
 * own with [register].
 */
object TalentStats {
    private val stats = LinkedHashMap<Identifier, TalentStat>()

    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    // AI-DESIGN: talent-stats
    /** Archive nanites a host's body keeps itself stocked with. */
    @JvmField val REGEN_CAP = register(TalentStat(id("regen_cap"), TalentStat.Scope.HOST, 10.0, min = 1.0))

    /** How fast the body breeds them (1 = one every 10 seconds). */
    @JvmField val REGEN_SPEED = register(TalentStat(id("regen_speed"), TalentStat.Scope.HOST, 1.0, min = 0.1, percent = true))

    /** Hunger paid per bred nanite, as a share of the base cost. */
    @JvmField val REGEN_HUNGER = register(TalentStat(id("regen_hunger"), TalentStat.Scope.HOST, 1.0, percent = true))

    /** Blocks added to how far machines reach to draw from the host. */
    @JvmField val HOST_REACH = register(TalentStat(id("host_reach"), TalentStat.Scope.HOST, 0.0))

    /** Nanites the host's own tank holds. */
    @JvmField val TANK_CAPACITY = register(TalentStat(id("tank_capacity"), TalentStat.Scope.HOST, 100.0, min = 1.0))

    /** Research points an Archive gets for one Archive nanite. */
    @JvmField val RESEARCH_PER_NANITE = register(TalentStat(id("research_per_nanite"), TalentStat.Scope.LINK, 10.0, min = 1.0))

    /** How fast an Archive spends the points of a host's nanites (1 = 5 points a second). */
    @JvmField val RESEARCH_RATE = register(TalentStat(id("research_rate"), TalentStat.Scope.LINK, 1.0, min = 0.2, percent = true))

    // Hives and links to them (DECISIONS D29). The Growth, Fauna, Industry and Energy trees change these; the hives and
    // machines that read them come with plan milestone L1.

    /** How fast a linked machine works. */
    @JvmField val WORK_SPEED = register(TalentStat(id("work_speed"), TalentStat.Scope.LINK, 1.0, min = 0.1, percent = true))

    /** Nanites a linked machine uses, as a share of what it uses without a link. */
    @JvmField val NANITE_COST = register(TalentStat(id("nanite_cost"), TalentStat.Scope.LINK, 1.0, min = 0.1, percent = true))

    /** Machines a hive supports. */
    @JvmField val LINK_CAPACITY = register(TalentStat(id("link_capacity"), TalentStat.Scope.HIVE, 4.0, min = 1.0))

    /** Blocks away a machine can link to a hive. */
    @JvmField val LINK_RANGE = register(TalentStat(id("link_range"), TalentStat.Scope.HIVE, 16.0, min = 1.0))

    /** Blocks around itself in which a hive looks for subjects. */
    @JvmField val STUDY_RADIUS = register(TalentStat(id("study_radius"), TalentStat.Scope.HIVE, 8.0, min = 1.0))

    /** How fast a hive studies. */
    @JvmField val STUDY_SPEED = register(TalentStat(id("study_speed"), TalentStat.Scope.HIVE, 1.0, min = 0.1, percent = true))

    /** How fast a hive breeds nanites. */
    @JvmField val BREED_RATE = register(TalentStat(id("breed_rate"), TalentStat.Scope.HIVE, 1.0, min = 0.1, percent = true))

    /** How long a hive that can swarm waits before it does, as a share of the usual time. */
    @JvmField val SWARM_WINDOW = register(TalentStat(id("swarm_window"), TalentStat.Scope.HIVE, 1.0, min = 0.1, percent = true))

    /** The chance that a swarm's new core takes the hive and the old one is pushed out, before their surroundings count. */
    @JvmField val TAKEOVER = register(TalentStat(id("takeover"), TalentStat.Scope.HIVE, 0.5, percent = true))

    @JvmStatic
    fun register(stat: TalentStat): TalentStat {
        require(stats.putIfAbsent(stat.id, stat) == null) { "Talent stat ${stat.id} registered twice" }
        return stat
    }

    operator fun get(id: Identifier): TalentStat? = stats[id]

    val all: Collection<TalentStat> get() = stats.values
}

/** Where a talent stands for a host. */
enum class TalentState {
    UNLOCKED,

    /** Every prerequisite is unlocked (it may still cost more points than the host has). */
    AVAILABLE,
    LOCKED,
}

/**
 * The talents, usually every one in the [Talents.KEY] registry ([Talents.of]). Pure: the rules for what a host can
 * unlock, and what talents add to stats, testable without a game.
 */
class Talents(val all: Map<Identifier, Talent>) {
    operator fun get(id: Identifier): Talent? = all[id]

    fun inArchetype(archetype: String): Map<Identifier, Talent> = all.filterValues { it.archetype.equals(archetype, ignoreCase = true) }

    private val layouts = HashMap<String, TechTreeLayout.Result>()

    /** [archetype]'s tree laid out, computed once. */
    fun layout(archetype: String): TechTreeLayout.Result = synchronized(layouts) {
        layouts.getOrPut(archetype.lowercase()) {
            val tree = inArchetype(archetype)
            TechTreeLayout.layoutGraph(tree.mapValues { it.value.prerequisites }, tree.mapNotNull { (id, t) -> t.position.orElse(null)?.let { id to it } }.toMap())
        }
    }

    /** @return Null for an unknown id. */
    fun state(id: Identifier, strain: HostStrain): TalentState? {
        val talent = all[id] ?: return null
        val unlocked = strain.talents(talent.archetype)
        return when {
            id in unlocked -> TalentState.UNLOCKED
            talent.prerequisites.all { it in unlocked && all[it]?.archetype.equals(talent.archetype, ignoreCase = true) } -> TalentState.AVAILABLE
            else -> TalentState.LOCKED
        }
    }

    /** Points [strain] has spent: the cost of each unlocked talent that still exists. */
    fun spent(strain: HostStrain): Int = strain.unlocked.values.sumOf { ids -> ids.sumOf { all[it]?.cost ?: 0 } }

    /** Why [strain] cannot unlock [id] with [earned] points, or null if it can. */
    fun refusal(id: Identifier, strain: HostStrain, earned: Int): Refusal? {
        val talent = all[id] ?: return Refusal.UNKNOWN
        if (NaniteArchetypes.byId(talent.archetype) == null) return Refusal.UNKNOWN
        return when (state(id, strain)) {
            TalentState.UNLOCKED -> Refusal.ALREADY_UNLOCKED
            TalentState.LOCKED, null -> Refusal.LOCKED
            TalentState.AVAILABLE -> when {
                talent.taught -> Refusal.TAUGHT
                excludedBy(id, strain.talents(talent.archetype)) != null -> Refusal.EXCLUDED
                earned - spent(strain) < talent.cost -> Refusal.NO_POINTS
                else -> null
            }
        }
    }

    enum class Refusal { UNKNOWN, ALREADY_UNLOCKED, LOCKED, NO_POINTS, EXCLUDED, TAUGHT }

    /** The talent among [held] that rules [id] out by sharing its exclusive group, if any. */
    fun excludedBy(id: Identifier, held: Collection<Identifier>): Identifier? {
        val group = all[id]?.exclusiveGroup?.orElse(null) ?: return null
        return held.firstOrNull { it != id && all[it]?.exclusiveGroup?.orElse(null) == group }
    }

    /** The aspects [talents] need together. */
    fun aspectsUsed(talents: Collection<Identifier>): Map<Identifier, Int> = Aspects.sum(talents.mapNotNull { all[it]?.aspects })

    /**
     * The talents a hive core of [archetype] that has [held] could gain by swarming, in id order: every prerequisite is
     * held, no talent it has excludes it, and with it the core's talents together use no more of any aspect than the
     * team has ([teamAspects]). Aspects are a level, not a currency, so every core gets the whole amount. A core already
     * past its team's aspects (caught or traded from another team) can gain nothing until they catch up.
     */
    fun affordable(archetype: String, held: Collection<Identifier>, teamAspects: Map<Identifier, Int>): List<Identifier> =
        inArchetype(archetype).filter { (id, talent) ->
            !talent.taught && id !in held && held.containsAll(talent.prerequisites) && excludedBy(id, held) == null &&
                Aspects.missing(aspectsUsed(held + id), teamAspects).isEmpty()
        }.keys.sorted()

    /**
     * [held] with [id] added, for a hive core of [archetype] that studied a subject teaching it; null if the core does
     * not learn it: it is not a taught talent of that archetype, the core has it, or one it has excludes it. Taught talents
     * use no aspects, so this does not depend on the team.
     */
    fun learn(id: Identifier, archetype: String, held: Collection<Identifier>): List<Identifier>? {
        val talent = all[id] ?: return null
        if (!talent.taught || !talent.archetype.equals(archetype, ignoreCase = true) || id in held || excludedBy(id, held) != null) return null
        return (held + id).sorted()
    }

    /** [id] and everything that has to be had before it. */
    fun path(id: Identifier): Set<Identifier> {
        val out = LinkedHashSet<Identifier>()
        fun visit(t: Identifier) {
            if (t in all && out.add(t)) all.getValue(t).prerequisites.forEach(::visit)
        }
        visit(id)
        return out
    }

    /** [strain] with [id] unlocked, or null if it cannot be ([refusal]). */
    fun unlock(id: Identifier, strain: HostStrain, earned: Int): HostStrain? =
        if (refusal(id, strain, earned) != null) null else strain.with(all.getValue(id).archetype, strain.talents(all.getValue(id).archetype) + id)

    /**
     * [stat] counting [talents]: its base plus each one's effect on it (talents that no longer exist add nothing),
     * at least the stat's minimum.
     */
    fun stat(stat: TalentStat, talents: Collection<Identifier>): Double =
        maxOf(stat.min, stat.base + talents.sumOf { all[it]?.effects?.get(stat.id) ?: 0.0 })

    /**
     * Data errors: unknown archetypes, stats, aspects or prerequisites, prerequisites or exclusive groups across trees,
     * taught talents that need aspects or prerequisites, talents that need two of one group, and cycles.
     *
     * @param aspects The aspects there are; null leaves them unchecked.
     */
    fun problems(aspects: Set<Identifier>? = null): List<String> {
        val out = ArrayList<String>()
        for ((id, t) in all) {
            if (NaniteArchetypes.byId(t.archetype) == null) out += "$id: unknown archetype ${t.archetype}"
            if (aspects != null) for (a in t.aspects.keys) if (a !in aspects) out += "$id: unknown aspect $a"
            if (t.taught && (t.aspects.isNotEmpty() || t.prerequisites.isNotEmpty())) out += "$id: a taught talent cannot need aspects or prerequisites"
            for ((group, members) in path(id).groupBy { all.getValue(it).exclusiveGroup.orElse(null) }) {
                if (group != null && members.size > 1) out += "$id: can never be had, it needs ${members.sorted().joinToString(" and ")} of exclusive group $group"
            }
            for (s in t.effects.keys) if (TalentStats[s] == null) out += "$id: unknown stat $s"
            for (p in t.prerequisites) {
                val pre = all[p]
                if (pre == null) out += "$id: unknown prerequisite $p"
                else if (!pre.archetype.equals(t.archetype, ignoreCase = true)) out += "$id: prerequisite $p is in another tree (${pre.archetype})"
            }
        }
        for ((group, members) in all.entries.groupBy { it.value.exclusiveGroup.orElse(null) }) {
            val trees = members.map { it.value.archetype.lowercase() }.distinct().sorted()
            if (group != null && trees.size > 1) out += "exclusive group $group is split across trees: ${trees.joinToString()}"
        }
        val visiting = HashSet<Identifier>()
        val done = HashSet<Identifier>()
        fun visit(id: Identifier): Boolean {
            if (id in done) return false
            if (!visiting.add(id)) return true
            val cycle = all[id]?.prerequisites?.any(::visit) == true
            visiting -= id
            done += id
            return cycle
        }
        for (id in all.keys.sorted()) if (id !in done && visit(id)) out += "$id: prerequisite cycle"
        return out
    }

    companion object {
        @JvmField
        val EMPTY = Talents(emptyMap())

        @JvmField
        val KEY: ResourceKey<Registry<Talent>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "talent"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Talent.CODEC, rules = ::Talents, problems = { talents, access ->
            talents.problems(Aspects.REGISTRY.of(access).all.keys)
        })

        /** The talents in [access] (the server's, or a client level's). */
        @JvmStatic
        fun of(access: RegistryAccess): Talents = REGISTRY.of(access)
    }
}
