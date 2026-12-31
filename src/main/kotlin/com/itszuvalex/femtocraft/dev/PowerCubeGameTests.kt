package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.FrameState
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.power.CrystalChargingArrayBlockEntity
import com.itszuvalex.femtocraft.power.MicroCubeBlockEntity
import com.itszuvalex.femtocraft.power.NanoCubeBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.PowerCubeMenu
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.color.ColorMode
import com.itszuvalex.itszulib.api.color.IColorEffectHost
import com.itszuvalex.itszulib.menu.MenuColorEffect
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.Vec3

/** Game tests for the wired power storage cubes (DECISIONS D33). */
object PowerCubeGameTests {
    /** The Nano Cube's home corner. */
    private val AT = BlockPos(3, 1, 3)

    fun register() {
        DevGameTests.test("micro_cube_stores_wired_surplus", 100, ::microCharges)
        DevGameTests.test("micro_cube_feeds_wired_machines", 100, ::microFeeds)
        DevGameTests.test("micro_cube_keeps_its_power_on_its_item", body = ::microKeeps)
        DevGameTests.test("nano_cube_is_one_store_on_a_wired_network", 100, ::nanoCharges)
        DevGameTests.test("nano_cube_has_one_colour", body = ::nanoColour)
        DevGameTests.test("nano_cube_is_framed_from_empty_micro_cubes", body = ::nanoFrame)
    }

    private fun conduit(helper: GameTestHelper, pos: BlockPos) = helper.place<PowerConduitBlockEntity>(pos, PowerContent.POWER_CONDUIT.get())

    private fun microCharges(helper: GameTestHelper) {
        val array = helper.place<CrystalChargingArrayBlockEntity>(BlockPos(2, 1, 2), PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        conduit(helper, BlockPos(3, 1, 2))
        val cube = helper.place<MicroCubeBlockEntity>(BlockPos(4, 1, 2), PowerContent.MICRO_CUBE.get())
        array.battery.setStorage(300.0)
        helper.succeedWhen {
            helper.assertTrue(cube.battery.storage() >= 299.9 && array.battery.storage() <= 0.1, "all of it stored: cube ${cube.battery.storage()}, array ${array.battery.storage()}")
        }
    }

    private fun microFeeds(helper: GameTestHelper) {
        val cube = helper.place<MicroCubeBlockEntity>(BlockPos(2, 1, 2), PowerContent.MICRO_CUBE.get())
        conduit(helper, BlockPos(2, 2, 2))
        conduit(helper, BlockPos(3, 2, 2))
        val furnace = helper.place<NanoFurnaceBlockEntity>(BlockPos(3, 1, 2), IndustryContent.NANO_FURNACE.get())
        cube.battery.setStorage(400.0)
        helper.succeedWhen {
            helper.assertTrue(furnace.battery.storage() >= 399.9 && cube.battery.storage() <= 0.1, "the furnace took it: ${furnace.battery.storage()}, cube ${cube.battery.storage()}")
        }
    }

    /** A charged cube's item carries its power and says so; an empty one's is plain, so it stacks and builds Nano Cubes. */
    private fun microKeeps(helper: GameTestHelper) {
        val at = BlockPos(2, 1, 2)
        val cube = helper.place<MicroCubeBlockEntity>(at, PowerContent.MICRO_CUBE.get())
        fun drop(be: BlockEntity) = Block.getDrops(be.blockState, helper.level, be.blockPos, be).single()
        helper.assertTrue(ItemStack.isSameItemSameComponents(drop(cube), ItemStack(PowerContent.MICRO_CUBE.get())), "an empty cube drops a plain item")
        cube.battery.setStorage(12_345.0)
        val stack = drop(cube)
        val tooltip = stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(helper.level), null, net.minecraft.world.item.TooltipFlag.NORMAL).map { it.string }
        helper.assertTrue(tooltip.any { "12,345" in it && "50,000" in it }, "tooltip: $tooltip")
        val other = helper.place<MicroCubeBlockEntity>(BlockPos(4, 1, 2), PowerContent.MICRO_CUBE.get())
        other.applyComponentsFromItemStack(stack)
        helper.assertValueEqual(other.battery.storage(), 12_345.0, "power placed again")
        helper.succeed()
    }

    /** Several conduits touching several of its blocks: the network sees one store, and any block reaches it. */
    private fun nanoCharges(helper: GameTestHelper) {
        helper.assertTrue(FrameMultiblocks.NANO_CUBE.formAt(helper.level, helper.absolutePos(AT)), "formed")
        val far = helper.getBlockEntity(AT.offset(2, 2, 2), NanoCubeBlockEntity::class.java)
        val array = helper.place<CrystalChargingArrayBlockEntity>(BlockPos(1, 1, 3), PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        val first = conduit(helper, BlockPos(2, 1, 3))
        for (at in listOf(BlockPos(2, 2, 3), BlockPos(2, 3, 3), BlockPos(2, 1, 4))) conduit(helper, at)
        array.battery.setStorage(300.0)
        helper.succeedWhen {
            val network = first.conduit.getNetwork()
            helper.assertTrue(network != null && network.size() == 4, "one network")
            helper.assertValueEqual(network!!.leaves().size, 2, "leaves: the array and the cube, once")
            helper.assertTrue(far.battery.storage() in 299.9..300.1, "stored once, seen from the far corner: ${far.battery.storage()}")
        }
    }

    private fun colour(be: NanoCubeBlockEntity) = be.getModule(Modules.COLORABLE, null) as IColorEffectHost

    /** Every block shows and sets the whole cube's colour, which its home block saves. */
    private fun nanoColour(helper: GameTestHelper) {
        helper.assertTrue(FrameMultiblocks.NANO_CUBE.formAt(helper.level, helper.absolutePos(AT)), "formed")
        val home = helper.getBlockEntity(AT, NanoCubeBlockEntity::class.java)
        val blocks = FrameMultiblocks.NANO_CUBE.takenLocations(AT).map { helper.getBlockEntity(it, NanoCubeBlockEntity::class.java) }
        helper.assertTrue(blocks.all { colour(it).effect.first == NanoCubeBlockEntity.COLOR }, "starts green")
        helper.assertValueEqual(blocks.map { it.blockState.getValue(FrameMultiblock.CELL) }.toSet().size, 27, "each block knows its place")

        // Through the menu of the far corner, as the colour tab does.
        val player = helper.makeMockPlayer(GameType.SURVIVAL)
        player.setPos(Vec3.atCenterOf(helper.absolutePos(AT.west())))
        val menu = PowerCubeMenu(3, player.inventory, blocks.last())
        val tab = MenuColorEffect { colour(blocks.last()) }
        helper.assertTrue(menu.power?.canWired == true && !menu.power.canWireless, "a wired block only")
        helper.assertTrue(tab.handle(MenuColorEffect.ACTION_FIRST, 0x3366FF) && tab.handle(MenuColorEffect.ACTION_MODE, ColorMode.PULSE.ordinal), "colour set")
        val expected = ColorEffect(ColorMode.PULSE, first = 0xFF3366FF.toInt())
        helper.assertTrue(blocks.all { colour(it).effect == expected }, "every block shows it: ${blocks.map { colour(it).effect }.toSet()}")

        val registries = helper.level.registryAccess()
        val loaded = BlockEntity.loadStatic(home.blockPos, home.blockState, home.saveWithFullMetadata(registries), registries) as NanoCubeBlockEntity
        helper.assertValueEqual(colour(loaded).effect, expected, "saved on the home block")
        helper.succeed()
    }

    private fun nanoFrame(helper: GameTestHelper) {
        val frame = FrameState(FrameMultiblocks.NANO_CUBE) {}
        val cube = helper.place<MicroCubeBlockEntity>(BlockPos(2, 1, 2), PowerContent.MICRO_CUBE.get())
        cube.battery.setStorage(10.0)
        val charged = Block.getDrops(cube.blockState, helper.level, cube.blockPos, cube).single()
        helper.assertValueEqual(frame.insert(charged), 0, "a charged cube is not used up")
        helper.assertValueEqual(frame.insert(ItemStack(PowerContent.MICRO_CUBE.get(), 64)), 8, "empty cubes taken")
        helper.succeed()
    }
}
