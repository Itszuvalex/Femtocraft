package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.research.Technologies
import com.itszuvalex.itszulib.research.Technology
import com.itszuvalex.itszulib.team.Research
import net.minecraft.resources.Identifier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.UUID

/** What a hive makes of the subjects around it, and what a study makes of its core. */
class HivesTest {
    private fun id(path: String) = Identifier.fromNamespaceAndPath("test", path)

    private val wheat = id("wheat")
    private val cow = id("cow")
    private val rose = id("rose")
    private val nether = id("nether")
    private val gift = id("gift")
    private val otherGift = id("other_gift")
    private val hardened = id("hardened")

    private val subjects = HiveSubjects(mapOf(
        wheat to HiveSubject(Matcher.EMPTY, listOf("Growth", "Archive"), Optional.of("Growth")),
        cow to HiveSubject(Matcher.EMPTY, listOf("Fauna", "Archive"), Optional.of("Fauna")),
        rose to HiveSubject(Matcher.EMPTY, listOf("Growth"), teaches = Optional.of(gift)),
        nether to HiveSubject(Matcher.EMPTY, listOf("Growth"), requires = listOf(hardened)),
    ))
    private val talents = Talents(mapOf(
        gift to Talent("Growth", taught = true, exclusiveGroup = Optional.of("gift")),
        otherGift to Talent("Growth", taught = true, exclusiveGroup = Optional.of("gift")),
        hardened to Talent("Growth"),
    ))

    private val archive = HiveCore(UUID(0, 1))
    private val growth = archive.copy(archetype = "Growth")

    private fun interest(subject: Identifier, core: HiveCore, vararg known: Identifier, unlocked: Set<String> = setOf("Growth")) =
        Hives.interest(subject, core, HiveTeam(known.toSet()) { it in unlocked }, subjects, talents)

    @Test
    fun Interest_ArchiveCore_OnlyWhatFoundsAnUnlockedArchetype() {
        assertEquals(Interest.NEW, interest(wheat, archive))
        assertEquals(Interest.NEW, interest(wheat, archive, wheat), "founding is worth it even when the team knows the subject")
        assertEquals(Interest.LOCKED, interest(cow, archive))
        assertNull(interest(rose, archive), "an Archive core does not study rare subjects")
    }

    @Test
    fun Interest_Blocked_BySubjectOrByWhatItFounds() {
        fun with(core: HiveCore, blocks: HiveBlocks) = Hives.interest(wheat, core, HiveTeam(emptySet(), blocks) { it == "Growth" }, subjects, talents)
        assertEquals(Interest.BLOCKED, with(archive, HiveBlocks(setOf(wheat))))
        assertEquals(Interest.BLOCKED, with(growth, HiveBlocks(setOf(wheat))))
        assertEquals(Interest.BLOCKED, with(archive, HiveBlocks(archetypes = setOf("Growth"))))
        assertEquals(Interest.NEW, with(growth, HiveBlocks(archetypes = setOf("Growth"))), "a core that has its archetype keeps studying")
        assertEquals(Interest.NEW, with(archive, HiveBlocks(setOf(cow), setOf("Fauna"))))
    }

    @Test
    fun Interest_FoundedCore_DiscoveriesThenItsOwnFirstsAndNoRepeats() {
        assertEquals(Interest.NEW, interest(wheat, growth))
        assertEquals(Interest.FRESH, interest(wheat, growth, wheat))
        assertEquals(Interest.STUDIED, interest(wheat, growth.withStudy(wheat), wheat))
        assertNull(interest(cow, growth, unlocked = setOf("Growth", "Fauna")), "another archetype's subject")
        assertNull(interest(id("gone"), growth))
        assertTrue(Interest.NEW < Interest.FRESH && Interest.FRESH < Interest.STUDIED, "best first")
    }

    @Test
    fun Interest_RequiredTalent() {
        assertNull(interest(nether, growth))
        assertEquals(Interest.NEW, interest(nether, growth.copy(talents = listOf(hardened))))
    }

    @Test
    fun Interest_RareSubject_NewUntilTheCoreHasItsTalentOrCannot() {
        assertEquals(Interest.NEW, interest(rose, growth.withStudy(rose), rose), "it can still teach")
        assertEquals(Interest.STUDIED, interest(rose, growth.withStudy(rose).copy(talents = listOf(gift)), rose))
        assertEquals(Interest.FRESH, interest(rose, growth.copy(talents = listOf(otherGift)), rose), "the other gift excludes it")
    }

    @Test
    fun Studied_FoundsAnArchiveCore() {
        val core = Hives.studied(wheat, archive, subjects, talents)
        assertEquals("Growth", core.archetype)
        assertEquals(archive.id, core.id)
        assertEquals(mapOf(wheat to 1), core.studied)
        assertEquals("0.0", core.version)
        assertFalse(core.isUnfounded)
    }

    @Test
    fun Studied_CountsAndTeaches() {
        val once = Hives.studied(rose, growth, subjects, talents)
        assertEquals(listOf(gift), once.talents)
        assertEquals("0.1", once.version)
        val twice = Hives.studied(rose, once, subjects, talents)
        assertEquals(listOf(gift), twice.talents)
        assertEquals(mapOf(rose to 2), twice.studied)
        assertEquals("Growth", Hives.studied(wheat, growth, subjects, talents).archetype)
    }

    @Test
    fun IsUnlocked_ByTechnology_OrNoneOrAMissingOne() {
        val tech = NaniteArchetypes.GROWTH.unlockedBy!!
        val technologies = Technologies(mapOf(tech to Technology(tree = id("tree"))))
        assertFalse(NaniteArchetypes.GROWTH.isUnlocked(technologies, Research.EMPTY))
        assertTrue(NaniteArchetypes.GROWTH.isUnlocked(technologies, Research(setOf(tech))))
        assertTrue(NaniteArchetypes.GROWTH.isUnlocked(Technologies.EMPTY, Research.EMPTY), "a technology that was taken out locks nothing")
        assertTrue(NaniteArchetypes.UTILITY.isUnlocked(technologies, Research.EMPTY))
    }
}
