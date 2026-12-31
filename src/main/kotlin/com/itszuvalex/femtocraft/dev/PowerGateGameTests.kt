package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity
import com.itszuvalex.femtocraft.power.CrystalChargingArrayBlockEntity
import com.itszuvalex.femtocraft.power.CrystalMountBlockEntity
import com.itszuvalex.femtocraft.power.MicroCubeBlockEntity
import com.itszuvalex.femtocraft.power.PowerConduitBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.PowerGateBlockEntity
import com.itszuvalex.femtocraft.power.PowerPedestalBlockEntity
import com.itszuvalex.femtocraft.power.PowerSinkBlockEntity
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestHelper
import kotlin.math.abs

/** Game tests for the one-way gates between wired and wireless power (DECISIONS D33). */
object PowerGateGameTests {
    fun register() {
        DevGameTests.test("power_pedestal_feeds_wireless_machines_from_wires", 100, ::pedestalFeeds)
        DevGameTests.test("power_sink_feeds_wires_from_crystals", 100, ::sinkFeeds)
        DevGameTests.test("power_gates_never_work_backwards", 100, ::oneWay)
        DevGameTests.test("power_gates_are_wireless_nodes", 40, ::nodes)
        DevGameTests.test("power_gates_take_conduits_on_their_plates", 40, ::plates)
        DevGameTests.test("power_sink_fills_after_machines", 60, ::sinkGoesLast)
        DevGameTests.test("power_pedestal_gives_after_generators", 60, ::pedestalGoesLast)
        DevGameTests.test("power_gates_in_a_loop_make_no_power", 100, ::loop)
    }

    private fun conduit(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<PowerConduitBlockEntity>(BlockPos(x, y, z), PowerContent.POWER_CONDUIT.get())

    private fun cube(helper: GameTestHelper, x: Int, y: Int, z: Int, power: Double = 0.0) =
        helper.place<MicroCubeBlockEntity>(BlockPos(x, y, z), PowerContent.MICRO_CUBE.get()).also { it.battery.setStorage(power) }

    private fun pedestal(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<PowerPedestalBlockEntity>(BlockPos(x, y, z), PowerContent.POWER_PEDESTAL.get())

    private fun sink(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<PowerSinkBlockEntity>(BlockPos(x, y, z), PowerContent.POWER_SINK.get())

    private fun furnace(helper: GameTestHelper, x: Int, y: Int, z: Int) = helper.place<NanoFurnaceBlockEntity>(BlockPos(x, y, z), IndustryContent.NANO_FURNACE.get())

    private fun mount(helper: GameTestHelper, x: Int, y: Int, z: Int, power: Double, transfer: Double = 100.0) =
        helper.place<CrystalMountBlockEntity>(BlockPos(x, y, z), PowerContent.CRYSTAL_MOUNT.get())
            .also { it.storage.setSlot(0, IItemStack.of(PowerGameTests.crystal(storage = power, transfer = transfer))) }

    private fun GameTestHelper.assertPower(actual: Double, expected: Double, what: String) =
        assertTrue(abs(actual - expected) < 0.1, "$what: $actual, expected $expected")

    /** A cube, a conduit with the pedestal on it, and a furnace that no wire touches. */
    private fun pedestalFeeds(helper: GameTestHelper) {
        val cube = cube(helper, 1, 1, 2, 300.0)
        conduit(helper, 2, 1, 2)
        val gate = pedestal(helper, 2, 2, 2)
        val furnace = furnace(helper, 6, 1, 2)
        helper.succeedWhen {
            helper.assertPower(cube.battery.storage() + gate.battery.storage(), 0.0, "all sent")
            helper.assertPower(furnace.battery.storage(), 300.0, "all of it in the furnace")
        }
    }

    private fun sinkFeeds(helper: GameTestHelper) {
        val mount = mount(helper, 6, 1, 2, 500.0)
        val cube = cube(helper, 1, 1, 2)
        conduit(helper, 2, 1, 2)
        sink(helper, 2, 2, 2)
        helper.succeedWhen {
            helper.assertPower(cube.battery.storage(), 500.0, "all of the crystal's power stored on the wires")
            helper.assertPower(mount.battery.storage(), 0.0, "the crystal is empty")
        }
    }

    /** A pedestal beside a charged mount and an empty cube, and out of range a sink beside an empty mount and a charged cube. */
    private fun oneWay(helper: GameTestHelper) {
        val full = mount(helper, 0, 1, 1, 500.0)
        val emptyCube = cube(helper, 0, 1, 0)
        conduit(helper, 1, 1, 0)
        val pedestal = pedestal(helper, 1, 2, 0)
        val empty = mount(helper, 8, 1, 7, 0.0)
        val fullCube = cube(helper, 8, 1, 8, 500.0)
        conduit(helper, 7, 1, 8)
        val sink = sink(helper, 7, 2, 8)
        helper.runAfterDelay(40) {
            helper.assertTrue(pedestal.node.getNetwork() !== sink.node.getNetwork(), "two separate setups")
            helper.assertTrue(pedestal.node.getNetwork() === full.node.getNetwork(), "the pedestal is linked with its mount")
            helper.assertTrue(sink.node.getNetwork() === empty.node.getNetwork(), "the sink is linked with its mount")
            helper.assertPower(full.battery.storage(), 500.0, "the pedestal took nothing from the crystal")
            helper.assertPower(emptyCube.battery.storage() + pedestal.battery.storage(), 0.0, "nor gave the wires any")
            helper.assertPower(fullCube.battery.storage(), 500.0, "the sink took nothing from the wires")
            helper.assertPower(empty.battery.storage() + sink.battery.storage(), 0.0, "nor gave the crystal any")
            helper.succeed()
        }
    }

    /** Both gates and a mount link into one network, and a machine takes the colour of the gate it attaches to. */
    private fun nodes(helper: GameTestHelper) {
        val gates = listOf<PowerGateBlockEntity>(pedestal(helper, 1, 1, 1), sink(helper, 5, 1, 1))
        val mount = mount(helper, 5, 1, 6, 0.0)
        val furnace = furnace(helper, 1, 1, 2)
        gates[0].color.setColor(com.itszuvalex.itszulib.util.Color(0xFFFF8800.toInt()))
        helper.succeedWhen {
            val network = mount.node.getNetwork()
            helper.assertTrue(network != null && gates.all { it.node.getNetwork() === network }, "one network")
            helper.assertValueEqual(network!!.size(), 3, "nodes")
            helper.assertTrue(gates[0].node.leafLocs().size == 1, "the furnace attached to the pedestal")
            helper.assertValueEqual(furnace.getModule(Modules.COLORABLE, null)!!.getColor().toInt(), 0xFFFF8800.toInt(), "the furnace's colour")
        }
    }

    /** Conduits above and below a pedestal and below a sink attach, others do not; a mount never does. */
    private fun plates(helper: GameTestHelper) {
        val pedestalAt = BlockPos(2, 2, 2)
        val sinkAt = BlockPos(6, 2, 2)
        val mountAt = BlockPos(2, 2, 6)
        helper.setBlock(pedestalAt, PowerContent.POWER_PEDESTAL.get())
        helper.setBlock(sinkAt, PowerContent.POWER_SINK.get())
        helper.setBlock(mountAt, PowerContent.CRYSTAL_MOUNT.get())
        fun around(at: BlockPos) = Direction.entries.associateWith { d -> at.relative(d).let { conduit(helper, it.x, it.y, it.z) } }
        val pedestal = around(pedestalAt)
        val sink = around(sinkAt)
        val mount = around(mountAt)
        fun attached(conduits: Map<Direction, PowerConduitBlockEntity>) = conduits.filterValues { it.conduit.attachedLeaves().isNotEmpty() }.keys
        helper.runAfterDelay(5) {
            helper.assertValueEqual(attached(pedestal), setOf(Direction.UP, Direction.DOWN), "pedestal")
            helper.assertValueEqual(attached(sink), setOf(Direction.DOWN), "sink")
            helper.assertValueEqual(attached(mount), emptySet<Direction>(), "mount")
            helper.succeed()
        }
    }

    /** The crystal gives less than the furnace could take, so a sink beside it gets nothing. */
    private fun sinkGoesLast(helper: GameTestHelper) {
        mount(helper, 4, 1, 4, 1000.0, transfer = 5.0)
        val furnace = furnace(helper, 6, 1, 4)
        val sink = sink(helper, 2, 1, 4)
        furnace.battery.setStorage(100.0) // More in it than in the sink, which would go first by fill alone.
        helper.runAfterDelay(30) {
            helper.assertTrue(furnace.battery.storage() > 200.0, "the furnace fills: ${furnace.battery.storage()}")
            helper.assertPower(sink.battery.storage(), 0.0, "the sink waits")
            helper.succeed()
        }
    }

    /** A full pedestal keeps its power while a charging array can feed the furnace. */
    private fun pedestalGoesLast(helper: GameTestHelper) {
        val gate = pedestal(helper, 4, 1, 4)
        gate.battery.setStorage(500.0)
        val array = helper.place<CrystalChargingArrayBlockEntity>(BlockPos(2, 1, 4), PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        array.battery.setStorage(9000.0)
        val furnace = furnace(helper, 6, 1, 4)
        helper.runAfterDelay(20) {
            helper.assertTrue(furnace.battery.storage() > 50.0, "the furnace fills: ${furnace.battery.storage()}")
            helper.assertPower(gate.battery.storage(), 500.0, "the pedestal waits")
            helper.succeed()
        }
    }

    /** A pedestal and a sink between the same two networks pass power round; the total never changes. */
    private fun loop(helper: GameTestHelper) {
        val cube = cube(helper, 1, 1, 2, 3000.0)
        val wires = (2..4).map { conduit(helper, it, 1, 2) }
        val gates = listOf<PowerGateBlockEntity>(pedestal(helper, 2, 2, 2), sink(helper, 4, 2, 2))
        val mount = mount(helper, 3, 1, 5, 400.0)
        // The sink is the wires' only producer, and the pedestal the wireless network's.
        var fromSink = 0.0
        var fromPedestal = 0.0
        helper.onEachTick {
            fromSink += wires[0].conduit.getNetwork()?.statistics?.produced ?: 0.0
            fromPedestal += mount.node.getNetwork()?.statistics?.produced ?: 0.0
            helper.assertPower(cube.battery.storage() + mount.battery.storage() + gates.sumOf { it.battery.storage() }, 3400.0, "total")
        }
        helper.runAfterDelay(80) {
            helper.assertTrue(fromSink > 400.0 && fromPedestal > 400.0, "power went round: $fromSink from the sink, $fromPedestal from the pedestal")
            helper.succeed()
        }
    }
}
