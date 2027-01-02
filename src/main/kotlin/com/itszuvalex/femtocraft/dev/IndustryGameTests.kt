package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.dev.PowerGameTests.crystal
import com.itszuvalex.femtocraft.industry.ConfiguratorItem
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.CrystalFocusingChamberBlockEntity
import com.itszuvalex.femtocraft.industry.DemolisherBlockEntity
import com.itszuvalex.femtocraft.industry.DustRecipes
import com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity
import com.itszuvalex.femtocraft.industry.OreCrystals
import com.itszuvalex.femtocraft.industry.Mining
import com.itszuvalex.femtocraft.industry.MiningHeads
import com.itszuvalex.femtocraft.industry.MiningRigBlockEntity
import com.itszuvalex.femtocraft.industry.MiningRigState
import com.itszuvalex.femtocraft.industry.Smelting
import com.itszuvalex.femtocraft.industry.FrameBlockEntity
import com.itszuvalex.femtocraft.industry.FrameItem
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.GerminationChamberBlockEntity
import com.itszuvalex.femtocraft.industry.GerminationRecipes
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.industry.ProcessingMachineBlockEntity
import com.itszuvalex.femtocraft.industry.ShiftItem
import com.itszuvalex.femtocraft.power.CrystalChargingArrayBlockEntity
import com.itszuvalex.femtocraft.power.CrystalHeatExchangerBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.PowerCrystals
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.core.EnumAutomaticIO
import com.itszuvalex.itszulib.menu.MenuCore
import com.itszuvalex.itszulib.menu.MenuColorEffect
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.color.ColorMode
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.itszulib.menu.MenuSideConfig
import net.minecraft.world.InteractionHand
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.storage.TagValueInput
import net.minecraft.world.level.storage.TagValueOutput
import net.minecraft.util.ProblemReporter
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.femtocraft.industry.MultiblockPlacement
import com.itszuvalex.femtocraft.industry.FrameState
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.fluids.FluidStack
import kotlin.random.Random

/**
 * Game tests for the industry area: machines, frames and frame-built multiblocks, tools.
 */
object IndustryGameTests {
    private val CENTER = BlockPos(4, 1, 4)

    fun register() {
        DevGameTests.test("frames_build_the_machine_facing_as_it_was_placed", 400, ::frameFacing)
        DevGameTests.test("multiblocks_with_a_front_have_square_footprints", body = ::rotatableFootprints)
        DevGameTests.test("nano_furnace_smelts", 400, ::nanoFurnaceSmelts)
        DevGameTests.test("machine_lights_follow_the_crystal_and_the_color_tab", body = ::machineLights)
        DevGameTests.test("demolisher_grinds_cobblestone", 400, ::demolisherGrinds)
        DevGameTests.test("crystallizer_grows_three_crystals_from_an_ore", 400, ::crystallizer)
        DevGameTests.test("crystallizer_runs_as_well_as_its_core", body = ::crystallizerCore)
        DevGameTests.test("crystallizer_takes_water_from_a_bucket", body = ::crystallizerBucket)
        DevGameTests.test("mining_rig_takes_ores_and_leaves_the_rock", body = ::rigMines)
        DevGameTests.test("mining_rig_works_as_well_as_its_head", body = ::rigHeads)
        DevGameTests.test("mining_rig_waits_for_what_it_lacks", body = ::rigWaits)
        DevGameTests.test("mining_rig_rests_once_all_is_taken", body = ::rigRests)
        DevGameTests.test("mining_rig_strips_only_where_allowed", body = ::rigStrips)
        DevGameTests.test("mining_rig_deepest_first", body = ::rigDeepest)
        DevGameTests.test("mining_rig_lists", body = ::rigLists)
        DevGameTests.test("mining_rig_goes_on_after_a_reload", body = ::rigReloads)
        DevGameTests.test("ores_of_both_sides_make_three_ingots", body = ::tripleOre)
        DevGameTests.test("raw_ore_makes_two_thirds_of_an_ore", body = ::rawOre)
        DevGameTests.test("dust_recipes_use_ore_and_dust_tags", body = ::dustRecipeTags)
        DevGameTests.test("dust_recipes_list_for_recipe_viewers", body = ::dustRecipeList)
        DevGameTests.test("wired_conduit_charges_machine", body = ::wiredPower)
        DevGameTests.test("machine_output_full_keeps_result", 400, ::outputFull)
        DevGameTests.test("configurator_cycles_face_io_then_storage", body = ::configurator)
        DevGameTests.test("side_config_panel_action_cycles_face", body = ::sideConfigAction)
        DevGameTests.test("frame_builds_germination_chamber", 400, ::frameBuilds)
        DevGameTests.test("frame_ignores_wrong_items", 200, ::frameWrongItems)
        DevGameTests.test("frame_slots_take_only_what_is_needed", body = ::frameRequirements)
        DevGameTests.test("frame_takes_needed_items_used_on_it", body = ::frameUseInserts)
        DevGameTests.test("frame_slot_clicks_fill_up_to_the_need", body = ::frameSlotClicks)
        DevGameTests.test("frame_teardown_drops_frames", body = ::frameTeardown)
        DevGameTests.test("germination_chamber_grows_seeds", 200, ::germinationGrows)
        DevGameTests.test("germination_chamber_output_full_keeps_harvest", 200, ::germinationOutputFull)
        DevGameTests.test("germination_results_reach_range_top", body = ::germinationRanges)
        DevGameTests.test("germination_chamber_teardown_drops_contents", body = ::germinationTeardown)
        DevGameTests.test("focusing_chamber_charges_large_crystal", body = ::focusingChamber)
        DevGameTests.test("frame_selection_menu", body = ::frameSelection)
        DevGameTests.test("shift_device_finds_destination", body = ::shiftDestination)
        DevGameTests.test("shift_device_passes_water_and_cobwebs", body = ::shiftThroughPathable)
        DevGameTests.test("shift_device_passes_walls_into_lava", body = ::shiftPassesWallsIntoLava)
        DevGameTests.test("shift_device_deflects_around_small_obstacles", body = ::shiftDeflects)
        DevGameTests.test("shift_device_stops_short_of_terrain", body = ::shiftStopsAtTerrain)
    }

    private fun stack(be: ProcessingMachineBlockEntity, slot: Int) = be.inventory.get(slot).toMinecraft()

    private fun nanoFurnaceSmelts(helper: GameTestHelper) {
        val be = helper.place<NanoFurnaceBlockEntity>(CENTER, IndustryContent.NANO_FURNACE.get())
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.RAW_IRON, 2)))
        helper.succeedWhen {
            helper.assertTrue(stack(be, 1).`is`(Items.IRON_INGOT), "iron smelted")
            helper.assertValueEqual(stack(be, 1).count, 1, "one so far")
        }
    }

    // Rigs reach into the tests beside them, so these step them by hand and clear up within one tick.
    private val RIG = BlockPos(4, 3, 4)
    private val RIG_ANCHOR = RIG.offset(-1, 0, -1)

    private fun miningHead(vararg weaves: net.minecraft.resources.Identifier) =
        weaves.fold(ItemStack(com.itszuvalex.femtocraft.arts.ArtsContent.MINING_HEAD.get()), com.itszuvalex.femtocraft.arts.Weaves::added)

    /** A rig stepped by hand: its home block and its state. */
    private class Rig(val home: MiningRigBlockEntity) {
        val state = home.state()!!
        val inventory get() = state.inventory
        val outputs get() = state.outputs
        val battery get() = state.battery
        val boost get() = state.boost
        val mined get() = state.mined
        val rests get() = state.rests
        val target get() = state.target
        val head get() = state.head
        val strip get() = state.strip
        val stripping get() = state.stripping
        fun toggleStrip() = state.toggleStrip()
        fun progressFraction() = state.progressFraction()
        fun waitingFor() = state.waitingFor(home.level!!.gameTime)
        fun tick() = home.step(home.level as net.minecraft.server.level.ServerLevel)
    }

    private fun rig(helper: GameTestHelper, head: ItemStack = miningHead()): Rig {
        helper.assertTrue(FrameMultiblocks.MINING_RIG.formAt(helper.level, helper.absolutePos(RIG_ANCHOR)), "the rig stands")
        val be = Rig(helper.getBlockEntity(RIG_ANCHOR, MiningRigBlockEntity::class.java))
        be.inventory.setSlot(MiningRigState.HEAD, IItemStack.of(head))
        be.battery.setStorage(MiningRigState.BATTERY_SIZE)
        be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 50), true)
        return be
    }

    private fun remove(helper: GameTestHelper) {
        helper.setBlock(RIG_ANCHOR, Blocks.AIR)
        helper.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(helper.absolutePos(RIG)).inflate(5.0)).forEach { it.discard() }
    }

    /** Ticks until [done], and how many that took. */
    private fun run(helper: GameTestHelper, be: Rig, what: String, most: Int = 3000, done: () -> Boolean): Int {
        var ticks = 0
        while (!done()) {
            helper.assertTrue(ticks++ < most, "$what within $most ticks")
            be.battery.setStorage(MiningRigState.BATTERY_SIZE)
            be.tick()
        }
        return ticks
    }

    private fun dug(be: Rig) = (0 until MiningRigState.OUTPUTS).map { be.outputs.get(it).toMinecraft().copy() }.filter { !it.isEmpty }

    private fun endRig(helper: GameTestHelper, vararg ores: BlockPos) {
        remove(helper)
        ores.forEach { helper.setBlock(it, Blocks.AIR) }
        helper.succeed()
    }

    private fun rigMines(helper: GameTestHelper) {
        val (iron, deep, nether, stone, chest) = listOf(BlockPos(1, 2, 1), BlockPos(6, 1, 7), BlockPos(7, 2, 2), BlockPos(4, 2, 4), BlockPos(3, 2, 3))
        for ((at, block) in listOf(iron to Blocks.IRON_ORE, deep to Blocks.DEEPSLATE_DIAMOND_ORE, nether to Blocks.NETHER_QUARTZ_ORE, stone to Blocks.STONE, chest to Blocks.IRON_BLOCK)) helper.setBlock(at, block)
        val be = rig(helper)
        val nanites = be.boost.tank.amount
        run(helper, be, "three ores") { be.mined == 3 }
        for ((at, block) in listOf(iron to Blocks.STONE, deep to Blocks.DEEPSLATE, nether to Blocks.NETHERRACK, stone to Blocks.STONE, chest to Blocks.IRON_BLOCK)) helper.assertBlockPresent(block, at)
        helper.assertValueEqual(dug(be).map { it.item }.toSet(), setOf(Items.RAW_IRON, Items.DIAMOND, Items.QUARTZ), "what came up")
        helper.assertTrue(be.boost.tank.amount < nanites, "it took nanites")
        helper.assertTrue(listOf(Blocks.STONE, Blocks.IRON_BLOCK, Blocks.CHEST).none { Mining.isOre(it.defaultBlockState()) }, "only ores")
        val pipe = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK, be.home.blockPos, Direction.WEST)
        helper.assertTrue(pipe != null && (0 until pipe.size()).any { pipe.getResource(it).`is`(Items.DIAMOND) } && (0 until pipe.size()).none { pipe.getResource(it).`is`(be.head.item) }, "pipes see what came up and not the head")
        endRig(helper, iron, deep, nether, stone, chest)
    }

    /** A whole head brings up the ore itself, a wide one reaches further, and a quick one is quicker. */
    private fun rigHeads(helper: GameTestHelper) {
        val near = RIG.offset(0, -1, 0)
        fun time(head: ItemStack): Pair<Int, ItemStack> {
            helper.setBlock(near, Blocks.IRON_ORE)
            val be = rig(helper, head)
            val ticks = run(helper, be, "an ore") { be.mined == 1 }
            return (ticks to dug(be).single()).also { remove(helper) }
        }
        val (slow, raw) = time(miningHead())
        val (quick, whole) = time(miningHead(MiningHeads.QUICK_HEAD.id, MiningHeads.WHOLE_HEAD.id))
        helper.assertTrue(raw.`is`(Items.RAW_IRON) && whole.`is`(Items.IRON_ORE), "raw iron, and with a whole head the ore, not $raw and $whole")
        helper.assertTrue(quick < slow * 3 / 4, "quicker: $quick ticks for $slow")
        val far = RIG.offset(MiningHeads.REACH + 2, -1, 0)
        helper.setBlock(far, Blocks.COAL_ORE)
        val be = rig(helper)
        run(helper, be, "a whole pass", 20000) { be.rests > 0 }
        helper.assertValueEqual(be.mined, 0, "too far for a plain head")
        be.inventory.setSlot(MiningRigState.HEAD, IItemStack.of(miningHead(MiningHeads.WIDE_HEAD.id)))
        run(helper, be, "the far ore") { be.mined == 1 }
        endRig(helper, near, far)
    }

    private fun rigWaits(helper: GameTestHelper) {
        val ore = RIG.below()
        helper.setBlock(ore, Blocks.IRON_ORE)
        val be = rig(helper, ItemStack.EMPTY)
        fun lacks() = be.waitingFor().firstOrNull()?.string ?: "nothing"
        repeat(200) { be.tick() }
        helper.assertValueEqual(lacks(), "No Mining Head", "waits for a head")
        helper.assertFalse(be.inventory.canInsert(0, IItemStack.of(ItemStack(com.itszuvalex.femtocraft.arts.ArtsContent.MINING_HEAD_BLANK.get()))), "a blank is none yet")
        be.inventory.insert(0, IItemStack.of(miningHead()))
        be.boost.tank.drain(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 50), true)
        repeat(200) { be.tick() }
        helper.assertValueEqual(lacks(), "No Industry nanites", "waits for nanites")
        be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 50), true)
        for (i in 1..MiningRigState.OUTPUTS) be.inventory.setSlot(i, IItemStack.of(ItemStack(Items.DIRT, 64)))
        run(helper, be, "no room") { lacks() == "No room" }
        helper.assertBlockPresent(Blocks.IRON_ORE, ore)
        be.inventory.setSlot(1, IItemStack.Empty)
        run(helper, be, "goes on at once", 2) { be.mined == 1 }
        helper.assertBlockPresent(Blocks.STONE, ore)
        endRig(helper, ore)
    }

    private fun rigRests(helper: GameTestHelper) {
        val ore = RIG.below()
        helper.setBlock(ore, Blocks.IRON_ORE)
        val be = rig(helper)
        run(helper, be, "the last one", 20000) { be.rests > 0 }
        helper.assertValueEqual(be.mined, 1, "ores before it rests")
        helper.assertValueEqual(be.waitingFor().first().string, "Nothing left", "says so")
        helper.setBlock(ore, Blocks.IRON_ORE)
        repeat(500) { be.tick() }
        helper.assertValueEqual(be.mined, 1, "it rests")
        endRig(helper, ore)
    }

    private fun rigStrips(helper: GameTestHelper) {
        val allowed = com.itszuvalex.femtocraft.core.FemtoServerConfig.STRIP_MINING
        helper.assertFalse(allowed.default, "off until an owner allows it")
        val was = allowed.get()
        // All of the layer below the rig, so that it stays above what other tests stand on.
        val (ore, stone, chest, water) = listOf(RIG.offset(0, -1, 0), RIG.offset(1, -1, 0), RIG.offset(2, -1, 0), RIG.offset(3, -1, 0))
        val bedrock = RIG.offset(-1, -1, 0)
        try {
            for ((at, block) in listOf(ore to Blocks.IRON_ORE, stone to Blocks.STONE, chest to Blocks.CHEST, bedrock to Blocks.BEDROCK)) helper.setBlock(at, block)
            helper.setBlock(water, Blocks.OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true))
            allowed.set(false)
            val be = rig(helper)
            helper.assertFalse(be.strip, "off at first")
            be.toggleStrip()
            helper.assertFalse(be.strip, "can't be switched on where it is not allowed")
            allowed.set(true)
            helper.assertFalse(be.stripping, "allowed is not on")
            run(helper, be, "the ore") { be.mined == 1 }
            helper.assertBlockPresent(Blocks.STONE, ore)
            be.toggleStrip()
            val ticks = run(helper, be, "the rest of the layer") { be.mined == 4 }
            helper.assertTrue(ticks < 2 * MiningRigState.TICKS, "plain ground goes fast: $ticks ticks")
            for (at in listOf(ore, stone)) helper.assertBlockPresent(Blocks.AIR, at)
            helper.assertBlockPresent(Blocks.WATER, water)
            helper.assertBlockPresent(Blocks.CHEST, chest)
            helper.assertBlockPresent(Blocks.BEDROCK, bedrock)
            helper.assertValueEqual(dug(be).associate { it.item to it.count }, mapOf(Items.RAW_IRON to 1, Items.COBBLESTONE to 2, Items.OAK_SLAB to 1), "what came up")
            // An owner who turns it off stops those that are at it.
            helper.setBlock(stone, Blocks.STONE)
            allowed.set(false)
            repeat(300) { be.tick() }
            helper.assertBlockPresent(Blocks.STONE, stone)
            helper.assertTrue(be.strip && !be.stripping, "it takes only ores again")
            be.toggleStrip()
            helper.assertFalse(be.strip, "it can still be switched off")
        } finally {
            allowed.set(was)
        }
        endRig(helper, ore, stone, chest, water, bedrock)
    }

    private fun rigReloads(helper: GameTestHelper) {
        val ore = RIG.below()
        helper.setBlock(ore, Blocks.IRON_ORE)
        val be = rig(helper)
        run(helper, be, "a start") { be.progressFraction() > .5 }
        val saved = be.home.saveWithFullMetadata(helper.level.registryAccess())
        val target = be.target
        remove(helper)
        val again = rig(helper)
        again.state.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, helper.level.registryAccess(), saved).childOrEmpty("frags").childOrEmpty("MultiblockPart").childOrEmpty("state"))
        helper.assertTrue(again.target != null && again.target == target && again.progressFraction() > .5, "it knows where it was: ${again.target}, $saved")
        run(helper, again, "the rest", MiningRigState.TICKS * 3 / 5) { again.mined == 1 }
        endRig(helper, ore)
    }

    /** Switched round, it takes the deepest first; that takes research. */
    private fun rigDeepest(helper: GameTestHelper) {
        val (high, low) = listOf(RIG.offset(1, -1, 0), RIG.offset(-2, -2, 2))
        helper.setBlock(high, Blocks.COAL_ORE)
        helper.setBlock(low, Blocks.IRON_ORE)
        val be = rig(helper)
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)
        val menu = com.itszuvalex.femtocraft.industry.MiningRigMenu(1, player.inventory, be.home)
        fun press() = menu.handleAction(player, com.itszuvalex.femtocraft.industry.MiningRigMenu.ACTION_DEEPEST, 0)
        press()
        helper.assertFalse(be.state.deepest, "not before it is researched")
        com.itszuvalex.itszulib.research.TechTree.unlock(helper.level.server, com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id, MiningRigState.DEEP_TECHNOLOGY)
        press()
        helper.assertTrue(be.state.deepest, "switched")
        run(helper, be, "the first") { be.mined == 1 }
        helper.assertBlockPresent(Blocks.STONE, low)
        helper.assertBlockPresent(Blocks.COAL_ORE, high)
        run(helper, be, "the second") { be.mined == 2 }
        run(helper, be, "an end", 20000) { be.rests > 0 }
        endRig(helper, high, low)
    }

    /** A list names a kind of ore by any of its blocks or what comes of them, and plain blocks by themselves. */
    private fun rigLists(helper: GameTestHelper) {
        val (iron, deep, coal, diamond) = listOf(RIG.offset(0, -1, 0), RIG.offset(1, -1, 0), RIG.offset(2, -1, 0), RIG.offset(3, -1, 0))
        val actions = com.itszuvalex.itszulib.api.filter.FilterActions
        for ((at, block) in listOf(iron to Blocks.IRON_ORE, deep to Blocks.DEEPSLATE_IRON_ORE, coal to Blocks.COAL_ORE, diamond to Blocks.DIAMOND_ORE)) helper.setBlock(at, block)
        val be = rig(helper)
        helper.assertTrue(be.state.changeList(actions.set(0), ItemStack(Items.RAW_IRON, 5)), "listed")
        run(helper, be, "only iron", 20000) { be.rests > 0 }
        helper.assertValueEqual(be.mined, 2, "both kinds of iron ore")
        helper.assertBlockPresent(Blocks.COAL_ORE, coal)
        // Leave coal and iron instead: it looks again at once.
        be.state.changeList(actions.set(4), ItemStack(Items.COAL))
        be.state.changeList(actions.mode(), ItemStack.EMPTY)
        helper.setBlock(iron, Blocks.IRON_ORE)
        run(helper, be, "the diamond") { be.mined == 3 }
        helper.assertBlockPresent(Blocks.STONE, diamond)
        run(helper, be, "no more", 20000) { be.rests > 0 }
        helper.assertValueEqual(be.mined, 3, "what is listed stays")
        val list = com.itszuvalex.femtocraft.industry.MiningList().let { com.itszuvalex.femtocraft.industry.MiningList(it.filter.withEntry(0, ItemStack(Items.STONE))) }
        helper.assertTrue(list.passes(Blocks.STONE.defaultBlockState()) && !list.passes(Blocks.DIRT.defaultBlockState()) && !list.passes(Blocks.IRON_ORE.defaultBlockState()), "a plain block is only itself")
        endRig(helper, iron, deep, coal, diamond)
    }

    private fun crystallizer(helper: GameTestHelper) {
        val be = helper.place<CrystallizerBlockEntity>(CENTER, IndustryContent.CRYSTALLIZER.get())
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.IRON_ORE, 2)))
        be.serverTick()
        helper.assertValueEqual(be.waitingFor().first().string, "No Machine Core", "waits for a core")
        helper.assertFalse(be.inventory.canInsert(2, IItemStack.of(ItemStack(com.itszuvalex.femtocraft.arts.ArtsContent.CORE_HOUSING.get()))), "a housing is none yet")
        be.inventory.insert(2, IItemStack.of(ItemStack(com.itszuvalex.femtocraft.arts.ArtsContent.MACHINE_CORE.get())))
        be.serverTick()
        helper.assertValueEqual(be.waitingFor().first().string, "No Water", "waits for water")
        be.tank.fill(com.itszuvalex.itszulib.api.adapters.IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 300)), true)
        be.serverTick()
        helper.assertValueEqual(be.waitingFor().first().string, "No Industry nanites", "waits for nanites")
        be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 1), true)
        val vessel = helper.place<com.itszuvalex.femtocraft.arts.VesselBlockEntity>(BlockPos(4, 1, 6), com.itszuvalex.femtocraft.arts.ArtsContent.VESSEL.get())
        helper.succeedWhen {
            val out = be.inventory.get(1).toMinecraft()
            helper.assertTrue(out.`is`(IndustryContent.IRON_ORE_CRYSTAL.get()) && out.count == 3, "three crystals, got $out")
            helper.assertValueEqual(be.inventory.get(0).stackSize(), 1, "one ore used, the next waits for water")
            helper.assertValueEqual(be.tank.get(0).amount(), 50, "water left")
            helper.assertValueEqual(be.boost.tank.amount, 0, "nanites left")
            helper.assertValueEqual(vessel.tank[CrystallizerBlockEntity.TAILINGS], 1, "mineral mesh left over")
            helper.assertValueEqual(be.tailings.amount, 0, "none kept back")
        }
    }

    /** With all there is in its core: half the power, two thirds of the time, and a nanite for every two ores; what is in hand is not seen by pipes. */
    private fun crystallizerCore(helper: GameTestHelper) {
        val be = helper.place<CrystallizerBlockEntity>(CENTER, IndustryContent.CRYSTALLIZER.get())
        val core = com.itszuvalex.femtocraft.arts.Grids.MACHINE_CORE.nodes.values.mapNotNull { it.weave }.fold(ItemStack(com.itszuvalex.femtocraft.arts.ArtsContent.MACHINE_CORE.get()), com.itszuvalex.femtocraft.arts.Weaves::added)
        be.inventory.setSlot(2, IItemStack.of(core))
        for (side in Direction.entries) helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK, be.blockPos, side)?.let { pipe ->
            helper.assertTrue((0 until pipe.size()).none { pipe.getResource(it).`is`(core.item) }, "pipes from $side do not see the core")
        }
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.IRON_ORE, 3)))
        be.tank.fill(com.itszuvalex.itszulib.api.adapters.IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000)), true)
        be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 1), true)
        var ticks = 0
        while (be.inventory.get(0).stackSize() > 1 || !be.processing.isEmpty) {
            be.serverTick()
            helper.assertTrue(ticks++ < 500, "two ores in ${2 * CrystallizerBlockEntity.TICKS * 2 / 3} ticks")
        }
        helper.assertValueEqual(be.inventory.get(1).stackSize(), 6, "crystals of two ores")
        helper.assertValueEqual(be.tailings[CrystallizerBlockEntity.TAILINGS], 2, "without a vessel the mesh waits for a conduit")
        helper.assertValueEqual(Math.round(5000 - be.battery.storage()).toInt(), CrystallizerBlockEntity.TICKS * 10, "half the power")
        be.serverTick()
        helper.assertValueEqual(be.waitingFor().first().string, "No Industry nanites", "the third needs another nanite")
        helper.succeed()
    }

    private fun crystallizerBucket(helper: GameTestHelper) {
        val be = helper.place<CrystallizerBlockEntity>(CENTER, IndustryContent.CRYSTALLIZER.get())
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)
        val at = helper.absolutePos(CENTER)
        fun use(item: net.minecraft.world.item.Item) {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack(item))
            helper.level.getBlockState(at).useItemOn(player.mainHandItem, helper.level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                net.minecraft.world.phys.BlockHitResult(at.center, Direction.UP, at, false))
        }
        use(Items.LAVA_BUCKET)
        helper.assertValueEqual(be.tank.get(0).amount(), 0, "no lava")
        use(Items.WATER_BUCKET)
        helper.assertValueEqual(be.tank.get(0).amount(), 1000, "a bucket of water")
        helper.assertTrue(player.mainHandItem.`is`(Items.BUCKET), "the bucket is empty")
        helper.succeed()
    }

    /** Ore to crystals to dust to ingots, by the machines' own rules. */
    private fun tripleOre(helper: GameTestHelper) {
        for ((ore, ingot) in listOf(Items.IRON_ORE to Items.IRON_INGOT, Items.DEEPSLATE_GOLD_ORE to Items.GOLD_INGOT,
            com.itszuvalex.femtocraft.cyber.CyberContent.RIFTIRON.get().asItem() to IndustryContent.RIFTIRON_INGOT_DEVOID.get(),
            com.itszuvalex.femtocraft.cyber.CyberContent.PHASEMETAL.get().asItem() to IndustryContent.PHASEMETAL_INGOT_DEVOID.get())) {
            val crystals = OreCrystals.result(ItemStack(ore))
            val dust = DustRecipes.result(crystals)
            val ingots = Smelting.result(helper.level, dust)
            helper.assertTrue(ingots.`is`(ingot), "$ore becomes $ingots")
            helper.assertValueEqual(crystals.count * dust.count * ingots.count, 3, "ingots of $ore")
        }
        helper.assertTrue(OreCrystals.result(ItemStack(Items.COBBLESTONE)).isEmpty, "cobblestone has none")
        helper.succeed()
    }

    private fun rawOre(helper: GameTestHelper) {
        for (raw in listOf(Items.RAW_IRON, Items.RAW_GOLD)) {
            helper.assertValueEqual(OreCrystals.result(ItemStack(raw)).count, 2, "crystals from $raw")
            helper.assertValueEqual(DustRecipes.result(ItemStack(raw)).count, 1, "dust from $raw")
            helper.assertValueEqual(DustRecipes.bonusChance(ItemStack(raw)), DustRecipes.RAW_BONUS, "chance of another from $raw")
        }
        for (other in listOf(Items.IRON_ORE, IndustryContent.IRON_ORE_CRYSTAL.get(), Items.RAW_COPPER)) helper.assertValueEqual(DustRecipes.bonusChance(ItemStack(other)), 0f, "no bonus from $other")
        val be = helper.place<DemolisherBlockEntity>(CENTER, IndustryContent.DEMOLISHER.get())
        val counts = (1..300).map { be.resultFor(ItemStack(Items.RAW_IRON)).count }
        helper.assertTrue(counts.toSet() == setOf(1, 2) && counts.sum() in 350..450, "about 400 dust from 300 raw iron, got ${counts.sum()}")
        helper.succeed()
    }

    private fun demolisherGrinds(helper: GameTestHelper) {
        val be = helper.place<DemolisherBlockEntity>(CENTER, IndustryContent.DEMOLISHER.get())
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.COBBLESTONE)))
        helper.succeedWhen { helper.assertTrue(stack(be, 1).`is`(Items.GRAVEL), "cobblestone ground to gravel") }
    }

    private fun dustRecipeTags(helper: GameTestHelper) {
        val dust = DustRecipes.result(ItemStack(Items.IRON_ORE))
        helper.assertTrue(dust.`is`(IndustryContent.IRON_DUST.get()), "iron ore (c:ores/iron) grinds into c:dusts/iron, got $dust")
        helper.assertValueEqual(dust.count, DustRecipes.DEFAULT_DUST, "two dust per ore")
        val redstone = DustRecipes.result(ItemStack(Items.REDSTONE_ORE))
        helper.assertTrue(redstone.`is`(Items.REDSTONE) && redstone.count == 6, "redstone ore gives six redstone (v3 override), got $redstone")
        helper.assertValueEqual(DustRecipes.result(crystal(type = PowerCrystals.TYPE_LARGE)).count, 3, "large crystal -> 3 crackling dust")
        helper.succeed()
    }

    private fun dustRecipeList(helper: GameTestHelper) {
        val all = DustRecipes.all()
        helper.assertTrue(all.any { (input, output) -> input.`is`(Items.COBBLESTONE) && output.`is`(Items.GRAVEL) }, "cobblestone -> gravel is listed")
        helper.assertTrue(all.any { (input, output) -> input.`is`(Items.IRON_ORE) && output.`is`(IndustryContent.IRON_DUST.get()) }, "tag-based iron ore -> iron dust is listed")
        helper.assertTrue(all.none { (input, _) -> input.`is`(Items.DIRT) }, "dirt has no dust and is not listed")
        helper.succeed()
    }

    private fun wiredPower(helper: GameTestHelper) {
        val array = helper.place<CrystalChargingArrayBlockEntity>(BlockPos(2, 1, 2), PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        array.battery.setStorage(5000.0)
        helper.place<PowerConduitBlockEntity>(BlockPos(3, 1, 2), PowerContent.POWER_CONDUIT.get())
        val furnace = helper.place<NanoFurnaceBlockEntity>(BlockPos(4, 1, 2), IndustryContent.NANO_FURNACE.get())
        helper.succeedWhen {
            val charge = furnace.battery.storage()
            helper.assertTrue(charge >= 100.0, "the furnace is charged through the conduit (has $charge)")
            helper.assertValueEqual(charge + array.battery.storage(), 5000.0, "power is conserved")
        }
    }

    private fun outputFull(helper: GameTestHelper) {
        val be = helper.place<DemolisherBlockEntity>(CENTER, IndustryContent.DEMOLISHER.get())
        be.battery.setStorage(5000.0)
        be.inventory.setSlot(1, IItemStack.of(ItemStack(Items.DIRT, 64)))
        be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.COBBLESTONE)))
        helper.runAfterDelay(ProcessingMachineBlockEntity.TICKS_REQ + 20L) {
            helper.assertTrue(be.processing.`is`(Items.COBBLESTONE), "still holding the input while the output is blocked")
            be.inventory.setSlot(1, IItemStack.Empty)
            helper.succeedWhen { helper.assertTrue(stack(be, 1).`is`(Items.GRAVEL), "result delivered once there is room") }
        }
    }

    private fun configurator(helper: GameTestHelper) {
        val be = helper.place<NanoFurnaceBlockEntity>(CENTER, IndustryContent.NANO_FURNACE.get())
        val config = be.getModule(Modules.ITEM_STORAGE_CONFIGURABLE, null)!!
        val face = Direction.UP
        helper.assertValueEqual(config.getStorageNameForAbsoluteFacing(face), ProcessingMachineBlockEntity.INPUT, "top starts as input")
        ConfiguratorItem.cycle(config, face, backward = false)
        helper.assertValueEqual(config.getIOForAbsoluteFacing(face), EnumAutomaticIO.INPUT, "IO cycles first")
        ConfiguratorItem.cycle(config, face, backward = false)
        ConfiguratorItem.cycle(config, face, backward = false)
        helper.assertValueEqual(config.getIOForAbsoluteFacing(face), EnumAutomaticIO.NONE, "IO wrapped")
        helper.assertValueEqual(config.getStorageNameForAbsoluteFacing(face), ProcessingMachineBlockEntity.NONE, "storage cycled on wrap")
        helper.succeed()
    }

    /**
     * Machine menus offer the configurator's modes the machine has, and ItszuLib's side configuration action cycles
     * a face as the configurator does.
     */
    private fun sideConfigAction(helper: GameTestHelper) {
        val be = helper.place<NanoFurnaceBlockEntity>(CENTER, IndustryContent.NANO_FURNACE.get())
        val config = be.getModule(Modules.ITEM_STORAGE_CONFIGURABLE, null)!!
        val player = helper.makeMockServerPlayerInLevel()
        val menu = com.itszuvalex.femtocraft.industry.MachineMenu(1, player.inventory, be)
        val side = menu.sideConfig!!
        helper.assertValueEqual(side.modes.map { it.id.path }, listOf("item", "nanite"), "panel modes")
        val face = Direction.UP
        fun act(backward: Boolean) = menu.dispatchAction(player, MenuCore.ACTION_SIDE_CONFIG, MenuSideConfig.data(face, 0, backward))
        helper.assertTrue(act(false), "handled")
        helper.assertValueEqual(config.getIOForAbsoluteFacing(face), EnumAutomaticIO.INPUT, "cycled forward")
        act(false)
        act(false)
        helper.assertValueEqual(config.getIOForAbsoluteFacing(face), EnumAutomaticIO.NONE, "IO wrapped")
        helper.assertValueEqual(config.getStorageNameForAbsoluteFacing(face), ProcessingMachineBlockEntity.NONE, "storage cycled on wrap, as the configurator does")
        act(true)
        helper.assertValueEqual(config.getIOForAbsoluteFacing(face), EnumAutomaticIO.OUTPUT, "cycled back")
        helper.succeed()
    }

    private val FRAME_AT = BlockPos(3, 1, 3)

    private fun placeFrame(helper: GameTestHelper, multi: com.itszuvalex.femtocraft.industry.FrameMultiblock): FrameBlockEntity {
        FrameItem.place(helper.level, helper.absolutePos(FRAME_AT), multi)
        return helper.getBlockEntity(FRAME_AT, FrameBlockEntity::class.java)
    }

    private fun frameBuilds(helper: GameTestHelper) {
        val controller = placeFrame(helper, FrameMultiblocks.GERMINATION_CHAMBER)
        helper.assertTrue(controller.part.isHome, "frame structure formed, anchored here")
        val held = ItemStack(IndustryContent.RIFTIRON_INGOT_ACTIVATED.get(), 12)
        helper.assertValueEqual(controller.frameState()!!.insert(held), 10, "takes the ten it needs")
        helper.succeedWhen {
            for (loc in FrameMultiblocks.GERMINATION_CHAMBER.takenLocations(FRAME_AT)) {
                helper.assertBlockPresent(IndustryContent.GERMINATION_CHAMBER.get(), loc)
            }
            val be = helper.getBlockEntity(FRAME_AT, GerminationChamberBlockEntity::class.java)
            helper.assertTrue(be.isHome, "chamber formed, anchored at the frames' anchor")
            val far = helper.getBlockEntity(FRAME_AT.offset(1, 2, 1), GerminationChamberBlockEntity::class.java)
            helper.assertTrue(far.part.membership?.structureId == be.part.membership?.structureId && far.part.membership?.offset == BlockPos(1, 2, 1), "every block joined the chamber")
            helper.assertTrue(far.state() === be.state() && be.state() != null, "every block reaches the shared state")
            helper.assertTrue(be.blockState.getValue(FrameMultiblock.HOME) && !far.blockState.getValue(FrameMultiblock.HOME), "only the home block draws the chamber")
        }
    }

    /**
     * A placed multiblock faces the player, plus the quarter turns they chose; the frames keep that until the machine
     * is built, also through a save.
     */
    private fun frameFacing(helper: GameTestHelper) {
        val chamber = FrameMultiblocks.GERMINATION_CHAMBER
        helper.setBlock(FRAME_AT.below(), Blocks.STONE)
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        player.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(FRAME_AT.north(2))), 0f, 0f) // looks south
        helper.assertValueEqual(MultiblockPlacement.facing(player), Direction.NORTH, "faces the player")
        MultiblockPlacement.setTurns(player, 5)
        helper.assertValueEqual(MultiblockPlacement.facing(player), Direction.EAST, "turned a quarter clockwise")

        val stack = FrameItem.withSelection(ItemStack(IndustryContent.FRAME_ITEM.get(), 20), chamber.id)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        helper.assertTrue(MultiblockPlacement.held(player)?.second === chamber, "the preview shows the chamber")
        val ground = helper.absolutePos(FRAME_AT.below())
        val hit = BlockHitResult(ground.center.add(0.0, 0.5, 0.0), Direction.UP, ground, false)
        helper.assertTrue(stack.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(), "frames placed")
        helper.assertValueEqual(stack.count, 20 - chamber.numFrames, "frames used")

        val state = helper.getBlockEntity(FRAME_AT, FrameBlockEntity::class.java).frameState()!!
        val saved = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.level.registryAccess()).also(state::serialize).buildResult()
        val loaded = FrameState(chamber) {}
        loaded.deserialize(TagValueInput.create(ProblemReporter.DISCARDING, helper.level.registryAccess(), saved))
        helper.assertValueEqual(loaded.facing, Direction.EAST, "facing kept through a save")

        MultiblockPlacement.setTurns(player, 0) // turning later changes nothing already placed
        state.insert(ItemStack(IndustryContent.RIFTIRON_INGOT_ACTIVATED.get(), 10))
        helper.succeedWhen {
            for (loc in chamber.takenLocations(FRAME_AT)) {
                helper.assertBlockPresent(IndustryContent.GERMINATION_CHAMBER.get(), loc)
                helper.assertValueEqual(HorizontalFacing.front(helper.getBlockState(loc)), Direction.EAST, "facing at $loc")
            }
            val be = helper.getBlockEntity(FRAME_AT, GerminationChamberBlockEntity::class.java)
            helper.assertTrue(be.isHome && be.blockState.getValue(FrameMultiblock.HOME), "anchored where the frames were")
        }
    }

    /** Turning a multiblock turns its model only, so its blocks must take the same places whichever way it faces. */
    private fun rotatableFootprints(helper: GameTestHelper) {
        helper.assertTrue(FrameMultiblocks.GERMINATION_CHAMBER.rotatable, "the germination chamber has a front")
        for (multi in FrameMultiblocks.all().filter { it.rotatable }) helper.assertValueEqual(multi.size.first, multi.size.third, "${multi.id}'s width and depth")
        helper.succeed()
    }

    /**
     * v3's StorageUtils never compared items, so any ten items started the build. Each slot now takes only its item.
     */
    private fun frameWrongItems(helper: GameTestHelper) {
        val controller = placeFrame(helper, FrameMultiblocks.GERMINATION_CHAMBER)
        val s = controller.frameState()!!
        helper.assertValueEqual(s.insert(ItemStack(Items.IRON_INGOT, 10)), 0, "iron ingots are not taken")
        helper.assertFalse(controller.storage.canInsert(0, IItemStack.of(ItemStack(Items.IRON_INGOT))), "nor fit the slot")
        s.insert(ItemStack(IndustryContent.RIFTIRON_INGOT_ACTIVATED.get(), 9))
        helper.runAfterDelay(40) {
            helper.assertFalse(s.building, "nine of ten do not start the build")
            helper.assertValueEqual(s.have(0), 9, "and stay in the frame")
            helper.succeed()
        }
    }

    private fun frameTeardown(helper: GameTestHelper) {
        placeFrame(helper, FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER)
        helper.setBlock(FRAME_AT.offset(1, 1, 1), Blocks.AIR)
        helper.succeedWhen {
            for (loc in FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER.takenLocations(FRAME_AT)) helper.assertBlockPresent(Blocks.AIR, loc)
            val frames = helper.getEntities(EntityType.ITEM).map { it.item }.filter { it.`is`(IndustryContent.FRAME_ITEM.get()) }
            helper.assertValueEqual(frames.sumOf { it.count }, 8, "one frame per block")
            helper.assertTrue(frames.all { FrameItem.selection(it) == FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER.id }, "frames keep their selection")
        }
    }

    private fun formChamber(helper: GameTestHelper): GerminationChamberBlockEntity {
        FrameMultiblocks.GERMINATION_CHAMBER.formAt(helper.level, helper.absolutePos(FRAME_AT))
        val be = helper.getBlockEntity(FRAME_AT, GerminationChamberBlockEntity::class.java)
        val s = be.state()!!
        s.battery.setStorage(s.battery.maxStorage())
        s.tank.set(0, IFluidStack.of(FluidStack(Fluids.WATER, 10000)))
        s.input.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT_SEEDS)))
        return be
    }

    /**
     * Shortens the running task so the test does not wait the recipe's minute.
     */
    private fun hurry(be: GerminationChamberBlockEntity) {
        val task = be.state()!!.task
        task.minTicks = 1
        task.baseGoal = 20.0
    }

    private fun germinationGrows(helper: GameTestHelper) {
        val be = formChamber(helper)
        helper.runAfterDelay(2) {
            hurry(be)
            helper.succeedWhen {
                val out = (1..3).map { be.storage.get(it).toMinecraft() }
                helper.assertTrue(out.any { it.`is`(Items.WHEAT) }, "wheat harvested: $out")
                helper.assertTrue(be.tank.get(0).amount() < 10000, "water used")
            }
        }
    }

    /**
     * v3 dropped the rolled results when the output was full and the next seed started.
     */
    private fun germinationOutputFull(helper: GameTestHelper) {
        val be = formChamber(helper)
        val s = be.state()!!
        for (i in 0 until 3) s.output.setSlot(i, IItemStack.of(ItemStack(Items.DIRT, 64)))
        s.input.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT_SEEDS, 2)))
        helper.runAfterDelay(2) {
            hurry(be)
            helper.runAfterDelay(30) {
                helper.assertTrue(s.pending.isNotEmpty(), "harvest held while the output is full")
                helper.assertValueEqual(s.input.get(0).stackSize(), 1, "next seed waits")
                for (i in 0 until 3) s.output.setSlot(i, IItemStack.Empty)
                helper.succeedWhen { helper.assertTrue((0 until 3).any { s.output.get(it).toMinecraft().`is`(Items.WHEAT) }, "harvest delivered") }
            }
        }
    }

    /**
     * v3 rolled `nextInt(max - min) + min` and never reached the top of a range.
     */
    private fun germinationRanges(helper: GameTestHelper) {
        val cactus = GerminationRecipes.find(ItemStack(Items.CACTUS))!!
        val random = Random(1234)
        val counts = (0 until 200).map { cactus.roll(random).single().count }.toSet()
        helper.assertTrue(counts == setOf(2, 3), "cactus gives 2 or 3, got $counts")
        helper.succeed()
    }

    private fun germinationTeardown(helper: GameTestHelper) {
        val be = formChamber(helper)
        be.state()!!.output.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT, 5)))
        helper.setBlock(FRAME_AT.offset(0, 1, 0), Blocks.AIR)
        helper.succeedWhen {
            for (loc in FrameMultiblocks.GERMINATION_CHAMBER.takenLocations(FRAME_AT)) helper.assertBlockPresent(Blocks.AIR, loc)
            helper.assertTrue(helper.getEntities(EntityType.ITEM).any { it.item.`is`(Items.WHEAT) }, "contents dropped")
            helper.assertTrue(helper.getEntities(EntityType.ITEM).any { it.item.`is`(Items.WHEAT_SEEDS) }, "input dropped")
        }
    }

    private fun focusingChamber(helper: GameTestHelper) {
        FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER.formAt(helper.level, helper.absolutePos(FRAME_AT))
        val be = helper.getBlockEntity(FRAME_AT.offset(1, 0, 0), CrystalFocusingChamberBlockEntity::class.java)
        be.small.setSlot(0, IItemStack.of(crystal(storage = 0.0, max = 1000.0, passive = 1f)))
        be.large.setSlot(0, IItemStack.of(crystal(storage = 0.0, max = 5000.0, type = PowerCrystals.TYPE_LARGE)))
        helper.succeedWhen {
            val big = PowerCrystals.data(be.large.get(0).toMinecraft())!!.storage
            helper.assertTrue(big >= 20.0, "large crystal charged from the small one (has $big)")
        }
    }

    /**
     * A mock player floating at relative [at] with the given look, and where a shift would put them (relative).
     */
    private fun shiftFrom(helper: GameTestHelper, at: Vec3, yaw: Float, pitch: Float): Pair<Vec3, Vec3?> {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val start = helper.absoluteVec(at)
        player.snapTo(start.x, start.y, start.z, yaw, pitch)
        val target = at.add(player.lookAngle.normalize().scale(ShiftItem.RANGE))
        return target to ShiftItem.destination(helper.level, player)?.subtract(start.subtract(at))
    }

    private fun near(a: Vec3?, b: Vec3) = a != null && a.distanceTo(b) < 1e-6

    private fun shiftDestination(helper: GameTestHelper) {
        // Looking east-south-east and a little up: the full range, not snapped to a block.
        val (target, dest) = shiftFrom(helper, Vec3(0.5, 2.0, 0.5), -60f, -5f)
        helper.assertTrue(near(dest, target), "free-floating destination $target, got $dest")
        helper.succeed()
    }

    private fun shiftThroughPathable(helper: GameTestHelper) {
        helper.setBlock(BlockPos(8, 2, 4), Blocks.WATER)
        helper.setBlock(BlockPos(8, 3, 4), Blocks.COBWEB)
        val (target, dest) = shiftFrom(helper, Vec3(0.5, 2.0, 4.5), -90f, 0f)
        helper.assertTrue(near(dest, target), "water and cobwebs do not block, expected $target, got $dest")
        helper.succeed()
    }

    private fun shiftPassesWallsIntoLava(helper: GameTestHelper) {
        for (y in 1..4) for (z in 3..5) helper.setBlock(BlockPos(4, y, z), Blocks.STONE)
        helper.setBlock(BlockPos(8, 2, 4), Blocks.LAVA)
        val (target, dest) = shiftFrom(helper, Vec3(0.5, 2.0, 4.5), -90f, 0f)
        helper.assertTrue(near(dest, target), "through the wall into the lava at $target, got $dest")
        helper.succeed()
    }

    private fun shiftDeflects(helper: GameTestHelper) {
        // A bottom slab under the target's feet: the nearest fit is half a block up.
        helper.setBlock(BlockPos(8, 2, 4), Blocks.STONE_SLAB)
        val (target, dest) = shiftFrom(helper, Vec3(0.5, 2.0, 4.5), -90f, 0f)
        helper.assertTrue(near(dest, target.add(0.0, 0.5, 0.0)), "nudged up onto the slab from $target, got $dest")
        helper.succeed()
    }

    private fun shiftStopsAtTerrain(helper: GameTestHelper) {
        for (x in 5..8) for (y in 1..4) for (z in 3..5) helper.setBlock(BlockPos(x, y, z), Blocks.STONE)
        val (_, dest) = shiftFrom(helper, Vec3(0.5, 2.0, 4.5), -90f, 0f)
        // Body half-width 0.3 against the wall at x = 5: the furthest 1/16 step is 4.1875 blocks.
        helper.assertTrue(near(dest, Vec3(4.6875, 2.0, 4.5)), "stops just short of the wall, got $dest")
        helper.succeed()
    }

    /**
     * The selection menu starts on the held frame's multiblock, and a click puts another on the frame; other clicks change
     * nothing.
     */
    private fun frameSelection(helper: GameTestHelper) {
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack(IndustryContent.FRAME_ITEM.get()))
        val menu = com.itszuvalex.femtocraft.industry.FrameSelectionMenu(1, player.inventory)
        helper.assertValueEqual(menu.selected, -1, "nothing chosen on a new frame")
        val last = menu.options.lastIndex
        helper.assertTrue(menu.clickMenuButton(player, last), "the last one can be chosen")
        helper.assertValueEqual(menu.selected, last, "and shows as chosen")
        helper.assertValueEqual(FrameItem.selection(player.mainHandItem).orEmpty(), menu.options[last].id, "on the frame")
        helper.assertFalse(menu.clickMenuButton(player, last + 1), "there is nothing past the end")
        helper.assertValueEqual(menu.selected, last, "the choice stays")
        helper.succeed()
    }

    /**
     * One slot per requirement, each taking only its item up to the amount needed, and giving nothing back.
     */
    private fun frameRequirements(helper: GameTestHelper) {
        val frame = placeFrame(helper, com.itszuvalex.femtocraft.archive.ArchiveContent.MULTIBLOCK)
        val dust = IndustryContent.CRACKLING_DUST.get()
        helper.assertValueEqual(frame.frameState()!!.insert(ItemStack(dust, 3)), 3, "takes some dust")
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = com.itszuvalex.femtocraft.industry.FrameMenu(1, player.inventory, frame)
        helper.assertValueEqual(menu.needs.map { it.item to it.count }, listOf(dust to 8, Items.GLASS to 9), "a slot per requirement")
        val slot = menu.slots[0] as com.itszuvalex.itszulib.menu.RequirementSlot
        helper.assertValueEqual(slot.item.count, 3, "holds what was put in")
        helper.assertFalse(slot.mayPickup(player), "nothing comes back out")
        helper.assertFalse(slot.mayPlace(ItemStack(Items.GLASS)), "the dust slot takes no glass")
        helper.assertValueEqual(slot.getMaxStackSize(ItemStack(dust)), 8, "and only as much dust as needed")
        helper.assertValueEqual(frame.frameState()!!.insert(ItemStack(dust, 20)), 5, "the rest of the dust")
        helper.succeed()
    }

    /**
     * Clicking a requirement slot with a stack puts in as much as it needs, and clicking again tops it up.
     */
    private fun frameSlotClicks(helper: GameTestHelper) {
        val frame = placeFrame(helper, com.itszuvalex.femtocraft.archive.ArchiveContent.MULTIBLOCK)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = com.itszuvalex.femtocraft.industry.FrameMenu(1, player.inventory, frame)
        val glass = 1
        menu.setCarried(ItemStack(Items.GLASS, 48))
        menu.clicked(glass, 1, net.minecraft.world.inventory.ContainerInput.PICKUP, player)
        helper.assertValueEqual(menu.slots[glass].item.count, 1, "a right click puts one in")
        menu.clicked(glass, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player)
        helper.assertValueEqual(menu.slots[glass].item.count, 9, "a left click tops it up to the need")
        helper.assertValueEqual(menu.carried.count, 39, "and keeps the rest carried")
        menu.clicked(glass, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player)
        helper.assertValueEqual(menu.slots[glass].item.count, 9, "a full slot takes no more")
        menu.setCarried(ItemStack.EMPTY)
        menu.clicked(glass, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player)
        helper.assertTrue(menu.carried.isEmpty, "nothing comes back out")
        val dust = 0
        menu.setCarried(ItemStack(IndustryContent.CRACKLING_DUST.get(), 48))
        menu.clicked(dust, 0, net.minecraft.world.inventory.ContainerInput.PICKUP, player)
        helper.assertValueEqual(menu.slots[dust].item.count, 8, "a left click on an empty slot puts in what it needs")
        helper.succeed()
    }

    /**
     * Using an item the frame needs puts in as much as it needs; using one it does not need takes nothing.
     */
    private fun frameUseInserts(helper: GameTestHelper) {
        val frame = placeFrame(helper, com.itszuvalex.femtocraft.archive.ArchiveContent.MULTIBLOCK)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack(Items.GLASS, 12))
        helper.useBlock(FRAME_AT, player)
        helper.assertValueEqual(frame.frameState()!!.have(1), 9, "nine glass in")
        helper.assertValueEqual(player.mainHandItem.count, 3, "three left in hand")
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack(Items.IRON_INGOT, 5))
        helper.useBlock(FRAME_AT, player)
        helper.assertValueEqual(player.mainHandItem.count, 5, "iron is not taken")
        helper.succeed()
    }

    /**
     * A machine's lights (ItszuLib's colour tab, DECISIONS D32) start on the colour of the crystal in the mount that
     * powers it, show no colour without one, and follow what the tab sets: a pulse from black, a chosen colour (no longer the crystal's).
     */
    private fun machineLights(helper: GameTestHelper) {
        val be = helper.place<CrystalHeatExchangerBlockEntity>(CENTER, PowerContent.CRYSTAL_HEAT_EXCHANGER.get())
        val lights = be.getModule(Modules.COLORABLE, null) as FragColorEffect
        helper.assertTrue(FragDerivedColor.isNone(lights.getColor()), "no crystal, no colour")
        val mount = helper.place<com.itszuvalex.femtocraft.power.CrystalMountBlockEntity>(
            CENTER.offset(2, 0, 0), PowerContent.CRYSTAL_MOUNT.get())
        mount.storage.setSlot(0, IItemStack.of(crystal()))
        be.getModule(com.itszuvalex.femtocraft.power.PowerModules.WIRELESS_LEAF, null)!!.setParent(mount.node)
        helper.assertValueEqual(lights.getColor().toInt(), 0xFF00FFFF.toInt(), "the crystal's colour by default")

        val player = helper.makeMockServerPlayerInLevel()
        val menu = com.itszuvalex.femtocraft.power.CrystalMachineMenu(1, player.inventory, be)
        val tab = menu.colorEffect!!
        helper.assertTrue(tab.compute().hasSource && tab.compute().sourceColor == 0xFF00FFFF.toInt(), "the tab sees the crystal")
        helper.assertTrue(menu.dispatchAction(player, MenuColorEffect.ACTION_MODE, ColorMode.PULSE.ordinal), "mode handled")
        val period = lights.effect.period
        helper.assertValueEqual(lights.colorAt(0.0)!!, ColorEffect.BLACK, "a pulse starts black")
        helper.assertValueEqual(lights.colorAt(period / 2.0)!!, 0xFF00FFFF.toInt(), "and peaks on the crystal")
        menu.dispatchAction(player, MenuColorEffect.ACTION_FIRST, 0xFF8800)
        helper.assertValueEqual(lights.colorAt(period / 2.0)!!, 0xFFFF8800.toInt(), "a chosen colour replaces the crystal's")
        menu.dispatchAction(player, MenuColorEffect.ACTION_SOURCE, 1)
        helper.assertValueEqual(lights.colorAt(period / 2.0)!!, 0xFF00FFFF.toInt(), "back to the crystal")
        helper.succeed()
    }
}
