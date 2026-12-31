package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FragHomeColor
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.PackedMultiblocks
import com.itszuvalex.femtocraft.industry.PackedState
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.storage.DynamicIBattery
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import com.itszuvalex.itszulib.core.frag.FragMenu
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput

/**
 * What the wired power storage blocks share (DECISIONS D33): a battery that a wired network fills with its surplus and
 * draws on when it runs short, through any face. The 1.7.10 alpha's cubes, without its input and output sides.
 */
interface PowerCube {
    val battery: IBattery

    /** The most power it takes or gives a tick. */
    val transferRate: Double
}

/** One block of wired power storage. Keeps its power on its item when broken; its lights are the player's to colour. */
class MicroCubeBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PowerContent.MICRO_CUBE_BE.get(), pos, state), PowerCube {
    override val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }
    override val transferRate: Double get() = TRANSFER_RATE

    init {
        fragList.addFragment(FragPowerStorage({ battery }, breakBehavior = BreakBehavior.KEEP))
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.STORAGE) { TRANSFER_RATE })
        fragList.addFragment(FragColorEffect(initial = ColorEffect(first = COLOR)))
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.micro_cube"), { id, inv, _ -> PowerCubeMenu(id, inv, this) }))
    }

    companion object {
        // AI-DESIGN: power-cubes
        const val CAPACITY = 50_000.0

        // AI-DESIGN: power-cubes
        const val TRANSFER_RATE = 200.0

        /** The alpha texture's blue at its brightest (the lights' textures are relative to it). */
        const val COLOR = 0xFF0A00CD.toInt()
    }
}

class MicroCubeBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<MicroCubeBlockEntity>(p, { PowerContent.MICRO_CUBE_BE.get() })

/** The Nano Cube's shared battery, on its home block. */
class NanoCubeState(onChanged: Runnable) : PackedState {
    @JvmField
    val battery = PowerBattery(CAPACITY, onChanged)

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) = PackedMultiblocks.drop(level, anchor, FrameMultiblocks.NANO_CUBE, this)

    override fun isPackedEmpty(): Boolean = battery.storage() <= 0.0

    override fun describe(): List<Component> = listOf(FragPowerStorage.describePower(battery))

    override fun serialize(output: ValueOutput) = battery.serialize(output.child("Battery"))

    override fun deserialize(input: ValueInput) {
        input.child("Battery").ifPresent(battery::deserialize)
    }

    companion object {
        // AI-DESIGN: power-cubes
        const val CAPACITY = 5_000_000.0

        // AI-DESIGN: power-cubes
        const val TRANSFER_RATE = 5_000.0
    }
}

/**
 * A block of the Nano Cube (3x3x3, built from frames): every outer face reaches the one battery, which a wired network
 * counts once however many of its blocks touch conduits. The whole cube has one colour, kept on the home block.
 */
class NanoCubeBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<NanoCubeState>(PowerContent.NANO_CUBE_BE.get(), pos, state, { FrameMultiblocks.NANO_CUBE }), PowerCube {
    /** The cube's battery, through this block (empty while the structure is not loaded). */
    override val battery: IBattery = DynamicIBattery { state()?.battery ?: IBattery.Empty }
    override val transferRate: Double get() = NanoCubeState.TRANSFER_RATE

    private val color = FragColorEffect(initial = ColorEffect(first = COLOR))

    init {
        addFrameMachineFragments("block.femtocraft.nano_cube") { id, inv -> PowerCubeMenu(id, inv, this) }
        fragList.addFragment(FragPowerStorage({ battery }, persist = false))
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.STORAGE) { NanoCubeState.TRANSFER_RATE })
        fragList.addInternalFragment(color)
        fragList.addFragment(FragHomeColor(color) { homeEntity<NanoCubeBlockEntity>()?.color })
    }

    companion object {
        /** The alpha textures' green at its brightest (the lights' textures are relative to it). */
        const val COLOR = 0xFF22C326.toInt()
    }
}

/** Its faces join into one picture a side, so each block's state says which of the 27 it is ([FrameMultiblock.CELL]). */
class NanoCubeBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<NanoCubeBlockEntity>(p, { PowerContent.NANO_CUBE_BE.get() }) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FrameMultiblock.CELL, 0))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(FrameMultiblock.CELL)
    }
}

/** Either cube's menu: its battery (its network is in the power tab, its colour in the colour tab). */
class PowerCubeMenu(containerId: Int, inventory: Inventory, be: FemtoBlockEntity?) :
    FemtoMenu<FemtoBlockEntity>(PowerContent.POWER_CUBE_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { (be as? PowerCube)?.battery }

    /** The same on both sides, so it needs no sync. */
    @JvmField
    val transferRate: Double = (be as? PowerCube)?.transferRate ?: 0.0

    init {
        addPlayerInventorySlots(inventory)
    }
}
