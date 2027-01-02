package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.computation.ComputationConduitBlockEntity
import com.itszuvalex.femtocraft.computation.ComputationContent
import com.itszuvalex.femtocraft.computation.MainframeBlockEntity
import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.logistics.ConduitBlockEntity
import com.itszuvalex.femtocraft.logistics.ItemVaultBlockEntity
import com.itszuvalex.femtocraft.logistics.LogisticsContent
import com.itszuvalex.femtocraft.panel.InfoPanelBlockEntity
import com.itszuvalex.femtocraft.panel.InfoPanelMenu
import com.itszuvalex.femtocraft.panel.ItemCounter
import com.itszuvalex.femtocraft.panel.PanelContent
import com.itszuvalex.femtocraft.panel.PanelMode
import com.itszuvalex.femtocraft.panel.PanelSpan
import com.itszuvalex.femtocraft.power.MicroCubeBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.core.HorizontalFacing
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponents
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.state.properties.ChestType
import kotlin.math.abs

/** Game tests for info panels (DECISIONS D42). What is sent to players is measured by [DevBenchmark]. */
object PanelGameTests {
    fun register() {
        DevGameTests.test("info_panel_counts_everything_its_conduits_touch_once", 60, ::counts)
        DevGameTests.test("info_panel_counts_the_inventory_behind_it", body = ::behind)
        DevGameTests.test("info_panel_counts_a_few_slots_at_a_time", body = ::inSteps)
        DevGameTests.test("info_panel_attaches_conduits_to_its_back_only", 40, ::attaches)
        DevGameTests.test("info_panel_reads_power", 200, ::power)
        DevGameTests.test("info_panel_reads_flops", 100, ::flops)
        DevGameTests.test("info_panel_settings_and_readings_reach_another_panel", 100, ::settings)
    }

    /** A panel at ([x], [y], [z]) whose back is towards the south. */
    private fun panel(helper: GameTestHelper, x: Int, y: Int, z: Int, mode: PanelMode): InfoPanelBlockEntity {
        helper.setBlock(BlockPos(x, y, z), PanelContent.INFO_PANEL.get().defaultBlockState().setValue(HorizontalFacing.FACING, Direction.NORTH))
        return helper.getBlockEntity(BlockPos(x, y, z), InfoPanelBlockEntity::class.java).also { it.setMode(mode) }
    }

    private fun counter(helper: GameTestHelper, behind: BlockPos, watched: List<ItemStack>) = ItemCounter.of(helper.level, helper.absolutePos(behind), Direction.NORTH, watched)

    /** A double chest touched twice, an item vault touched twice and a single chest, all on three conduits. */
    private fun counts(helper: GameTestHelper) {
        for (x in 2..4) helper.place<ConduitBlockEntity>(BlockPos(x, 1, 4), LogisticsContent.CONDUIT.get())
        val facing = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH)
        helper.setBlock(BlockPos(2, 2, 4), facing.setValue(ChestBlock.TYPE, ChestType.LEFT))
        helper.setBlock(BlockPos(3, 2, 4), facing.setValue(ChestBlock.TYPE, ChestType.RIGHT))
        helper.assertTrue(ChestBlock.getConnectedDirection(helper.getBlockState(BlockPos(2, 2, 4))) == Direction.EAST, "the halves face each other")
        val single = helper.place<ChestBlockEntity>(BlockPos(4, 2, 4), Blocks.CHEST)
        helper.assertTrue(FrameMultiblocks.ITEM_VAULT.formAt(helper.level, helper.absolutePos(BlockPos(5, 1, 2))), "vault formed")
        helper.getBlockEntity(BlockPos(2, 2, 4), ChestBlockEntity::class.java).setItem(0, ItemStack(Items.DIAMOND, 5))
        helper.getBlockEntity(BlockPos(3, 2, 4), ChestBlockEntity::class.java).setItem(3, ItemStack(Items.DIAMOND, 10))
        single.setItem(1, ItemStack(Items.DIAMOND, 20))
        single.setItem(2, ItemStack(Items.DIAMOND, 1).also { it.set(DataComponents.CUSTOM_NAME, Component.literal("named")) })
        val vault = helper.getBlockEntity(BlockPos(5, 1, 2), ItemVaultBlockEntity::class.java).state()!!.storage
        for (slot in listOf(0, 100)) vault.setSlot(slot, IItemStack.of(ItemStack(Items.DIAMOND, 40)))
        helper.place<ConduitBlockEntity>(BlockPos(4, 1, 3), LogisticsContent.CONDUIT.get())
        helper.runAfterDelay(20) {
            val counter = counter(helper, BlockPos(3, 1, 4), listOf(ItemStack(Items.DIAMOND), ItemStack.EMPTY, ItemStack(Items.DIRT), ItemStack(Items.DIAMOND)))
            helper.assertTrue(counter.isConnected, "found inventories")
            helper.assertTrue(counter.step(1000), "read them")
            helper.assertValueEqual(counter.counts.toList(), listOf(115L, 0L, 0L, 115L), "counts")
            helper.succeed()
        }
    }

    private fun behind(helper: GameTestHelper) {
        val at = BlockPos(3, 1, 3)
        helper.assertTrue(!counter(helper, at, listOf(ItemStack(Items.DIRT))).isConnected, "nothing there")
        helper.place<ChestBlockEntity>(at, Blocks.CHEST).setItem(5, ItemStack(Items.DIRT, 7))
        val counter = counter(helper, at, listOf(ItemStack(Items.DIRT)))
        helper.assertTrue(counter.isConnected && counter.step(1000), "the chest")
        helper.assertValueEqual(counter.counts[0], 7L, "dirt")
        helper.succeed()
    }

    private fun inSteps(helper: GameTestHelper) {
        val at = BlockPos(3, 1, 3)
        val chest = helper.place<ChestBlockEntity>(at, Blocks.CHEST)
        for (slot in 0 until 27) chest.setItem(slot, ItemStack(Items.DIRT, 1))
        val counter = counter(helper, at, listOf(ItemStack(Items.DIRT)))
        val steps = generateSequence { counter.step(10) }.takeWhile { !it }.count()
        helper.assertValueEqual(steps, 2, "steps before the last")
        helper.assertValueEqual(counter.counts[0], 27L, "every slot once")
        helper.succeed()
    }

    private fun attaches(helper: GameTestHelper) {
        panel(helper, 2, 1, 2, PanelMode.ITEMS)
        val logistics = helper.place<ConduitBlockEntity>(BlockPos(2, 1, 3), LogisticsContent.CONDUIT.get())
        val beside = helper.place<ConduitBlockEntity>(BlockPos(1, 1, 2), LogisticsContent.CONDUIT.get())
        panel(helper, 4, 1, 2, PanelMode.POWER)
        val power = helper.place<PowerConduitBlockEntity>(BlockPos(4, 1, 3), PowerContent.POWER_CONDUIT.get())
        panel(helper, 6, 1, 2, PanelMode.COMPUTATION)
        val computation = helper.place<ComputationConduitBlockEntity>(BlockPos(6, 1, 3), ComputationContent.COMPUTATION_CONDUIT.get())
        helper.succeedWhen {
            helper.assertTrue(logistics.conduit.inventoryFaces[Direction.NORTH], "logistics conduit at its back")
            helper.assertTrue(!beside.conduit.inventoryFaces[Direction.EAST], "none at its side")
            helper.assertTrue(power.conduit.leafFaces[Direction.NORTH], "power conduit")
            helper.assertTrue(computation.conduit.leafFaces[Direction.NORTH], "computation conduit")
        }
    }

    /** A cube that fills a furnace's battery at first, and then holds what is left. */
    private fun power(helper: GameTestHelper) {
        val cube = helper.place<MicroCubeBlockEntity>(BlockPos(2, 1, 3), PowerContent.MICRO_CUBE.get()).also { it.battery.setStorage(20_000.0) }
        helper.place<PowerConduitBlockEntity>(BlockPos(3, 1, 3), PowerContent.POWER_CONDUIT.get())
        helper.place<NanoFurnaceBlockEntity>(BlockPos(4, 1, 3), IndustryContent.NANO_FURNACE.get())
        val wired = panel(helper, 3, 1, 2, PanelMode.POWER)
        val onCube = panel(helper, 2, 1, 2, PanelMode.POWER)
        var used = 0f
        helper.onEachTick { used = maxOf(used, wired.flow.used) }
        helper.succeedWhen {
            helper.assertTrue(used > 0f, "power used")
            for (panel in listOf(wired, onCube)) {
                helper.assertTrue(panel.connected && panel.history.size >= 2, "a graph")
                helper.assertTrue(abs(panel.flow.held - cube.battery.storage()) < 1, "held ${panel.flow.held}, the cube has ${cube.battery.storage()}")
                helper.assertValueEqual(panel.flow.limit, cube.battery.maxStorage().toFloat(), "room")
            }
        }
    }

    /** A mainframe with nothing to compute for offers all it has; the panel takes none of it. */
    private fun flops(helper: GameTestHelper) {
        val mainframe = helper.place<MainframeBlockEntity>(BlockPos(2, 1, 3), ComputationContent.MAINFRAME.get())
        mainframe.processors.setSlot(0, IItemStack.of(ItemStack(ComputationContent.MICRO_LOGIC_CORE.get())))
        mainframe.battery.setStorage(MainframeBlockEntity.BATTERY_SIZE)
        helper.place<ComputationConduitBlockEntity>(BlockPos(3, 1, 3), ComputationContent.COMPUTATION_CONDUIT.get())
        val panel = panel(helper, 3, 1, 2, PanelMode.COMPUTATION)
        helper.succeedWhen {
            helper.assertTrue(panel.connected && panel.history.size >= 2, "a graph")
            helper.assertTrue(abs(panel.flow.supply - mainframe.computer.capacity()) < .5, "offers ${panel.flow.supply} of ${mainframe.computer.capacity()}")
            helper.assertValueEqual(panel.flow.used, 0f, "used")
            helper.assertValueEqual(mainframe.battery.storage(), MainframeBlockEntity.BATTERY_SIZE, "power left alone")
        }
    }

    /** The menu's actions, and what a client's copy of the panel makes of a payload. */
    private fun settings(helper: GameTestHelper) {
        helper.place<MicroCubeBlockEntity>(BlockPos(3, 1, 3), PowerContent.MICRO_CUBE.get()).battery.setStorage(100.0)
        val panel = panel(helper, 3, 1, 2, PanelMode.ITEMS)
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        val menu = InfoPanelMenu(1, player.inventory, panel)
        menu.carried = ItemStack(Items.DIRT, 12)
        helper.assertTrue(menu.handleAction(player, InfoPanelMenu.ACTION_CELL, 4), "a cell")
        helper.assertTrue(!menu.handleAction(player, InfoPanelMenu.ACTION_CELL, 9) && !menu.handleAction(player, InfoPanelMenu.ACTION_MODE, -1), "no such cell, no such mode")
        helper.assertTrue(panel.watched[4].`is`(Items.DIRT) && panel.watched[4].count == 1 && menu.carried.count == 12, "dirt watched, and still in hand")
        menu.handleAction(player, InfoPanelMenu.ACTION_MODE, PanelMode.POWER.ordinal)
        val copy = panel(helper, 5, 1, 2, PanelMode.POWER)
        helper.runAfterDelay(50) {
            helper.assertTrue(panel.history.size >= 1, "a graph")
            copy.accept(panel.everything())
            helper.assertTrue(copy.connected && copy.flow == panel.flow && copy.history.size == panel.history.size, "the copy shows the same")
            menu.handleAction(player, InfoPanelMenu.ACTION_SPAN, 0)
            helper.assertTrue(panel.span == PanelSpan.TEN_MINUTES && panel.history.size == 0, "a new graph")
            helper.succeed()
        }
    }
}
