package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.ArchiveContent
import com.itszuvalex.femtocraft.archive.ArchiveState
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.femtocraft.host.HostMenu
import com.itszuvalex.femtocraft.host.HostStats
import com.itszuvalex.femtocraft.host.HostStrains
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.femtocraft.nanite.NaniteRegistry
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.research.TechTree
import net.minecraft.core.BlockPos
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.TagParser
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.GameType
import java.util.UUID

/**
 * Game tests for the host framework: the talent data, unlocking with research points, bred nanites being
 * plain shells, talents changing the host's body and what machines they feed make of the nanites, and the host screen's menu and
 * screen request.
 */
object HostGameTests {
    private fun talent(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, "archive/$path")
    private val DEEP_RESERVOIR = talent("deep_reservoir")
    private val QUICKENED = talent("quickened_breeding")
    private val DENSE = talent("dense_thought")
    private val LONG_TETHER = talent("long_tether")

    /** A refusal's name, "OK" for none (game test asserts take no nulls). */
    private fun HostStrains.Refusal?.label(): String = this?.name ?: "OK"

    fun register() {
        DevGameTests.test("host_talents_load_from_data", body = ::talentsLoad)
        DevGameTests.test("host_unlocks_talents_with_research_points", body = ::unlocks)
        DevGameTests.test("host_talent_pairs_exclude_each_other", body = ::pairs)
        DevGameTests.test("host_bred_nanites_are_plain_shells", body = ::plainShells)
        DevGameTests.test("old_nanite_saves_load_as_plain_shells", body = ::oldSaves)
        DevGameTests.test("archive_reads_the_talents_of_the_host_it_draws_from", body = ::archiveReadsTalents)
        DevGameTests.test("host_reach_talent_extends_machine_reach", body = ::reach)
        DevGameTests.test("host_menu_unlocks_and_resets", body = ::menu)
        DevGameTests.test("host_screen_opens_on_request", body = ::screenRequest)
    }

    private fun host(helper: GameTestHelper, name: String): Pair<Player, UUID> {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, name) }
        NaniteHost.contact(player)
        return player to ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
    }

    /** Researches [n] of Femtocraft's technologies for [team]: [n] talent points. */
    private fun research(helper: GameTestHelper, team: UUID, n: Int) {
        val techs = TechTree.of(helper.level.registryAccess())
        techs.inTree(ArchiveContent.TREE).filterValues { !it.unlockedByDefault }.keys.sorted().take(n)
            .forEach { TechTree.unlock(helper.level.server, team, it) }
    }

    private fun talentsLoad(helper: GameTestHelper) {
        val talents = Talents.of(helper.level.registryAccess())
        val archive = talents.inArchetype(NaniteArchetypes.ARCHIVE.id)
        helper.assertTrue(archive.size >= 12, "the Archive tree loaded, ${archive.size} talents")
        helper.assertTrue(talents.problems().isEmpty(), "no data problems: ${talents.problems()}")
        helper.assertValueEqual(talents.layout(NaniteArchetypes.ARCHIVE.id).positions.size, archive.size, "every talent laid out")
        helper.assertTrue(NaniteArchetypes.ALL.all { NaniteRegistry.isKnown(NaniteStack(it.id, 1)) },
            "every archetype is a known nanite")
        helper.succeed()
    }

    private fun unlocks(helper: GameTestHelper) {
        val (player, team) = host(helper, "host_unlocks")
        helper.assertValueEqual(HostStrains.earned(player), 0, "no research, no points")
        helper.assertValueEqual(HostStrains.unlock(player, DEEP_RESERVOIR).label(), "NO_POINTS", "needs a point")
        research(helper, team, 2)
        helper.assertValueEqual(HostStrains.available(player), 2, "a point per researched technology")
        helper.assertValueEqual(HostStrains.unlock(player, DENSE).label(), "LOCKED", "needs its prerequisite first")
        helper.assertValueEqual(HostStrains.unlock(player, DEEP_RESERVOIR).label(), "OK", "unlocked")
        helper.assertValueEqual(HostStrains.unlock(player, DEEP_RESERVOIR).label(), "ALREADY_UNLOCKED", "once")
        helper.assertValueEqual(HostStrains.available(player), 1, "it cost its point")
        helper.assertValueEqual(HostStats.of(player).regenCap, NaniteHost.REGEN_CAP + 10, "the body keeps more stocked")
        helper.assertTrue(HostStrains.reset(player, NaniteArchetypes.ARCHIVE.id), "reset")
        helper.assertValueEqual(HostStrains.available(player), 2, "points back")
        helper.assertValueEqual(HostStats.of(player).regenCap, NaniteHost.REGEN_CAP, "and the body as before")

        val stranger = helper.makeMockPlayer(GameType.SURVIVAL)
        helper.assertValueEqual(HostStrains.unlock(stranger, DEEP_RESERVOIR).label(), "NOT_HOST", "only hosts have strains")
        helper.succeed()
    }

    /** Of an either/or pair a host has one, until a reset. */
    private fun pairs(helper: GameTestHelper) {
        val (player, team) = host(helper, "host_pairs")
        research(helper, team, 13)
        val deep = talent("deep_thought")
        val flash = talent("flash_of_insight")
        for (t in listOf(QUICKENED, DENSE, flash)) helper.assertValueEqual(HostStrains.unlock(player, t).label(), "OK", "$t")
        helper.assertValueEqual(HostStrains.linkStat(player, TalentStats.RESEARCH_RATE, NaniteArchetypes.ARCHIVE), 2.0, "twice the pace")
        helper.assertValueEqual(HostStrains.unlock(player, deep).label(), "EXCLUDED", "the other of the pair, though there are points for it")
        HostStrains.reset(player, NaniteArchetypes.ARCHIVE.id)
        for (t in listOf(DEEP_RESERVOIR, QUICKENED, DENSE, deep)) helper.assertValueEqual(HostStrains.unlock(player, t).label(), "OK", "$t after a reset")
        helper.assertValueEqual(HostStats.of(player).regenCap, NaniteHost.REGEN_CAP, "Deep Thought takes back what Deep Reservoir gave")
        helper.succeed()
    }

    /** Nanites bred before and after unlocking talents are the same nanites and stack: talents stay with the host. */
    private fun plainShells(helper: GameTestHelper) {
        val (player, team) = host(helper, "host_strain")
        helper.assertValueEqual(PlayerNanites.tank(player).contents(), listOf(NaniteRegistry.archive(NaniteHost.REGEN_CAP)), "contact nanites")
        research(helper, team, 3)
        HostStrains.unlock(player, QUICKENED)
        HostStrains.unlock(player, DENSE)
        helper.assertValueEqual(NaniteHost.draw(player, 4), 4, "drawn")
        helper.assertValueEqual(NaniteHost.give(player, 2), 2, "bred")
        helper.assertValueEqual(PlayerNanites.tank(player).contents(), listOf(NaniteRegistry.archive(NaniteHost.REGEN_CAP - 4 + 2)), "old and new nanites stack")
        helper.assertValueEqual(NaniteHost.draw(player, NaniteHost.REGEN_CAP), NaniteHost.REGEN_CAP - 2, "a draw takes what is there")
        helper.succeed()
    }

    /** A tank saved when nanites carried strains, versions and talents keeps every nanite, merged by archetype. */
    private fun oldSaves(helper: GameTestHelper) {
        val saved = TagParser.parseCompoundFully("""{tank:[
            {arch:"Archive",strain:"Archive",v:{Ma:0,Mi:0},amount:6},
            {arch:"Archive",strain:"Archive",v:{Ma:0,Mi:2},amount:3,talents:["femtocraft:archive/dense_thought","femtocraft:archive/quickened_breeding"]},
            {arch:"Dumb",strain:"Dumb",v:{Ma:1,Mi:0},amount:5}]}""")
        val ops = helper.level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setData(PlayerNanites.ATTACHMENT.get(), NaniteTank.LIST.fieldOf("tank").codec().parse(ops, saved).getOrThrow())
        helper.assertValueEqual(PlayerNanites.tank(player).contents(), listOf(NaniteRegistry.archive(9), NaniteRegistry.dumb(5)), "merged by archetype")
        helper.assertValueEqual(NaniteHost.draw(player, 9), 9, "and drawn as one stack")
        helper.succeed()
    }

    /** An Archive gets the research points the talents of the host it drew from say (10, +5 for Dense Thought). */
    private fun archiveReadsTalents(helper: GameTestHelper) {
        val (player, team) = host(helper, "host_archive")
        research(helper, team, 3)
        val techs = TechTree.of(helper.level.registryAccess())
        val target = techs.inTree(ArchiveContent.TREE).keys.sorted().firstOrNull { techs.state(it, TechTree.research(player)) == com.itszuvalex.itszulib.research.TechnologyState.AVAILABLE && techs[it]!!.cost > 20 }
        helper.assertTrue(target != null, "something to research")
        TechTree.queue(helper.level.server, team, target!!)

        val plain = ArchiveState {}
        plain.claim(player.uuid)
        plain.step(helper.level, listOf(player))
        helper.assertValueEqual(plain.points, ArchiveState.POINTS_PER_NANITE - ArchiveState.RATE, "a talentless host: 10 points a nanite")

        HostStrains.unlock(player, QUICKENED)
        HostStrains.unlock(player, DENSE)
        helper.assertValueEqual(HostStrains.linkStat(player, TalentStats.RESEARCH_PER_NANITE, NaniteArchetypes.ARCHIVE), 15.0, "the link stat")
        val dense = ArchiveState {}
        dense.claim(player.uuid)
        dense.step(helper.level, listOf(player))
        helper.assertValueEqual(dense.points, ArchiveState.POINTS_PER_NANITE + 5 - ArchiveState.RATE, "a Dense Thought host: 15 points, from nanites bred before the talent")

        HostStrains.reset(player, NaniteArchetypes.ARCHIVE.id)
        val reset = ArchiveState {}
        reset.claim(player.uuid)
        reset.step(helper.level, listOf(player))
        helper.assertValueEqual(reset.points, ArchiveState.POINTS_PER_NANITE - ArchiveState.RATE, "10 points again once the talents are reset")
        helper.succeed()
    }

    private fun reach(helper: GameTestHelper) {
        // In the level, so the host is among the level's players.
        val player = helper.makeMockServerPlayerInLevel()
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "host_reach") }
        NaniteHost.contact(player)
        val team = ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
        val center = helper.absolutePos(BlockPos(0, 1, 0))
        player.setPos(center.center.add(4.0, 0.0, 0.0))
        helper.assertTrue(NaniteHost.nearbyHosts(helper.level, center, 2.0).isEmpty(), "4 blocks away, out of a 2 block reach")
        research(helper, team, 2)
        HostStrains.unlock(player, DEEP_RESERVOIR)
        HostStrains.unlock(player, LONG_TETHER)
        helper.assertValueEqual(NaniteHost.nearbyHosts(helper.level, center, 2.0), listOf(player), "Long Tether reaches 4 further")
        helper.succeed()
    }

    private fun menu(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "host_menu") }
        NaniteHost.contact(player)
        research(helper, ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id, 1)
        val menu = HostMenu(1, player.inventory)
        val id = HostMenu.networkId(helper.level.registryAccess(), DEEP_RESERVOIR)
        helper.assertTrue(id >= 0, "the talent has a network id")
        helper.assertTrue(HostMenu.byNetworkId(helper.level.registryAccess(), id) == DEEP_RESERVOIR, "and back")
        helper.assertTrue(menu.handleAction(player, HostMenu.ACTION_UNLOCK, id), "unlock handled")
        helper.assertValueEqual(HostStrains.of(player).talents(NaniteArchetypes.ARCHIVE.id), listOf(DEEP_RESERVOIR), "unlocked")
        helper.assertFalse(menu.handleAction(player, HostMenu.ACTION_UNLOCK, HostMenu.networkId(helper.level.registryAccess(), LONG_TETHER)), "no points left")
        helper.assertTrue(menu.handleAction(player, HostMenu.ACTION_RESET, NaniteArchetypes.ALL.indexOf(NaniteArchetypes.ARCHIVE)), "reset handled")
        helper.assertTrue(HostStrains.of(player).unlocked.isEmpty(), "reset")
        helper.succeed()
    }

    private fun screenRequest(helper: GameTestHelper) {
        val player = helper.makeMockServerPlayerInLevel()
        helper.assertTrue(FemtoNetwork.openScreen(player, HostMenu.SCREEN), "the host screen is registered")
        helper.assertTrue(player.containerMenu is HostMenu, "and opens its menu, got ${player.containerMenu}")
        helper.assertFalse(FemtoNetwork.openScreen(player, Identifier.fromNamespaceAndPath(Femtocraft.ID, "nothing")), "unknown screens open nothing")
        helper.succeed()
    }
}
