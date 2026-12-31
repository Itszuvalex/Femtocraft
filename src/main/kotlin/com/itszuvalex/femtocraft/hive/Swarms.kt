package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import net.minecraft.resources.Identifier
import net.minecraft.util.RandomSource
import java.util.UUID

/**
 * The rules of swarming (DECISIONS D29): when a hive's core could gain a talent, which one its copy gets, and which of the
 * two keeps the hive. Pure; [HiveBlockEntity] does the waiting and the pushing out. All numbers are first guesses.
 */
object Swarms {
    // AI-DESIGN: swarm-numbers
    /** A hive that can swarm does so after between these many ticks (2 to 10 minutes), times [TalentStats.SWARM_WINDOW]. */
    const val MIN_WAIT = 2 * 60 * 20
    const val MAX_WAIT = 10 * 60 * 20

    /** The technology that lets a team choose which talent a swarm brings ([HiveBlockEntity.choose]). */
    // AI-DESIGN: hive-technologies
    @JvmField
    val GUIDED: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "guided_swarms")

    /** Ticks a pushed-out core lives without a hive (20 minutes). */
    const val LOOSE_TICKS = 20 * 60 * 20

    /** Experience points for a pushed-out core: this much, and more for each talent it holds. */
    const val EXPERIENCE = 10
    const val EXPERIENCE_PER_TALENT = 5

    /** Chance that a swarm takes any talent it could, whatever it leans to. */
    const val WILD_CHANCE = .05

    /** How much a talent that is all about what is around the hive, or what its core has studied, outweighs one that is not. */
    const val AROUND_WEIGHT = 4.0
    const val HISTORY_WEIGHT = 2.0

    /** What each study after the first adds to a subject's part in the history, and how many of them count. */
    private const val REPEAT_WEIGHT = .1
    private const val REPEATS = 10

    /** How far a temperament can lean on an aspect, either way, and how much it changes with each swarm. */
    const val MAX_BIAS = .5f
    private const val DRIFT = .1f

    /** How much a perfect fit with the surroundings changes the chance to keep the hive, and the bounds of that chance. */
    private const val FIT_WEIGHT = .5
    private const val MIN_STAY = .1
    private const val MAX_STAY = .9

    /** The experience a player gets for [core] once it is pushed out. */
    fun experience(core: HiveCore): Int = EXPERIENCE + EXPERIENCE_PER_TALENT * core.talents.size

    /** The talents [core] could gain by swarming, given what its team has discovered. An Archive core never swarms. */
    fun choices(core: HiveCore, teamAspects: Map<Identifier, Int>, talents: Talents): List<Identifier> =
        if (core.isUnfounded) emptyList() else talents.affordable(core.archetype, core.talents, teamAspects)

    /** Ticks until a core that has just become able to swarm does. */
    fun wait(core: HiveCore, talents: Talents, random: RandomSource): Int =
        maxOf(1, ((MIN_WAIT + random.nextInt(MAX_WAIT - MIN_WAIT + 1)) * core.stat(TalentStats.SWARM_WINDOW, talents)).toInt())

    /** Each aspect's share (together 1) of [subjects], given how much each subject counts. Empty if there are none. */
    fun shares(subjects: Map<Identifier, Double>, all: HiveSubjects): Map<Identifier, Double> {
        val sum = HashMap<Identifier, Double>()
        for ((id, weight) in subjects) for ((aspect, n) in all[id]?.aspects.orEmpty()) sum.merge(aspect, n * weight, Double::plus)
        val total = sum.values.sum()
        return if (total <= 0.0) emptyMap() else sum.mapValues { it.value / total }
    }

    /** The aspects of what [core] has studied: first studies count most, repeats a little. */
    fun history(core: HiveCore, all: HiveSubjects): Map<Identifier, Double> =
        shares(core.studied.mapValues { 1.0 + REPEAT_WEIGHT * (it.value - 1).coerceIn(0, REPEATS) }, all)

    /** How well [talent] goes with aspects in these [shares], from 0 to 1. */
    fun fit(talent: Talent, shares: Map<Identifier, Double>): Double {
        val total = talent.aspects.values.sum()
        return if (total == 0) 0.0 else talent.aspects.entries.sumOf { (aspect, n) -> n * (shares[aspect] ?: 0.0) } / total
    }

    /**
     * How likely each of [choices] is, against the others: every one has a chance, and more the better it goes with what is
     * around the hive ([around], [shares]) and what the core has studied, bent by the core's temperament.
     */
    fun weights(core: HiveCore, choices: List<Identifier>, around: Map<Identifier, Double>, all: HiveSubjects, talents: Talents): Map<Identifier, Double> {
        val history = history(core, all)
        return choices.associateWith { id ->
            val talent = talents[id] ?: return@associateWith 0.0
            val total = talent.aspects.values.sum()
            val bias = if (total == 0) 0.0 else talent.aspects.entries.sumOf { (aspect, n) -> n * (core.temperament[aspect] ?: 0f).toDouble() } / total
            (1.0 + AROUND_WEIGHT * fit(talent, around) + HISTORY_WEIGHT * fit(talent, history)) * (1.0 + bias)
        }
    }

    /** One of [weights]' talents, or null if there are none. Now and then a wild one ([WILD_CHANCE]): any, all alike. */
    fun pick(weights: Map<Identifier, Double>, random: RandomSource): Identifier? {
        val ids = weights.keys.sorted()
        if (ids.isEmpty()) return null
        val total = weights.values.sum()
        if (total <= 0.0 || random.nextDouble() < WILD_CHANCE) return ids[random.nextInt(ids.size)]
        var at = random.nextDouble() * total
        for (id in ids) {
            at -= weights.getValue(id)
            if (at < 0) return id
        }
        return ids.last()
    }

    /** The copy of [core] that a swarm makes: one generation on, with [talent], and a temperament a little its own. */
    fun copy(core: HiveCore, talent: Identifier, random: RandomSource): HiveCore = core.copy(
        id = UUID(random.nextLong(), random.nextLong()),
        talents = (core.talents + talent).distinct().sorted(),
        generation = core.generation + 1,
        parent = core.id,
        inherited = core.studied.size,
        temperament = core.temperament.toSortedMap().mapValues { (_, bias) -> (bias + random.nextGaussian().toFloat() * DRIFT).coerceIn(-MAX_BIAS, MAX_BIAS) },
        expiresAt = null,
    )

    /** A new strain's temperament: a small bias for or against each of [aspects]. */
    fun temperament(aspects: Collection<Identifier>, random: RandomSource): Map<Identifier, Float> =
        aspects.toSortedSet().associateWith { (random.nextFloat() * 2 - 1) * MAX_BIAS / 2 }

    /** The aspects that matter to cores of [archetype]: those its talents need. */
    fun aspectsOf(archetype: String, talents: Talents): Set<Identifier> = talents.inArchetype(archetype).values.flatMapTo(HashSet()) { it.aspects.keys }

    /**
     * The chance that [copy] takes the hive and [core] is pushed out, rather than the other way around: the hive's
     * [TalentStats.TAKEOVER], more if the copy's talents go better with what is around the hive.
     */
    fun takeover(core: HiveCore, copy: HiveCore, around: Map<Identifier, Double>, talents: Talents): Double {
        fun fits(c: HiveCore) = c.talents.mapNotNull { talents[it] }.filter { it.aspects.isNotEmpty() }.map { fit(it, around) }.ifEmpty { listOf(0.0) }.average()
        return (core.stat(TalentStats.TAKEOVER, talents) + FIT_WEIGHT * (fits(copy) - fits(core))).coerceIn(MIN_STAY, MAX_STAY)
    }
}
