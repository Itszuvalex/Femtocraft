package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.industry.Farming
import com.itszuvalex.femtocraft.industry.FieldJob
import com.itszuvalex.femtocraft.industry.FieldTenderBlockEntity
import com.itszuvalex.femtocraft.industry.FieldTenderMenu
import com.itszuvalex.femtocraft.industry.FieldTenderState
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.FarmlandBlock
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.StemBlock
import net.minecraft.world.level.block.SweetBerryBushBlock
import net.minecraft.world.level.block.AttachedStemBlock
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.common.FarmlandWaterManager
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.level.block.BreakBlockEvent
import net.neoforged.neoforge.transfer.item.ItemResource
import net.neoforged.neoforge.transfer.transaction.Transaction
import java.util.function.Consumer

/** The Field Tender (DECISIONS D42), stepped by hand within one tick: its field is the whole test area. */
object FarmingGameTests {
    private val FOOT = BlockPos(4, 2, 4)
    private val WHEAT get() = Blocks.WHEAT as CropBlock

    private class Tender(val helper: GameTestHelper) {
        val home: FieldTenderBlockEntity
        val state: FieldTenderState

        init {
            helper.assertTrue(FrameMultiblocks.FIELD_TENDER.formAt(helper.level, helper.absolutePos(FOOT)), "the tender stands")
            home = helper.getBlockEntity(FOOT, FieldTenderBlockEntity::class.java)
            state = home.state()!!
            state.boost.tank.fill(NaniteStack("Growth", 50), true)
        }

        fun seed(part: Int, item: Item, count: Int = 64) = state.inventory.setSlot(part, IItemStack.of(ItemStack(item, count)))

        fun tick() = home.step(helper.level as ServerLevel)

        fun run(what: String, most: Int = 3000, done: () -> Boolean) {
            var ticks = 0
            while (!done()) {
                helper.assertTrue(ticks++ < most, "$what within $most ticks")
                state.battery.setStorage(FieldTenderState.BATTERY_SIZE)
                if (state.boost.tank.amount in 1..20) state.boost.tank.fill(NaniteStack("Growth", 30), true)
                tick()
            }
        }

        fun runFor(ticks: Int) {
            var n = 0
            run("time passes", ticks + 1) { n++ >= ticks }
        }

        /** Until it has looked at everything and found nothing to do. */
        fun rest() = run("nothing left to do", 20000) { resting() }
        fun resting() = state.waitingFor(helper.level.gameTime).firstOrNull() == net.minecraft.network.chat.Component.translatable("gui.femtocraft.field_tender.idle")
        fun has(item: Item) = (0 until FieldTenderState.OUTPUTS).sumOf { i -> state.outputs.get(i).toMinecraft().let { if (it.`is`(item)) it.count else 0 } }
    }

    private fun GameTestHelper.ground(block: Block = Blocks.DIRT) = BlockPos.betweenClosed(BlockPos(0, 1, 0), BlockPos(8, 1, 8)).forEach { setBlock(it, block) }

    private fun GameTestHelper.end() {
        BlockPos.betweenClosed(BlockPos(0, 1, 0), BlockPos(8, 4, 8)).forEach { level.setBlock(absolutePos(it), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE) }
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(absolutePos(FOOT)).inflate(8.0)).forEach { it.discard() }
        succeed()
    }

    private fun GameTestHelper.plots(block: Block) = BlockPos.betweenClosed(BlockPos(0, 2, 0), BlockPos(8, 2, 8)).count { getBlockState(it).`is`(block) }

    /** Ripe crops of every kind are taken and start over, and nothing else is touched. */
    private fun harvests(helper: GameTestHelper) {
        helper.ground(Blocks.FARMLAND)
        val (wheat, young, wart, berries, cane) = listOf(BlockPos(1, 2, 1), BlockPos(2, 2, 1), BlockPos(3, 2, 1), BlockPos(5, 2, 1), BlockPos(6, 2, 1))
        val (stem, melon, log, torchflower) = listOf(BlockPos(1, 2, 6), BlockPos(2, 2, 6), BlockPos(3, 2, 6), BlockPos(7, 2, 7))
        val loose = BlockPos(7, 2, 3)
        fun put(at: BlockPos, state: net.minecraft.world.level.block.state.BlockState) = helper.level.setBlock(helper.absolutePos(at), state, Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE)
        put(wart.below(), Blocks.SOUL_SAND.defaultBlockState())
        put(berries.below(), Blocks.DIRT.defaultBlockState())
        put(cane.below(), Blocks.DIRT.defaultBlockState())
        put(cane.offset(1, -1, 0), Blocks.WATER.defaultBlockState())
        put(wheat, WHEAT.getStateForAge(7))
        put(young, WHEAT.getStateForAge(3))
        put(wart, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3))
        put(berries, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3))
        for (up in 0..2) put(cane.above(up), Blocks.SUGAR_CANE.defaultBlockState())
        put(stem, Blocks.ATTACHED_MELON_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.EAST))
        put(melon, Blocks.MELON.defaultBlockState())
        put(log, Blocks.OAK_LOG.defaultBlockState())
        put(loose, Blocks.MELON.defaultBlockState())
        put(torchflower, Blocks.TORCHFLOWER.defaultBlockState())
        val tender = Tender(helper)
        tender.state.toggleTends()
        tender.rest()
        helper.assertValueEqual(tender.state.harvested, 6, "harvests")
        helper.assertValueEqual(helper.getBlockState(wheat), WHEAT.getStateForAge(0), "wheat starts over")
        helper.assertValueEqual(helper.getBlockState(young), WHEAT.getStateForAge(3), "young wheat stays")
        helper.assertValueEqual(helper.getBlockState(wart).getValue(NetherWartBlock.AGE), 0, "wart starts over")
        helper.assertValueEqual(helper.getBlockState(berries).getValue(SweetBerryBushBlock.AGE), 1, "the bush keeps its stem")
        helper.assertBlockPresent(Blocks.SUGAR_CANE, cane)
        helper.assertBlockPresent(Blocks.AIR, cane.above())
        helper.assertBlockPresent(Blocks.AIR, melon)
        helper.assertTrue(helper.getBlockState(stem).block is StemBlock, "the stem grows another")
        helper.assertBlockPresent(Blocks.OAK_LOG, log)
        helper.assertBlockPresent(Blocks.MELON, loose)
        helper.assertBlockPresent(Blocks.AIR, torchflower)
        helper.assertTrue(tender.has(Items.WHEAT) == 1 && tender.has(Items.SUGAR_CANE) == 2 && tender.has(Items.MELON_SLICE) >= 3 && tender.has(Items.TORCHFLOWER) == 1 &&
            tender.has(Items.NETHER_WART) in 1..3 && tender.has(Items.SWEET_BERRIES) >= 2, "what it gives")
        helper.end()
    }

    /** Each seed slot plants its ninth of the field, tilling dirt, and an empty one leaves its own alone. */
    private fun plants(helper: GameTestHelper) {
        helper.ground()
        val tender = Tender(helper)
        tender.state.toggleTends()
        tender.seed(0, Items.WHEAT_SEEDS)
        tender.seed(2, Items.PUMPKIN_SEEDS)
        tender.seed(8, Items.CARROT, 4)
        tender.rest()
        for (x in 0..2) for (z in 0..2) helper.assertBlockPresent(Blocks.WHEAT, BlockPos(x, 2, z))
        helper.assertValueEqual(helper.plots(Blocks.WHEAT), 9, "only its own ninth")
        helper.assertValueEqual(helper.plots(Blocks.PUMPKIN_STEM), 6, "stems leave room for their fruit")
        helper.assertValueEqual(helper.plots(Blocks.CARROTS), 4, "as many as it had")
        helper.assertBlockPresent(Blocks.DIRT, BlockPos(4, 1, 7))
        helper.assertTrue(helper.getBlockState(BlockPos(0, 1, 0)).getValue(FarmlandBlock.MOISTURE) == FarmlandBlock.MAX_MOISTURE, "tilled and wet")
        helper.assertValueEqual(tender.state.inventory.get(0).stackSize(), 64 - 9, "seeds used")
        helper.end()
    }

    /** With tending on, crops get ripe and come in many times sooner than on their own; it takes nanites and power. */
    private fun tends(helper: GameTestHelper) {
        helper.ground()
        val tender = Tender(helper)
        for (part in 0 until FieldTenderState.PARTS) tender.seed(part, Items.WHEAT_SEEDS)
        tender.run("a harvest of what it planted", 20000) { tender.has(Items.WHEAT) > 0 }
        helper.assertValueEqual(helper.plots(Blocks.WHEAT), 80, "all of the field is planted")
        helper.end()
    }

    /** Without nanites or power nothing happens, and its field is only kept wet while it has both. */
    private fun needs(helper: GameTestHelper) {
        helper.ground(Blocks.FARMLAND)
        val plot = BlockPos(1, 2, 1)
        val ripe = WHEAT.getStateForAge(7)
        helper.setBlock(plot, ripe)
        val tender = Tender(helper)
        val wet = { FarmlandWaterManager.hasBlockWaterTicket(helper.level, helper.absolutePos(BlockPos(8, 1, 8))) }
        tender.state.battery.setStorage(1000.0)
        tender.state.boost.tank.drain(NaniteStack("Growth", 1000), true)
        repeat(200) { tender.tick() }
        helper.assertTrue(helper.getBlockState(plot) == ripe && !wet() && tender.state.waitingFor(helper.level.gameTime).isNotEmpty(), "no nanites: dry, and it says so")
        tender.state.boost.tank.fill(NaniteStack("Growth", 50), true)
        tender.state.battery.setStorage(0.0)
        repeat(200) { tender.tick() }
        helper.assertTrue(helper.getBlockState(plot) == ripe && !wet(), "no power")
        tender.state.battery.setStorage(1000.0)
        tender.tick()
        helper.assertTrue(wet(), "the field is kept wet")
        tender.run("a harvest") { tender.state.harvested == 1 }
        helper.assertTrue(tender.state.boost.tank.amount < 50, "it took nanites")
        helper.assertTrue(wet(), "wet again")
        helper.setBlock(FOOT, Blocks.AIR)
        helper.assertTrue(!wet(), "not once it is gone")
        helper.end()
    }

    /** What does not fit stays on the field until there is room. */
    private fun full(helper: GameTestHelper) {
        helper.ground(Blocks.FARMLAND)
        val plot = BlockPos(1, 2, 1)
        helper.setBlock(plot, WHEAT.getStateForAge(7))
        val tender = Tender(helper)
        tender.state.toggleTends()
        for (i in 0 until FieldTenderState.OUTPUTS) tender.state.inventory.setSlot(FieldTenderState.PARTS + i, IItemStack.of(ItemStack(Items.STICK, 64)))
        tender.runFor(300)
        helper.assertValueEqual(helper.getBlockState(plot), WHEAT.getStateForAge(7), "still there")
        helper.assertTrue(tender.state.waitingFor(helper.level.gameTime).isNotEmpty(), "it says so")
        for (i in 0..1) tender.state.inventory.setSlot(FieldTenderState.PARTS + i, IItemStack.Empty)
        tender.run("a harvest") { tender.has(Items.WHEAT) == 1 }
        helper.end()
    }

    /** Protection of land counts for it as for a player. */
    private fun protectedLand(helper: GameTestHelper) {
        helper.ground(Blocks.FARMLAND)
        val plot = BlockPos(1, 2, 1)
        helper.setBlock(plot, WHEAT.getStateForAge(7))
        val guarded = helper.absolutePos(plot)
        val guard = Consumer<BreakBlockEvent> { if (it.pos == guarded) it.isCanceled = true }
        NeoForge.EVENT_BUS.addListener(BreakBlockEvent::class.java, guard)
        try {
            val tender = Tender(helper)
            tender.state.toggleTends()
            tender.runFor(200)
            helper.assertValueEqual(helper.getBlockState(plot), WHEAT.getStateForAge(7), "left alone")
        } finally {
            NeoForge.EVENT_BUS.unregister(guard)
        }
        helper.end()
    }

    /** Pipes take the harvest, and only top up seeds that a player chose; the menu's buttons change the field. */
    private fun handling(helper: GameTestHelper) {
        helper.ground()
        val tender = Tender(helper)
        tender.seed(4, Items.WHEAT_SEEDS, 10)
        tender.state.inventory.setSlot(FieldTenderState.PARTS, IItemStack.of(ItemStack(Items.WHEAT, 5)))
        helper.assertTrue(tender.state.seeds.canInsert(4, IItemStack.of(ItemStack(Items.WHEAT_SEEDS))) && !tender.state.seeds.canInsert(4, IItemStack.of(ItemStack(Items.CARROT))) &&
            !tender.state.seeds.canInsert(0, IItemStack.of(ItemStack(Items.WHEAT_SEEDS))), "pipes top up seeds")
        helper.assertTrue(tender.state.inventory.canInsert(0, IItemStack.of(ItemStack(Items.CARROT))) && !tender.state.inventory.canInsert(0, IItemStack.of(ItemStack(Items.STICK))), "players choose them")
        val top = helper.absolutePos(FOOT.above(2))
        val pipe = helper.level.getCapability(Capabilities.Item.BLOCK, top, Direction.UP)
        helper.assertTrue(pipe != null, "its top has a face for pipes")
        Transaction.openRoot().use { t ->
            helper.assertValueEqual(pipe!!.extract(ItemResource.of(Items.WHEAT), 64, t), 5, "the harvest comes out")
            helper.assertValueEqual(pipe.extract(ItemResource.of(Items.WHEAT_SEEDS), 64, t), 0, "the seeds stay")
            t.commit()
        }
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = FieldTenderMenu(1, player.inventory, tender.home)
        for (action in listOf(FieldTenderMenu.ACTION_SIZE, FieldTenderMenu.ACTION_TEND, FieldTenderMenu.ACTION_MARK)) helper.assertTrue(menu.handleAction(player, action, 0), "a button")
        tender.tick()
        helper.assertTrue(tender.state.size == 15 && !tender.state.tends && !tender.state.marked && tender.home.viewSize == 15 && !tender.home.viewMarked, "what they change, and clients are told")
        helper.assertValueEqual(FieldJob.entries.size, 3, "jobs")
        helper.assertTrue(listOf(Items.COCOA_BEANS, Items.STICK, Items.OAK_SAPLING).all { Farming.plant(ItemStack(it)) == null }, "no seeds")
        helper.end()
    }

    fun register() {
        DevGameTests.test("field_tender_harvests", 100, ::harvests)
        DevGameTests.test("field_tender_plants", 100, ::plants)
        DevGameTests.test("field_tender_tends", 100, ::tends)
        DevGameTests.test("field_tender_needs_power_and_nanites", 100, ::needs)
        DevGameTests.test("field_tender_waits_for_room", 100, ::full)
        DevGameTests.test("field_tender_keeps_off_protected_land", 100, ::protectedLand)
        DevGameTests.test("field_tender_pipes_and_menu", 100, ::handling)
    }
}
