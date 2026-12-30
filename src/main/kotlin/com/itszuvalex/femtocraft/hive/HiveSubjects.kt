package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.api.match.MatcherIndex
import com.itszuvalex.itszulib.team.Knowledge
import com.itszuvalex.itszulib.team.TeamKnowledge
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Registry
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.entity.player.Player
import net.neoforged.bus.api.IEventBus
import java.util.Optional

/**
 * Something hives study (DECISIONS D29). A synced datapack entry, `data/<ns>/femtocraft/hive_subject/<path>.json`.
 *
 * @param match The blocks, entity types and items it is about; when several subjects match, the most specific applies.
 * @param studiedBy The archetypes whose hives study it ([NaniteArchetypes]).
 * @param founds The archetype an Archive core becomes when it studies this first (it must be in [studiedBy] too).
 * @param studyTime Ticks one study takes at normal speed.
 * @param aspects What a team's aspects grow by when one of its hives first studies this.
 * @param teaches A [com.itszuvalex.femtocraft.host.Talent.taught] talent that the core which finishes a study of this learns at once
 * ([Talents.learn]). Meant for a few rare subjects.
 * @param requires Talents a core must have to study it.
 */
data class HiveSubject @JvmOverloads constructor(
    val match: Matcher,
    val studiedBy: List<String>,
    val founds: Optional<String> = Optional.empty(),
    val studyTime: Int = DEFAULT_STUDY_TIME,
    val aspects: Map<Identifier, Int> = emptyMap(),
    val teaches: Optional<Identifier> = Optional.empty(),
    val requires: List<Identifier> = emptyList(),
) {
    fun isStudiedBy(archetype: String): Boolean = studiedBy.any { it.equals(archetype, ignoreCase = true) }

    companion object {
        const val DEFAULT_STUDY_TIME = 600

        @JvmField
        val CODEC: Codec<HiveSubject> = RecordCodecBuilder.create { i ->
            i.group(
                Matcher.CODEC.fieldOf("match").forGetter(HiveSubject::match),
                Codec.STRING.listOf().fieldOf("studied_by").forGetter(HiveSubject::studiedBy),
                Codec.STRING.optionalFieldOf("founds").forGetter(HiveSubject::founds),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("study_time", DEFAULT_STUDY_TIME).forGetter(HiveSubject::studyTime),
                Aspects.AMOUNTS_CODEC.optionalFieldOf("aspects", emptyMap()).forGetter(HiveSubject::aspects),
                Identifier.CODEC.optionalFieldOf("teaches").forGetter(HiveSubject::teaches),
                Identifier.CODEC.listOf().optionalFieldOf("requires", emptyList()).forGetter(HiveSubject::requires),
            ).apply(i, ::HiveSubject)
        }
    }
}

/**
 * The subjects, usually every one in the [HiveSubjects.KEY] registry (`HiveSubjects.REGISTRY.of(registryAccess)`):
 * which one a block, entity or item is ([index]), and who can study it. Pure except for [index].
 */
class HiveSubjects(val all: Map<Identifier, HiveSubject>) {
    /** Finds the subject a block, entity type or item is, the most specific first. */
    val index = MatcherIndex(all, HiveSubject::match)

    operator fun get(id: Identifier): HiveSubject? = all[id]

    fun studiedBy(archetype: String): Map<Identifier, HiveSubject> = all.filterValues { it.isStudiedBy(archetype) }

    /** Whether a core of [archetype] holding [talents] can study [id]. */
    fun canStudy(id: Identifier, archetype: String, talents: Collection<Identifier>): Boolean {
        val subject = all[id] ?: return false
        return subject.isStudiedBy(archetype) && talents.containsAll(subject.requires)
    }

    /** The aspects of all of [subjects] together; ids that are no longer subjects add nothing. */
    fun aspects(subjects: Collection<Identifier>): Map<Identifier, Int> = Aspects.sum(subjects.toSet().mapNotNull { all[it]?.aspects })

    /**
     * Data errors: unknown archetypes, aspects or talents, a founding subject that an Archive core does not study (or the
     * reverse), talents taught or required across archetypes, taught talents that nothing teaches, and talents whose
     * aspects no set of subjects could ever provide.
     */
    fun problems(aspects: Aspects, talents: Talents): List<String> {
        val out = ArrayList<String>()
        val archive = NaniteArchetypes.ARCHIVE.id
        for ((id, s) in all.toSortedMap()) {
            if (s.studiedBy.isEmpty()) out += "$id: studied by no archetype"
            for (a in s.studiedBy) if (NaniteArchetypes.byId(a) == null) out += "$id: unknown archetype $a"
            val founds = s.founds.orElse(null)
            when {
                founds == null -> if (s.isStudiedBy(archive)) out += "$id: an Archive core studies it but it founds nothing"
                NaniteArchetypes.byId(founds) == null || founds.equals(archive, ignoreCase = true) -> out += "$id: founds unknown archetype $founds"
                !s.isStudiedBy(archive) -> out += "$id: founds $founds but no Archive core studies it"
            }
            for (a in s.aspects.keys) if (aspects[a] == null) out += "$id: unknown aspect $a"
            s.teaches.ifPresent { t ->
                val talent = talents[t]
                if (talent == null) out += "$id: teaches unknown talent $t"
                else {
                    if (!talent.taught) out += "$id: teaches $t, which is not a taught talent"
                    if (!s.isStudiedBy(talent.archetype)) out += "$id: teaches $t, but no ${talent.archetype} core studies it"
                }
            }
            for (r in s.requires) {
                val talent = talents[r]
                if (talent == null) out += "$id: requires unknown talent $r"
                else if (!s.isStudiedBy(talent.archetype)) out += "$id: requires $r, but no ${talent.archetype} core studies it"
            }
        }
        val taught = all.values.mapNotNullTo(HashSet()) { it.teaches.orElse(null) }
        val total = aspects(all.keys)
        for ((id, t) in talents.all.toSortedMap()) {
            if (t.taught && id !in taught) out += "$id: a taught talent that no subject teaches"
            if (t.archetype.equals(archive, ignoreCase = true)) continue
            val short = Aspects.missing(talents.aspectsUsed(talents.path(id)), total)
            if (short.isNotEmpty()) out += "$id: needs more aspects than every subject gives, missing $short"
        }
        return out
    }

    companion object {
        @JvmField
        val KEY: ResourceKey<Registry<HiveSubject>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "hive_subject"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, HiveSubject.CODEC, rules = ::HiveSubjects, problems = { subjects, access ->
            subjects.problems(Aspects.REGISTRY.of(access), Talents.of(access)) +
                subjects.all.toSortedMap().flatMap { (id, s) -> s.match.problems().map { "$id: $it" } } + subjects.index.ties()
        })
    }
}

/**
 * What a team has discovered: the subjects its hives have studied, kept as ItszuLib team knowledge ([CATEGORY]). The
 * team's aspects are worked out from them each time and never stored, so changed data applies to teams that
 * discovered things before the change.
 */
object Discoveries {
    /** The [TeamKnowledge] category of discovered subjects. */
    @JvmField
    val CATEGORY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "subject")

    @JvmStatic
    fun subjects(knowledge: Knowledge): Set<Identifier> = knowledge.known(CATEGORY)

    /** The aspects a team with [knowledge] has. */
    @JvmStatic
    fun aspects(knowledge: Knowledge, subjects: HiveSubjects): Map<Identifier, Int> = subjects.aspects(subjects(knowledge))

    /** The aspects [player]'s team has, on either side. */
    @JvmStatic
    fun aspects(player: Player): Map<Identifier, Int> =
        aspects(TeamKnowledge.of(player), HiveSubjects.REGISTRY.of(player.level().registryAccess()))
}

/** The hives' registrations. So far only their data: aspects and subjects (plan milestone M1). */
object HiveContent {
    fun init(modBus: IEventBus) {
        Aspects.REGISTRY.register(modBus, "Aspects")
        HiveSubjects.REGISTRY.register(modBus, "Hive subjects")
    }
}
