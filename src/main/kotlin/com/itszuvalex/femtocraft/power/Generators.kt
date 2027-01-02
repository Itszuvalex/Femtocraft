package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoHorizontalEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.FragHomeColor
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.PackedMultiblocks
import com.itszuvalex.femtocraft.industry.PackedState
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.multiblock.MultiblockInstance
import com.itszuvalex.itszulib.api.multiblock.MultiblockSidedItemStorageConfiguration
import com.itszuvalex.itszulib.api.storage.DynamicIBattery
import com.itszuvalex.itszulib.api.storage.DynamicIItemStorage
import com.itszuvalex.itszulib.api.storage.FluidStorageArray
import com.itszuvalex.itszulib.api.storage.IFluidStorage
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.storage.ItemStorageSlice
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.itszulib.core.SidedFluidStorageConfiguration
import com.itszuvalex.itszulib.core.SidedItemStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragFluidAutoIO
import com.itszuvalex.itszulib.core.frag.FragFluidStorage
import com.itszuvalex.itszulib.core.frag.FragItemAutoIO
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.core.frag.FragMultiblockTickable
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.addFluidStorage
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import com.itszuvalex.itszulib.menu.MenuSyncs
import com.mojang.serialization.Codec
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.TagKey
import net.minecraft.util.RandomSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.level.redstone.Orientation
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.registries.datamaps.DataMapType
import net.neoforged.neoforge.registries.datamaps.RegisterDataMapTypesEvent
import net.neoforged.neoforge.transfer.fluid.FluidUtil

// Generators of the 1.7.10 alpha, two of them rethought around coal (DECISIONS D43).

private fun tag(path: String) = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Femtocraft.ID, path))

/** What coal is good for. */
object CoalFuels {
    /** Fuels that burn hotter, for more power in a steam generator: coal, its dust and its block (not charcoal). */
    @JvmField
    val HOT = tag("hot_fuels")

    /** What a magnetohydrodynamic generator burns: coal ground to dust. */
    @JvmField
    val PLASMA = tag("plasma_fuels")

    // AI-DESIGN: coal-power
    /** Power a steam generator makes from a fuel, for each tick a furnace would burn it. */
    const val POWER_PER_BURN_TICK = 5.0

    // AI-DESIGN: coal-power
    const val HOT_MULTIPLIER = 1.5

    // AI-DESIGN: coal-power
    /** What a magnetohydrodynamic generator makes of one dust by itself: as much as a steam generator makes of a coal. */
    const val POWER_PER_DUST = 12_000.0

    /** All the power a steam generator makes of one of [stack], 0 if it does not burn. */
    fun steamPower(level: Level, stack: ItemStack): Double =
        if (stack.isEmpty) 0.0 else level.fuelValues().burnDuration(stack) * POWER_PER_BURN_TICK * (if (stack.`is`(HOT)) HOT_MULTIPLIER else 1.0)
}

// --- Steam generator -------------------------------------------------------------------------------------------------

/**
 * Burns fuel under water for power, a producer on the wireless and the wired network. Coal burns hotter than other fuels
 * ([CoalFuels.HOT]). Against the middle of a running magnetohydrodynamic generator's side it boils its water on that one's
 * waste heat instead ([heat]), makes more and burns nothing.
 *
 * The fire waits while the battery is full or the tank is dry, so no fuel is wasted.
 */
class SteamGeneratorBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PowerContent.STEAM_GENERATOR_BE.get(), pos, state) {
    @JvmField
    val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }

    @JvmField
    val inventory: ItemStorageArray = object : ItemStorageArray(2, { markDirty() }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean =
            stack.isEmpty() || index == FUEL && level?.let { CoalFuels.steamPower(it, stack.toMinecraft()) > 0 } == true
    }

    @JvmField
    val tank: FluidStorageArray = object : FluidStorageArray(1, TANK_SIZE, { markDirty() }) {
        override fun canFillFluidType(index: Int, resource: IFluidStack): Boolean = super.canFillFluidType(index, resource) && resource.toMinecraft().`is`(Fluids.WATER)
    }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER, rate = { TRANSFER_RATE })

    /** Power left in what burns, and what it had at first. */
    var fire = 0.0
        private set
    var fireMax = 0.0
        private set

    /** Power made a tick, averaged over the last seconds for the screen. */
    var generation = 0.0
        private set

    /** Until when it has waste heat to work on, and when it last made power (game times; neither is saved). */
    private var heatedUntil = Long.MIN_VALUE
    private var lastMade = Long.MIN_VALUE

    init {
        fragList.addFragment(FragSidedConfiguration(
            "ItemConfig",
            SidedItemStorageConfiguration({ if (it == Direction.DOWN) ASH else FUEL_NAME },
                mapOf(NONE to IItemStorage.Empty, FUEL_NAME to ItemStorageSlice(inventory, intArrayOf(FUEL)), ASH to ItemStorageSlice(inventory, intArrayOf(LEFTOVER)))) { HorizontalFacing.front(blockState) },
            Modules.ITEM_STORAGE_CONFIGURABLE,
        ))
        fragList.addItemStorage(FragItemStorage(inventory))
        fragList.addInternalFragment(FragDropInventory(inventory))
        fragList.addTickableFragment(FragItemAutoIO())
        fragList.addFragment(FragSidedConfiguration<SidedFluidStorageConfiguration>(
            "FluidConfig",
            SidedFluidStorageConfiguration({ WATER }, mapOf(NONE to IFluidStorage.Empty, WATER to tank)) { HorizontalFacing.front(blockState) },
            Modules.FLUID_STORAGE_CONFIGURABLE,
        ))
        fragList.addFluidStorage(FragFluidStorage(tank))
        fragList.addTickableFragment(FragFluidAutoIO())
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER) { TRANSFER_RATE })
        fragList.addFragment(FragColorEffect(initial = ColorEffect(first = COLOR)))
        fragList.addInternalFragment(FragData("Fire", FragData.LEVEL, { _, o ->
            o.putDouble("Fire", fire)
            o.putDouble("FireMax", fireMax)
        }, { _, i ->
            fire = i.getDoubleOr("Fire", 0.0)
            fireMax = i.getDoubleOr("FireMax", 0.0)
        }))
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.steam_generator"), { id, inv, _ -> SteamGeneratorMenu(id, inv, this) }))
    }

    val water: Int get() = tank.get(0).amount()

    /** Waste heat for the next [ticks]. */
    fun heat(ticks: Int) {
        heatedUntil = (level ?: return).gameTime + ticks
    }

    val heated: Boolean get() = (level?.gameTime ?: 0L) < heatedUntil

    override fun serverTick() {
        val made = generate(if (heated) EXHAUST_OUTPUT else OUTPUT)
        generation += (made - generation) * AVERAGING
        val now = level?.gameTime ?: return
        if (made > 0) lastMade = now
        // It stays lit over short waits: a nearly full battery would have it flicker, and every change is sent to clients.
        val lit = lastMade != Long.MIN_VALUE && now - lastMade < LIT_TICKS
        if (blockState.getValue(BlockStateProperties.LIT) != lit) level?.setBlock(blockPos, blockState.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS)
    }

    /** @return The power made this tick. */
    private fun generate(rate: Double): Double {
        val drink = (rate / POWER_PER_MB).toInt()
        if (battery.room() < rate || water < drink) return 0.0
        if (!heated) {
            if (fire < rate) stoke()
            if (fire <= 0) return 0.0
        }
        val made = if (heated) rate else minOf(rate, fire).also { fire -= it }
        tank.drain(drink, true)
        battery.fill(made)
        markDirty()
        return made
    }

    /** Takes the next fuel, unless there is no room for what it leaves behind (a lava bucket's bucket). */
    private fun stoke() {
        val fuel = inventory.get(FUEL).toMinecraft()
        val power = CoalFuels.steamPower(level ?: return, fuel)
        if (power <= 0) return
        val left = fuel.item.getCraftingRemainder(fuel)?.create()?.copy() ?: ItemStack.EMPTY
        if (!left.isEmpty) {
            val there = inventory.get(LEFTOVER).toMinecraft()
            if (!there.isEmpty && (!ItemStack.isSameItemSameComponents(there, left) || there.count + left.count > there.maxStackSize)) return
            inventory.insertUnchecked(LEFTOVER, IItemStack.of(left))
        }
        inventory.split(FUEL, 1)
        fire += power
        fireMax = fire
    }

    /** What it lacks, and how to give it that; nothing while it runs or its battery is full. */
    fun waitingFor(): List<Component> = when {
        battery.room() < OUTPUT -> emptyList()
        water < (if (heated) EXHAUST_OUTPUT else OUTPUT) / POWER_PER_MB ->
            listOf(Component.translatable("gui.femtocraft.machine.no", net.neoforged.neoforge.fluids.FluidStack(Fluids.WATER, 1).hoverName), Component.translatable("gui.femtocraft.steam_generator.no_water"))
        !heated && fire <= 0 && CoalFuels.steamPower(level ?: return emptyList(), inventory.get(FUEL).toMinecraft()) <= 0 ->
            listOf(Component.translatable("gui.femtocraft.steam_generator.no_fuel"), Component.translatable("gui.femtocraft.steam_generator.no_fuel.tip"))
        else -> emptyList()
    }

    companion object {
        const val FUEL = 0
        const val LEFTOVER = 1
        private const val NONE = "None"
        private const val FUEL_NAME = "Input"
        private const val ASH = "Output"
        private const val WATER = "Tank"

        // AI-DESIGN: coal-power
        const val CAPACITY = 20_000.0
        const val OUTPUT = 20.0
        const val POWER_PER_MB = 20.0
        const val TANK_SIZE = 4_000
        const val TRANSFER_RATE = 100.0

        /** On waste heat: a third of the magnetohydrodynamic generator's own, as the alpha's steam generators added. */
        const val EXHAUST_OUTPUT = MhdGeneratorState.OUTPUT / 3

        const val LIT_TICKS = 40
        private const val AVERAGING = 0.05

        /** The alpha texture's green at its brightest (the lights' textures are relative to it). */
        const val COLOR = 0xFF22C326.toInt()
    }
}

/** Takes water from a bucket used on it, and steams while it runs. */
class SteamGeneratorBlock(p: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<SteamGeneratorBlockEntity>(p, { PowerContent.STEAM_GENERATOR_BE.get() }) {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(BlockStateProperties.LIT)
    }

    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult =
        if (FluidUtil.interactWithFluidHandler(player, hand, level, pos, hit.direction)) InteractionResult.SUCCESS
        else super.useItemOn(stack, state, level, pos, player, hand, hit)

    override fun animateTick(state: BlockState, level: Level, pos: BlockPos, random: RandomSource) {
        if (!state.getValue(BlockStateProperties.LIT)) return
        if (random.nextInt(10) == 0) level.playLocalSound(pos, SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1f, 1f, false)
        if (!level.getBlockState(pos.above()).isAir) return
        level.addParticle(ParticleTypes.CLOUD, pos.x + .2 + random.nextDouble() * .6, pos.y + 1.05, pos.z + .2 + random.nextDouble() * .6, 0.0, .04, 0.0)
    }
}

/** The steam generator's menu: fuel, what fuels leave behind, water, fire, and how fast it makes power. */
class SteamGeneratorMenu(containerId: Int, inventory: Inventory, be: SteamGeneratorBlockEntity?) :
    FemtoMenu<SteamGeneratorBlockEntity>(PowerContent.STEAM_GENERATOR_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { be?.battery }

    var water = 0
    var generation = 0.0
    var fire = 0.0
    var heated = false
    var waiting: List<Component> = emptyList()

    init {
        val storage = be?.inventory ?: IItemStorage.Empty
        val slots = if (be == null) 0 else 1
        addStorageSlots(storage, 26, 18, count = slots, hint = ItemStack(net.minecraft.world.item.Items.COAL))
        addStorageSlots(storage, 126, 18, first = SteamGeneratorBlockEntity.LEFTOVER, count = slots, output = true)
        addPlayerInventorySlots(inventory)
        addSync(MenuSyncs.int({ be?.water ?: 0 }, { water = it }))
        addSync(MenuSyncs.double({ be?.generation ?: 0.0 }, { generation = it }))
        addSync(MenuSyncs.double({ be?.let { if (it.fireMax <= 0) 0.0 else it.fire / it.fireMax } ?: 0.0 }, { fire = it }))
        addSync(MenuSyncs.int({ if (be?.heated == true) 1 else 0 }, { heated = it != 0 }))
        addSync(com.itszuvalex.itszulib.menu.MenuSync({ be?.waitingFor() ?: emptyList() }, { waiting = it }, com.itszuvalex.femtocraft.industry.WAITING))
    }
}

// --- Magnetohydrodynamic generator -----------------------------------------------------------------------------------

/**
 * A magnetohydrodynamic generator's battery, coal dust and fire, on its home block. It burns coal dust to a glowing gas
 * whose flow through magnets makes the power; what heat is left goes to the steam generators against the middle of its sides.
 */
class MhdGeneratorState(private val onChanged: Runnable) : PackedState {
    @JvmField
    val battery = PowerBattery(CAPACITY, onChanged)

    @JvmField
    val storage: ItemStorageArray = object : ItemStorageArray(1, onChanged) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = stack.isEmpty() || stack.toMinecraft().`is`(CoalFuels.PLASMA)
    }

    /** Power left in the dust that burns. */
    var fire = 0.0
        private set

    /** Averaged over the last seconds, and the steam generators beside it; for the screen, not saved. */
    var generation = 0.0
        private set
    var steamGenerators = 0
        private set

    private var ranTicks = 0
    private var sinceHeat = HEAT_TICKS

    fun tick(level: ServerLevel, anchor: BlockPos) {
        val made = generate()
        generation += (made - generation) * .05
        if (made > 0) ranTicks++
        if (++sinceHeat < HEAT_TICKS) return
        sinceHeat = 0
        val beside = steamGenerators(level, anchor)
        steamGenerators = beside.size
        // After one short of fuel for a moment, the steam generators keep their heat to the next look.
        if (ranTicks > 0) {
            beside.forEach { it.heat(HEAT_TICKS + 1) }
            val top = anchor.offset(1, 3, 1)
            if (level.getBlockState(top).isAir) level.sendParticles(ParticleTypes.LARGE_SMOKE, top.x + .5, top.y + .1, top.z + .5, 4, .4, .1, .4, .01)
        }
        ranTicks = 0
    }

    private fun generate(): Double {
        if (battery.room() < OUTPUT) return 0.0
        if (fire < OUTPUT && !storage.get(0).isEmpty()) {
            storage.split(0, 1)
            fire += CoalFuels.POWER_PER_DUST
        }
        if (fire <= 0) return 0.0
        val made = minOf(OUTPUT, fire)
        fire -= made
        battery.fill(made)
        onChanged.run()
        return made
    }

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) = PackedMultiblocks.drop(level, anchor, FrameMultiblocks.MHD_GENERATOR, this)

    override fun isPackedEmpty(): Boolean = battery.storage() <= 0.0 && storage.get(0).isEmpty() && fire <= 0.0

    override fun describe(): List<Component> = listOf(
        FragPowerStorage.describePower(battery),
        Component.translatable("tooltip.femtocraft.contents.coal_dust", storage.get(0).stackSize()),
    )

    override fun serialize(output: ValueOutput) {
        battery.serialize(output.child("Battery"))
        storage.serialize(output.child("Items"))
        output.putDouble("Fire", fire)
    }

    override fun deserialize(input: ValueInput) {
        input.child("Battery").ifPresent(battery::deserialize)
        input.child("Items").ifPresent(storage::deserialize)
        fire = input.getDoubleOr("Fire", 0.0)
    }

    companion object {
        /** The alpha's. */
        const val CAPACITY = 200_000.0

        // AI-DESIGN: coal-power
        const val OUTPUT = 120.0

        // AI-DESIGN: coal-power
        const val TRANSFER_RATE = 1_000.0

        /** How often it looks for steam generators and heats them. */
        const val HEAT_TICKS = 20

        /** The steam generators against the middle block of each side of the generator anchored at [anchor]. */
        fun steamGenerators(level: Level, anchor: BlockPos): List<SteamGeneratorBlockEntity> = Direction.entries.mapNotNull { side ->
            val at = anchor.offset(1, 1, 1).relative(side, 2)
            if (level.isLoaded(at)) level.getBlockEntity(at) as? SteamGeneratorBlockEntity else null
        }
    }
}

/** A block of the magnetohydrodynamic generator (3x3x3, built from frames): takes dust and gives power on every outer face. */
class MhdGeneratorBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<MhdGeneratorState>(PowerContent.MHD_GENERATOR_BE.get(), pos, state, { FrameMultiblocks.MHD_GENERATOR }) {
    @JvmField
    val battery: IBattery = DynamicIBattery { state()?.battery ?: IBattery.Empty }

    @JvmField
    val storage: IItemStorage = DynamicIItemStorage { state()?.storage ?: IItemStorage.Empty }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER, rate = { MhdGeneratorState.TRANSFER_RATE }, active = { isHome })

    private val color = FragColorEffect(initial = ColorEffect(first = SteamGeneratorBlockEntity.COLOR))

    init {
        addFrameMachineFragments("block.femtocraft.mhd_generator") { id, inv -> MhdGeneratorMenu(id, inv, this) }
        fragList.addFragment(FragSidedConfiguration<SidedItemStorageConfiguration>(
            "ItemConfig",
            MultiblockSidedItemStorageConfiguration({ level?.let(ILevel::of) }, { blockPos }, part, NONE, { INPUT },
                mapOf(NONE to IItemStorage.Empty, INPUT to storage), { Direction.NORTH }),
            Modules.ITEM_STORAGE_CONFIGURABLE,
        ))
        fragList.addItemStorage(FragItemStorage(storage, persist = false))
        fragList.addTickableFragment(FragItemAutoIO())
        fragList.addFragment(FragPowerStorage({ battery }, persist = false))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER) { MhdGeneratorState.TRANSFER_RATE })
        fragList.addInternalFragment(color)
        fragList.addFragment(FragHomeColor(color) { homeEntity<MhdGeneratorBlockEntity>()?.color })
        fragList.addTickableFragment(object : FragMultiblockTickable(part) {
            override fun name(): String = "Mhd"
            override fun serverStructureTick(level: ILevel, instance: MultiblockInstance) {
                (instance.state as? MhdGeneratorState)?.tick(level.toMinecraft() as? ServerLevel ?: return, instance.anchorPos)
            }
        })
    }

    override fun serverTick() {
        leaf.refreshRegistration()
    }

    private companion object {
        const val NONE = "None"
        const val INPUT = "Input"
    }
}

/** Its faces join into one picture a side, as the Nano Cube's do ([FrameMultiblock.CELL]). */
class MhdGeneratorBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<MhdGeneratorBlockEntity>(p, { PowerContent.MHD_GENERATOR_BE.get() }) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FrameMultiblock.CELL, 0))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(FrameMultiblock.CELL)
    }
}

/** The magnetohydrodynamic generator's menu: its dust and fire, what it makes, and the steam generators on its heat. */
class MhdGeneratorMenu(containerId: Int, inventory: Inventory, be: MhdGeneratorBlockEntity?) :
    FemtoMenu<MhdGeneratorBlockEntity>(PowerContent.MHD_GENERATOR_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { be?.battery }

    var generation = 0.0
    var fire = 0.0
    var steamGenerators = 0

    init {
        addStorageSlots(be?.storage ?: IItemStorage.Empty, 26, 18, count = if (be == null) 0 else 1, hint = ItemStack(com.itszuvalex.femtocraft.industry.IndustryContent.COAL_DUST.get()))
        addPlayerInventorySlots(inventory)
        addSync(MenuSyncs.double({ be?.state()?.generation ?: 0.0 }, { generation = it }))
        addSync(MenuSyncs.double({ (be?.state()?.fire ?: 0.0) / CoalFuels.POWER_PER_DUST }, { fire = it }))
        addSync(MenuSyncs.int({ be?.state()?.steamGenerators ?: 0 }, { steamGenerators = it }))
    }
}

// --- Magnetic induction generator ------------------------------------------------------------------------------------

/**
 * How strong a magnet a block is, from the data map `femtocraft:magnet` (`data/femtocraft/data_maps/block/magnet.json`, which
 * packs can add to). The alpha's `MagnetRegistry`, on its scale: an ingot of iron is 5.
 */
object Magnets {
    @JvmField
    val STRENGTH: DataMapType<Block, Int> =
        DataMapType.builder(Identifier.fromNamespaceAndPath(Femtocraft.ID, "magnet"), Registries.BLOCK, Codec.intRange(0, 10_000)).build()

    fun register(modBus: IEventBus) = modBus.addListener { event: RegisterDataMapTypesEvent -> event.register(STRENGTH) }

    fun strength(state: BlockState): Int = state.typeHolder().getData(STRENGTH) ?: 0
}

/**
 * Makes power when the magnets beside it change: pushed past it by pistons, set down or taken away (the alpha's magnetic
 * induction generator). It looks only when a neighbour changes, so one that stands still costs nothing.
 */
class InductionGeneratorBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PowerContent.INDUCTION_GENERATOR_BE.get(), pos, state) {
    @JvmField
    val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER, rate = { TRANSFER_RATE })

    /** The strength of the magnet on each side when it last looked; null until it has. */
    private var strengths: IntArray? = null

    private var received = 0.0

    /** Averaged over the last ten seconds or so, since magnets pass now and then. */
    var generation = 0.0
        private set

    val magnets: Int get() = strengths?.count { it > 0 } ?: 0

    init {
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER) { TRANSFER_RATE })
        fragList.addFragment(FragColorEffect(initial = ColorEffect(first = COLOR)))
        fragList.addInternalFragment(FragData("Magnets", FragData.LEVEL, { _, o -> strengths?.let { o.putIntArray("Strengths", it) } },
            { _, i -> strengths = i.getIntArray("Strengths").filter { it.size == 6 }.orElse(null) }))
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.magnetic_induction_generator"), { id, inv, _ -> InductionGeneratorMenu(id, inv, this) }))
    }

    /** Looks at the magnets around it again. What it finds the first time gives nothing. */
    fun look() {
        val level = level as? ServerLevel ?: return
        val last = strengths
        // What is out of sight is as it was.
        val now = IntArray(6) { i ->
            val at = blockPos.relative(Direction.entries[i])
            if (level.isLoaded(at)) Magnets.strength(level.getBlockState(at)) else last?.get(i) ?: 0
        }
        if (now.contentEquals(last)) return
        strengths = now
        markDirty()
        val change = last?.indices?.sumOf { kotlin.math.abs(now[it] - last[it]) } ?: return
        received += battery.fill(minOf(change * POWER_PER_STRENGTH, battery.room()))
        level.sendParticles(FemtoParticles.power(COLOR), blockPos.x + .5, blockPos.y + .5, blockPos.z + .5, 6, .4, .4, .4, 0.0)
    }

    override fun serverTick() {
        if (strengths == null) look()
        generation += (received - generation) * .005
        received = 0.0
    }

    companion object {
        /** The alpha's. */
        const val CAPACITY = 1_000.0

        // AI-DESIGN: induction-power
        /** For each point of strength that comes or goes. */
        const val POWER_PER_STRENGTH = .5
        const val TRANSFER_RATE = 50.0

        /** The alpha texture's blue at its brightest. */
        const val COLOR = 0xFF0A00CD.toInt()

        /** The alpha's for it. */
        @JvmField
        val TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "potentiality_generation")
    }
}

class InductionGeneratorBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<InductionGeneratorBlockEntity>(p, { PowerContent.INDUCTION_GENERATOR_BE.get() }) {
    override fun neighborChanged(state: BlockState, level: Level, pos: BlockPos, block: Block, orientation: Orientation?, movedByPiston: Boolean) {
        super.neighborChanged(state, level, pos, block, orientation, movedByPiston)
        (level.getBlockEntity(pos) as? InductionGeneratorBlockEntity)?.look()
    }
}

/** The magnetic induction generator's menu: its battery, the magnets beside it, and what their moving has made lately. */
class InductionGeneratorMenu(containerId: Int, inventory: Inventory, be: InductionGeneratorBlockEntity?) :
    FemtoMenu<InductionGeneratorBlockEntity>(PowerContent.INDUCTION_GENERATOR_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { be?.battery }

    var generation = 0.0
    var magnets = 0

    init {
        addPlayerInventorySlots(inventory)
        addSync(MenuSyncs.double({ be?.generation ?: 0.0 }, { generation = it }))
        addSync(MenuSyncs.int({ be?.magnets ?: 0 }, { magnets = it }))
    }
}
