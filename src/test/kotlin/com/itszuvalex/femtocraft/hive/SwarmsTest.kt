package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.api.match.Matcher
import net.minecraft.resources.Identifier
import net.minecraft.util.RandomSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Optional
import java.util.UUID

/** When a hive swarms, what its copy gains and who stays. */
class SwarmsTest {
    private fun id(path: String) = Identifier.fromNamespaceAndPath("test", path)

    private val harvest = id("harvest")
    private val thorn = id("thorn")
    private val wheat = id("wheat")
    private val cactus = id("cactus")
    private val reaper = id("reaper")
    private val barbs = id("barbs")
    private val deep = id("deep")
    private val gift = id("gift")

    private val subjects = HiveSubjects(mapOf(
        wheat to HiveSubject(Matcher.EMPTY, listOf("Growth"), aspects = mapOf(harvest to 1)),
        cactus to HiveSubject(Matcher.EMPTY, listOf("Growth"), aspects = mapOf(thorn to 1)),
    ))
    private val talents = Talents(mapOf(
        reaper to Talent("Growth", aspects = mapOf(harvest to 1)),
        barbs to Talent("Growth", aspects = mapOf(thorn to 1)),
        deep to Talent("Growth", prerequisites = listOf(barbs), aspects = mapOf(thorn to 2)),
        gift to Talent("Growth", taught = true, exclusiveGroup = Optional.of("gift")),
    ))
    private val core = HiveCore(UUID(0, 1), "Growth")
    private val both = listOf(barbs, reaper)

    @Test
    fun Choices_WhatTheAspectsAfford_NeverForAnArchiveCore() {
        val aspects = mapOf(harvest to 1, thorn to 1)
        assertEquals(both, Swarms.choices(core, aspects, talents))
        assertEquals(emptyList<Identifier>(), Swarms.choices(core.copy(talents = both), aspects, talents), "nothing left")
        assertEquals(emptyList<Identifier>(), Swarms.choices(HiveCore(UUID(0, 2)), aspects, talents))
    }

    @Test
    fun Wait_WithinTheWindow() {
        val random = RandomSource.create(1)
        val waits = List(500) { Swarms.wait(core, talents, random) }
        assertTrue(waits.all { it in Swarms.MIN_WAIT..Swarms.MAX_WAIT })
        assertTrue(waits.max() - waits.min() > (Swarms.MAX_WAIT - Swarms.MIN_WAIT) / 2, "spread over it")
    }

    @Test
    fun Weights_LeanToSurroundingsThenHistory_NeverToNothing() {
        val field = Swarms.shares(mapOf(wheat to 80.0, cactus to 1.0), subjects)
        assertEquals(1.0, field.values.sum(), 1e-9)
        val byField = Swarms.weights(core, both, field, subjects, talents)
        assertTrue(byField.getValue(reaper) > 3 * byField.getValue(barbs), "a wheat field: $byField")
        assertTrue(byField.getValue(barbs) >= 1.0, "always a chance")

        val byHistory = Swarms.weights(core.withStudy(cactus), both, emptyMap(), subjects, talents)
        assertTrue(byHistory.getValue(barbs) > byHistory.getValue(reaper), "what it studied")
        val equal = Swarms.weights(core, both, emptyMap(), subjects, talents)
        assertEquals(equal.getValue(barbs), equal.getValue(reaper), 1e-9)
    }

    @Test
    fun History_EverySubjectCountsAlike() {
        val shares = Swarms.history(core.copy(studied = mapOf(wheat to 100, cactus to 1)), subjects)
        assertEquals(shares.getValue(thorn), shares.getValue(harvest), 1e-9, "repeats from older versions count for nothing")
    }

    @Test
    fun Weights_Temperament() {
        val w = Swarms.weights(core.copy(temperament = mapOf(harvest to .5f, thorn to -.5f)), both, emptyMap(), subjects, talents)
        assertEquals(3.0, w.getValue(reaper) / w.getValue(barbs), 1e-6)
    }

    @Test
    fun Pick_FollowsTheWeights_WithAFewWildOnes() {
        val random = RandomSource.create(7)
        val picks = List(20_000) { Swarms.pick(mapOf(reaper to 1.0, barbs to 0.0), random) }
        val wild = picks.count { it == barbs } / 20_000.0
        assertEquals(Swarms.WILD_CHANCE / 2, wild, .006, "a talent without weight only comes wild")
        assertNull(Swarms.pick(emptyMap(), random))
    }

    @Test
    fun Copy_IsANewCoreWithOneTalentMore() {
        val old = core.copy(talents = listOf(barbs), generation = 2, studied = mapOf(wheat to 3), temperament = mapOf(harvest to .5f), expiresAt = 5)
        val copy = Swarms.copy(old, deep, RandomSource.create(3))
        assertNotEquals(old.id, copy.id)
        assertEquals(old.id, copy.parent)
        assertEquals(listOf(barbs, deep), copy.talents)
        assertEquals("3.2", copy.version)
        assertEquals(old.studied, copy.studied)
        assertNull(copy.expiresAt)
        assertTrue(copy.temperament.getValue(harvest) in -Swarms.MAX_BIAS..Swarms.MAX_BIAS)
    }

    @Test
    fun Takeover_EvenUnlessTheTalentFits() {
        val with = Swarms.copy(core, reaper, RandomSource.create(3))
        assertEquals(.5, Swarms.takeover(core, with, emptyMap(), talents), 1e-9)
        assertEquals(.9, Swarms.takeover(core, with, mapOf(harvest to 1.0), talents), 1e-9, "never certain")
        val lost = core.copy(talents = listOf(reaper))
        assertTrue(Swarms.takeover(lost, Swarms.copy(lost, barbs, RandomSource.create(3)), mapOf(harvest to 1.0), talents) < .5, "a talent that does not fit")
    }

    @Test
    fun Experience_GrowsWithTheTalents() {
        assertEquals(10, Swarms.experience(core.copy(talents = emptyList())))
        assertEquals(20, Swarms.experience(core.copy(talents = listOf(barbs, deep))))
    }

    @Test
    fun Eaten_GivesBackOnlyWhatWentIntoThisCore() {
        val wheat = Identifier.fromNamespaceAndPath("femtocraft", "growth/wheat")
        val carrots = Identifier.fromNamespaceAndPath("femtocraft", "growth/carrots")
        val old = HiveCore(UUID(0, 9), "Growth").withStudy(wheat).withStudy(wheat)
        assertTrue(old.eatenNanites in 1 until HiveCoreShellItem.COST, "less than filling the shell again costs")
        assertEquals(HiveCore.EXPERIENCE_PER_SUBJECT, old.eatenExperience, "repeats do not count")
        val copy = Swarms.copy(old, barbs, RandomSource.create(1))
        assertEquals(0, copy.eatenNanites, "nobody filled a swarm's shell")
        assertEquals(0, copy.eatenExperience, "and it has learned nothing itself")
        assertEquals(HiveCore.EXPERIENCE_PER_SUBJECT, copy.withStudy(wheat).withStudy(carrots).eatenExperience, "until it does")
    }

    @Test
    fun Core_DiesAtItsTime() {
        assertTrue(!core.isDead(Long.MAX_VALUE), "one from a hive never does")
        val loose = core.copy(expiresAt = 100)
        assertTrue(!loose.isDead(99) && loose.isDead(100))
    }
}
