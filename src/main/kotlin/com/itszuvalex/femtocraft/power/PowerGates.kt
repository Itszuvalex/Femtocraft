package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import com.itszuvalex.itszulib.core.frag.FragMenu
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.function.Consumer

/**
 * A one-way gate between a wired and a wireless power network (DECISIONS D33): a consumer on the one and a producer on
 * the other, with one small battery between. On the wireless side it is a full node, like a crystal mount: it links with
 * mounts and other gates in range, and machines attach to it (and take its colour). On both sides it goes last: machines
 * fill before it, and generators are emptied before it.
 */
abstract class PowerGateBlockEntity(
    type: BlockEntityType<*>, pos: BlockPos, state: BlockState,
    /** True for wired power into the wireless network, false for the reverse. */
    @JvmField val toWireless: Boolean,
    /** The faces with a plate for conduits. */
    plates: Set<Direction>,
    title: String,
) : FemtoBlockEntity(type, pos, state) {
    @JvmField
    val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }

    @JvmField
    val node = FragWirelessPowerNode({ CrystalMountBlockEntity.RANGE }, { TRANSFER_RATE })

    @JvmField
    val color = FragColorEffect(initial = ColorEffect(first = COLOR))

    init {
        val taking = PowerStorageNodeType.CONSUMER
        val giving = PowerStorageNodeType.PRODUCER
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addFragment(FragWirelessPowerStorageNode({ battery }, if (toWireless) giving else taking, { TRANSFER_RATE }, PRIORITY))
        fragList.addFragment(node)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, if (toWireless) taking else giving, PRIORITY, { it in plates }) { TRANSFER_RATE })
        fragList.addFragment(color)
        fragList.addFragment(FragMenu(Component.translatable(title), { id, inv, _ -> PowerGateMenu(id, inv, this) }))
    }

    companion object {
        // AI-DESIGN: power-gates
        const val CAPACITY = 2_000.0

        // AI-DESIGN: power-gates
        const val TRANSFER_RATE = 200.0

        /** Below everything else's 0. */
        const val PRIORITY = -1.0

        /** The power conduits' default. */
        const val COLOR = 0xFF33CCFF.toInt()
    }
}

/** Wired power into the wireless network. */
class PowerPedestalBlockEntity(pos: BlockPos, state: BlockState) :
    PowerGateBlockEntity(PowerContent.POWER_PEDESTAL_BE.get(), pos, state, true, setOf(Direction.UP, Direction.DOWN), "block.femtocraft.power_pedestal")

/** Wireless power into the wired network. */
class PowerSinkBlockEntity(pos: BlockPos, state: BlockState) :
    PowerGateBlockEntity(PowerContent.POWER_SINK_BE.get(), pos, state, false, setOf(Direction.DOWN), "block.femtocraft.power_sink")

abstract class PowerGateBlock<T : PowerGateBlockEntity>(p: BlockBehaviour.Properties, type: () -> BlockEntityType<T>) : FemtoEntityBlock<T>(p, type) {
    /** A power particle in the gate's colour near its middle, as the crystal mount gives off. */
    override fun animateTick(state: BlockState, level: Level, pos: BlockPos, random: RandomSource) {
        val color = (level.getBlockEntity(pos) as? PowerGateBlockEntity)?.color?.getColor()?.toInt() ?: return
        fun near(at: Int) = at + .3 + random.nextDouble() * .4
        level.addParticle(FemtoParticles.power(color), near(pos.x), near(pos.y), near(pos.z), 0.0, 0.0, 0.0)
    }
}

class PowerPedestalBlock(p: BlockBehaviour.Properties) : PowerGateBlock<PowerPedestalBlockEntity>(p, { PowerContent.POWER_PEDESTAL_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    companion object {
        private val SHAPE: VoxelShape = Shapes.or(box(2.0, 0.0, 2.0, 14.0, 4.0, 14.0), box(4.0, 4.0, 4.0, 12.0, 12.0, 12.0), box(2.0, 12.0, 2.0, 14.0, 16.0, 14.0))
    }
}

class PowerSinkBlock(p: BlockBehaviour.Properties) : PowerGateBlock<PowerSinkBlockEntity>(p, { PowerContent.POWER_SINK_BE.get() })

/** A gate's item, which says which way it works and where conduits attach. */
class PowerGateItem(block: Block, properties: Properties) : BlockItem(block, properties) {
    override fun appendHoverText(stack: ItemStack, context: Item.TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, context, display, builder, flag)
        builder.accept(Component.translatable("$descriptionId.tooltip").withStyle(ChatFormatting.GRAY))
        builder.accept(Component.translatable("$descriptionId.tooltip.conduits").withStyle(ChatFormatting.GRAY))
    }
}

/** Either gate's menu: its battery (its networks are in the power tab, its colour in the colour tab). */
class PowerGateMenu(containerId: Int, inventory: Inventory, be: PowerGateBlockEntity?) :
    FemtoMenu<PowerGateBlockEntity>(PowerContent.POWER_GATE_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { be?.battery }

    init {
        addPlayerInventorySlots(inventory)
    }
}
