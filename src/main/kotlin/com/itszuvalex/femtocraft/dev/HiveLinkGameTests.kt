package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.hive.HiveLink
import com.itszuvalex.femtocraft.hive.HiveLinks
import com.itszuvalex.femtocraft.hive.HiveRecord
import com.itszuvalex.femtocraft.hive.HiveRegistry
import com.itszuvalex.femtocraft.hive.HiveMenu
import com.itszuvalex.femtocraft.hive.LinkBook
import com.itszuvalex.femtocraft.hive.LinkState
import com.itszuvalex.femtocraft.hive.MachineHives
import com.itszuvalex.femtocraft.hive.NaniteBoost
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.GerminationChamberBlockEntity
import com.itszuvalex.femtocraft.industry.GerminationChamberMenu
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.MachineMenu
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.GlobalPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.NbtOps
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.material.Fluids
import net.neoforged.neoforge.fluids.FluidStack
import java.util.UUID

/** Game tests for machines linked to hives (DECISIONS D29): finding, choosing and losing a hive, and what it does for a machine. */
object HiveLinkGameTests {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    private val NEAR = BlockPos(3, 1, 2)
    private val FAR = BlockPos(8, 1, 7)
    private val FURNACE = BlockPos(1, 1, 2)
    private val CHAMBER = BlockPos(1, 1, 5)

    fun register() {
        DevGameTests.test("machine_links_to_the_nearest_hive_of_its_kind", body = ::nearest)
        DevGameTests.test("full_hive_refuses_machines", body = ::full)
        DevGameTests.test("machine_keeps_the_hive_a_player_chose", body = ::chosen)
        DevGameTests.test("link_follows_the_core_without_the_hive_loaded", body = ::follows)
        DevGameTests.test("broken_hives_and_machines_leave_their_links", body = ::broken)
        DevGameTests.test("machine_uses_only_its_teams_hives", body = ::teams)
        DevGameTests.test("linked_furnace_smelts_faster", maxTicks = 200, body = ::furnace)
        DevGameTests.test("furnace_without_nanites_works_as_before", body = ::plain)
        DevGameTests.test("linked_germination_chamber_grows_faster", body = ::chamber)
        DevGameTests.test("furnace_keeps_its_nanites_and_owner_through_a_reload", body = ::reload)
        DevGameTests.test("hive_link_store_round_trips", body = ::store)
    }

    private fun player(helper: GameTestHelper, name: String): Player {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, name) }
        return player
    }

    private fun hive(helper: GameTestHelper, at: BlockPos, owner: Player, archetype: String, vararg talents: String): HiveBlockEntity {
        val be = helper.place<HiveBlockEntity>(at, HiveContent.HIVE.get())
        be.claim(owner.uuid)
        be.toggleStudies()
        seat(helper, be, archetype, *talents)
        return be
    }

    private fun seat(helper: GameTestHelper, be: HiveBlockEntity, archetype: String, vararg talents: String) {
        be.slot.setSlot(0, IItemStack.of(HiveCore.stack(HiveCore(UUID.randomUUID(), archetype, talents.map(::id).sorted()))))
        be.step(helper.level)
    }

    private fun furnace(helper: GameTestHelper, owner: Player, at: BlockPos = FURNACE, nanites: Int = 10): NanoFurnaceBlockEntity {
        val be = helper.place<NanoFurnaceBlockEntity>(at, IndustryContent.NANO_FURNACE.get())
        be.hiveLinks.claim(owner.uuid)
        be.boost.tank.fill(NaniteStack("Industry", nanites), true)
        be.hiveLinks.look()
        return be
    }

    private fun GameTestHelper.pos(at: BlockPos) = GlobalPos.of(level.dimension(), absolutePos(at))

    private fun hiveOf(helper: GameTestHelper, be: NanoFurnaceBlockEntity) = named(helper, be.hiveLinks.hive("Industry"))

    /** Which of the tests' hives stands at [pos]. */
    private fun named(helper: GameTestHelper, pos: BlockPos?): BlockPos = listOf(NEAR, FAR).firstOrNull { helper.absolutePos(it) == pos } ?: BlockPos.ZERO

    private fun state(be: NanoFurnaceBlockEntity) = be.hiveLinks.resolve("Industry").first

    private fun nearest(helper: GameTestHelper) {
        val player = player(helper, "link_nearest")
        hive(helper, FAR, player, "Industry")
        hive(helper, NEAR.above(2), player, "Growth")
        val empty = furnace(helper, player, FURNACE.above(), nanites = 0)
        helper.assertValueEqual(state(empty), LinkState.NONE, "without nanites it takes no place in a hive")
        val be = furnace(helper, player)
        helper.assertValueEqual(hiveOf(helper, be), FAR, "the only Industry hive")
        hive(helper, NEAR, player, "Industry")
        be.hiveLinks.look()
        helper.assertValueEqual(hiveOf(helper, be), FAR, "a working link stays")
        helper.assertValueEqual(hiveOf(helper, furnace(helper, player, FURNACE.above(2))), NEAR, "a new machine takes the nearest")
        helper.succeed()
    }

    private fun full(helper: GameTestHelper) {
        val player = player(helper, "link_full")
        val near = hive(helper, NEAR, player, "Industry")
        val machines = (0 until 5).map { furnace(helper, player, BlockPos(it, 1, 0)) }
        val base = TalentStats.LINK_CAPACITY.base.toInt()
        helper.assertValueEqual(machines.map(::state), List(base) { LinkState.LINKED } + List(5 - base) { LinkState.NONE }, "it supports $base")
        helper.assertFalse(machines.last().hiveLinks.choose("Industry", helper.absolutePos(NEAR)), "a full hive cannot be chosen")

        // Two more machines with a talent; without it again, those that linked last get nothing but keep their link.
        seat(helper, near, "Industry", "industry/long_lines")
        machines.last().hiveLinks.look()
        helper.assertValueEqual(state(machines.last()), LinkState.LINKED, "a talent makes room")
        seat(helper, near, "Industry")
        helper.assertValueEqual(machines.map(::state), List(base) { LinkState.LINKED } + LinkState.FULL, "the last to link goes without")
        helper.assertValueEqual(machines.last().hiveLinks.stat(TalentStats.WORK_SPEED, "Industry"), 1.0, "at base stats")
        val menu = HiveMenu(1, player.inventory, near)
        menu.collectSyncPayload(helper.level.registryAccess(), true)
        helper.assertValueEqual(HiveLinks.state.to(helper.pos(NEAR)).size, 5, "all are listed")

        hive(helper, FAR, player, "Industry")
        machines.last().hiveLinks.look()
        helper.assertValueEqual(hiveOf(helper, machines.last()), FAR, "it moves to one with room")
        helper.succeed()
    }

    /** Through the machine's menu, as its screen does it. */
    private fun chosen(helper: GameTestHelper) {
        val player = player(helper, "link_chosen")
        hive(helper, NEAR, player, "Industry")
        hive(helper, FAR, player, "Industry")
        val be = helper.place<NanoFurnaceBlockEntity>(FURNACE, IndustryContent.NANO_FURNACE.get())
        be.hiveLinks.claim(player.uuid)
        val menu = MachineMenu(1, player.inventory, be)
        val own = PlayerNanites.tank(player).also { it.fill(NaniteStack("Industry", 12), true); it.fill(NaniteStack("Growth", 3), true) }
        PlayerNanites.save(player, own)
        menu.handleAction(player, MachineHives.ACTION_GIVE, 0)
        helper.assertValueEqual(be.boost.tank.contents(), listOf(NaniteStack("Industry", 10)), "ten of its own kind go in")
        helper.assertValueEqual(hiveOf(helper, be), NEAR, "the nearest by itself")
        menu.handleAction(player, MachineHives.ACTION_CHOOSE, MachineHives.key(helper.absolutePos(FAR)))
        helper.assertValueEqual(hiveOf(helper, be), FAR, "the chosen one")
        (helper.getBlockEntity(FAR, HiveBlockEntity::class.java)).let { it.slot.setSlot(0, IItemStack.Empty); it.step(helper.level) }
        be.hiveLinks.look()
        helper.assertValueEqual(state(be), LinkState.NO_CORE, "a chosen hive is not left when its core is out")
        menu.handleAction(player, MachineHives.ACTION_AUTOMATIC, 0)
        helper.assertValueEqual(hiveOf(helper, be), NEAR, "automatic finds a working one")
        menu.handleAction(player, MachineHives.ACTION_NONE, 0)
        be.hiveLinks.look()
        helper.assertValueEqual(state(be), LinkState.OFF, "none stays none")
        menu.handleAction(player, MachineHives.ACTION_TAKE, 0)
        helper.assertValueEqual(be.boost.tank.amount, 0, "taken back")
        helper.assertValueEqual(PlayerNanites.tank(player).contents().toSet(), setOf(NaniteStack("Industry", 12), NaniteStack("Growth", 3)), "nothing lost")
        helper.succeed()
    }

    /** The record is all a link reads, so a hive whose chunk is unloaded still counts, and a new core changes the machine at once. */
    private fun follows(helper: GameTestHelper) {
        val player = player(helper, "link_follows")
        val far = GlobalPos.of(helper.level.dimension(), helper.absolutePos(FURNACE).offset(0, -14, 0))
        fun core(archetype: String, vararg talents: String) = HiveRegistry.report(HiveRecord(far, player.uuid, HiveCore(UUID.randomUUID(), archetype, talents.map(::id).sorted())))
        try {
            core("Industry", "industry/true_bearings")
            val be = furnace(helper, player)
            fun speed() = be.hiveLinks.stat(TalentStats.WORK_SPEED, "Industry")
            helper.assertValueEqual(state(be), LinkState.LINKED, "linked to a hive that is only a record")
            helper.assertTrue(Math.abs(speed() - 1.1) < 1e-9, "its talent counts in full: ${speed()}")
            core("Industry", "industry/true_bearings", "industry/hot_forge")
            helper.assertTrue(Math.abs(speed() - 1.35) < 1e-9, "a new core counts at once: ${speed()}")
            core("Growth", "growth/quick_harvest")
            helper.assertValueEqual(speed(), 1.0, "another kind's core gives nothing")
        } finally {
            HiveRegistry.remove(far)
            HiveLinks.hiveGone(far)
        }
        helper.succeed()
    }

    private fun broken(helper: GameTestHelper) {
        val player = player(helper, "link_broken")
        hive(helper, NEAR, player, "Industry")
        hive(helper, FAR, player, "Industry")
        val be = furnace(helper, player)
        be.hiveLinks.choose("Industry", helper.absolutePos(NEAR))
        helper.level.destroyBlock(helper.absolutePos(NEAR), false)
        helper.assertValueEqual(state(be), LinkState.NONE, "the hive is gone")
        be.hiveLinks.look()
        helper.assertValueEqual(hiveOf(helper, be), FAR, "the next one")
        helper.level.destroyBlock(helper.absolutePos(FURNACE), false)
        helper.assertTrue(HiveLinks.state.links.none { it.machine == helper.pos(FURNACE) }, "a broken machine leaves its place")
        helper.succeed()
    }

    private fun teams(helper: GameTestHelper) {
        val player = player(helper, "link_team")
        hive(helper, NEAR, player(helper, "link_other_team"), "Industry")
        val be = furnace(helper, player)
        helper.assertValueEqual(state(be), LinkState.NONE, "another team's hive")
        helper.assertFalse(be.hiveLinks.choose("Industry", helper.absolutePos(NEAR)), "nor by choice")
        helper.succeed()
    }

    /** 160 ticks a job at base; at 125% and the first Industry talents, 95. */
    private fun furnace(helper: GameTestHelper) {
        val player = player(helper, "link_furnace")
        hive(helper, NEAR, player, "Industry", "industry/true_bearings", "industry/hot_forge")
        val be = furnace(helper, player)
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.RAW_IRON)))
        be.serverTick()
        helper.assertTrue(Math.abs(be.speed - NaniteBoost.SPEED * 1.35) < 1e-9, "speed ${be.speed}")
        var ticks = 0
        while (be.inventory.get(1).isEmpty() && ticks < 200) {
            be.serverTick()
            ticks++
        }
        helper.assertValueEqual(ticks, be.task.adjustedTicks(be.speed - 1), "ticks to smelt")
        helper.assertTrue(ticks < 100, "well under the usual 160: $ticks")
        helper.assertTrue(Math.abs(5000.0 - be.battery.storage() - be.task.baseGoal) < 1e-6, "for the same power")
        helper.assertValueEqual(be.boost.tank.amount, 9, "one nanite, with some left over")
        helper.succeed()
    }

    private fun plain(helper: GameTestHelper) {
        val player = player(helper, "link_plain")
        hive(helper, NEAR, player, "Industry", "industry/true_bearings")
        val be = furnace(helper, player, nanites = 0)
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.RAW_IRON)))
        be.serverTick()
        helper.assertValueEqual(be.speed, 1.0, "its own speed")
        repeat(be.task.minTicks) { be.serverTick() }
        helper.assertTrue(be.inventory.get(1).toMinecraft().`is`(Items.IRON_INGOT), "smelted in its own time")
        helper.succeed()
    }

    /** Reached through a block that is not the home block. */
    private fun chamber(helper: GameTestHelper) {
        val player = player(helper, "link_chamber")
        hive(helper, NEAR, player, "Growth", "growth/quick_harvest", "growth/heartwood")
        FrameMultiblocks.GERMINATION_CHAMBER.formAt(helper.level, helper.absolutePos(CHAMBER))
        val be = helper.getBlockEntity(CHAMBER.offset(1, 2, 1), GerminationChamberBlockEntity::class.java)
        val links = be.hiveLinks()!!
        links.claim(player.uuid)
        val state = be.state()!!
        val menu = GerminationChamberMenu(1, player.inventory, be)
        helper.assertTrue(be.nanites.fill(NaniteStack("Growth", 5), true).isEmpty, "any block takes nanites")
        menu.handleAction(player, MachineHives.ACTION_AUTOMATIC, 0)
        links.look()
        helper.assertValueEqual(named(helper, links.hive("Growth")), NEAR, "the chamber's link")
        state.battery.setStorage(state.battery.maxStorage())
        state.tank.set(0, IFluidStack.of(FluidStack(Fluids.WATER, 10000)))
        state.input.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT_SEEDS)))
        helper.succeedWhen {
            helper.assertFalse(state.seed.isEmpty, "planted")
            helper.assertTrue(Math.abs(state.speed - NaniteBoost.SPEED * 1.1) < 1e-9, "speed ${state.speed}")
            helper.assertValueEqual(state.boost.tank.amount, 4, "one nanite for a minute's growth")
            helper.assertTrue(Math.abs(state.boost.credit - .2) < 1e-9, "a cheaper one: ${state.boost.credit} left")
        }
    }

    private fun reload(helper: GameTestHelper) {
        val player = player(helper, "link_reload")
        hive(helper, NEAR, player, "Industry", "industry/true_bearings")
        val be = furnace(helper, player)
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.RAW_IRON)))
        be.serverTick()
        val saved = be.saveWithFullMetadata(helper.level.registryAccess())
        val copy = BlockEntity.loadStatic(be.blockPos, be.blockState, saved, helper.level.registryAccess()) as NanoFurnaceBlockEntity
        helper.assertValueEqual(copy.speed, be.speed, "speed of the job under way")
        helper.assertValueEqual(copy.boost.tank.contents(), be.boost.tank.contents(), "nanites")
        helper.assertValueEqual(copy.boost.credit, be.boost.credit, "what is left of the last one")
        helper.assertValueEqual(copy.hiveLinks.owner ?: UUID(0, 0), player.uuid, "owner")
        helper.succeed()
    }

    private fun store(helper: GameTestHelper) {
        val book = LinkBook(listOf(
            HiveLink(helper.pos(FURNACE), "Industry", helper.pos(NEAR), true), HiveLink(helper.pos(CHAMBER), "Growth", null, true),
            HiveLink(helper.pos(CHAMBER), "Industry", helper.pos(NEAR), false),
        ))
        val ops = helper.level.registryAccess().createSerializationContext(NbtOps.INSTANCE)
        val read = HiveLinks.FORMAT.decode(HiveLinks.FORMAT.encode(book, ops), ops, java.nio.file.Path.of("test"))
        helper.assertValueEqual(read.links.toList(), book.links.toList(), "hive_links.dat, in order")
        helper.succeed()
    }
}
