package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.ResearchBlockItem
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.PackedMultiblockItem
import com.itszuvalex.itszulib.core.ContentBlockItem
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.neoforged.neoforge.registries.DeferredBlock
import net.neoforged.neoforge.registries.DeferredItem
import java.util.function.UnaryOperator

/**
 * Power area registrations: blocks, items, block entities and menus.
 */
object PowerContent {
    private val R = FemtoRegistries

    private fun machine(p: BlockBehaviour.Properties) = p.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops()

    private fun <B : net.minecraft.world.level.block.Block> blockWithItem(name: String, factory: (BlockBehaviour.Properties) -> B, props: (BlockBehaviour.Properties) -> BlockBehaviour.Properties): DeferredBlock<B> {
        val block = R.BLOCKS.registerBlock(name, factory, UnaryOperator { props(it) })
        R.ITEMS.registerSimpleBlockItem(name, block)
        return block
    }

    @JvmField
    val POWER_CRYSTAL = R.ITEMS.registerItem("power_crystal", ::PowerCrystalItem, UnaryOperator { it.stacksTo(1) })

    @JvmField
    val CRYSTAL_MOUNT = blockWithItem("crystal_mount", ::CrystalMountBlock) { machine(it).noOcclusion() }

    @JvmField
    val CRYSTAL_CHARGING_ARRAY = blockWithItem("crystal_charging_array", ::CrystalChargingArrayBlock) { machine(it).noOcclusion() }

    @JvmField
    val CRYSTAL_STORAGE_ARRAY = blockWithItem("crystal_storage_array", ::CrystalStorageArrayBlock) { machine(it).noOcclusion() }

    @JvmField
    val CRYSTAL_HEAT_EXCHANGER = blockWithItem("crystal_heat_exchanger", ::CrystalHeatExchangerBlock) { machine(it).noOcclusion() }

    @JvmField
    val POWER_CONDUIT = blockWithItem("power_conduit_crystal", ::PowerConduitBlock) { machine(it).noOcclusion() }

    @JvmField
    val GLOW_STICK = blockWithItem("glow_stick", ::GlowStickBlock) { it.strength(0f).noCollision().noOcclusion().lightLevel { 15 }.sound(SoundType.GLASS) }

    @JvmField
    val CRYO_BASE = blockWithItem("cryo_endothermal_charging_base", ::CryoChargingBaseBlock) { machine(it) }

    @JvmField
    val CRYO_COIL = blockWithItem("cryo_endothermal_charging_coil", ::CryoChargingCoilBlock) { machine(it).noOcclusion() }

    @JvmField
    val CRYO_BASE_BE = R.blockEntity("cryo_endothermal_charging_base", ::CryoChargingBaseBlockEntity, CRYO_BASE::get)

    @JvmField
    val CRYO_COIL_BE = R.blockEntity("cryo_endothermal_charging_coil", ::CryoChargingCoilBlockEntity, CRYO_COIL::get)

    @JvmField
    val CRYO_BASE_MENU = R.blockMenu<CryoChargingBaseBlockEntity, CryoChargingBaseMenu>("cryo_endothermal_charging_base", ::CryoChargingBaseMenu)

    @JvmField
    val ATMOSPHERIC_BASE = blockWithItem("atmospheric_charging_base", ::AtmosphericChargingBaseBlock) { machine(it).noOcclusion() }

    @JvmField
    val ATMOSPHERIC_COIL = blockWithItem("atmospheric_charging_coil", ::AtmosphericChargingCoilBlock) { it.strength(1f).sound(SoundType.METAL).noOcclusion() }

    @JvmField
    val ATMOSPHERIC_CAPACITOR = blockWithItem("atmospheric_charging_capacitor", ::AtmosphericChargingCapacitorBlock) { it.strength(1f).sound(SoundType.METAL).noOcclusion() }

    @JvmField
    val ATMOSPHERIC_HORN = R.BLOCKS.registerBlock("atmospheric_arcing_horn", ::AtmosphericArcingHornBlock, UnaryOperator { it.strength(1f).sound(SoundType.METAL).noOcclusion() })
        .also { b -> R.ITEMS.registerItem("atmospheric_arcing_horn", { ArcingHornItem(b.get(), it.useBlockDescriptionPrefix()) }) }

    @JvmField
    val ATMOSPHERIC_BASE_BE = R.blockEntity("atmospheric_charging_base", ::AtmosphericChargingBaseBlockEntity, ATMOSPHERIC_BASE::get)

    @JvmField
    val ATMOSPHERIC_BASE_MENU = R.blockMenu<AtmosphericChargingBaseBlockEntity, AtmosphericChargingBaseMenu>("atmospheric_charging_base", ::AtmosphericChargingBaseMenu)

    @JvmField
    val CRYSTAL_MOUNT_BE = R.blockEntity("crystal_mount", ::CrystalMountBlockEntity, CRYSTAL_MOUNT::get)

    @JvmField
    val CRYSTAL_CHARGING_ARRAY_BE = R.blockEntity("crystal_charging_array", ::CrystalChargingArrayBlockEntity, CRYSTAL_CHARGING_ARRAY::get)

    @JvmField
    val CRYSTAL_STORAGE_ARRAY_BE = R.blockEntity("crystal_storage_array", ::CrystalStorageArrayBlockEntity, CRYSTAL_STORAGE_ARRAY::get)

    @JvmField
    val CRYSTAL_HEAT_EXCHANGER_BE = R.blockEntity("crystal_heat_exchanger", ::CrystalHeatExchangerBlockEntity, CRYSTAL_HEAT_EXCHANGER::get)

    @JvmField
    val POWER_CONDUIT_BE = R.blockEntity("power_conduit_crystal", ::PowerConduitBlockEntity, POWER_CONDUIT::get)

    @JvmField
    val GLOW_STICK_BE = R.blockEntity("glow_stick", ::GlowStickBlockEntity, GLOW_STICK::get)

    @JvmField
    val CRYSTAL_MOUNT_MENU = R.blockMenu<CrystalMountBlockEntity, CrystalMountMenu>("crystal_mount", ::CrystalMountMenu)

    @JvmField
    val CRYSTAL_MACHINE_MENU = R.blockMenu<CrystalMachineBlockEntity, CrystalMachineMenu>("crystal_machine", ::CrystalMachineMenu)

    // Wired power storage (DECISIONS D33): the Micro Cube keeps its power on its item, and the Nano Cube is built from
    // frames or placed by its packed item.
    @JvmField
    val MICRO_CUBE = R.BLOCKS.registerBlock("micro_cube", ::MicroCubeBlock, UnaryOperator { machine(it).noOcclusion() })
        .also { b -> R.ITEMS.registerItem("micro_cube", { ContentBlockItem(b.get(), it.useBlockDescriptionPrefix()) }) }

    @JvmField
    val NANO_CUBE = R.BLOCKS.registerBlock("nano_cube", ::NanoCubeBlock, UnaryOperator { machine(it).noOcclusion() })

    @JvmField
    val NANO_CUBE_ITEM: DeferredItem<PackedMultiblockItem> = R.ITEMS.registerItem("nano_cube", { PackedMultiblockItem({ FrameMultiblocks.NANO_CUBE }, it) }, UnaryOperator { it.stacksTo(16) })

    @JvmField
    val MICRO_CUBE_BE = R.blockEntity("micro_cube", ::MicroCubeBlockEntity, MICRO_CUBE::get)

    @JvmField
    val NANO_CUBE_BE = R.blockEntity("nano_cube", ::NanoCubeBlockEntity, NANO_CUBE::get)

    @JvmField
    val POWER_CUBE_MENU = R.blockMenu<FemtoBlockEntity, PowerCubeMenu>("power_cube", ::PowerCubeMenu)

    // The one-way gates between wired and wireless power (DECISIONS D33).
    private fun <B : net.minecraft.world.level.block.Block> gate(name: String, factory: (BlockBehaviour.Properties) -> B): DeferredBlock<B> =
        R.BLOCKS.registerBlock(name, factory, UnaryOperator { machine(it).noOcclusion() })
            .also { b -> R.ITEMS.registerItem(name, { PowerGateItem(b.get(), it.useBlockDescriptionPrefix()) }) }

    @JvmField
    val POWER_PEDESTAL = gate("power_pedestal", ::PowerPedestalBlock)

    @JvmField
    val POWER_SINK = gate("power_sink", ::PowerSinkBlock)

    @JvmField
    val POWER_PEDESTAL_BE = R.blockEntity("power_pedestal", ::PowerPedestalBlockEntity, POWER_PEDESTAL::get)

    @JvmField
    val POWER_SINK_BE = R.blockEntity("power_sink", ::PowerSinkBlockEntity, POWER_SINK::get)

    @JvmField
    val POWER_GATE_MENU = R.blockMenu<PowerGateBlockEntity, PowerGateMenu>("power_gate", ::PowerGateMenu)

    // The block that evens out wired and wireless power (DECISIONS D33).
    @JvmField
    val ORBITAL_EQUALIZER = gate("orbital_equalizer", ::OrbitalEqualizerBlock)

    @JvmField
    val ORBITAL_EQUALIZER_BE = R.blockEntity("orbital_equalizer", ::OrbitalEqualizerBlockEntity, ORBITAL_EQUALIZER::get)

    @JvmField
    val ORBITAL_EQUALIZER_MENU = R.blockMenu<OrbitalEqualizerBlockEntity, OrbitalEqualizerMenu>("orbital_equalizer", ::OrbitalEqualizerMenu)

    // The alpha's generators (DECISIONS D43).
    @JvmField
    val STEAM_GENERATOR = blockWithItem("steam_generator", ::SteamGeneratorBlock) { p ->
        machine(p).noOcclusion().lightLevel { if (it.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) 10 else 0 }
    }

    @JvmField
    val MHD_GENERATOR = R.BLOCKS.registerBlock("mhd_generator", ::MhdGeneratorBlock, UnaryOperator { machine(it).noOcclusion() })

    @JvmField
    val MHD_GENERATOR_ITEM: DeferredItem<PackedMultiblockItem> = R.ITEMS.registerItem("mhd_generator", { PackedMultiblockItem({ FrameMultiblocks.MHD_GENERATOR }, it) }, UnaryOperator { it.stacksTo(16) })

    @JvmField
    val INDUCTION_GENERATOR = R.BLOCKS.registerBlock("magnetic_induction_generator", ::InductionGeneratorBlock, UnaryOperator { machine(it).noOcclusion() })
        .also { b -> R.ITEMS.registerItem("magnetic_induction_generator", { ResearchBlockItem(b.get(), it.useBlockDescriptionPrefix(), InductionGeneratorBlockEntity.TECHNOLOGY) }) }

    @JvmField
    val STEAM_GENERATOR_BE = R.blockEntity("steam_generator", ::SteamGeneratorBlockEntity, STEAM_GENERATOR::get)

    @JvmField
    val MHD_GENERATOR_BE = R.blockEntity("mhd_generator", ::MhdGeneratorBlockEntity, MHD_GENERATOR::get)

    @JvmField
    val INDUCTION_GENERATOR_BE = R.blockEntity("magnetic_induction_generator", ::InductionGeneratorBlockEntity, INDUCTION_GENERATOR::get)

    @JvmField
    val STEAM_GENERATOR_MENU = R.blockMenu<SteamGeneratorBlockEntity, SteamGeneratorMenu>("steam_generator", ::SteamGeneratorMenu)

    @JvmField
    val MHD_GENERATOR_MENU = R.blockMenu<MhdGeneratorBlockEntity, MhdGeneratorMenu>("mhd_generator", ::MhdGeneratorMenu)

    @JvmField
    val INDUCTION_GENERATOR_MENU = R.blockMenu<InductionGeneratorBlockEntity, InductionGeneratorMenu>("magnetic_induction_generator", ::InductionGeneratorMenu)

    fun init(modBus: net.neoforged.bus.api.IEventBus) {
        Magnets.register(modBus)
        PowerModules.init()
        PowerCrystals.COMPONENT
    }
}
