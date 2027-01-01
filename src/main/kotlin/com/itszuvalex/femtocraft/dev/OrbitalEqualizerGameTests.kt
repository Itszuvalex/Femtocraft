package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.power.CrystalChargingArrayBlockEntity
import com.itszuvalex.femtocraft.power.CrystalMountBlockEntity
import com.itszuvalex.femtocraft.power.MicroCubeBlockEntity
import com.itszuvalex.femtocraft.power.OrbitalEqualizerBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import kotlin.math.abs

/** Game tests for the Orbital Equalizer, which evens out wired and wireless power (DECISIONS D33). */
object OrbitalEqualizerGameTests {
    private const val HALF = OrbitalEqualizerBlockEntity.TARGET

    fun register() {
        DevGameTests.test("orbital_equalizer_fills_to_half_from_wires", 150, ::fillsToHalf)
        DevGameTests.test("orbital_equalizer_feeds_wireless_machines_from_wires", 100, ::feedsWireless)
        DevGameTests.test("orbital_equalizer_sends_wireless_surplus_to_wires", 100, ::sendsSurplus)
        DevGameTests.test("orbital_equalizer_draws_on_crystals_for_wired_machines", 150, ::feedsWired)
        DevGameTests.test("orbital_equalizer_rests_when_nothing_is_short", 80, ::rests)
        DevGameTests.test("orbital_equalizer_joins_both_networks", 40, ::joins)
        DevGameTests.test("orbital_equalizers_side_by_side_make_no_power", 100, ::pair)
    }

    private fun conduit(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<PowerConduitBlockEntity>(BlockPos(x, y, z), PowerContent.POWER_CONDUIT.get())

    private fun cube(helper: GameTestHelper, x: Int, y: Int, z: Int, power: Double) =
        helper.place<MicroCubeBlockEntity>(BlockPos(x, y, z), PowerContent.MICRO_CUBE.get()).also { it.battery.setStorage(power) }

    private fun equalizer(helper: GameTestHelper, x: Int, y: Int, z: Int, power: Double = HALF) =
        helper.place<OrbitalEqualizerBlockEntity>(BlockPos(x, y, z), PowerContent.ORBITAL_EQUALIZER.get()).also { it.battery.setStorage(power) }

    private fun furnace(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<NanoFurnaceBlockEntity>(BlockPos(x, y, z), IndustryContent.NANO_FURNACE.get())

    private fun mount(helper: GameTestHelper, x: Int, y: Int, z: Int, power: Double) =
        helper.place<CrystalMountBlockEntity>(BlockPos(x, y, z), PowerContent.CRYSTAL_MOUNT.get())
            .also { it.storage.setSlot(0, IItemStack.of(PowerGameTests.crystal(storage = power, transfer = 100.0))) }

    private fun GameTestHelper.assertPower(actual: Double, expected: Double, what: String) =
        assertTrue(abs(actual - expected) < 0.1, "$what: $actual, expected $expected")

    /** From empty, a charged cube brings it to half and no further. */
    private fun fillsToHalf(helper: GameTestHelper) {
        val cube = cube(helper, 1, 1, 2, 30_000.0)
        conduit(helper, 2, 1, 2)
        val equalizer = equalizer(helper, 3, 1, 2, 0.0)
        helper.runAfterDelay(100) {
            helper.assertPower(equalizer.battery.storage(), HALF, "half full")
            helper.assertPower(cube.battery.storage(), 30_000.0 - HALF, "the rest stays in the cube")
            helper.succeed()
        }
    }

    /** A furnace no wire touches fills from a cube; the equalizer makes up what it gave. */
    private fun feedsWireless(helper: GameTestHelper) {
        val cube = cube(helper, 1, 1, 2, 2_000.0)
        conduit(helper, 2, 1, 2)
        val equalizer = equalizer(helper, 3, 1, 2)
        val furnace = furnace(helper, 7, 1, 2)
        helper.runAfterDelay(40) {
            helper.assertTrue(furnace.battery.storage() > 200.0, "the furnace fills: ${furnace.battery.storage()}")
            helper.assertTrue(equalizer.battery.storage() in HALF - 100..HALF, "still about half full: ${equalizer.battery.storage()}")
            helper.assertTrue(equalizer.flow < -1, "shown as going from the wires: ${equalizer.flow}")
            helper.assertPower(furnace.battery.storage() + equalizer.battery.storage() + cube.battery.storage(), 2_000.0 + HALF, "nothing made or lost")
            helper.succeed()
        }
    }

    /** What a charging array gives the wireless network beyond its needs ends up in a cube on the wires. */
    private fun sendsSurplus(helper: GameTestHelper) {
        val array = helper.place<CrystalChargingArrayBlockEntity>(BlockPos(7, 1, 2), PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        array.battery.setStorage(500.0)
        val cube = cube(helper, 1, 1, 2, 0.0)
        conduit(helper, 2, 1, 2)
        val equalizer = equalizer(helper, 3, 1, 2)
        helper.succeedWhen {
            helper.assertPower(cube.battery.storage(), 500.0, "all of it in the cube")
            helper.assertPower(equalizer.battery.storage(), HALF, "the equalizer is half full again")
        }
    }

    /** A furnace out of wireless range, on wires with no source of their own, fills from a crystal's stored power. */
    private fun feedsWired(helper: GameTestHelper) {
        val mount = mount(helper, 0, 1, 2, 1_000.0)
        val equalizer = equalizer(helper, 0, 1, 0)
        for (x in 1..8) conduit(helper, x, 1, 0)
        for (z in 1..7) conduit(helper, 8, 1, z)
        val furnace = furnace(helper, 8, 1, 8)
        helper.runAfterDelay(100) {
            helper.assertTrue(furnace.leaf.parent == null, "the furnace is on no wireless network")
            helper.assertTrue(furnace.battery.storage() > 500.0, "the furnace fills: ${furnace.battery.storage()}")
            helper.assertTrue(equalizer.battery.storage() in HALF..HALF + 100, "the equalizer keeps its half: ${equalizer.battery.storage()}")
            helper.assertPower(mount.battery.storage() + equalizer.battery.storage() + furnace.battery.storage(), 1_000.0 + HALF, "nothing made or lost")
            helper.succeed()
        }
    }

    /** With storage on both sides and no machine, storage never drains into storage. */
    private fun rests(helper: GameTestHelper) {
        val mount = mount(helper, 7, 1, 2, 500.0)
        val cube = cube(helper, 1, 1, 2, 3_000.0)
        conduit(helper, 2, 1, 2)
        val equalizer = equalizer(helper, 3, 1, 2)
        helper.runAfterDelay(40) {
            helper.assertTrue(mount.node.getNetwork() === equalizer.node.getNetwork(), "linked with the mount")
            helper.assertPower(mount.battery.storage(), 500.0, "the crystal")
            helper.assertPower(cube.battery.storage(), 3_000.0, "the cube")
            helper.assertPower(equalizer.battery.storage(), HALF, "the equalizer")
            helper.succeed()
        }
    }

    /** A full wireless node that conduits attach to on every side. */
    private fun joins(helper: GameTestHelper) {
        val at = BlockPos(3, 2, 3)
        val equalizer = equalizer(helper, 3, 2, 3)
        val conduits = Direction.entries.associateWith { d -> at.relative(d).let { conduit(helper, it.x, it.y, it.z) } }
        val mount = mount(helper, 7, 1, 7, 0.0)
        val furnace = furnace(helper, 3, 1, 5)
        helper.succeedWhen {
            helper.assertTrue(conduits.values.all { it.conduit.attachedLeaves().isNotEmpty() }, "every side")
            helper.assertTrue(mount.node.getNetwork() != null && mount.node.getNetwork() === equalizer.node.getNetwork(), "one network with the mount")
            helper.assertTrue(furnace.leaf.parent == equalizer.node.getLoc(), "the furnace attached to it")
        }
    }

    /** Two between the same networks settle at half each, and the total never changes. */
    private fun pair(helper: GameTestHelper) {
        val cube = cube(helper, 1, 1, 2, 3_000.0)
        for (x in 2..4) conduit(helper, x, 1, 2)
        val equalizers = listOf(equalizer(helper, 2, 2, 2, HALF + 2_000), equalizer(helper, 4, 2, 2, HALF - 3_000))
        val mount = mount(helper, 3, 1, 5, 400.0)
        fun total() = cube.battery.storage() + mount.battery.storage() + equalizers.sumOf { it.battery.storage() }
        val start = total()
        helper.onEachTick { helper.assertPower(total(), start, "total") }
        helper.runAfterDelay(60) {
            for (e in equalizers) helper.assertPower(e.battery.storage(), HALF, "half full")
            helper.assertPower(cube.battery.storage(), 2_000.0, "the cube made up the difference")
            helper.assertPower(mount.battery.storage(), 400.0, "the crystal was left alone")
            helper.succeed()
        }
    }
}
