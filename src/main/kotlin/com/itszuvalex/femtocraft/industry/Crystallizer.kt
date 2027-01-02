package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.arts.MachineCores
import com.itszuvalex.femtocraft.arts.MicrostructureStore
import com.itszuvalex.femtocraft.arts.NearbyStores
import com.itszuvalex.femtocraft.core.FemtoHorizontalEntityBlock
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.storage.FluidStorageArray
import com.itszuvalex.itszulib.api.storage.IFluidStorage
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.itszulib.core.SidedFluidStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragFluidAutoIO
import com.itszuvalex.itszulib.core.frag.FragFluidStorage
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.addFluidStorage
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.TagKey
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.fluids.FluidStack
import net.neoforged.neoforge.transfer.fluid.FluidUtil

/**
 * Ore crystals, the step that makes three ingots of an ore (DECISIONS D37): an item in `c:ores/<x>` grows into [YIELD] of the
 * first item of `femtocraft:ore_crystals/<x>`, which the demolisher grinds into one `c:dusts/<x>` each ([DustRecipes]).
 * Raw ore (`c:raw_materials/<x>`) makes [RAW_YIELD], two thirds as much, since Fortune gives more of it.
 */
object OreCrystals {
    // AI-DESIGN: crystallizer
    const val YIELD = 3
    const val RAW_YIELD = 2
    const val RAW = "raw_materials/"
    const val CRYSTALS = "ore_crystals/"
    private const val ORES = "ores/"

    fun result(stack: ItemStack): ItemStack {
        if (stack.isEmpty) return ItemStack.EMPTY
        for (tag in stack.tags().toList()) {
            val id = tag.location()
            val raw = id.path.startsWith(RAW)
            if (id.namespace != "c" || !raw && !id.path.startsWith(ORES)) continue
            val crystals = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Femtocraft.ID, CRYSTALS + id.path.substringAfter('/')))
            val crystal = BuiltInRegistries.ITEM.getTagOrEmpty(crystals).firstOrNull() ?: continue
            return ItemStack(crystal, if (raw) RAW_YIELD else YIELD)
        }
        return ItemStack.EMPTY
    }

    /** Every registered item that grows into crystals, with its result. */
    fun all(): List<Pair<ItemStack, ItemStack>> = BuiltInRegistries.ITEM.stream().map { ItemStack(it) }.map { it to result(it) }.filter { !it.second.isEmpty }.toList()
}

/**
 * Grows ores into crystals ([OreCrystals]) in water, with an Industry nanite for each ore to seed them. What is left of the rock
 * goes into microstructure vessels nearby as mineral mesh, or waits for a conduit ([tailings]). More of the same nanites make it faster, as in
 * the other machines ([com.itszuvalex.femtocraft.hive.NaniteBoost]). It does not work without a machine core in its [CORE] slot, which says how well it
 * does ([MachineCores], DECISIONS D39).
 */
class CrystallizerBlockEntity(pos: BlockPos, state: BlockState) : PoweredItemMachineBlockEntity(IndustryContent.CRYSTALLIZER_BE.get(), pos, state, slots = 3) {
    @JvmField
    val tank: FluidStorageArray = object : FluidStorageArray(1, TANK_SIZE, { markDirty() }) {
        override fun canFillFluidType(index: Int, resource: IFluidStack): Boolean = super.canFillFluidType(index, resource) && resource.toMinecraft().`is`(Fluids.WATER)
    }

    /** Mineral mesh that found no room in stores nearby, for conduits to take; what does not fit in here either is lost. */
    @JvmField
    val tailings = com.itszuvalex.femtocraft.arts.MicrostructureTank(TAILINGS_ROOM, givesOnly = true) { markDirty() }

    /** Whether the last seed does for the next ore as well ([MachineCores.FERTILE]). */
    private var seeded = false

    val core: ItemStack get() = inventory.get(CORE).toMinecraft()

    init {
        task.minTicks = TICKS
        task.baseGoal = (TICKS * POWER_PER_TICK).toDouble()
        addItemMachineFragments("block.femtocraft.crystallizer")
        addPowerFragments()
        addNaniteFragments()
        fragList.addFragment(FragSidedConfiguration<SidedFluidStorageConfiguration>(
            "FluidConfig",
            SidedFluidStorageConfiguration({ WATER }, mapOf(NONE to IFluidStorage.Empty, WATER to tank)) { HorizontalFacing.front(blockState) },
            Modules.FLUID_STORAGE_CONFIGURABLE,
        ))
        fragList.addFluidStorage(FragFluidStorage(tank))
        fragList.addTickableFragment(FragFluidAutoIO())
        fragList.addFragment(com.itszuvalex.femtocraft.arts.FragMicrostructureTank(tailings, com.itszuvalex.itszulib.core.BreakBehavior.DISCARD))
        fragList.addInternalFragment(FragData("Seed", FragData.LEVEL, { _, o -> o.putBoolean("Seeded", seeded) }, { _, i -> seeded = i.getBooleanOr("Seeded", false) }))
    }

    override fun canInsertSlot(index: Int, stack: ItemStack): Boolean = when (index) {
        0 -> hasRecipe(stack)
        CORE -> MachineCores.isCore(stack)
        else -> false
    }
    override fun hasRecipe(stack: ItemStack): Boolean = !OreCrystals.result(stack).isEmpty
    override fun resultFor(stack: ItemStack): ItemStack = OreCrystals.result(stack)

    private val seed get() = NaniteStack(boost.archetype, SEED_NANITES)

    override fun payStartCost(stack: ItemStack): Boolean {
        if (core.isEmpty || tank.get(0).amount() < WATER_EACH || lacksSeed()) return false
        tank.drain(WATER_EACH, true)
        if (!seeded) boost.tank.drain(seed, true)
        seeded = !seeded && MachineCores.isFertile(core)
        return true
    }

    private fun lacksSeed() = !seeded && boost.tank.drain(seed, false).amount < SEED_NANITES

    override fun startSpeed(): Double {
        task.baseGoal = TICKS * POWER_PER_TICK * MachineCores.power(core)
        return super.startSpeed() * MachineCores.speed(core)
    }

    override fun waitingFor(): List<Component> = when {
        processing.isEmpty && core.isEmpty -> listOf(Component.translatable("gui.femtocraft.machine.no", Component.translatable("item.femtocraft.machine_core")), Component.translatable("gui.femtocraft.machine.no_core"))
        !processing.isEmpty || !hasRecipe(input.get(0).toMinecraft()) -> emptyList()
        tank.get(0).amount() < WATER_EACH -> listOf(Component.translatable("gui.femtocraft.machine.no", FluidStack(Fluids.WATER, 1).hoverName), Component.translatable("gui.femtocraft.machine.no_water", WATER_EACH))
        lacksSeed() -> needsNanites(boost.archetype)
        else -> emptyList()
    }

    override fun computeResult(stack: ItemStack): Boolean {
        if (!super.computeResult(stack)) return false
        val level = level as? ServerLevel ?: return true
        val moved = NearbyStores.put(level, blockPos.center, MicrostructureStore.near(level, blockPos, NearbyStores.RADIUS), TAILINGS, tailings[TAILINGS] + TAILINGS_EACH)
        // All that did not go is kept, as far as there is room.
        val kept = tailings[TAILINGS] + TAILINGS_EACH - moved
        if (kept > tailings[TAILINGS]) tailings.fill(TAILINGS, kept - tailings[TAILINGS]) else tailings.drain(TAILINGS, tailings[TAILINGS] - kept)
        return true
    }

    companion object {
        /** The slot its machine core is in. */
        const val CORE = 2

        // AI-DESIGN: crystallizer
        const val TANK_SIZE = 4000
        const val TICKS = 20 * 16

        /** For each ore. */
        const val WATER_EACH = 250
        const val SEED_NANITES = 1
        const val TAILINGS_EACH = 1
        const val TAILINGS_ROOM = 16

        @JvmField
        val TAILINGS: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "mineral_mesh")

        /** The technology a player's team needs before they can put one down. */
        @JvmField
        val TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "advanced_chemistry")
        private const val WATER = "Tank"
    }
}

/** Takes water from a bucket used on it. */
class CrystallizerBlock(p: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<CrystallizerBlockEntity>(p, { IndustryContent.CRYSTALLIZER_BE.get() }) {
    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult =
        if (FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.direction)) InteractionResult.SUCCESS
        else super.useItemOn(stack, state, level, pos, player, hand, hit)
}
