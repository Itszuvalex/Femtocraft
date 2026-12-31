package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.ArchiveContent
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.hive.HiveCoreItem
import com.itszuvalex.femtocraft.hive.HiveCoreShellItem
import com.itszuvalex.femtocraft.hive.HiveFoods
import com.itszuvalex.femtocraft.hive.HiveMenu
import com.itszuvalex.femtocraft.hive.HiveRecord
import com.itszuvalex.femtocraft.hive.HiveRegistry
import com.itszuvalex.femtocraft.hive.HiveStatus
import com.itszuvalex.femtocraft.hive.HiveSubjects
import com.itszuvalex.femtocraft.hive.Hives
import com.itszuvalex.femtocraft.hive.SwarmClusterBlock
import com.itszuvalex.femtocraft.hive.SwarmClusterBlockEntity
import com.itszuvalex.femtocraft.hive.Swarms
import com.itszuvalex.femtocraft.host.HostStrains
import com.itszuvalex.femtocraft.host.NaniteArchetype
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.femtocraft.nanite.NaniteRegistry
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.femtocraft.worldgen.WorldgenContent
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.team.TeamKnowledge
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.GlobalPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.NbtOps
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ExperienceOrb
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/**
 * Game tests for the hives (DECISIONS D29): their data (aspects, subjects, what discoveries give a team), the core, and
 * the hive block studying, founding, learning and breeding. The hive is stepped by hand, so a study of 30 seconds takes no time.
 */
object HiveGameTests {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    fun register() {
        DevGameTests.test("hive_data_is_sound", body = ::sound)
        DevGameTests.test("hive_subjects_match_blocks_and_entities", body = ::matches)
        DevGameTests.test("discoveries_give_the_team_aspects_and_talents", body = ::discoveries)
        DevGameTests.test("hosts_cannot_unlock_hive_talents", body = ::hostsRefused)
        DevGameTests.test("hive_fills_a_core_shell_from_a_host", body = ::shell)
        DevGameTests.test("archive_core_founds_growth_and_discovers_wheat", body = ::founds)
        DevGameTests.test("locked_archetype_is_not_founded", body = ::locked)
        DevGameTests.test("other_mods_add_hive_subjects", body = ::otherMods)
        DevGameTests.test("rare_subject_teaches_its_talent", body = ::teaches)
        DevGameTests.test("hive_studies_an_animal", body = ::animal)
        DevGameTests.test("hive_study_stops_when_the_subject_goes", body = ::vanishes)
        DevGameTests.test("hive_studies_with_its_own_nanites", body = ::ownNanites)
        DevGameTests.test("founded_hive_breeds_and_gives_nanites", body = ::breeds)
        DevGameTests.test("each_hive_eats_its_own_kind_of_food", body = ::foods)
        DevGameTests.test("energy_hive_breeds_from_power", body = ::power)
        DevGameTests.test("hive_leaves_skipped_subjects_alone", body = ::skips)
        DevGameTests.test("archive_core_does_not_become_a_blocked_kind", body = ::blocksKinds)
        DevGameTests.test("hive_never_repeats_a_study", body = ::neverRepeats)
        DevGameTests.test("hive_study_and_feed_switches", body = ::switches)
        DevGameTests.test("hive_registry_follows_the_core", body = ::registry)
        DevGameTests.test("hive_store_round_trips", body = ::store)
        DevGameTests.test("hive_keeps_a_study_through_a_reload", body = ::reload)
        DevGameTests.test("another_teams_hive_is_closed", body = ::closed)
        DevGameTests.test("hive_swarms_and_the_other_core_is_caught", body = ::swarms)
        DevGameTests.test("hive_without_affordable_talents_stays_calm", body = ::calm)
        DevGameTests.test("guided_swarm_brings_the_chosen_talent", body = ::chooses)
        DevGameTests.test("full_hive_keeps_its_core", body = ::keepsCore)
        DevGameTests.test("swarming_hive_goes_on_with_its_study", body = ::swarmsMidStudy)
        DevGameTests.test("pushed_out_core_dies_unless_a_hive_takes_it", body = ::expires)
        DevGameTests.test("swarm_is_caught_by_hosts_and_drops_when_broken", body = ::catches)
        DevGameTests.test("swarm_settles_nearby_or_drops", body = ::settles)
        DevGameTests.test("host_eats_a_core_by_holding_use", maxTicks = 100, body = ::eats)
        DevGameTests.test("eaten_core_gives_back_what_went_into_it", body = ::eaten)
        DevGameTests.test("hive_archetypes_are_unlocked_by_real_technologies", body = ::unlocks)
    }

    private fun sound(helper: GameTestHelper) {
        val access = helper.level.registryAccess()
        val aspects = Aspects.REGISTRY.of(access)
        val subjects = HiveSubjects.REGISTRY.of(access)
        helper.assertTrue(aspects.all.isNotEmpty() && subjects.all.isNotEmpty(), "aspects and subjects loaded")
        helper.assertValueEqual(Aspects.REGISTRY.problems(access) + HiveSubjects.REGISTRY.problems(access) + Talents.REGISTRY.problems(access), emptyList<String>(), "data problems")
        val problems = ArrayList<String>()
        for ((id, s) in subjects.all.toSortedMap()) {
            if (id.path.endsWith("/various")) continue // Tags for others to fill: see otherMods.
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

    /**
     * What docs/COMPAT.md tells other mods to do: put a block in a `hive_study` tag, use the common ore tags, or bring a
     * subject of their own. ItszuLib's dev blocks stand in for theirs.
     */
    private fun otherMods(helper: GameTestHelper) {
        val subjects = HiveSubjects.REGISTRY.of(helper.level.registryAccess())
        fun block(b: String) = subjects.index.forBlock(BuiltInRegistries.BLOCK.getValue(Identifier.parse(b)).defaultBlockState())?.id?.toString() ?: "none"
        helper.assertValueEqual(block("itszulib:dev_frag_block"), "femtocraft:industry/various", "a block in the tag")
        helper.assertValueEqual(block("itszulib:dev_machine"), "femtocraft_compat_test:machine", "a subject from another namespace")
        val missing = ArrayList<String>()
        for (archetype in listOf("growth", "fauna", "industry", "energy")) {
            val tag = id("hive_study/$archetype")
            if (BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, tag)).isEmpty) missing += "block $tag"
            if (BuiltInRegistries.ENTITY_TYPE.get(TagKey.create(Registries.ENTITY_TYPE, tag)).isEmpty) missing += "entity type $tag"
            val match = subjects[id("$archetype/various")]?.match
            helper.assertTrue(match != null && tag in match.blockTags && tag in match.entityTags, "$archetype reads $tag")
        }
        helper.assertValueEqual(missing, emptyList<String>(), "missing tags")

        // The tagged block founds an Industry core like any other subject.
        val talents = Talents.of(helper.level.registryAccess())
        val core = Hives.studied(id("industry/various"), HiveCore.fresh(), subjects, talents)
        helper.assertValueEqual(core.archetype, "Industry", "founded")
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

    // The hive block

    private val HIVE = BlockPos(4, 1, 4)
    private val SUBJECT = BlockPos(5, 1, 4)
    private val FARTHER = BlockPos(1, 2, 1)

    private fun player(helper: GameTestHelper, name: String): Pair<Player, UUID> {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, name) }
        return player to ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
    }

    /** A hive claimed by [player] with [core] in it and, if the core has an archetype, [nanites] bred ones. */
    private fun hive(helper: GameTestHelper, player: Player, core: HiveCore?, nanites: Int = 50): HiveBlockEntity {
        val be = helper.place<HiveBlockEntity>(HIVE, HiveContent.HIVE.get())
        be.claim(player.uuid)
        if (core != null) helper.assertTrue(be.seat(HiveCore.stack(core)), "the core goes in")
        if (core?.isUnfounded == false && nanites > 0) be.tank.bred.fill(NaniteStack(core.archetype, nanites), true)
        return be
    }

    /** A host standing beside the hive, in the level (hives look for hosts among its players). */
    private fun host(helper: GameTestHelper): Pair<ServerPlayer, UUID> {
        @Suppress("DEPRECATION", "removal")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        player.snapTo(helper.absoluteVec(Vec3(3.0, 1.0, 4.5)))
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "hive_host") }
        NaniteHost.contact(player)
        return player to ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
    }

    private fun leave(helper: GameTestHelper, player: ServerPlayer) {
        helper.level.server.playerList.remove(player)
    }

    private fun plant(helper: GameTestHelper, block: Block, ground: Block = Blocks.FARMLAND, at: BlockPos = SUBJECT) {
        helper.setBlock(at.below(), ground)
        helper.setBlock(at, block)
    }

    /** Steps [be] until [done], at most [max] times. @return The steps it took. */
    private fun run(helper: GameTestHelper, be: HiveBlockEntity, max: Int, done: () -> Boolean): Int {
        for (i in 0 until max) {
            if (done()) return i
            be.step(helper.level)
        }
        helper.assertTrue(done(), "not done after $max steps (status ${be.status}, study ${be.study})")
        return max
    }

    private fun unlock(helper: GameTestHelper, team: UUID, archetype: NaniteArchetype) {
        TechTree.unlock(helper.level.server, team, archetype.unlockedBy!!)
    }

    private fun core(archetype: String, vararg talents: Identifier) = HiveCore(UUID.randomUUID(), archetype, talents.toList())

    private fun shell(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val be = hive(helper, player, null)
        helper.assertTrue(be.seat(ItemStack(HiveContent.HIVE_CORE_SHELL.get())), "a shell goes in a hive")
        repeat(3) { be.step(helper.level) }
        helper.assertValueEqual(HiveCoreShellItem.fill(be.shell()), 0, "not at once")
        be.step(helper.level)
        helper.assertValueEqual(HiveCoreShellItem.fill(be.shell()), 1, "one nanite every 20 ticks")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 9, "from the host")
        helper.assertValueEqual(be.view.host, player.id, "clients know who feeds it")
        run(helper, be, 60) { be.status == HiveStatus.NO_HOST }
        helper.assertValueEqual(HiveCoreShellItem.fill(be.shell()), 10, "all the host had")
        helper.assertValueEqual(be.view.host, -1, "nobody feeds it now")
        val drops = be.shell().copy()
        NaniteHost.give(player, 45)
        run(helper, be, 200) { be.core() != null }
        helper.assertTrue(be.core()!!.isUnfounded, "an Archive core")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 5, "it takes no more than it needs")
        helper.assertValueEqual(HiveCoreShellItem.fill(drops), 10, "a shell taken out keeps what it has")
        leave(helper, player)
        helper.succeed()
    }

    private fun founds(helper: GameTestHelper) {
        val (player, team) = host(helper)
        unlock(helper, team, NaniteArchetypes.GROWTH)
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, HiveCore.fresh())
        run(helper, be, 60) { be.study != null }
        helper.assertValueEqual(be.study!!.subject, id("growth/wheat"), "the subject")
        be.step(helper.level)
        helper.assertValueEqual(be.view.host, player.id, "the host pays for it")
        val steps = run(helper, be, 200) { be.study == null }
        helper.assertValueEqual(steps, 119, "600 ticks in steps of 5, one done")
        helper.assertValueEqual(be.core()!!.archetype, "Growth", "archetype")
        helper.assertValueEqual(be.core()!!.studied, mapOf(id("growth/wheat") to 1), "studied")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 4, "six nanites for 600 ticks")
        helper.assertValueEqual(Discoveries.aspects(player), mapOf(id("growth") to 1, id("harvest") to 1), "the team's aspects")

        // From here it lives on its own kind.
        plant(helper, Blocks.CARROTS)
        be.step(helper.level)
        helper.assertValueEqual(be.view.host, -1, "the host is let go")
        run(helper, be, 60) { be.status == HiveStatus.NO_NANITES }
        repeat(50) { be.step(helper.level) }
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 4, "a founded hive never takes the host's nanites")
        leave(helper, player)
        helper.succeed()
    }

    private fun locked(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_locked")
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, HiveCore.fresh())
        run(helper, be, 60) { be.status == HiveStatus.LOCKED }
        helper.assertTrue(be.study == null && be.core()!!.isUnfounded, "nothing studied")
        unlock(helper, team, NaniteArchetypes.GROWTH)
        run(helper, be, 60) { be.study != null }
        helper.succeed()
    }

    private fun teaches(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_teaches")
        TeamKnowledge.learn(helper.level.server, team, Discoveries.CATEGORY, id("growth/wither_rose"))
        plant(helper, Blocks.WITHER_ROSE, Blocks.SOUL_SAND)
        val be = hive(helper, player, core("Growth"))
        run(helper, be, 60) { be.study != null }
        helper.assertValueEqual(be.study!!.subject, id("growth/wither_rose"), "worth it for the talent, though the team knows it")
        run(helper, be, 500) { be.study == null }
        helper.assertValueEqual(be.core()!!.talents, listOf(id("growth/withering_bloom")), "talents")
        helper.assertValueEqual(TeamKnowledge.of(player).count(Discoveries.CATEGORY, id("growth/wither_rose")), 1, "the study is counted")
        helper.succeed()
    }

    private fun animal(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_animal")
        val be = hive(helper, player, core("Fauna"))
        val cow = helper.spawnWithNoFreeWill(EntityType.COW, BlockPos(6, 1, 4))
        run(helper, be, 60) { be.study != null }
        helper.assertValueEqual(be.study!!.target.entity.orElse(null), cow.uuid, "the cow")
        be.step(helper.level)
        helper.assertValueEqual(be.view.entity, cow.id, "clients know which entity")
        cow.snapTo(helper.absoluteVec(Vec3(2.5, 1.0, 2.5)))
        run(helper, be, 200) { be.study == null }
        helper.assertTrue(TeamKnowledge.knows(player, Discoveries.CATEGORY, id("fauna/cow")), "the cow is discovered, wherever it went")
        helper.succeed()
    }

    private fun vanishes(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_vanishes")
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, core("Growth"))
        run(helper, be, 60) { be.study != null }
        repeat(10) { be.step(helper.level) }
        helper.setBlock(SUBJECT, Blocks.AIR)
        be.step(helper.level)
        helper.assertTrue(be.study == null, "the study ends")
        helper.assertTrue(Discoveries.aspects(player).isEmpty(), "nothing learned")

        // Another core does not take over a study.
        plant(helper, Blocks.WHEAT)
        run(helper, be, 60) { be.study != null }
        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(core("Growth"))))
        be.step(helper.level)
        helper.assertTrue(be.study == null, "a new core starts afresh")
        helper.succeed()
    }

    private fun ownNanites(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_nanites")
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, core("Growth"), nanites = 0)
        run(helper, be, 60) { be.status == HiveStatus.NO_NANITES }
        helper.assertTrue(be.study != null, "something new waits for a nanite")
        be.tank.bred.fill(NaniteStack("Growth", 6), true)
        run(helper, be, 130) { be.study == null }
        helper.assertValueEqual(be.tank.bred.amount, 0, "six of its own for 600 ticks")
        helper.assertTrue(id("growth/wheat") in be.core()!!.studied, "studied")
        helper.succeed()
    }

    private fun breeds(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_breeds")
        val be = hive(helper, player, core("Fauna", id("fauna/regrowth")), nanites = 0)
        repeat(50) { be.step(helper.level) }
        helper.assertValueEqual(be.tank.bred.amount, 0, "nothing comes of nothing")
        helper.assertTrue(be.hungry, "hungry")
        helper.assertTrue(!be.food.canInsert(0, IItemStack.of(ItemStack(Items.WHEAT))), "it does not eat plants")
        be.food.setSlot(0, IItemStack.of(ItemStack(Items.BEEF, 1)))
        repeat(10) { be.step(helper.level) }
        helper.assertTrue(kotlin.math.abs(be.breeding - .5) < 1e-6 && be.tank.bred.amount == 0, "halfway to the first nanite, but ${be.breeding}")
        repeat(31) { be.step(helper.level) }
        helper.assertValueEqual(be.tank.bred.contents(), listOf(NaniteStack("Fauna", 2)), "Regrowth breeds twice as fast: 2 in 200 ticks")
        helper.assertTrue(be.food.get(0).isEmpty() && !be.hungry, "one meal lasts three nanites")
        repeat(60) { be.step(helper.level) }
        helper.assertValueEqual(be.tank.bred.amount, 3, "and no more")
        helper.assertTrue(be.hungry, "hungry again")

        helper.assertTrue(!be.tank.canFill(NaniteStack("Fauna", 1)) && !be.tank.canFill(NaniteRegistry.archive(1)), "no nanites go in")
        val menu = HiveMenu(1, player.inventory, be)
        menu.dispatchAction(player, HiveMenu.ACTION_TAKE, 0)
        helper.assertValueEqual(PlayerNanites.tank(player).contents(), listOf(NaniteStack("Fauna", 3)), "the player's nanites")
        helper.assertValueEqual(be.tank.bred.amount, 0, "taken")

        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(HiveCore.fresh())))
        repeat(50) { be.step(helper.level) }
        helper.assertValueEqual(be.tank.bred.amount, 0, "an Archive core breeds nothing")
        helper.succeed()
    }

    private fun foods(helper: GameTestHelper) {
        val access = helper.level.registryAccess()
        val foods = HiveFoods.REGISTRY.of(access)
        helper.assertValueEqual(HiveFoods.REGISTRY.problems(access), emptyList<String>(), "food problems")
        fun eats(archetype: String, item: net.minecraft.world.item.Item, nanites: Int) = helper.assertValueEqual(foods.nanites(archetype, ItemStack(item)), nanites, "$archetype eats $item")
        eats("Growth", Items.WHEAT_SEEDS, 1)
        eats("Growth", Items.WHEAT, 2)
        eats("Growth", Items.HAY_BLOCK, 12)
        eats("Growth", Items.BEEF, 0)
        eats("Fauna", Items.BEEF, 3)
        eats("Fauna", Items.ROTTEN_FLESH, 1)
        eats("Industry", Items.IRON_INGOT, 6)
        eats("Archive", Items.WHEAT, 0)
        val fed = HiveSubjects.REGISTRY.of(access).all.values.mapNotNullTo(sortedSetOf()) { it.founds.orElse(null) }
            .filter { a -> !HiveBlockEntity.drinksPower(a) && foods.all.values.none { it.archetype == a } }
        helper.assertValueEqual(fed, emptyList<String>(), "founded archetypes with nothing to eat")
        helper.succeed()
    }

    private fun power(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_power")
        val be = hive(helper, player, core("Energy"), nanites = 0)
        be.step(helper.level)
        helper.assertTrue(be.hungry && be.leaf.isActive(), "it wants power")
        helper.assertTrue(!be.food.canInsert(0, IItemStack.of(ItemStack(Items.IRON_INGOT))), "and eats nothing")
        be.battery.setStorage(HiveBlockEntity.POWER_PER_NANITE)
        repeat(41) { be.step(helper.level) }
        helper.assertValueEqual(be.tank.bred.contents(), listOf(NaniteStack("Energy", 1)), "one nanite")
        helper.assertValueEqual(be.battery.storage(), 0.0, "its power is used")
        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(core("Growth"))))
        be.step(helper.level)
        helper.assertTrue(!be.leaf.isActive(), "a Growth hive leaves the power network")
        helper.succeed()
    }

    private fun skips(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_skips")
        plant(helper, Blocks.WHEAT)
        plant(helper, Blocks.CARROTS, at = FARTHER)
        val be = hive(helper, player, core("Growth"))
        val menu = HiveMenu(1, player.inventory, be)
        run(helper, be, 60) { be.study != null }
        be.step(helper.level)
        helper.assertValueEqual(be.study!!.subject, id("growth/wheat"), "the nearest")
        menu.dispatchAction(player, HiveMenu.ACTION_SKIP, HiveMenu.key(id("growth/carrots")))
        helper.assertTrue(be.study != null && be.skipped.isEmpty(), "a click meant for something else does nothing")
        menu.dispatchAction(player, HiveMenu.ACTION_SKIP, HiveMenu.key(id("growth/wheat")))
        helper.assertTrue(be.study == null, "the study stops")
        helper.assertValueEqual(be.skipped[id("growth/wheat")]!!, Blocks.WHEAT.name, "listed by name")
        run(helper, be, 60) { be.study != null }
        be.step(helper.level)
        helper.assertValueEqual(be.study!!.subject, id("growth/carrots"), "the other one")
        menu.dispatchAction(player, HiveMenu.ACTION_SKIP, HiveMenu.key(id("growth/carrots")))
        run(helper, be, 90) { be.status == HiveStatus.BLOCKED }
        repeat(60) { be.step(helper.level) }
        helper.assertTrue(be.study == null && be.status == HiveStatus.BLOCKED, "nothing is left")
        menu.dispatchAction(player, HiveMenu.ACTION_UNSKIP, HiveMenu.key(id("growth/wheat")))
        run(helper, be, 90) { be.study != null }
        helper.assertValueEqual(be.study!!.subject, id("growth/wheat"), "allowed again")

        // It is saved with its name.
        val saved = be.saveWithFullMetadata(helper.level.registryAccess())
        val loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(helper.absolutePos(HIVE), helper.getBlockState(HIVE), saved, helper.level.registryAccess()) as HiveBlockEntity
        helper.assertValueEqual(loaded.skipped, mapOf(id("growth/carrots") to Blocks.CARROTS.name as net.minecraft.network.chat.Component), "after a reload")
        helper.succeed()
    }

    private fun blocksKinds(helper: GameTestHelper) {
        val (player, team) = host(helper)
        unlock(helper, team, NaniteArchetypes.GROWTH)
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, HiveCore.fresh())
        val menu = HiveMenu(1, player.inventory, be)
        run(helper, be, 60) { be.study != null }
        val growth = NaniteArchetypes.ALL.indexOf(NaniteArchetypes.GROWTH)
        menu.dispatchAction(player, HiveMenu.ACTION_KIND, growth)
        run(helper, be, 90) { be.status == HiveStatus.BLOCKED }
        helper.assertTrue(be.study == null && be.core()!!.isUnfounded, "it does not become Growth")
        val left = NaniteHost.archiveNanites(player)
        repeat(60) { be.step(helper.level) }
        helper.assertValueEqual(NaniteHost.archiveNanites(player), left, "and takes nothing meanwhile")
        menu.dispatchAction(player, HiveMenu.ACTION_KIND, growth)
        run(helper, be, 90) { be.study != null }
        leave(helper, player)
        helper.succeed()
    }

    private fun neverRepeats(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_repeats")
        plant(helper, Blocks.WHEAT)
        val studied = core("Growth").copy(studied = mapOf(id("growth/wheat") to 1))
        val be = hive(helper, player, studied, nanites = HiveBlockEntity.KNOWN_RESERVE - 1)
        for (path in listOf("growth/wheat", "growth/carrots")) TeamKnowledge.learn(helper.level.server, team, Discoveries.CATEGORY, id(path))
        fun waits(status: HiveStatus) {
            run(helper, be, 90) { be.status == status }
            val nanites = be.tank.bred.amount
            repeat(100) { be.step(helper.level) }
            helper.assertTrue(be.study == null && be.status == status && be.tank.bred.amount == nanites, "waits, $status, but ${be.status}")
        }
        waits(HiveStatus.ALL_STUDIED)

        // What only the team knows is worth one study, once there are nanites to spare.
        plant(helper, Blocks.CARROTS, at = FARTHER)
        waits(HiveStatus.SAVING)
        be.tank.bred.fill(NaniteStack("Growth", 1), true)
        run(helper, be, 60) { be.study != null }
        helper.assertValueEqual(be.study!!.subject, id("growth/carrots"), "studied, though farther away")
        run(helper, be, 200) { be.study == null }
        be.tank.bred.fill(NaniteStack("Growth", 100), true)
        waits(HiveStatus.ALL_STUDIED)
        helper.assertValueEqual(be.core()!!.studied, mapOf(id("growth/wheat") to 1, id("growth/carrots") to 1), "each once")
        helper.succeed()
    }

    private fun switches(helper: GameTestHelper) {
        val (player, _) = host(helper)
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, null)
        val menu = HiveMenu(1, player.inventory, be)
        menu.dispatchAction(player, HiveMenu.ACTION_FEEDS, 0)
        be.seat(ItemStack(HiveContent.HIVE_CORE_SHELL.get()))
        repeat(20) { be.step(helper.level) }
        helper.assertValueEqual(be.status, HiveStatus.FEED_OFF, "a shell waits")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 10, "the host keeps theirs")

        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(core("Growth"))))
        be.food.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT, 4)))
        repeat(50) { be.step(helper.level) }
        helper.assertTrue(be.food.get(0).toMinecraft().count == 4 && be.tank.bred.amount == 0 && !be.hungry, "it does not eat")
        menu.dispatchAction(player, HiveMenu.ACTION_FEEDS, 0)
        repeat(50) { be.step(helper.level) }
        helper.assertTrue(be.food.get(0).toMinecraft().count == 3, "it eats again")

        be.tank.bred.fill(NaniteStack("Growth", 20), true)
        run(helper, be, 60) { (be.study?.progress ?: 0.0) > 50 }
        menu.dispatchAction(player, HiveMenu.ACTION_STUDIES, 0)
        val study = be.study!!
        repeat(60) { be.step(helper.level) }
        helper.assertTrue(be.study == study && be.status == HiveStatus.STUDY_OFF && be.view.target.isEmpty, "the study waits")
        menu.dispatchAction(player, HiveMenu.ACTION_STUDIES, 0)
        run(helper, be, 130) { be.study == null }
        helper.assertTrue(id("growth/wheat") in be.core()!!.studied, "and goes on")

        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(core("Energy"))))
        be.step(helper.level)
        helper.assertTrue(be.leaf.isActive(), "an Energy hive takes power")
        be.toggleFeeds()
        be.step(helper.level)
        helper.assertTrue(!be.leaf.isActive(), "unless told not to")
        leave(helper, player)
        helper.succeed()
    }

    private fun registry(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_registry")
        val be = hive(helper, player, core("Growth"))
        be.step(helper.level)
        val pos = GlobalPos.of(helper.level.dimension(), helper.absolutePos(HIVE))
        helper.assertValueEqual(HiveRegistry.forTeam(team), listOf(HiveRecord(pos, player.uuid, be.core()!!)), "the team's hives")
        be.slot.setSlot(0, IItemStack.Empty)
        be.step(helper.level)
        helper.assertTrue(pos !in HiveRegistry.state, "no core, no record")
        be.seat(HiveCore.stack(core("Fauna")))
        be.step(helper.level)
        helper.assertTrue(pos in HiveRegistry.state, "back with another core")
        helper.level.destroyBlock(helper.absolutePos(HIVE), true)
        helper.assertTrue(pos !in HiveRegistry.state, "a broken hive leaves")
        helper.assertItemEntityPresent(HiveContent.HIVE_CORE.get(), HIVE, 2.0)
        helper.succeed()
    }

    private fun store(helper: GameTestHelper) {
        val pos = GlobalPos.of(helper.level.dimension(), helper.absolutePos(HIVE))
        val hives = mapOf(pos to HiveRecord(pos, UUID.randomUUID(), core("Growth", id("growth/quick_harvest")).withStudy(id("growth/wheat"))))
        val ops = helper.level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
        val read = HiveRegistry.FORMAT.decode(HiveRegistry.FORMAT.encode(hives, ops), ops, java.nio.file.Path.of("test"))
        helper.assertValueEqual(read, hives, "hives.dat")
        helper.succeed()
    }

    private fun reload(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_reload")
        plant(helper, Blocks.WHEAT)
        val be = hive(helper, player, core("Growth"))
        run(helper, be, 60) { be.study != null }
        repeat(30) { be.step(helper.level) }
        be.toggleKind("Fauna")
        be.toggleFeeds()
        val saved = be.saveWithFullMetadata(helper.level.registryAccess())
        val study = be.study!!
        val core = be.core()!!
        helper.setBlock(HIVE, Blocks.AIR)
        helper.setBlock(HIVE, HiveContent.HIVE.get())
        helper.level.setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity.loadStatic(helper.absolutePos(HIVE), helper.getBlockState(HIVE), saved, helper.level.registryAccess())!!)
        val loaded = helper.getBlockEntity(HIVE, HiveBlockEntity::class.java)
        helper.assertValueEqual(loaded.study!!, study, "the study")
        helper.assertValueEqual(loaded.core()!!, core, "the core")
        helper.assertValueEqual(loaded.owner!!, player.uuid, "the owner")
        helper.assertValueEqual(loaded.tank.bred.amount, be.tank.bred.amount, "nanites")
        helper.assertTrue(loaded.blockedKinds == setOf("Fauna") && !loaded.feeds && loaded.studies, "what it was told")
        helper.assertValueEqual(run(helper, loaded, 200) { loaded.study == null }, 90, "it goes on where it was")
        helper.succeed()
    }

    private fun closed(helper: GameTestHelper) {
        val (owner, _) = player(helper, "hive_owner")
        val (stranger, _) = player(helper, "hive_stranger")
        helper.setBlock(HIVE, HiveContent.HIVE.get())
        val be = helper.getBlockEntity(HIVE, HiveBlockEntity::class.java)
        fun use(player: Player, stack: ItemStack): Boolean {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
            val at = helper.absolutePos(HIVE)
            val hit = BlockHitResult(at.center, Direction.UP, at, false)
            return helper.level.getBlockState(at).useItemOn(stack, helper.level, player, InteractionHand.MAIN_HAND, hit).consumesAction()
        }
        helper.assertTrue(use(owner, HiveCore.stack(core("Growth"))), "the first to use it")
        helper.assertValueEqual(be.owner!!, owner.uuid, "claims it")
        helper.assertTrue(be.core() != null && owner.mainHandItem.isEmpty, "the core went from hand to hive")
        helper.assertTrue(!be.canAccess(stranger) && !HiveMenu(1, stranger.inventory, be).stillValid(stranger), "another team")
        be.slot.setSlot(0, IItemStack.Empty)
        helper.assertTrue(!use(stranger, HiveCore.stack(core("Fauna"))), "cannot put a core in")
        helper.assertTrue(be.core() == null && !stranger.mainHandItem.isEmpty, "and keeps it")
        helper.succeed()
    }

    // Swarming

    private val QUICK = id("growth/quick_harvest")

    private fun know(helper: GameTestHelper, team: UUID, vararg subjects: String) =
        subjects.forEach { TeamKnowledge.learn(helper.level.server, team, Discoveries.CATEGORY, id(it)) }

    private fun swarmAt(helper: GameTestHelper, pos: BlockPos) = helper.level.getBlockEntity(pos) as? SwarmClusterBlockEntity

    /** Uses the block at [at] (in the level) with an empty hand. */
    private fun use(helper: GameTestHelper, player: Player, at: BlockPos): Boolean {
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
        return helper.level.getBlockState(at).useWithoutItem(helper.level, player, BlockHitResult(at.center, Direction.UP, at, false)).consumesAction()
    }

    private fun carried(player: Player): List<HiveCore> = (0 until player.inventory.containerSize).mapNotNull { HiveCore.of(player.inventory.getItem(it)) }

    /** The experience lying around the hive, which it takes away. Orbs of one award all differ here, so none merge. */
    private fun experience(helper: GameTestHelper): Int = helper.level
        .getEntitiesOfClass(ExperienceOrb::class.java, AABB(helper.absolutePos(HIVE)).inflate(3.0)).sumOf { orb -> orb.value.also { orb.discard() } }

    private fun swarms(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_swarms")
        NaniteHost.contact(player)
        val old = core("Growth").withStudy(id("growth/wheat"))
        val be = hive(helper, player, old)
        be.step(helper.level)
        helper.assertTrue(be.swarm == null && !be.view.restless, "nothing to gain yet")
        know(helper, team, "growth/wheat")
        be.step(helper.level)
        val now = helper.level.gameTime
        helper.assertTrue(be.swarm!!.at in now + Swarms.MIN_WAIT..now + Swarms.MAX_WAIT, "it swarms within the window")
        helper.assertTrue(be.view.restless, "and shows it")
        repeat(20) { be.step(helper.level) }
        helper.assertValueEqual(be.core()!!, old, "not before")

        helper.assertTrue(be.hastenSwarm(helper.level), "its time comes")
        be.step(helper.level)
        val loose = be.loose!!
        val out = swarmAt(helper, loose.pos)!!.core()!!
        val cores = listOf(be.core()!!, out).sortedBy { it.generation }
        helper.assertValueEqual(cores[0].copy(expiresAt = null), old, "the old core")
        helper.assertValueEqual(cores[1].talents, listOf(QUICK), "the new one has the only talent they could afford")
        helper.assertValueEqual(listOf(cores[1].generation, cores[1].parent, cores[1].studied), listOf(1, old.id, old.studied), "and is its copy")
        helper.assertValueEqual(out.expiresAt!!, now + Swarms.LOOSE_TICKS, "the one pushed out has only so long")
        helper.assertTrue(be.core()!!.expiresAt == null, "the other has not")
        helper.assertValueEqual(be.looseTicks()!!, Swarms.LOOSE_TICKS, "the hive knows")

        // One at a time, also after a reload.
        know(helper, team, "growth/carrots", "growth/potatoes")
        be.step(helper.level)
        helper.assertTrue(be.swarm == null, "it waits for the last swarm")
        val saved = be.saveWithFullMetadata(helper.level.registryAccess())
        val loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(helper.absolutePos(HIVE), helper.getBlockState(HIVE), saved, helper.level.registryAccess()) as HiveBlockEntity
        helper.assertValueEqual(loaded.loose!!, loose, "saved")
        helper.assertTrue(use(helper, player, loose.pos), "caught")
        helper.assertValueEqual(carried(player), listOf(out), "in the player's inventory")
        helper.assertTrue(helper.level.getBlockState(loose.pos).isAir, "nothing stays behind")
        be.step(helper.level)
        helper.assertTrue(be.loose == null && be.swarm != null, "ready for the next")
        be.slot.setSlot(0, IItemStack.Empty)
        be.step(helper.level)
        helper.assertTrue(be.swarm == null, "without its core it is not")
        helper.succeed()
    }

    private fun calm(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_calm")
        know(helper, team, "growth/wheat")
        val be = hive(helper, player, core("Growth", QUICK))
        repeat(10) { be.step(helper.level) }
        helper.assertTrue(be.swarm == null && !be.hastenSwarm(helper.level), "it has all the aspects can carry")
        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(HiveCore.fresh())))
        repeat(10) { be.step(helper.level) }
        helper.assertTrue(be.swarm == null, "an Archive core never swarms")
        helper.succeed()
    }

    private fun chooses(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_chooses")
        val level = helper.level
        val old = core("Growth")
        val be = hive(helper, player, old)
        val menu = HiveMenu(1, player.inventory, be)
        fun click(talent: Identifier) = menu.handleAction(player, HiveMenu.ACTION_CHOOSE, HiveMenu.key(talent))
        know(helper, team, *HiveSubjects.REGISTRY.of(level.registryAccess()).all.keys.filter { it.path.startsWith("growth/") }.map { it.path }.toTypedArray())
        be.step(level)
        val talents = Talents.of(level.registryAccess())
        val choices = Swarms.choices(old, Discoveries.aspects(TeamKnowledge.of(player), HiveSubjects.REGISTRY.of(level.registryAccess())), talents)
        helper.assertTrue(be.swarm != null && choices.size > 1, "restless, with several to choose from: $choices")
        click(choices.last())
        helper.assertTrue(be.swarm!!.chosen == null, "not without the research")
        TechTree.unlock(level.server, team, Swarms.GUIDED)
        val taught = talents.inArchetype("Growth").entries.first { it.value.taught }.key
        click(taught)
        helper.assertTrue(be.swarm!!.chosen == null, "nothing the swarm could not bring")
        // Each in turn, so that chance cannot pass for the choice.
        for (choice in choices) {
            be.slot.setSlot(0, IItemStack.of(HiveCore.stack(old.copy(id = UUID.randomUUID()))))
            be.step(level)
            click(choice)
            helper.assertValueEqual(be.swarm!!.chosen!!, choice, "chosen")
            click(choice)
            helper.assertTrue(be.swarm!!.chosen == null, "a second click leaves it to chance")
            click(choice)
            val saved = be.saveWithFullMetadata(level.registryAccess())
            val loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(be.blockPos, be.blockState, saved, level.registryAccess()) as HiveBlockEntity
            helper.assertValueEqual(loaded.swarm!!, be.swarm!!, "saved")
            be.hastenSwarm(level)
            be.step(level)
            val out = be.loose!!.pos
            val new = listOf(be.core()!!, swarmAt(helper, out)!!.core()!!).maxBy { it.generation }
            helper.assertValueEqual(new.talents, listOf(choice), "the swarm brings it")
            level.removeBlock(out, false)
            be.step(level)
        }
        helper.succeed()
    }

    private fun keepsCore(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_keeps_core")
        val level = helper.level
        val inside = core("Growth")
        val other = core("Fauna")
        val be = hive(helper, player, inside)
        val at = be.blockPos
        player.setItemInHand(InteractionHand.MAIN_HAND, HiveCore.stack(other))
        fun use() = level.getBlockState(at).useItemOn(player.mainHandItem, level, player, InteractionHand.MAIN_HAND, BlockHitResult(at.center, Direction.UP, at, false))
        helper.assertTrue(use().consumesAction(), "the hive takes the click, so the core is not eaten")
        helper.assertTrue(player.mainHandItem.doesSneakBypassUse(level, at, player), "a sneaking player's too")
        helper.assertTrue(!player.mainHandItem.doesSneakBypassUse(level, at.below(), player), "but only a hive")
        helper.assertValueEqual(be.core()!!, inside, "it keeps its core")
        helper.assertValueEqual(HiveCore.of(player.mainHandItem)!!, other, "and the player theirs")
        // Nor do they swap on the screen, with either button or a hotbar key.
        val menu = HiveMenu(1, player.inventory, be)
        menu.setCarried(HiveCore.stack(other))
        for (button in 0..1) {
            menu.clicked(0, button, ContainerInput.PICKUP, player)
            helper.assertValueEqual(be.core()!!, inside, "not by a click on the screen")
        }
        helper.assertValueEqual(HiveCore.of(menu.carried)!!, other, "still carried")
        menu.setCarried(ItemStack.EMPTY)
        menu.clicked(0, player.inventory.selectedSlot, ContainerInput.SWAP, player)
        helper.assertValueEqual(be.core()!!, inside, "nor by a hotbar key")
        menu.clicked(0, 0, ContainerInput.PICKUP, player)
        helper.assertValueEqual(HiveCore.of(menu.carried)!!, inside, "it can still be taken out")
        menu.setCarried(ItemStack.EMPTY)
        helper.assertTrue(use().consumesAction(), "and an empty hive")
        helper.assertValueEqual(be.core()!!, other, "takes the other")
        helper.succeed()
    }

    private fun swarmsMidStudy(helper: GameTestHelper) {
        val (player, team) = player(helper, "hive_mid_study")
        plant(helper, Blocks.CARROTS)
        know(helper, team, "growth/wheat")
        val be = hive(helper, player, core("Growth"))
        run(helper, be, 60) { (be.study?.progress ?: 0.0) > 50 }
        val progress = be.study!!.progress
        be.hastenSwarm(helper.level)
        be.step(helper.level)
        helper.assertTrue(be.loose != null, "swarmed")
        helper.assertValueEqual(be.study!!.core, be.core()!!.id, "whichever core stays")
        be.step(helper.level)
        helper.assertTrue(be.study!!.progress > progress, "goes on with the study")
        helper.succeed()
    }

    private fun expires(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_expires")
        val level = helper.level
        val now = level.gameTime
        val at = SwarmClusterBlock.release(level, helper.absolutePos(HIVE), core("Growth").copy(expiresAt = now + 1))!!
        val cluster = swarmAt(helper, at)!!
        cluster.expire(level)
        helper.assertTrue(swarmAt(helper, at) != null, "it lives until then")
        cluster.hold(core("Growth").copy(expiresAt = now))
        cluster.expire(level)
        helper.assertTrue(level.getBlockState(at).isAir, "then it is gone")
        helper.assertItemEntityNotPresent(HiveContent.HIVE_CORE.get())
        helper.assertValueEqual(experience(helper), 0, "for nobody")

        val be = hive(helper, player, core("Growth").copy(expiresAt = now + 1), nanites = 0)
        be.step(level)
        helper.assertTrue(be.core()!!.expiresAt == null, "a hive saves it")
        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(core("Growth").copy(expiresAt = now))))
        be.step(level)
        helper.assertTrue(be.core() == null && !be.shell().isEmpty, "but not one that has died")

        player.inventory.setItem(3, HiveCore.stack(core("Growth").copy(expiresAt = now)))
        player.inventory.setItem(4, HiveCore.stack(core("Growth").copy(expiresAt = now + 1000)))
        player.inventory.setItem(5, HiveCore.stack(core("Growth")))
        helper.succeedWhen {
            for (i in 3..5) player.inventory.getItem(i).inventoryTick(level, player, null)
            helper.assertTrue(player.inventory.getItem(3).`is`(HiveContent.HIVE_CORE_SHELL.get()), "carried, it leaves its shell")
            helper.assertValueEqual(carried(player).size, 2, "the others live")
        }
    }

    private fun catches(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_catches")
        val loose = core("Fauna", id("fauna/a"), id("fauna/b")).copy(expiresAt = helper.level.gameTime + 1000)
        val at = SwarmClusterBlock.release(helper.level, helper.absolutePos(HIVE), loose)!!
        helper.assertTrue(!use(helper, player, at) && swarmAt(helper, at) != null && carried(player).isEmpty(), "only a host can")
        NaniteHost.contact(player)
        helper.assertTrue(use(helper, player, at), "a host can")
        helper.assertValueEqual(carried(player), listOf(loose), "it keeps its time")
        helper.assertValueEqual(experience(helper), 20, "experience for catching it")

        // Broken by a player, the block entity has dropped its core before the block is asked for experience.
        SwarmClusterBlock.release(helper.level, helper.absolutePos(HIVE), loose)
        val breaker = helper.makeMockServerPlayerInLevel()
        breaker.setGameMode(GameType.SURVIVAL)
        breaker.snapTo(at.center)
        helper.assertTrue(breaker.gameMode.destroyBlock(at), "broken")
        helper.assertItemEntityPresent(HiveContent.HIVE_CORE.get(), HIVE, 3.0)
        helper.assertValueEqual(experience(helper), 20, "experience for breaking it")

        // The same after a reload.
        SwarmClusterBlock.release(helper.level, helper.absolutePos(HIVE), loose)
        val saved = swarmAt(helper, at)!!.saveWithFullMetadata(helper.level.registryAccess())
        val loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(at, helper.level.getBlockState(at), saved, helper.level.registryAccess()) as SwarmClusterBlockEntity
        helper.assertValueEqual(loaded.experience, 20, "after a reload")
        helper.succeed()
    }

    private fun settles(helper: GameTestHelper) {
        val loose = core("Growth").copy(expiresAt = helper.level.gameTime + 1000)
        for (at in BlockPos.betweenClosed(HIVE.offset(-1, -1, -1), HIVE.offset(1, 1, 1))) helper.setBlock(at, Blocks.STONE)
        val hive = helper.absolutePos(HIVE)
        helper.assertTrue(SwarmClusterBlock.release(helper.level, hive, loose, 1) == null, "no room")
        helper.assertItemEntityPresent(HiveContent.HIVE_CORE.get(), HIVE.above(), 2.0)
        helper.assertValueEqual(experience(helper), 10, "with its experience")
        val free = HIVE.offset(1, 0, 1)
        helper.setBlock(free, Blocks.SHORT_GRASS)
        helper.setBlock(HIVE.west(), Blocks.WATER)
        helper.assertValueEqual(SwarmClusterBlock.release(helper.level, hive, loose, 1)!!, helper.absolutePos(free), "in the grass, not in the water")
        helper.succeed()
    }

    /** Through the game's own item use, ticked by the player. */
    private fun eats(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val old = core("Growth").withStudy(id("growth/wheat")).withStudy(id("growth/carrots"))
        fun hold(stack: ItemStack) = player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        fun use() = player.gameMode.useItem(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND).consumesAction()
        hold(ItemStack(HiveContent.HIVE_CORE.get()))
        helper.assertTrue(!use() && !player.isUsingItem, "one that was never started is not food")
        hold(HiveCore.stack(old))
        val had = NaniteHost.archiveNanites(player)
        helper.assertTrue(use() && player.isUsingItem, "a host starts to eat it")
        repeat(HiveCoreItem.EAT_TICKS - 1) { player.doTick() }
        helper.assertValueEqual(HiveCore.of(player.mainHandItem)!!, old, "nothing happens before the end")
        player.releaseUsingItem()
        helper.assertValueEqual(HiveCore.of(player.mainHandItem)!!, old, "letting go keeps it")
        helper.assertTrue(use(), "again")
        repeat(HiveCoreItem.EAT_TICKS) { player.doTick() }
        helper.assertTrue(player.mainHandItem.`is`(HiveContent.HIVE_CORE_SHELL.get()), "its shell is left")
        helper.assertValueEqual(HiveCoreShellItem.fill(player.mainHandItem), 0, "empty")
        helper.assertTrue(NaniteHost.archiveNanites(player) >= had + old.eatenNanites, "with half its nanites back")
        player.discard()
        helper.succeed()
    }

    private fun eaten(helper: GameTestHelper) {
        val (player, _) = player(helper, "hive_eaten")
        player.snapTo(helper.absolutePos(HIVE).center)
        val level = helper.level
        val item = HiveContent.HIVE_CORE.get()
        fun eat(core: HiveCore): Pair<Int, Int> {
            val had = NaniteHost.archiveNanites(player)
            helper.assertTrue(item.finishUsingItem(HiveCore.stack(core), level, player).`is`(HiveContent.HIVE_CORE_SHELL.get()), "a shell")
            return NaniteHost.archiveNanites(player) - had to experience(helper)
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, HiveCore.stack(core("Growth")))
        helper.assertTrue(!item.use(level, player, InteractionHand.MAIN_HAND).consumesAction() && !player.isUsingItem, "only a host eats one")
        NaniteHost.contact(player)
        val old = core("Growth").withStudy(id("growth/wheat"))
        helper.assertValueEqual(eat(old), old.eatenNanites to 3, "nanites and experience")
        val copy = Swarms.copy(old, QUICK, level.random)
        helper.assertValueEqual(eat(copy), 0 to 0, "nothing for a copy that never did anything")
        helper.assertValueEqual(eat(copy.withStudy(id("growth/carrots"))), 0 to 3, "experience for its own study")
        helper.assertValueEqual(eat(old.copy(expiresAt = level.gameTime)), 0 to 0, "nor for a dead one")
        val saved = HiveCore.CODEC.encodeStart(NbtOps.INSTANCE, copy).orThrow
        helper.assertValueEqual(HiveCore.CODEC.parse(NbtOps.INSTANCE, saved).orThrow, copy, "saved")
        helper.succeed()
    }

    private fun unlocks(helper: GameTestHelper) {
        val technologies = TechTree.of(helper.level.registryAccess())
        val problems = NaniteArchetypes.ALL.mapNotNull { a -> a.unlockedBy?.takeIf { technologies[it] == null }?.let { "${a.id}: no technology $it" } }
        helper.assertValueEqual(problems, emptyList<String>(), "archetypes")
        val founded = HiveSubjects.REGISTRY.of(helper.level.registryAccess()).all.values.mapNotNullTo(sortedSetOf()) { it.founds.orElse(null) }
        helper.assertValueEqual(founded.filter { NaniteArchetypes.byId(it)?.unlockedBy == null }, emptyList<String>(), "founded without research")
        helper.succeed()
    }
}
