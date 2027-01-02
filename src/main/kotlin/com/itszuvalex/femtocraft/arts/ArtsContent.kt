package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.itszulib.core.ContentBlockItem
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ToolMaterial
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.material.PushReaction
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import net.neoforged.neoforge.transfer.fluid.ItemAccessFluidHandler
import java.util.function.UnaryOperator

/** The nanite arts' registrations (DECISIONS D30): their data, the plate, vessels, stands and the integration table, and what they make. */
object ArtsContent {
    private val R = FemtoRegistries

    @JvmField val PLATE = R.BLOCKS.registerBlock("dismantling_plate", ::DismantlingPlateBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion().lightLevel { 6 } })
    @JvmField val VESSEL = R.BLOCKS.registerBlock("microstructure_vessel", ::VesselBlock, UnaryOperator { it.strength(.3f).sound(SoundType.GLASS).noOcclusion() })
    @JvmField val CARTRIDGE = R.BLOCKS.registerBlock("microstructure_cartridge", ::CartridgeBlock, UnaryOperator { it.strength(.3f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val DRAWERS = R.BLOCKS.registerBlock("microstructure_drawers", ::DrawersBlock, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val DRAWER_PORT = R.BLOCKS.registerBlock("drawer_port", ::DrawerPortBlock, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val NANITE_PORT = R.BLOCKS.registerBlock("nanite_port", ::NanitePortBlock, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val STAND = R.BLOCKS.registerBlock("catalyst_stand", ::CatalystStandBlock, UnaryOperator { it.strength(1f).sound(SoundType.STONE).noOcclusion() })
    @JvmField val TABLE = R.BLOCKS.registerBlock("integration_table", ::IntegrationTableBlock, UnaryOperator { it.strength(2.5f).sound(SoundType.WOOD).noOcclusion() })
    @JvmField val BENCH = R.BLOCKS.registerBlock("integration_bench", ::IntegrationBenchBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion() })
    @JvmField val PIT = R.BLOCKS.registerBlock("lattice_pit", ::LatticePitBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion() })
    /** What stands over a lattice pit ([Gantry]), what fills its pieces from there ([PitHead]), what makes one of those faster, and what lets the pit hold more pressure. */
    @JvmField val GANTRY = R.BLOCKS.registerBlock("lattice_gantry", ::GantryBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.BLOCK) })
    @JvmField val CLAMP = R.BLOCKS.registerBlock("pressure_clamp", ::PressureClampBlock, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val PIT_HEAD = R.BLOCKS.registerBlock("lattice_head", { GantryAddonBlock(it) { level, pos -> Gantry.isMount(level, pos.above()) } }, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion().lightLevel { 7 } })
    @JvmField val PIT_PUMP = R.BLOCKS.registerBlock("lattice_pump", { GantryAddonBlock(it) { level, pos -> Gantry.isMount(level, pos.below()) || level.getBlockState(pos.below()).block is GantryAddonBlock } }, UnaryOperator { it.strength(1.5f).sound(SoundType.METAL).noOcclusion() })
    @JvmField val WARY_LANTERN = R.BLOCKS.registerBlock("wary_lantern", ::WaryLanternBlock, UnaryOperator { p ->
        p.strength(3.5f).sound(SoundType.LANTERN).forceSolidOn().noOcclusion().pushReaction(PushReaction.DESTROY)
            .lightLevel { if (it.getValue(WaryLanternBlock.ALARMED)) 10 else 15 }
    })

    @JvmField val PLATE_ITEM = R.ITEMS.registerSimpleBlockItem("dismantling_plate", PLATE)
    @JvmField val VESSEL_ITEM = R.ITEMS.registerItem("microstructure_vessel", { ContentBlockItem(VESSEL.get(), it.useBlockDescriptionPrefix()) })
    @JvmField val CARTRIDGE_ITEM = R.ITEMS.registerItem("microstructure_cartridge", { CartridgeItem(CARTRIDGE.get(), it.useBlockDescriptionPrefix()) }, UnaryOperator { it.stacksTo(16) })
    @JvmField val DRAWERS_ITEM = R.ITEMS.registerItem("microstructure_drawers", { ContentBlockItem(DRAWERS.get(), it.useBlockDescriptionPrefix()) })
    @JvmField val DRAWER_PORT_ITEM = R.ITEMS.registerSimpleBlockItem("drawer_port", DRAWER_PORT)
    @JvmField val NANITE_PORT_ITEM = R.ITEMS.registerSimpleBlockItem("nanite_port", NANITE_PORT)
    @JvmField val STAND_ITEM = R.ITEMS.registerSimpleBlockItem("catalyst_stand", STAND)
    @JvmField val TABLE_ITEM = R.ITEMS.registerSimpleBlockItem("integration_table", TABLE)
    @JvmField val GANTRY_ITEM = R.ITEMS.registerItem("lattice_gantry", { GantryItem(GANTRY.get(), it.useBlockDescriptionPrefix()) })
    @JvmField val CLAMP_ITEM = R.ITEMS.registerSimpleBlockItem("pressure_clamp", CLAMP)
    @JvmField val PIT_HEAD_ITEM = R.ITEMS.registerSimpleBlockItem("lattice_head", PIT_HEAD)
    @JvmField val PIT_PUMP_ITEM = R.ITEMS.registerSimpleBlockItem("lattice_pump", PIT_PUMP)
    @JvmField val WARY_LANTERN_ITEM = R.ITEMS.registerSimpleBlockItem("wary_lantern", WARY_LANTERN)
    @JvmField val CAPILLARY_BUCKET = R.ITEMS.registerItem("capillary_bucket", ::CapillaryBucketItem, UnaryOperator { it.stacksTo(1) })

    // AI-DESIGN: arts-grid
    /** What a lattice pit makes of an iron pickaxe: as good as that, and better by each node that was awake ([Grids.CUTTING_EDGE]). */
    @JvmField val CUTTING_EDGE = R.ITEMS.registerItem("cutting_edge", ::Item, UnaryOperator { it.pickaxe(ToolMaterial.IRON, 1f, -2.8f) })

    // AI-DESIGN: machine-cores
    /** What a pit makes a [MACHINE_CORE] of ([MachineCores]). */
    @JvmField val CORE_HOUSING = R.ITEMS.registerSimpleItem("core_housing")
    @JvmField val MACHINE_CORE = R.ITEMS.registerItem("machine_core", ::Item, UnaryOperator { it.stacksTo(1) })

    // AI-DESIGN: mining-rig
    /** What a pit makes a [MINING_HEAD] of ([com.itszuvalex.femtocraft.industry.MiningHeads]). */
    @JvmField val MINING_HEAD_BLANK = R.ITEMS.registerItem("mining_head_blank", ::Item, UnaryOperator { it.stacksTo(16) })
    @JvmField val MINING_HEAD = R.ITEMS.registerItem("mining_head", ::Item, UnaryOperator { it.stacksTo(1) })

    /** The pieces a lattice pit is filled with. */
    @JvmField val PIECES = PieceKind.entries.associateWith { kind -> R.ITEMS.registerItem(kind.itemName) { PieceItem(kind, it) } }

    @JvmField val PLATE_BE = R.blockEntity("dismantling_plate", ::DismantlingPlateBlockEntity, PLATE::get)
    @JvmField val VESSEL_BE = R.blockEntity("microstructure_vessel", ::VesselBlockEntity, VESSEL::get)
    @JvmField val CARTRIDGE_BE = R.blockEntity("microstructure_cartridge", ::CartridgeBlockEntity, CARTRIDGE::get)
    @JvmField val DRAWERS_BE = R.blockEntity("microstructure_drawers", ::DrawersBlockEntity, DRAWERS::get)
    @JvmField val STAND_BE = R.blockEntity("catalyst_stand", ::CatalystStandBlockEntity, STAND::get)
    @JvmField val TABLE_BE = R.blockEntity("integration_table", ::IntegrationTableBlockEntity, TABLE::get)
    @JvmField val TABLE_MENU = R.blockMenu<IntegrationTableBlockEntity, IntegrationTableMenu>("integration_table", ::IntegrationTableMenu)

    @JvmField val BENCH_BE = R.blockEntity("integration_bench", ::IntegrationBenchBlockEntity, BENCH::get)
    @JvmField val LATTICE_MENU = R.blockMenu<IntegrationBenchBlockEntity, LatticeMenu>("integration_bench", ::LatticeMenu)

    @JvmField val CLAMP_BE = R.blockEntity("pressure_clamp", ::PressureClampBlockEntity, CLAMP::get)
    @JvmField val PIT_BE = R.blockEntity("lattice_pit", ::LatticePitBlockEntity, PIT::get)

    /** Blocks that steady an integration table nearby ([Stability]). */
    @JvmField val STEADIES: TagKey<Block> = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Femtocraft.ID, "steadies_integration"))

    fun init(modBus: IEventBus) {
        // What worlds from before D38 call the plate.
        val basin = Identifier.fromNamespaceAndPath(Femtocraft.ID, "nanite_basin")
        for (registry in listOf(R.BLOCKS, R.ITEMS, R.BLOCK_ENTITY_TYPES)) registry.addAlias(basin, PLATE.id)
        Microstructures.init()
        Microstructures.REGISTRY.register(modBus, "Microstructures")
        Dissolutions.REGISTRY.register(modBus, "Dissolutions")
        Conversions.REGISTRY.register(modBus, "Conversions")
        Integrations.REGISTRY.register(modBus, "Integrations")
        CapillaryBucketItem.FLUID
        Weaves.init()
        Lattices.init()
        MachineCores.init()
        com.itszuvalex.femtocraft.industry.MiningHeads.init()
        BenchHands.init()
        PitHands.init()
        Conversions.init()
        modBus.addListener { event: RegisterCapabilitiesEvent ->
            event.registerItem(Capabilities.Fluid.ITEM, { _, access -> ItemAccessFluidHandler(access, CapillaryBucketItem.FLUID.get(), CapillaryBucketItem.CAPACITY) }, CAPILLARY_BUCKET.get())
        }
    }
}
