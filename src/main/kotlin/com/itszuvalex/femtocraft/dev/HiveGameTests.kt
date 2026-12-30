package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.ArchiveContent
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.hive.HiveSubjects
import com.itszuvalex.femtocraft.host.HostStrains
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.femtocraft.worldgen.WorldgenContent
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.team.TeamKnowledge
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.EntityType
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks

/** Game tests for the hives' data (DECISIONS D29, plan milestone M1): aspects, subjects, and what discoveries give a team. */
object HiveGameTests {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    fun register() {
        DevGameTests.test("hive_data_is_sound", body = ::sound)
        DevGameTests.test("hive_subjects_match_blocks_and_entities", body = ::matches)
        DevGameTests.test("discoveries_give_the_team_aspects_and_talents", body = ::discoveries)
        DevGameTests.test("hosts_cannot_unlock_hive_talents", body = ::hostsRefused)
    }

    private fun sound(helper: GameTestHelper) {
        val access = helper.level.registryAccess()
        val aspects = Aspects.REGISTRY.of(access)
        val subjects = HiveSubjects.REGISTRY.of(access)
        helper.assertTrue(aspects.all.isNotEmpty() && subjects.all.isNotEmpty(), "aspects and subjects loaded")
        helper.assertValueEqual(Aspects.REGISTRY.problems(access) + HiveSubjects.REGISTRY.problems(access) + Talents.REGISTRY.problems(access), emptyList<String>(), "data problems")
        val problems = ArrayList<String>()
        for ((id, s) in subjects.all.toSortedMap()) {
            for (tag in s.match.blockTags) if (BuiltInRegistries.BLOCK.getTagOrEmpty(TagKey.create(Registries.BLOCK, tag)).none()) problems += "$id: block tag $tag is empty"
            for (tag in s.match.entityTags) if (BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(TagKey.create(Registries.ENTITY_TYPE, tag)).none()) problems += "$id: entity tag $tag is empty"
        }
        val used = subjects.all.values.flatMapTo(HashSet()) { it.aspects.keys }
        for (a in aspects.all.keys.sorted()) if (a !in used) problems += "$a: no subject gives it"
        helper.assertValueEqual(problems, emptyList<String>(), "subject problems")
        helper.succeed()
    }

    private fun matches(helper: GameTestHelper) {
        val index = HiveSubjects.REGISTRY.of(helper.level.registryAccess()).index
        fun block(b: net.minecraft.world.level.block.Block) = index.forBlock(b.defaultBlockState())?.id?.path ?: "none"
        helper.assertValueEqual(block(Blocks.WHEAT), "growth/wheat", "wheat has its own entry, over #crops")
        helper.assertValueEqual(block(Blocks.TORCHFLOWER_CROP), "growth/crops", "other crops by tag")
        helper.assertValueEqual(block(Blocks.WITHER_ROSE), "growth/wither_rose", "a rare flower over #small_flowers")
        helper.assertValueEqual(block(Blocks.POPPY), "growth/flowers", "a plain flower")
        helper.assertValueEqual(block(WorldgenContent.CRYSTAL_CLUSTER.get()), "energy/crystal_cluster", "crystal cluster")
        helper.assertValueEqual(block(Blocks.STONE), "none", "stone")
        helper.assertValueEqual(index.forEntity(EntityType.COW)?.id?.path ?: "none", "fauna/cow", "cow")
        helper.assertValueEqual(index.forEntity(EntityType.ZOMBIE)?.id?.path ?: "none", "none", "zombie")
        helper.succeed()
    }

    /** Wheat affords the first Growth talent; carrots and potatoes open the fork; the rare talent never comes from aspects. */
    private fun discoveries(helper: GameTestHelper) {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "hive_discoveries") }
        val team = ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
        val talents = Talents.of(helper.level.registryAccess())
        val quick = id("growth/quick_harvest")
        fun learn(subject: String) = TeamKnowledge.learn(helper.level.server, team, Discoveries.CATEGORY, id(subject))
        fun next(vararg held: Identifier) = talents.affordable("Growth", held.toList(), Discoveries.aspects(player))

        helper.assertTrue(Discoveries.aspects(player).isEmpty() && next().isEmpty(), "nothing discovered, nothing affordable")
        learn("growth/wheat")
        helper.assertValueEqual(Discoveries.aspects(player), mapOf(id("growth") to 1, id("harvest") to 1), "wheat's aspects")
        helper.assertValueEqual(next(), listOf(quick), "the first talent")
        helper.assertValueEqual(next(quick), emptyList<Identifier>(), "the fork needs more")
        learn("growth/carrots")
        learn("growth/potatoes")
        val rich = id("growth/rich_sap")
        val wide = id("growth/wide_roots")
        helper.assertValueEqual(next(quick), listOf(rich, wide), "both sides of the fork")
        helper.assertTrue(wide !in next(quick, rich), "one side closes the other")
        helper.succeed()
    }

    private fun hostsRefused(helper: GameTestHelper) {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "hive_host") }
        NaniteHost.contact(player)
        val team = ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
        TechTree.of(helper.level.registryAccess()).inTree(ArchiveContent.TREE).filterValues { !it.unlockedByDefault }.keys.sorted().take(3)
            .forEach { TechTree.unlock(helper.level.server, team, it) }
        helper.assertTrue(HostStrains.available(player) > 0, "it has points")
        for (talent in listOf("growth/quick_harvest", "growth/drifting_spores"))
            helper.assertValueEqual(HostStrains.unlock(player, id(talent))?.name ?: "OK", "HIVE_ONLY", talent)
        helper.assertValueEqual(HostStrains.of(player).all, emptyList<Identifier>(), "nothing unlocked")
        helper.succeed()
    }
}
