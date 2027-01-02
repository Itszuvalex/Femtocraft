package com.itszuvalex.femtocraft.industry

import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.chat.Component
import net.minecraft.network.RegistryFriendlyByteBuf
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.hive.HiveMachine
import com.itszuvalex.femtocraft.hive.MachineHives
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.menu.MenuSyncs
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/** For [ProcessingMachineBlockEntity.waitingFor]. */
@JvmField
val WAITING: StreamCodec<RegistryFriendlyByteBuf, List<Component>> = ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list())

/**
 * Single-block machines: input and output slots, progress and battery. Port of v3's `ContainerNanoFurnace` and
 * `ContainerDemolisher`.
 */
class MachineMenu(containerId: Int, inventory: Inventory, be: ProcessingMachineBlockEntity?) :
    FemtoMenu<ProcessingMachineBlockEntity>(IndustryContent.MACHINE_MENU.get(), containerId, inventory, be) {
    @JvmField
    var battery = com.itszuvalex.itszulib.menu.EnergyView()

    var progress = 0.0

    /** What the next job waits for, and how to give it that ([ProcessingMachineBlockEntity.waitingFor]). */
    var waiting: List<Component> = listOf()

    /** The water in a crystallizer; null for other machines. */
    var water: Int? = if (be is CrystallizerBlockEntity) 0 else null

    override val hives: MachineHives? = (be as? HiveMachine)?.let { MachineHives(this, it) }

    init {
        val storage = be?.inventory ?: IItemStorage.Empty
        if (be is ItemProcessingMachineBlockEntity) {
            addStorageSlots(storage, 56, 35, count = 1)
            addStorageSlots(storage, 116, 35, first = 1, count = 1, output = true)
        }
        if (be is CrystallizerBlockEntity) addStorageSlots(storage, 82, 16, first = CrystallizerBlockEntity.CORE, count = 1, hint = ItemStack(ArtsContent.MACHINE_CORE.get()))
        addPlayerInventorySlots(inventory)
        if (be != null) {
            battery = syncEnergy { be.battery }
            addSync(MenuSyncs.double(be::progressFraction) { progress = it })
            addSync(MenuSync(be::waitingFor, { waiting = it }, WAITING))
            if (be is CrystallizerBlockEntity) addSync(MenuSyncs.int({ be.tank.get(0).amount() }, { water = it }))
        }
    }
}

/**
 * Germination chamber: input and three output slots, tank, battery and progress. Port of v3's
 * `ContainerGerminationChamber`.
 */
class GerminationChamberMenu(containerId: Int, inventory: Inventory, be: GerminationChamberBlockEntity?) :
    FemtoMenu<GerminationChamberBlockEntity>(IndustryContent.GERMINATION_CHAMBER_MENU.get(), containerId, inventory, be) {
    @JvmField
    var battery = com.itszuvalex.itszulib.menu.EnergyView()

    var progress = 0.0
    var water = 0

    override val hives: MachineHives? = be?.let { MachineHives(this, it) }

    init {
        val storage = be?.storage ?: IItemStorage.Empty
        addStorageSlots(storage, 44, 35, count = if (be == null) 0 else 1)
        addStorageSlots(storage, 98, 35, first = 1, count = if (be == null) 0 else 3, output = true)
        addPlayerInventorySlots(inventory)
        if (be != null) {
            battery = syncEnergy { be.battery }
            addSync(MenuSyncs.double({ be.state()?.task?.fraction(0.0) ?: 0.0 }, { progress = it }))
            addSync(MenuSyncs.int({ be.tank.get(0).amount() }, { water = it }))
        }
    }
}

/**
 * Crystal focusing chamber: four small crystal slots and the large crystal slot.
 */
class FocusingChamberMenu(containerId: Int, inventory: Inventory, be: CrystalFocusingChamberBlockEntity?) :
    FemtoMenu<CrystalFocusingChamberBlockEntity>(IndustryContent.FOCUSING_CHAMBER_MENU.get(), containerId, inventory, be) {
    init {
        addStorageSlots(be?.small ?: IItemStorage.Empty, 44, 26, columns = 2, count = if (be == null) 0 else 4)
        addStorageSlots(be?.large ?: IItemStorage.Empty, 116, 35, count = if (be == null) 0 else 1)
        addPlayerInventorySlots(inventory)
    }
}
