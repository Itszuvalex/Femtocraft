package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.host.Talents
import net.minecraft.resources.Identifier

/** What studying a subject would do for a hive, the best first ([Hives.interest]). */
enum class Interest {
    /** It founds the Archive core, the team has not discovered it, or it teaches this core a talent. Worth a host's nanites. */
    NEW,

    /** The team knows it but this core has not studied it: that only adds to what its swarms lean to ([Swarms.history]). */
    FRESH,

    /** This core has studied it, and would get nothing more: not studied. */
    STUDIED,

    /** An Archive core would become an archetype its team has not unlocked: not studied. */
    LOCKED,

    /** The players told this hive to leave it alone ([HiveBlocks]): not studied. */
    BLOCKED,
}

/** What players keep a hive from studying: single [subjects], and the [archetypes] an Archive core in it must not become. */
data class HiveBlocks(val subjects: Set<Identifier> = emptySet(), val archetypes: Set<String> = emptySet()) {
    companion object {
        @JvmField
        val NONE = HiveBlocks()
    }
}

/**
 * What a hive's team brings to it, and asks of it.
 *
 * @param known The subjects it has discovered ([Discoveries]).
 * @param blocks What the hive was told to leave alone.
 * @param unlocked Whether it can found hives of an archetype ([com.itszuvalex.femtocraft.host.NaniteArchetype.isUnlocked]).
 */
class HiveTeam(val known: Set<Identifier>, val blocks: HiveBlocks = HiveBlocks.NONE, val unlocked: (String) -> Boolean)

/** The rules of hives and their cores (DECISIONS D29). Pure. */
object Hives {
    /** What [core] would get from studying [id], or null if it cannot study it. */
    fun interest(id: Identifier, core: HiveCore, team: HiveTeam, subjects: HiveSubjects, talents: Talents): Interest? {
        val subject = subjects[id] ?: return null
        if (!subjects.canStudy(id, core.archetype, core.talents)) return null
        if (core.isUnfounded) {
            val founds = subject.founds.orElse(null) ?: return null
            return when {
                !team.unlocked(founds) -> Interest.LOCKED
                id in team.blocks.subjects || founds in team.blocks.archetypes -> Interest.BLOCKED
                else -> Interest.NEW
            }
        }
        if (id in team.blocks.subjects) return Interest.BLOCKED
        return when {
            id !in team.known || teaches(subject, core, talents) != null -> Interest.NEW
            id !in core.studied -> Interest.FRESH
            else -> Interest.STUDIED
        }
    }

    /** [core]'s talents once [subject] has taught it one, or null if it teaches it nothing. */
    private fun teaches(subject: HiveSubject, core: HiveCore, talents: Talents): List<Identifier>? =
        subject.teaches.map { talents.learn(it, core.archetype, core.talents) }.orElse(null)

    /** [core] after a whole study of [id]: counted, founded if it was an Archive core, and holding what the subject teaches. */
    fun studied(id: Identifier, core: HiveCore, subjects: HiveSubjects, talents: Talents): HiveCore {
        val subject = subjects[id] ?: return core
        val counted = core.withStudy(id)
        val founds = subject.founds.orElse(null)
        if (core.isUnfounded && founds != null) return counted.found(founds)
        return teaches(subject, core, talents)?.let { counted.copy(talents = it) } ?: counted
    }
}
