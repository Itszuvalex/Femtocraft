package com.itszuvalex.femtocraft.host

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.nanite.NaniteRegistry
import com.itszuvalex.itszulib.research.Technologies
import com.itszuvalex.itszulib.team.Research
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier

/**
 * One of the nanite archetypes every host has (2020 "Nanites" notes): a kind of nanite with its own talent tree
 * ([Talents]). A host's unlocked talents in an archetype are their strain of it ([HostStrains]), which
 * machines they feed work by.
 *
 * @param id The archetype's name on nanite stacks ([com.itszuvalex.femtocraft.nanite.NaniteStack.archetype]).
 * @param color RGB, for screens and nanite particles.
 * @param unlockedBy The technology a team needs before its Archive cores can found hives of this archetype; null for none
 * ([isUnlocked]).
 */
data class NaniteArchetype @JvmOverloads constructor(val id: String, val color: Int, val unlockedBy: Identifier? = null) {
    val displayName: Component get() = Component.translatable("nanite.femtocraft.archetype.${id.lowercase()}")

    val description: Component get() = Component.translatable("nanite.femtocraft.archetype.${id.lowercase()}.desc")

    /**
     * Whether a team with [research] can found hives of this archetype. A technology that does not exist (a datapack took
     * it out) locks nothing.
     */
    fun isUnlocked(technologies: Technologies, research: Research): Boolean =
        unlockedBy == null || technologies[unlockedBy] == null || technologies.isResearched(unlockedBy, research)
}

/**
 * The archetypes, in screen order: the Archive's own tier 0 nanites, then the 2020 notes' six (Industry, Energy,
 * Growth, Utility, Fauna, Military; their colours are the notes'). Archive nanites are bred by the host's body
 * ([com.itszuvalex.femtocraft.archive.NaniteHost]), the others by hives
 * ([com.itszuvalex.femtocraft.hive.HiveBlockEntity]); nothing founds Utility or Military hives yet. The notes' grey Dumb
 * nanites are not upgradeable and have no tree.
 */
object NaniteArchetypes {
    @JvmField val ARCHIVE = NaniteArchetype(NaniteRegistry.ARCHIVE, 0x5AE6FF)
    // AI-DESIGN: hive-technologies
    @JvmField val INDUSTRY = NaniteArchetype("Industry", 0xA05AE6, technology("industry_hives"))
    @JvmField val ENERGY = NaniteArchetype("Energy", 0x3C8CFF, technology("energy_hives"))
    @JvmField val GROWTH = NaniteArchetype("Growth", 0x5AD25A, technology("growth_hives"))
    @JvmField val UTILITY = NaniteArchetype("Utility", 0xF0D23C)
    @JvmField val FAUNA = NaniteArchetype("Fauna", 0xF08C3C, technology("fauna_hives"))
    @JvmField val MILITARY = NaniteArchetype("Military", 0xE63C3C)

    private fun technology(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    @JvmField
    val ALL: List<NaniteArchetype> = listOf(ARCHIVE, INDUSTRY, ENERGY, GROWTH, UTILITY, FAUNA, MILITARY)

    fun byId(id: String): NaniteArchetype? = ALL.firstOrNull { it.id.equals(id, ignoreCase = true) }

    /** Registers each archetype, so stacks of them are known ([NaniteRegistry.isKnown]). */
    fun init() {
        for (a in ALL) NaniteRegistry.addArchetype(a.id)
    }
}
