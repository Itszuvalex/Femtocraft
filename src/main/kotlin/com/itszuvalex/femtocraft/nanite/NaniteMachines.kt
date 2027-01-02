package com.itszuvalex.femtocraft.nanite

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.NearbyStores
import com.itszuvalex.femtocraft.core.crystalColorEffect
import com.itszuvalex.femtocraft.core.FemtoHorizontalEntityBlock
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.ItemProcessingMachineBlockEntity
import com.itszuvalex.femtocraft.industry.ProcessingMachineBlockEntity
import com.itszuvalex.femtocraft.power.FragPowerStorage
import com.itszuvalex.femtocraft.power.FragWirelessPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.addWirelessLeaf
import com.itszuvalex.femtocraft.power.parentColor
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.itszulib.core.SidedItemStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragItemAutoIO
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput

/**
 * Nanite infusion recipes. Port of v3's `NaniteInfusionRecipeRegistry`: one dumb nanite makes the replacement dusts.
 * Devoid ingots take trained nanites, which hives breed, and microstructures, which plates make (DECISIONS D37).
 */
object NaniteInfusionRecipes {
    /** @param microstructures Taken from vessels and drawer ports nearby. */
    data class Recipe(val input: () -> Item, val nanites: NaniteStack, val output: () -> Item, val microstructures: Map<Identifier, Int> = emptyMap())

    private fun kind(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    // AI-DESIGN: infusion
    private val recipes = listOf(
        Recipe({ IndustryContent.RIFTIRON_INGOT_DEVOID.get() }, NaniteStack(NaniteArchetypes.INDUSTRY.id, 1), { IndustryContent.RIFTIRON_INGOT_ACTIVATED.get() },
            mapOf(kind("mineral_mesh") to 2)),
        Recipe({ IndustryContent.PHASEMETAL_INGOT_DEVOID.get() }, NaniteStack(NaniteArchetypes.ENERGY.id, 1), { IndustryContent.PHASEMETAL_INGOT_ACTIVATED.get() },
            mapOf(kind("conductive_filaments") to 2)),
        Recipe({ Items.REDSTONE }, NaniteRegistry.dumb(1), { IndustryContent.REDSTONEREPLACEMENT_DUST.get() }),
        Recipe({ Items.LAPIS_LAZULI }, NaniteRegistry.dumb(1), { IndustryContent.LAPISREPLACEMENT_DUST.get() }),
        Recipe({ IndustryContent.DIAMOND_DUST.get() }, NaniteRegistry.dumb(1), { IndustryContent.DIAMONDREPLACEMENT_DUST.get() }),
    )

    fun find(stack: ItemStack): Recipe? = if (stack.isEmpty) null else recipes.firstOrNull { stack.`is`(it.input()) }

    fun all(): List<Recipe> = recipes

    /** Every kind some infusion uses. */
    val microstructures: Set<Identifier> = recipes.flatMapTo(HashSet()) { it.microstructures.keys }

    fun uses(nanites: NaniteStack): Boolean = recipes.any { it.nanites.isSameNanite(nanites) }
}

/**
 * The two nanite machines: a nanite tank, its sided configuration (every face starts on the tank), nanite auto IO, a
 * battery and a wireless consumer leaf.
 */
interface NaniteMachine {
    val naniteTank: NaniteTank
}

private fun addNaniteMachineFragments(
    fl: com.itszuvalex.itszulib.core.BlockEntityFragmentCollection,
    be: ProcessingMachineBlockEntity,
    tank: NaniteTank,
    leaf: FragWirelessPowerLeafNode,
    battery: () -> IBattery,
) {
    fl.addFragment(FragSidedConfiguration(
        "NaniteConfig",
        SidedNaniteStorageConfiguration({ TANK }, mapOf(NONE to INaniteTank.EMPTY, TANK to tank)) { HorizontalFacing.front(be.blockState) },
        NaniteModules.NANITE_STORAGE_CONFIGURABLE,
    ))
    fl.addFragment(FragNaniteTank(tank))
    fl.addTickableFragment(FragNaniteAutoIO())
    fl.addFragment(FragPowerStorage(battery))
    fl.addWirelessLeaf(leaf)
    fl.addFragment(crystalColorEffect { parentColor(be, leaf) })
}

private const val TANK = "Tank"
private const val NONE = "None"

/**
 * Extracts nanites from cybermaterials ([CybermaterialNanites]) into a 50-nanite tank. Port of v3's
 * `TileNaniteExtractor`: items enter from the top and back.
 *
 * Difference from v3: only items that yield nanites are taken (v3 consumed any item that reached the slot and produced
 * nothing for those without a mapping).
 */
class NaniteExtractorBlockEntity(pos: BlockPos, state: BlockState) :
    ProcessingMachineBlockEntity(NaniteContent.NANITE_EXTRACTOR_BE.get(), pos, state, 1), NaniteMachine {
    override val battery: IBattery = PowerBattery(5000.0) { markDirty() }
    override val naniteTank = NaniteTank(TANK_SIZE, { markDirty() })

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { 80.0 })

    private var pending: NaniteStack = NaniteStack.EMPTY

    init {
        fragList.addFragment(FragSidedConfiguration(
            "ItemConfig",
            SidedItemStorageConfiguration({ if (it == Direction.UP || it == Direction.SOUTH) INPUT else NONE }, mapOf(NONE to IItemStorage.Empty, INPUT to input)) { HorizontalFacing.front(blockState) },
            Modules.ITEM_STORAGE_CONFIGURABLE,
        ))
        fragList.addItemStorage(FragItemStorage(inventory))
        fragList.addInternalFragment(FragDropInventory(inventory))
        fragList.addTickableFragment(FragItemAutoIO())
        addNaniteMachineFragments(fragList, this, naniteTank, leaf) { battery }
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.nanite_extractor"), { id, inv, _ -> NaniteMachineMenu(id, inv, this) }))
    }

    override fun canInsertSlot(index: Int, stack: ItemStack): Boolean = hasRecipe(stack)
    override fun hasRecipe(stack: ItemStack): Boolean = CybermaterialNanites.nanitesFor(stack) != null

    override fun computeResult(stack: ItemStack): Boolean {
        pending = CybermaterialNanites.nanitesFor(stack) ?: NaniteStack.EMPTY
        return !pending.isEmpty
    }

    override fun pushResult(): Boolean {
        pending = naniteTank.fill(pending, true)
        return pending.isEmpty
    }

    override fun clearResult() {
        pending = NaniteStack.EMPTY
    }

    override fun saveResult(output: ValueOutput) = output.store(PENDING_KEY, NaniteStack.CODEC, pending)
    override fun loadResult(input: ValueInput) {
        pending = input.read(PENDING_KEY, NaniteStack.CODEC).orElse(NaniteStack.EMPTY)
    }

    companion object {
        const val TANK_SIZE = 50
    }
}

/** Takes only nanites that some infusion uses, and up to [EACH] of a kind, so that one kind never fills it up. */
class InfuserTank(onChanged: Runnable) : NaniteTank(NaniteExtractorBlockEntity.TANK_SIZE, onChanged, { _, stack -> NaniteInfusionRecipes.uses(stack) }) {
    override fun fill(stack: NaniteStack, doFill: Boolean): NaniteStack {
        val held = contents().firstOrNull { it.isSameNanite(stack) }?.amount ?: 0
        val offered = stack.amount.coerceAtMost(EACH - held)
        if (offered <= 0) return stack
        val left = super.fill(stack.withAmount(offered), doFill)
        return stack.withAmount(stack.amount - offered + left.amount)
    }

    companion object {
        // AI-DESIGN: infusion
        const val EACH = 16
    }
}

/** As [InfuserTank], for the microstructures infusions use. */
class InfuserMicrostructures(onChanged: Runnable) :
    com.itszuvalex.femtocraft.arts.MicrostructureTank(NaniteInfusionRecipes.microstructures.size * InfuserTank.EACH, onChanged = onChanged) {
    override fun accepts(kind: Identifier): Boolean = kind in NaniteInfusionRecipes.microstructures
    override fun roomFor(kind: Identifier): Int = if (accepts(kind)) InfuserTank.EACH - this[kind] else 0
}

/**
 * Infuses items with nanites and microstructures ([NaniteInfusionRecipes]), paying both when it starts; microstructures come
 * from conduits or [NearbyStores]. Port of v3's `TileNaniteInfuser` (battery 4000, 50-nanite tank, 20-second infusions).
 */
class NaniteInfuserBlockEntity(pos: BlockPos, state: BlockState) :
    ItemProcessingMachineBlockEntity(NaniteContent.NANITE_INFUSER_BE.get(), pos, state, 2), NaniteMachine {
    override val battery: IBattery = PowerBattery(4000.0) { markDirty() }
    override val naniteTank = InfuserTank { markDirty() }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { 50.0 })

    /** Microstructures that conduits brought; it takes what is missing from [NearbyStores]. */
    @JvmField
    val microstructures = InfuserMicrostructures { markDirty() }

    /** The microstructure there was too little of when it last looked, and when to look again (game time). */
    private var missing: Identifier? = null
    private var nextLook = 0L

    init {
        task.minTicks = TICKS_REQ
        task.baseGoal = POWER_REQ.toDouble()
        addItemMachineFragments("block.femtocraft.nanite_infuser") { id, inv -> NaniteMachineMenu(id, inv, this) }
        addNaniteMachineFragments(fragList, this, naniteTank, leaf) { battery }
        fragList.addFragment(com.itszuvalex.femtocraft.arts.FragMicrostructureTank(microstructures, com.itszuvalex.itszulib.core.BreakBehavior.DISCARD))
    }

    override fun canInsertSlot(index: Int, stack: ItemStack): Boolean = index == 0 && hasRecipe(stack)
    override fun hasRecipe(stack: ItemStack): Boolean = NaniteInfusionRecipes.find(stack) != null

    override fun payStartCost(stack: ItemStack): Boolean {
        val recipe = NaniteInfusionRecipes.find(stack) ?: return false
        val need = recipe.nanites
        if (naniteTank.drain(need, false).amount < need.amount) return false
        if (recipe.microstructures.isNotEmpty()) {
            val level = level as? ServerLevel ?: return false
            if (level.gameTime < nextLook) return false
            missing = NearbyStores.take(level, blockPos, recipe.microstructures, microstructures)
            if (missing != null) {
                nextLook = level.gameTime + LOOK_TICKS
                return false
            }
        }
        naniteTank.drain(need, true)
        return true
    }

    override fun waitingFor(): List<Component> {
        val recipe = NaniteInfusionRecipes.find(input.get(0).toMinecraft())
        if (!processing.isEmpty || recipe == null) return emptyList()
        if (naniteTank.drain(recipe.nanites, false).amount < recipe.nanites.amount) return needsNanites(recipe.nanites.archetype)
        val kind = missing?.takeIf { it in recipe.microstructures } ?: return emptyList()
        val name = level?.let { Microstructures.REGISTRY.of(it.registryAccess()).displayName(kind) } ?: return emptyList()
        return listOf(Component.translatable("gui.femtocraft.machine.no", name), Component.translatable("gui.femtocraft.machine.no_microstructures", NearbyStores.RADIUS))
    }

    override fun resultFor(stack: ItemStack): ItemStack = NaniteInfusionRecipes.find(stack)?.let { ItemStack(it.output()) } ?: ItemStack.EMPTY

    companion object {
        const val TICKS_REQ = 20 * 20
        const val POWER_REQ = TICKS_REQ * 10

        /** How often it looks for microstructures while there are too few. */
        const val LOOK_TICKS = 20
    }
}

class NaniteExtractorBlock(p: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<NaniteExtractorBlockEntity>(p, { NaniteContent.NANITE_EXTRACTOR_BE.get() })
class NaniteInfuserBlock(p: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<NaniteInfuserBlockEntity>(p, { NaniteContent.NANITE_INFUSER_BE.get() })

