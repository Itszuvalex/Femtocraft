package com.itszuvalex.femtocraft.logistics

import com.itszuvalex.femtocraft.industry.PackedMultiblocks
import net.neoforged.neoforge.registries.DeferredItem
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.PackedMultiblockItem
import com.itszuvalex.itszulib.core.ContentBlockItem
import com.itszuvalex.femtocraft.FemtoRegistries
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension
import java.util.function.UnaryOperator

/**
 * Logistics area registrations.
 */
object LogisticsContent {
    private val R = FemtoRegistries

    private fun machine(p: BlockBehaviour.Properties) = p.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops()

    private fun <B : net.minecraft.world.level.block.Block> block(name: String, factory: (BlockBehaviour.Properties) -> B, props: (BlockBehaviour.Properties) -> BlockBehaviour.Properties = ::machine) =
        R.BLOCKS.registerBlock(name, factory, UnaryOperator { props(it) }).also { R.ITEMS.registerSimpleBlockItem(name, it) }

    /** A block whose item shows what the block keeps when broken (ItszuLib's [ContentBlockItem]). */
    private fun <B : net.minecraft.world.level.block.Block> keepingBlock(name: String, factory: (BlockBehaviour.Properties) -> B, props: (BlockBehaviour.Properties) -> BlockBehaviour.Properties = ::machine) =
        R.BLOCKS.registerBlock(name, factory, UnaryOperator { props(it) }).also { b ->
            R.ITEMS.registerItem(name, { ContentBlockItem(b.get(), it.useBlockDescriptionPrefix()) })
        }

    @JvmField val ITEM_REPOSITORY = keepingBlock("item_repository", ::ItemRepositoryBlock)
    @JvmField val FLUID_REPOSITORY = keepingBlock("fluid_repository", ::FluidRepositoryBlock) { machine(it).noOcclusion() }
    @JvmField val NANITE_REPOSITORY = keepingBlock("nanite_repository", ::NaniteRepositoryBlock)
    @JvmField val CONDUIT = block("conduit", ::ConduitBlock) { machine(it).noOcclusion() }

    // Frame-built storage multiblocks (placed by frame building or by their packed items)
    private fun <B : net.minecraft.world.level.block.Block> frameBlock(name: String, factory: (BlockBehaviour.Properties) -> B, props: (BlockBehaviour.Properties) -> BlockBehaviour.Properties = ::machine) =
        R.BLOCKS.registerBlock(name, factory, UnaryOperator { props(it) })
    @JvmField val ITEM_VAULT = frameBlock("item_vault", ::ItemVaultBlock)
    @JvmField val FLUID_RESERVOIR = frameBlock("fluid_reservoir", ::FluidReservoirBlock)
    @JvmField val NANITE_VAULT = frameBlock("nanite_vault", ::NaniteVaultBlock)

    // The machines as items: dropped when a storage multiblock is broken or wrenched, carrying its contents, and placed
    // to build the whole machine again (PackedMultiblockItem).
    private fun packed(name: String, multiblock: () -> com.itszuvalex.femtocraft.industry.FrameMultiblock): DeferredItem<PackedMultiblockItem> =
        R.ITEMS.registerItem(name, { PackedMultiblockItem(multiblock, it) }, UnaryOperator { it.stacksTo(16) })
    @JvmField val ITEM_VAULT_ITEM: DeferredItem<PackedMultiblockItem> = packed("item_vault") { FrameMultiblocks.ITEM_VAULT }
    @JvmField val FLUID_RESERVOIR_ITEM: DeferredItem<PackedMultiblockItem> = packed("fluid_reservoir") { FrameMultiblocks.FLUID_RESERVOIR }
    @JvmField val NANITE_VAULT_ITEM: DeferredItem<PackedMultiblockItem> = packed("nanite_vault") { FrameMultiblocks.NANITE_VAULT }

    private fun chip(name: String, kind: ChipKind<*>) = R.ITEMS.registerItem(name, { ChipItem(kind, it) })

    @JvmField val ITEM_CHIP = chip("logistics_item_chip_basic", ItemChipKind)
    @JvmField val FLUID_CHIP = chip("logistics_fluid_chip_basic", FluidChipKind)
    @JvmField val NANITE_CHIP = chip("logistics_nanite_chip_basic", NaniteChipKind)
    @JvmField val MICROSTRUCTURE_CHIP = chip("logistics_microstructure_chip_basic", MicrostructureChipKind)
    @JvmField val NANO_PACK = R.ITEMS.registerItem("nano_pack", ::NanoPackItem, UnaryOperator { it.stacksTo(1) })

    @JvmField val ITEM_REPOSITORY_BE = R.blockEntity("item_repository", ::ItemRepositoryBlockEntity, ITEM_REPOSITORY::get)
    @JvmField val FLUID_REPOSITORY_BE = R.blockEntity("fluid_repository", ::FluidRepositoryBlockEntity, FLUID_REPOSITORY::get)
    @JvmField val NANITE_REPOSITORY_BE = R.blockEntity("nanite_repository", ::NaniteRepositoryBlockEntity, NANITE_REPOSITORY::get)
    @JvmField val CONDUIT_BE = R.blockEntity("conduit", ::ConduitBlockEntity, CONDUIT::get)
    @JvmField val ITEM_VAULT_BE = R.blockEntity("item_vault", ::ItemVaultBlockEntity, ITEM_VAULT::get)
    @JvmField val FLUID_RESERVOIR_BE = R.blockEntity("fluid_reservoir", ::FluidReservoirBlockEntity, FLUID_RESERVOIR::get)
    @JvmField val NANITE_VAULT_BE = R.blockEntity("nanite_vault", ::NaniteVaultBlockEntity, NANITE_VAULT::get)

    @JvmField val ITEM_REPOSITORY_MENU = R.blockMenu<ItemRepositoryBlockEntity, ItemRepositoryMenu>("item_repository", ::ItemRepositoryMenu)
    @JvmField val FLUID_REPOSITORY_MENU = R.blockMenu<FluidRepositoryBlockEntity, FluidRepositoryMenu>("fluid_repository", ::FluidRepositoryMenu)
    @JvmField val NANITE_REPOSITORY_MENU = R.blockMenu<NaniteRepositoryBlockEntity, NaniteRepositoryMenu>("nanite_repository", ::NaniteRepositoryMenu)
    @JvmField val CONDUIT_MENU = R.blockMenu<ConduitBlockEntity, ConduitMenu>("conduit", ::ConduitMenu)
    @JvmField val ITEM_VAULT_MENU = R.blockMenu<ItemVaultBlockEntity, ItemVaultMenu>("item_vault", ::ItemVaultMenu)
    @JvmField val FLUID_RESERVOIR_MENU = R.blockMenu<FluidReservoirBlockEntity, FluidReservoirMenu>("fluid_reservoir", ::FluidReservoirMenu)
    @JvmField val NANITE_VAULT_MENU = R.blockMenu<NaniteVaultBlockEntity, NaniteVaultMenu>("nanite_vault", ::NaniteVaultMenu)
    @JvmField val CHIP_MENU = R.MENUS.register("chip") { ->
        IMenuTypeExtension.create { id, inv, buf -> ChipMenu(id, inv, com.itszuvalex.itszulib.menu.BlockMenus.blockEntity<ConduitBlockEntity>(inv, buf), buf.readVarInt()) }
    }
    @JvmField val NANO_PACK_MENU = R.MENUS.register("nano_pack") { ->
        IMenuTypeExtension.create { id, inv, buf -> NanoPackMenu(id, inv, buf.readEnum(net.minecraft.world.InteractionHand::class.java)) }
    }

    fun init() {
        PackedMultiblocks.init() // registers its data component
        Chips.KINDS
        LogisticsConduit.MODULE
        LogisticsModules.init()
    }

}
