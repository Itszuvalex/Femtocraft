package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.power.CoalFuels
import com.itszuvalex.femtocraft.power.InductionGeneratorBlockEntity
import com.itszuvalex.femtocraft.power.MhdGeneratorBlockEntity
import com.itszuvalex.femtocraft.power.MhdGeneratorState
import com.itszuvalex.femtocraft.power.MicroCubeBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.SteamGeneratorBlockEntity
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.neoforged.neoforge.fluids.FluidStack

/** Game tests for the alpha's generators (DECISIONS D43). */
object GeneratorGameTests {
    private val AT = BlockPos(3, 1, 3)

    fun register() {
        DevGameTests.test("steam_generator_makes_more_of_coal", body = ::coal)
        DevGameTests.test("steam_generator_saves_fuel_it_cannot_use", body = ::waits)
        DevGameTests.test("steam_generator_gives_buckets_back", body = ::bucket)
        DevGameTests.test("steam_generator_feeds_a_wire", 100, ::wired)
        DevGameTests.test("mhd_generator_heats_steam_generators", 100, ::mhd)
        DevGameTests.test("induction_generator_runs_on_moving_magnets", 100, ::induction)
    }

    private fun steam(helper: GameTestHelper, at: BlockPos = AT, water: Int = 2_000) = helper.place<SteamGeneratorBlockEntity>(at, PowerContent.STEAM_GENERATOR.get()).also {
        if (water > 0) it.tank.fill(IFluidStack.of(FluidStack(Fluids.WATER, water)), true)
    }

    private fun SteamGeneratorBlockEntity.feed(item: Item, count: Int = 1) = inventory.insert(SteamGeneratorBlockEntity.FUEL, IItemStack.of(ItemStack(item, count)))

    private fun near(helper: GameTestHelper, actual: Double, expected: Double, what: String) =
        helper.assertTrue(kotlin.math.abs(actual - expected) < 1e-3, "$what: $actual, expected $expected")

    private fun coal(helper: GameTestHelper) {
        fun power(item: Item) = CoalFuels.steamPower(helper.level, ItemStack(item))
        val generator = steam(helper)
        generator.feed(Items.COAL)
        repeat(700) { generator.serverTick() }
        near(helper, generator.battery.storage(), 12_000.0, "power of a coal")
        helper.assertValueEqual(generator.water, 1_400, "1 mB for 20 DE")
        near(helper, power(Items.CHARCOAL), 8_000.0, "charcoal")
        near(helper, power(IndustryContent.COAL_DUST.get()), 12_000.0, "coal dust")
        near(helper, power(Items.COAL_BLOCK), 120_000.0, "a block of coal")
        helper.assertValueEqual(power(Items.STONE), 0.0, "stone")
        helper.succeed()
    }

    private fun waits(helper: GameTestHelper) {
        val generator = steam(helper, water = 0)
        generator.feed(Items.COAL, 2)
        repeat(5) { generator.serverTick() }
        helper.assertValueEqual(generator.inventory.get(0).stackSize(), 2, "coal without water")
        helper.assertTrue(generator.waitingFor().isNotEmpty(), "says it lacks water")
        generator.tank.fill(IFluidStack.of(FluidStack(Fluids.LAVA, 1_000)), true)
        helper.assertValueEqual(generator.water, 0, "takes no lava")
        generator.tank.fill(IFluidStack.of(FluidStack(Fluids.WATER, 1_000)), true)
        generator.battery.setStorage(SteamGeneratorBlockEntity.CAPACITY)
        repeat(5) { generator.serverTick() }
        helper.assertValueEqual(generator.inventory.get(0).stackSize(), 2, "coal with a full battery")
        helper.assertValueEqual(generator.water, 1_000, "water with a full battery")
        helper.succeed()
    }

    private fun bucket(helper: GameTestHelper) {
        val generator = steam(helper)
        generator.feed(Items.LAVA_BUCKET)
        generator.serverTick()
        helper.assertTrue(generator.inventory.get(SteamGeneratorBlockEntity.FUEL).isEmpty(), "bucket used")
        helper.assertTrue(generator.inventory.get(SteamGeneratorBlockEntity.LEFTOVER).toMinecraft().`is`(Items.BUCKET), "bucket given back")
        helper.assertTrue(generator.battery.storage() > 0, "burns")
        helper.succeed()
    }

    private fun wired(helper: GameTestHelper) {
        val generator = steam(helper, BlockPos(2, 1, 2))
        helper.place<PowerConduitBlockEntity>(BlockPos(3, 1, 2), PowerContent.POWER_CONDUIT.get())
        val cube = helper.place<MicroCubeBlockEntity>(BlockPos(4, 1, 2), PowerContent.MICRO_CUBE.get())
        generator.feed(Items.COAL)
        helper.succeedWhen {
            helper.assertTrue(cube.battery.storage() >= 200, "stored: ${cube.battery.storage()}")
            helper.assertTrue(generator.blockState.getValue(BlockStateProperties.LIT), "lit")
        }
    }

    /** Coal dust makes its power, and a steam generator against the middle of a side runs without fuel; one at a corner does not. */
    private fun mhd(helper: GameTestHelper) {
        helper.assertTrue(FrameMultiblocks.MHD_GENERATOR.formAt(helper.level, helper.absolutePos(AT)), "formed")
        val home = helper.getBlockEntity(AT, MhdGeneratorBlockEntity::class.java)
        val middle = steam(helper, AT.offset(1, 1, -1))
        val corner = steam(helper, AT.offset(-1, 0, 0))
        helper.getBlockEntity(AT.offset(2, 2, 2), MhdGeneratorBlockEntity::class.java).storage.let {
            helper.assertValueEqual(it.insert(0, IItemStack.of(ItemStack(Items.COAL))).stackSize(), 1, "whole coal refused")
            it.insert(0, IItemStack.of(ItemStack(IndustryContent.COAL_DUST.get())))
        }
        helper.runAfterDelay(60) {
            val state = home.state()!!
            helper.assertTrue(state.storage.get(0).isEmpty() && state.fire > 0, "one dust lasts ${CoalFuels.POWER_PER_DUST / MhdGeneratorState.OUTPUT} ticks")
            helper.assertTrue(home.battery.storage() in 50 * MhdGeneratorState.OUTPUT..62 * MhdGeneratorState.OUTPUT, "made ${home.battery.storage()}")
            helper.assertValueEqual(state.steamGenerators, 1, "steam generators on its heat")
            helper.assertTrue(middle.battery.storage() in 20 * SteamGeneratorBlockEntity.EXHAUST_OUTPUT..62 * SteamGeneratorBlockEntity.EXHAUST_OUTPUT, "waste heat made ${middle.battery.storage()}")
            helper.assertValueEqual(corner.battery.storage(), 0.0, "power at the corner")
            helper.succeed()
        }
    }

    /** A piston pushing an iron block past it makes power; standing still, or there from the start, it makes none. */
    private fun induction(helper: GameTestHelper) {
        val iron = BlockPos(2, 1, 1)
        helper.setBlock(iron, Blocks.IRON_BLOCK)
        helper.setBlock(iron.west(), Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST))
        val generator = helper.place<InductionGeneratorBlockEntity>(iron.south(), PowerContent.INDUCTION_GENERATOR.get())
        val pass = 45 * InductionGeneratorBlockEntity.POWER_PER_STRENGTH
        helper.runAfterDelay(5) {
            helper.assertValueEqual(generator.battery.storage(), 0.0, "power with the magnet there from the start")
            helper.assertValueEqual(generator.magnets, 1, "magnets")
            helper.setBlock(iron.west().north(), Blocks.REDSTONE_BLOCK)
        }
        helper.runAfterDelay(15) {
            helper.assertBlockPresent(Blocks.IRON_BLOCK, iron.east())
            near(helper, generator.battery.storage(), pass, "pushed away")
            helper.setBlock(iron.south(2), Blocks.LODESTONE)
            near(helper, generator.battery.storage(), pass + 25, "a lodestone set down")
            helper.setBlock(iron.south().above(), Blocks.STONE)
        }
        helper.runAfterDelay(30) {
            near(helper, generator.battery.storage(), pass + 25, "nothing since")
            helper.succeed()
        }
    }
}
