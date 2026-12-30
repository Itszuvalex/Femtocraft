package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.host.HostStrain
import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.team.Knowledge
import com.mojang.serialization.JsonOps
import net.minecraft.SharedConstants
import net.minecraft.resources.Identifier
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import java.util.Optional

private fun id(path: String) = Identifier.fromNamespaceAndPath("femtocraft_test", path)

/** The rules hives will grow by: what discoveries give a team, and which talents a core can have. */
class HiveSubjectsTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }

    private val growth = "Growth"
    private val leaf = id("leaf")
    private val thorn = id("thorn")
    private val aspects = Aspects(mapOf(leaf to Aspect(0x00FF00), thorn to Aspect(0x336633)))

    private fun founding(vararg given: Pair<Identifier, Int>, match: Matcher = Matcher(blocks = listOf(id("block")))) =
        HiveSubject(match, listOf(growth, "Archive"), Optional.of(growth), aspects = mapOf(*given))

    private val subjects = HiveSubjects(mapOf(
        id("wheat") to founding(leaf to 1),
        id("carrot") to founding(leaf to 2),
        id("cactus") to founding(thorn to 1),
        id("rose") to HiveSubject(Matcher(blocks = listOf(id("rose"))), listOf(growth), teaches = Optional.of(id("gift")), requires = listOf(id("root"))),
        id("lily") to HiveSubject(Matcher(blocks = listOf(id("lily"))), listOf(growth), teaches = Optional.of(id("other_gift"))),
    ))

    private val talents = Talents(mapOf(
        id("root") to Talent(growth, aspects = mapOf(leaf to 1)),
        id("wide") to Talent(growth, listOf(id("root")), aspects = mapOf(leaf to 2), exclusiveGroup = Optional.of("fork")),
        id("rich") to Talent(growth, listOf(id("root")), aspects = mapOf(leaf to 2), exclusiveGroup = Optional.of("fork")),
        id("barb") to Talent(growth, listOf(id("root")), aspects = mapOf(thorn to 1)),
        id("gift") to Talent(growth, exclusiveGroup = Optional.of("gift"), taught = true),
        id("other_gift") to Talent(growth, exclusiveGroup = Optional.of("gift"), taught = true),
    ))

    @Test
    fun Aspects_AreTheSumOfDiscoveredSubjects() {
        val knowledge = Knowledge.EMPTY.learn(Discoveries.CATEGORY, id("wheat")).learn(Discoveries.CATEGORY, id("carrot"))
            .learn(Discoveries.CATEGORY, id("removed_from_data")).learn(id("another_category"), id("cactus"))
        assertEquals(mapOf(leaf to 3), Discoveries.aspects(knowledge, subjects))
        assertTrue(Discoveries.aspects(Knowledge.EMPTY, subjects).isEmpty())
    }

    @Test
    fun Affordable_NeedsPrerequisitesAndAspectsForTheWholeStrain() {
        assertEquals(emptyList<Identifier>(), talents.affordable(growth, emptyList(), emptyMap()))
        assertEquals(listOf(id("root")), talents.affordable(growth, emptyList(), mapOf(leaf to 1, thorn to 5)), "nothing past the root yet")
        assertEquals(emptyList<Identifier>(), talents.affordable(growth, listOf(id("root")), mapOf(leaf to 2)), "root and a fork need 3 together")
        assertEquals(listOf(id("rich"), id("wide")), talents.affordable(growth, listOf(id("root")), mapOf(leaf to 3)))
        assertEquals(emptyList<Identifier>(), talents.affordable("Fauna", emptyList(), mapOf(leaf to 9)), "another archetype's tree")
    }

    @Test
    fun Affordable_ExclusiveGroup_TakesOnlyOne() {
        assertEquals(id("wide"), talents.excludedBy(id("rich"), listOf(id("root"), id("wide"))))
        assertNull(talents.excludedBy(id("wide"), listOf(id("wide"))), "not by itself")
        assertEquals(listOf(id("barb")), talents.affordable(growth, listOf(id("root"), id("wide")), mapOf(leaf to 99, thorn to 99)), "never rich, never a gift")
    }

    @Test
    fun Affordable_CorePastItsTeamsAspects_GainsNothing() {
        val traded = listOf(id("root"), id("wide"))
        assertEquals(emptyList<Identifier>(), talents.affordable(growth, traded, mapOf(leaf to 1, thorn to 1)))
        assertEquals(listOf(id("barb")), talents.affordable(growth, traded, mapOf(leaf to 3, thorn to 1)), "until the team catches up")
    }

    @Test
    fun Learn_TaughtTalent_NeedsNoAspects_AndOnlyOneOfItsGroup() {
        assertEquals(listOf(id("gift"), id("root")), talents.learn(id("gift"), growth, listOf(id("root"))))
        assertTrue(talents.aspectsUsed(listOf(id("gift"))).isEmpty(), "it takes nothing from the budget")
        assertNull(talents.learn(id("other_gift"), growth, listOf(id("gift"))), "it has one of the group already")
        assertNull(talents.learn(id("gift"), growth, listOf(id("gift"))), "twice")
        assertNull(talents.learn(id("gift"), "Fauna", emptyList()), "another archetype's core")
        assertNull(talents.learn(id("root"), growth, emptyList()), "not a taught talent")
        assertNull(talents.learn(id("nope"), growth, emptyList()))
    }

    @Test
    fun HostRefusal_ExcludedAndTaughtTalents() {
        assertEquals(Talents.Refusal.TAUGHT, talents.refusal(id("gift"), HostStrain.EMPTY, 99))
        assertEquals(Talents.Refusal.EXCLUDED, talents.refusal(id("rich"), HostStrain(mapOf(growth to listOf(id("root"), id("wide")))), 99))
    }

    @Test
    fun CanStudy_FollowsArchetypeAndRequiredTalents() {
        assertTrue(subjects.canStudy(id("wheat"), "archive", emptyList()), "archetypes ignore case")
        assertFalse(subjects.canStudy(id("wheat"), "Fauna", emptyList()))
        assertFalse(subjects.canStudy(id("rose"), growth, emptyList()))
        assertTrue(subjects.canStudy(id("rose"), growth, listOf(id("root"))))
        assertFalse(subjects.canStudy(id("nope"), growth, emptyList()))
        assertEquals(setOf(id("wheat"), id("carrot"), id("cactus")), subjects.studiedBy("Archive").keys)
    }

    @Test
    fun Problems_SoundDataHasNone() {
        assertEquals(emptyList<String>(), subjects.problems(aspects, talents))
        assertEquals(emptyList<String>(), talents.problems(aspects.all.keys))
    }

    @Test
    fun SubjectProblems_ReportBadData() {
        val m = Matcher(blocks = listOf(id("block")))
        val bad = HiveSubjects(mapOf(
            id("nobody") to HiveSubject(m, emptyList()),
            id("arch") to HiveSubject(m, listOf("Nonsense")),
            id("no_founding") to HiveSubject(m, listOf("Archive")),
            id("bad_founding") to HiveSubject(m, listOf("Archive"), Optional.of("Archive")),
            id("unstudied_founding") to HiveSubject(m, listOf(growth), Optional.of(growth)),
            id("aspect") to HiveSubject(m, listOf(growth), aspects = mapOf(id("no_aspect") to 1)),
            id("teach_unknown") to HiveSubject(m, listOf(growth), teaches = Optional.of(id("nope"))),
            id("teach_normal") to HiveSubject(m, listOf(growth), teaches = Optional.of(id("root"))),
            id("teach_other") to HiveSubject(m, listOf("Fauna"), teaches = Optional.of(id("gift"))),
            id("require_unknown") to HiveSubject(m, listOf(growth), requires = listOf(id("nope"))),
            id("require_other") to HiveSubject(m, listOf("Fauna"), requires = listOf(id("root"))),
        ))
        val problems = bad.problems(aspects, talents).joinToString("\n")
        for (fragment in listOf(
            "nobody: studied by no archetype", "arch: unknown archetype Nonsense", "no_founding: an Archive core studies it but it founds nothing",
            "bad_founding: founds unknown archetype Archive", "unstudied_founding: founds Growth but no Archive core studies it", "aspect: unknown aspect",
            "teach_unknown: teaches unknown talent", "teach_normal: teaches femtocraft_test:root, which is not a taught talent",
            "teach_other: teaches femtocraft_test:gift, but no Growth core", "require_unknown: requires unknown talent", "require_other: requires femtocraft_test:root, but no Growth core",
            "other_gift: a taught talent that no subject teaches", "root: needs more aspects than every subject gives",
        )) assertTrue(fragment in problems, "reports $fragment:\n$problems")
    }

    @Test
    fun TalentProblems_ReportAspectsGroupsAndTaughtTalents() {
        val group = Optional.of("g")
        val bad = Talents(mapOf(
            id("aspect") to Talent(growth, aspects = mapOf(id("no_aspect") to 1)),
            id("taught") to Talent(growth, taught = true, aspects = mapOf(leaf to 1)),
            id("one") to Talent(growth, exclusiveGroup = group),
            id("two") to Talent(growth, listOf(id("one")), exclusiveGroup = group),
            id("fauna") to Talent("Fauna", exclusiveGroup = group),
        ))
        val problems = bad.problems(aspects.all.keys).joinToString("\n")
        for (fragment in listOf("aspect: unknown aspect", "taught: a taught talent cannot need", "two: can never be had", "group g is split across trees: fauna, growth"))
            assertTrue(fragment in problems, "reports $fragment:\n$problems")
        assertFalse("unknown aspect" in bad.problems().joinToString(), "aspects unchecked without a list of them")
    }

    @Test
    fun Codecs_RoundTrip() {
        for (s in subjects.all.values) assertEquals(s, HiveSubject.CODEC.parse(JsonOps.INSTANCE, HiveSubject.CODEC.encodeStart(JsonOps.INSTANCE, s).getOrThrow()).getOrThrow())
        for (t in talents.all.values) assertEquals(t, Talent.CODEC.parse(JsonOps.INSTANCE, Talent.CODEC.encodeStart(JsonOps.INSTANCE, t).getOrThrow()).getOrThrow())
        val aspect = Aspect.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString("""{"color":"#5AD25A"}""")).getOrThrow()
        assertEquals(0x5AD25A, aspect.color)
        assertEquals(aspect, Aspect.CODEC.parse(JsonOps.INSTANCE, Aspect.CODEC.encodeStart(JsonOps.INSTANCE, aspect).getOrThrow()).getOrThrow())
        assertTrue(Talent.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString("""{"archetype":"Growth","aspects":{"a:b":0}}""")).isError, "amounts are above 0")
    }
}
