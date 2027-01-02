package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.ZoneView
import com.itszuvalex.femtocraft.hive.FragHiveLinks
import com.itszuvalex.femtocraft.hive.HiveMachine
import com.itszuvalex.femtocraft.hive.MachineHives
import com.itszuvalex.femtocraft.hive.NaniteBoost
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.logistics.DynamicNaniteTank
import com.itszuvalex.femtocraft.logistics.MultiblockSidedNaniteStorageConfiguration
import com.itszuvalex.femtocraft.nanite.FragNaniteAutoIO
import com.itszuvalex.femtocraft.nanite.FragNaniteTank
import com.itszuvalex.femtocraft.nanite.INaniteTank
import com.itszuvalex.femtocraft.nanite.NaniteModules
import com.itszuvalex.femtocraft.nanite.SidedNaniteStorageConfiguration
import com.itszuvalex.femtocraft.power.FragPowerStorage
import com.itszuvalex.femtocraft.power.FragWiredPowerLeafNode
import com.itszuvalex.femtocraft.power.FragWirelessPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.addWirelessLeaf
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.MultiblockInstance
import com.itszuvalex.itszulib.api.multiblock.MultiblockSidedItemStorageConfiguration
import com.itszuvalex.itszulib.api.storage.DynamicIBattery
import com.itszuvalex.itszulib.api.storage.DynamicIItemStorage
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.storage.ItemStorageSlice
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.SidedItemStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragItemAutoIO
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.FragMultiblockTickable
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import com.itszuvalex.itszulib.menu.EnergyView
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.itszulib.menu.MenuSyncs
import com.itszuvalex.itszulib.util.Task
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.FarmlandBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.common.FarmlandWaterManager
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.common.ticket.AABBTicket
import net.neoforged.neoforge.common.util.BlockSnapshot
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.event.EventHooks
import net.neoforged.neoforge.event.level.block.BreakBlockEvent

/** What a tender does to one plot ([TEND][FieldJob.TEND]: to the four beside it too). */
enum class FieldJob { HARVEST, PLANT, TEND }

/**
 * A field tender's work (DECISIONS D42), shared by its three blocks: Growth nanites harvest what is ripe in the field around it and put a seed of it back, plant what
 * its seed slots say, and in between help what is there to grow. It looks at a few plots a tick and rests when nothing is growing.
 *
 * The seed slots are a map of the field, north up: each plants the ninth of it that it stands for ([Farming.part]), and an empty one leaves its ninth as it is.
 */
class FieldTenderState(private val onChanged: Runnable) : PackedState {
    @JvmField
    val inventory: ItemStorageArray = object : ItemStorageArray(PARTS + OUTPUTS, {
        onChanged.run()
        rests = 0
    }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = index < PARTS && (stack.isEmpty() || Farming.plant(stack.toMinecraft()) != null)
    }

    /** As pipes see the seed slots: they fill up what a player chose, and never choose themselves. */
    @JvmField
    val seeds: IItemStorage = object : ItemStorageSlice(inventory, IntArray(PARTS) { it }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = ItemStack.isSameItemSameComponents(get(index).toMinecraft(), stack.toMinecraft())
    }

    @JvmField
    val outputs: IItemStorage = ItemStorageSlice(inventory, IntArray(OUTPUTS) { PARTS + it })

    @JvmField
    val battery = PowerBattery(BATTERY_SIZE, onChanged)

    @JvmField
    val boost = NaniteBoost(NaniteArchetypes.GROWTH.id, onChanged)

    /** The job at hand, which is a second's work and starts over after a reload. */
    private val task = Task((TICKS * POWER_PER_TICK).toDouble(), TICKS)
    var job: FieldJob? = null
        private set
    var target: BlockPos = BlockPos.ZERO
        private set
    private var speed = 1.0

    /** How many plots of this pass it has looked at. */
    private var cursor = 0

    /** Whether this pass gave it anything to do. */
    private var found = false

    /** What grows, as this pass found it. */
    private val growing = ArrayList<BlockPos>()

    /** How many of those to tend before the next pass. */
    private var toTend = 0

    /** The game time until which it rests, having found nothing to do. */
    private var rests = 0L

    /** It had too few nanites for a job. */
    private var short = false

    /** How many items there were in [outputs] when a harvest did not fit, or -1: it harvests nothing until there are fewer. */
    private var full = -1

    private var hiveShown = 0L

    /** How many plots the field is wide. */
    var size = SIZES.first()
        private set

    /** Whether it helps crops to grow. */
    var tends = true
        private set

    /** Whether its field is marked out for everybody near. */
    var marked = true
        private set

    /** Harvests, for the screen. */
    var harvested = 0
        private set

    override fun serialize(output: ValueOutput) {
        inventory.serialize(output.child("Items"))
        battery.serialize(output.child("Battery"))
        boost.serialize(output.child("Nanites"))
        output.putInt("Size", size)
        output.putBoolean("Tends", tends)
        output.putBoolean("Marked", marked)
        output.putInt("Harvested", harvested)
    }

    override fun deserialize(input: ValueInput) {
        input.child("Items").ifPresent(inventory::deserialize)
        input.child("Battery").ifPresent(battery::deserialize)
        input.child("Nanites").ifPresent(boost::deserialize)
        size = input.getIntOr("Size", 0).takeIf { it in SIZES } ?: SIZES.first()
        tends = input.getBooleanOr("Tends", true)
        marked = input.getBooleanOr("Marked", true)
        harvested = input.getIntOr("Harvested", 0)
    }

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) {
        harvested = 0
        PackedMultiblocks.drop(level, anchor, FrameMultiblocks.FIELD_TENDER, this)
    }

    override fun isPackedEmpty(): Boolean =
        (0 until inventory.size()).all { inventory.get(it).isEmpty() } && battery.storage() <= 0 && boost.tank.amount <= 0 && size == SIZES.first() && tends && marked

    override fun describe(): List<Component> = buildList {
        val crops = (0 until PARTS).mapNotNull { inventory.get(it).toMinecraft().takeIf { s -> !s.isEmpty }?.hoverName }.distinctBy { it.string }
        addAll(crops)
        if (boost.tank.amount > 0) add(Component.translatable("tooltip.femtocraft.contents.nanites", boost.tank.amount, boost.tank.capacity))
    }

    fun cycleSize() {
        size = SIZES[(SIZES.indexOf(size) + 1) % SIZES.size]
        restart()
    }

    fun toggleTends() {
        tends = !tends
        restart()
    }

    fun toggleMarked() {
        marked = !marked
        onChanged.run()
    }

    private fun restart() {
        job = null
        cursor = 0
        growing.clear()
        toTend = 0
        rests = 0
        onChanged.run()
    }

    fun progressFraction(): Double = if (job == null) 0.0 else task.fraction(0.0)

    private fun hasNanites() = boost.tank.amount > 0

    /** Whether it keeps its field wet: it has what it works with. */
    val waters: Boolean get() = hasNanites() && battery.storage() > 0

    /** What it lacks, as a machine's ([ProcessingMachineBlockEntity.waitingFor]). */
    fun waitingFor(time: Long): List<Component> = when {
        full >= 0 -> listOf(Component.translatable("gui.femtocraft.field_tender.full"), Component.translatable("gui.femtocraft.field_tender.full.tip"))
        job == null && (short || !hasNanites()) ->
            listOf(Component.translatable("gui.femtocraft.machine.no", Component.translatable("gui.femtocraft.machine.nanites", NaniteArchetypes.GROWTH.displayName)), Component.translatable("gui.femtocraft.machine.no_nanites"))
        time < rests -> listOf(Component.translatable("gui.femtocraft.field_tender.idle"), Component.translatable("gui.femtocraft.field_tender.idle.tip"))
        else -> emptyList()
    }

    /** A tick of the tender whose foot is [home]. */
    fun tick(level: ServerLevel, home: FieldTenderBlockEntity) {
        val now = job
        if (now == null) {
            if (hasNanites() && level.gameTime >= rests) next(level, home)
            return
        }
        if (!task.completed(0.0)) {
            if (task.contributeFrom(battery, speed - 1, 0.0) > 0) onChanged.run()
            if (!task.completed(0.0)) return
        }
        job = null
        if (!level.isLoaded(target)) return
        when (now) {
            FieldJob.HARVEST -> harvest(level, home, target)
            FieldJob.PLANT -> plant(level, home, target)
            FieldJob.TEND -> for (at in listOf(target) + Direction.Plane.HORIZONTAL.map(target::relative)) {
                val r = size / 2
                if (at.x - home.blockPos.x !in -r..r || at.z - home.blockPos.z !in -r..r || !level.isLoaded(at)) continue
                val state = level.getBlockState(at)
                if (Farming.isPlant(state) && Farming.grows(state)) state.randomTick(level, at, level.random)
            }
        }
    }

    private fun next(level: ServerLevel, home: FieldTenderBlockEntity) {
        if (toTend > 0) {
            toTend--
            val at = growing[level.random.nextInt(growing.size)]
            if (level.isLoaded(at) && Farming.isPlant(level.getBlockState(at))) begin(level, home, FieldJob.TEND, at)
            return
        }
        if (cursor == 0) {
            growing.clear()
            found = false
            if (full >= 0 && stored() < full) full = -1
        }
        val r = size / 2
        for (i in 0 until LOOKS) {
            if (cursor >= size * size) return endPass(level)
            val dx = cursor % size - r
            val dz = cursor / size - r
            cursor++
            // Where the tender itself stands nothing grows.
            if (dx != 0 || dz != 0) if (look(level, home, dx, dz)) return
        }
    }

    private fun endPass(level: ServerLevel) {
        cursor = 0
        // Some nanites are kept back for the harvest.
        if (tends && growing.isNotEmpty() && boost.tank.amount > RESERVE) toTend = TENDS
        else if (!found) rests = level.gameTime + REST_TICKS
    }

    /** Looks at one plot, a block up or down from the tender's foot too. @return Whether there is a job there. */
    private fun look(level: ServerLevel, home: FieldTenderBlockEntity, dx: Int, dz: Int): Boolean {
        val plot = home.blockPos.offset(dx, 0, dz)
        if (!level.isLoaded(plot)) return false
        for (dy in LEVELS) {
            val at = plot.above(dy)
            val state = level.getBlockState(at)
            if (full < 0 && Farming.cut(level, at, state) != null) return begin(level, home, FieldJob.HARVEST, at)
            // Up a stalk: its foot is a block lower.
            if (Farming.isStalk(state) && level.getBlockState(at.below()).`is`(state.block)) continue
            if (Farming.isPlant(state)) {
                // A stalk grows at its top, and is cut before it has a second block.
                if (Farming.grows(state) && !(Farming.isStalk(state) && level.getBlockState(at.above()).`is`(state.block))) growing += at
                return false
            }
        }
        val plant = Farming.plant(seedFor(dx, dz)) ?: return false
        if (!Farming.hasRoom(plant, dx)) return false
        val at = LEVELS.map(plot::above).firstOrNull { Farming.canPlant(level, it, plant) } ?: return false
        return begin(level, home, FieldJob.PLANT, at)
    }

    private fun seedFor(dx: Int, dz: Int): ItemStack = inventory.get(Farming.part(dx, dz, size)).toMinecraft()

    private fun stored() = (0 until OUTPUTS).sumOf { outputs.get(it).stackSize() }

    private fun begin(level: ServerLevel, home: FieldTenderBlockEntity, what: FieldJob, at: BlockPos): Boolean {
        // Its hive is seen sending some now and then, not for every plot.
        val shows = level.gameTime - hiveShown >= HIVE_SHOWN_TICKS
        val paid = boost.start(TICKS * NANITE_RATE, home.links, level.takeIf { shows }, home.blockPos.above())
        short = paid == 1.0
        if (short) {
            // It waits a little for more, then starts over.
            restart()
            rests = level.gameTime + WAIT_TICKS
            return true
        }
        if (shows) hiveShown = level.gameTime
        found = true
        job = what
        target = at
        speed = paid
        task.reset()
        home.show(level, what, at)
        onChanged.run()
        return true
    }

    private fun harvest(level: ServerLevel, home: FieldTenderBlockEntity, at: BlockPos) {
        // It may be gone, or somebody may not want it taken, by now.
        val plant = level.getBlockState(at)
        val cut = Farming.cut(level, at, plant) ?: return
        val farmer = FakePlayerFactory.getMinecraft(level)
        if (cut.taken.any { NeoForge.EVENT_BUS.post(BreakBlockEvent(level, it, level.getBlockState(it), farmer)).isCanceled }) return
        val drops = cut.taken.flatMap { Block.getDrops(level.getBlockState(it), level, it, null) }.map { it.copy() }
        if (cut.replants) {
            val seed = plant.getCloneItemStack(level, at, false)
            drops.firstOrNull { !it.isEmpty && ItemStack.isSameItem(it, seed) }?.shrink(1)
        }
        val room = MutableList(OUTPUTS) { outputs.get(it).toMinecraft().copy() }
        if (!Autocrafter.fitsInto(room, drops.filter { !it.isEmpty })) {
            full = stored()
            return
        }
        for (gone in cut.taken) if (gone != cut.at) level.setBlock(gone, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
        // A crop that starts over changes nothing around it.
        if (cut.stays != plant) level.setBlock(cut.at, cut.stays, if (cut.stays.isAir) Block.UPDATE_ALL else Block.UPDATE_CLIENTS)
        for (i in room.indices) if (!ItemStack.matches(room[i], outputs.get(i).toMinecraft())) inventory.setSlot(PARTS + i, IItemStack.of(room[i]))
        harvested++
        FemtoParticles.naniteFlow(level, at.center, home.blockPos.center.add(0.0, 2.0, 0.0), NaniteArchetypes.GROWTH.color, MOTES)
    }

    private fun plant(level: ServerLevel, home: FieldTenderBlockEntity, at: BlockPos) {
        val slot = Farming.part(at.x - home.blockPos.x, at.z - home.blockPos.z, size)
        val seed = inventory.get(slot).toMinecraft()
        val plant = Farming.plant(seed) ?: return
        if (!Farming.canPlant(level, at, plant)) return
        val ground = at.below()
        val tills = !plant.defaultBlockState().canSurvive(level, at)
        val before = listOf(at, ground).map { BlockSnapshot.create(level.dimension(), level, it) }
        // Whatever grew wild there goes first: it holds on to the ground.
        if (!level.getBlockState(at).isAir) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE)
        if (tills) level.setBlock(ground, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE), Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE)
        level.setBlock(at, plant.defaultBlockState(), Block.UPDATE_ALL)
        if (EventHooks.onBlockPlace(FakePlayerFactory.getMinecraft(level), before[0], Direction.UP)) {
            before.forEach { it.restore(Block.UPDATE_CLIENTS or Block.UPDATE_KNOWN_SHAPE) }
            return
        }
        inventory.setSlot(slot, IItemStack.of(seed.copyWithCount(seed.count - 1)))
    }

    companion object {
        /** The field's ninths, and the slots that say what to plant there. */
        const val PARTS = 9
        const val OUTPUTS = 9
        private const val MOTES = 4
        private const val HIVE_SHOWN_TICKS = 200

        /** Plots looked at in a tick without work. */
        private const val LOOKS = 16

        /** The heights plants may stand at, from the tender's foot. */
        private val LEVELS = intArrayOf(0, 1, -1)

        // AI-DESIGN: field-tender
        /** How many plots wide a field can be: 4 or 7 to each side. */
        val SIZES = listOf(9, 15)
        const val BATTERY_SIZE = 5000.0
        const val TRANSFER_RATE = 50.0

        /** For each job. */
        const val TICKS = 20
        const val POWER_PER_TICK = 10

        /** How many times as many nanites it takes as another machine does in the same time. */
        const val NANITE_RATE = 4

        /** Crops tended between two looks at the whole field. */
        const val TENDS = 5

        /** It tends nothing with fewer nanites than this. */
        const val RESERVE = 5

        /** How long it rests with nothing to do. */
        const val REST_TICKS = 200L
        private const val WAIT_TICKS = 20L

        @JvmField
        val TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "machining")
    }
}

/**
 * A block of a field tender (a mast three blocks tall, built from frames; [FieldTenderState]). Each gives the harvest and takes nanites on its outer faces, and takes
 * power by wire; the foot is the home block, which is its wireless power consumer, waters the field and tells clients what it is at ([look]).
 */
class FieldTenderBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<FieldTenderState>(IndustryContent.FIELD_TENDER_BE.get(), pos, state, { FrameMultiblocks.FIELD_TENDER }), HiveMachine {
    @JvmField
    val storage: IItemStorage = DynamicIItemStorage { state()?.inventory ?: IItemStorage.Empty }

    @JvmField
    val battery: IBattery = DynamicIBattery { state()?.battery ?: IBattery.Empty }

    @JvmField
    val nanites: INaniteTank = DynamicNaniteTank { state()?.boost?.tank }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { FieldTenderState.TRANSFER_RATE }, active = { isHome })

    /** The foot's are the tender's. */
    val links = FragHiveLinks(listOf(NaniteArchetypes.GROWTH.id), { isHome }) { nanites.amount > 0 }

    override fun boost(): NaniteBoost? = state()?.boost
    override fun hiveLinks(): FragHiveLinks? = home()?.links

    fun home(): FieldTenderBlockEntity? = homeEntity<FieldTenderBlockEntity>()

    private var wrapped: ILevel? = null

    /** Kept, as it is asked for often. */
    private fun iLevel(): ILevel? = wrapped ?: level?.let(ILevel::of)?.also { wrapped = it }

    // What clients know of it, on the foot.
    var viewSize = FieldTenderState.SIZES.first()
        private set
    var viewMarked = true
        private set

    /** On a client: the markers of its field. */
    val zone = ZoneView()

    /** On a client: its arm. */
    val arm = TenderArm()

    /** Keeps the field wet while it is there. */
    private var water: AABBTicket? = null

    init {
        addFrameMachineFragments("block.femtocraft.field_tender") { id, inv -> FieldTenderMenu(id, inv, this) }
        val seeds = DynamicIItemStorage { state()?.seeds ?: IItemStorage.Empty }
        val outputs = DynamicIItemStorage { state()?.outputs ?: IItemStorage.Empty }
        fragList.addFragment(FragSidedConfiguration<SidedItemStorageConfiguration>("ItemConfig",
            MultiblockSidedItemStorageConfiguration(::iLevel, { blockPos }, part, NONE, { OUTPUT }, mapOf(NONE to IItemStorage.Empty, SEEDS to seeds, OUTPUT to outputs), { Direction.NORTH }),
            Modules.ITEM_STORAGE_CONFIGURABLE))
        fragList.addItemStorage(FragItemStorage(storage, persist = false))
        fragList.addTickableFragment(FragItemAutoIO({ if (isHome) FragItemAutoIO.TICKS_DEFAULT else 1 }))
        fragList.addFragment(FragPowerStorage({ battery }, persist = false))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER) { FieldTenderState.TRANSFER_RATE })
        fragList.addFragment(FragSidedConfiguration<SidedNaniteStorageConfiguration>("NaniteConfig",
            MultiblockSidedNaniteStorageConfiguration(::iLevel, { blockPos }, part, NONE, { NANITES }, mapOf(NONE to INaniteTank.EMPTY, NANITES to nanites), { Direction.NORTH }),
            NaniteModules.NANITE_STORAGE_CONFIGURABLE))
        fragList.addFragment(FragNaniteTank(nanites, persist = false))
        fragList.addTickableFragment(FragNaniteAutoIO { if (isHome) FragNaniteAutoIO.TICKS_DEFAULT else 1 })
        fragList.addTickableFragment(links)
        fragList.addInternalFragment(FragData("FieldView", setOf(NBTSerializationScope.DESCRIPTION), { _, o ->
            if (isHome) state()?.let { s ->
                o.putInt("Size", s.size)
                o.putBoolean("Marked", s.marked)
            }
        }, { _, i ->
            viewSize = i.getIntOr("Size", FieldTenderState.SIZES.first())
            viewMarked = i.getBooleanOr("Marked", true)
            zone.changed()
        }))
        fragList.addTickableFragment(object : FragMultiblockTickable(part) {
            override fun name(): String = "Tending"
            override fun serverStructureTick(level: ILevel, instance: MultiblockInstance) {
                (level.toMinecraft() as? ServerLevel)?.let { home()?.step(it) }
            }
        })
    }

    /** A tick of the whole tender, on its foot. */
    fun step(level: ServerLevel) {
        val state = state() ?: return
        state.tick(level, this)
        if (viewSize != state.size || viewMarked != state.marked) {
            viewSize = state.size
            viewMarked = state.marked
            dry()
            markDirtyAndSync()
        }
        if (!state.waters) dry()
        else if (water?.isValid != true) water = FarmlandWaterManager.addAABBTicket(level, field(viewSize).expandTowards(0.0, 1.0, 0.0).expandTowards(0.0, -2.0, 0.0))
    }

    private fun dry() {
        water?.invalidate()
        water = null
    }

    override fun setRemoved() {
        dry()
        super.setRemoved()
    }

    override fun onChunkUnloaded() {
        dry()
        super.onChunkUnloaded()
    }

    /** The plots of a field [size] wide around this foot, a block high. */
    fun field(size: Int): AABB = AABB(blockPos).inflate((size / 2).toDouble(), 0.0, (size / 2).toDouble())

    /** Only the foot ticks ([FieldTenderBlock.getTicker]): now and then it lets the others move things in and out. */
    override fun serverTick() {
        leaf.refreshRegistration()
        val level = level ?: return
        if (!isHome || (level.gameTime + blockPos.hashCode()) % FragItemAutoIO.TICKS_DEFAULT != 0L) return
        val wrapped = iLevel() ?: return
        for (at in FrameMultiblocks.FIELD_TENDER.takenLocations(blockPos)) if (at != blockPos && level.isLoaded(at)) (level.getBlockEntity(at) as? FieldTenderBlockEntity)?.let { it.tick(wrapped, at, it.blockState) }
    }

    /** Tells clients near that it begins [job] at [at]: a block event, as it is two small numbers a second. */
    fun show(level: ServerLevel, job: FieldJob, at: BlockPos) {
        val r = viewSize / 2
        val (dx, dz) = at.x - blockPos.x + r to at.z - blockPos.z + r
        if (dx in 0 until viewSize && dz in 0 until viewSize) level.blockEvent(blockPos, blockState.block, job.ordinal, dx + dz * viewSize)
    }

    override fun triggerEvent(id: Int, data: Int): Boolean {
        val job = FieldJob.entries.getOrNull(id) ?: return false
        val level = level ?: return false
        if (level.isClientSide) arm.reach(job, data % viewSize - viewSize / 2, data / viewSize - viewSize / 2, level.gameTime)
        return true
    }

    override fun clientTick() {
        val level = level ?: return
        arm.tick(level, blockPos)
    }

    companion object {
        const val NONE = "None"
        const val SEEDS = "Seeds"
        const val OUTPUT = "Output"
        private const val NANITES = "Tank"
    }
}

/** A tender's arm as a client sees it: it slides from plot to plot, along one axis and then the other, and folds up when there is nothing to do. */
class TenderArm {
    private var fromX = 0f
    private var fromZ = HOME
    private var toX = 0f
    private var toZ = HOME
    private var since = 0L
    private var job: FieldJob? = null

    /** From the mast, in blocks. */
    fun x(time: Float): Float = fromX + (toX - fromX) * moved(time)
    fun z(time: Float): Float = fromZ + (toZ - fromZ) * moved(time)

    private fun moved(time: Float): Float = (time / MOVE_TICKS).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    /** How many ticks ago it was sent to where it goes. */
    fun age(gameTime: Long, partialTicks: Float): Float = (gameTime - since).coerceIn(0, 10_000) + partialTicks

    /** How far its head is let down, from 0 to 1. */
    fun down(time: Float): Float = if (job == null) 0f else ((time - MOVE_TICKS + 3) / 4).coerceIn(0f, 1f) * ((WORK_TICKS + 4 - time) / 4).coerceIn(0f, 1f)

    fun works(time: Float): Boolean = job != null && time >= MOVE_TICKS - 2 && time < WORK_TICKS

    fun reach(what: FieldJob?, x: Int, z: Int, gameTime: Long) {
        val age = age(gameTime, 0f)
        fromX = x(age)
        fromZ = z(age)
        toX = x.toFloat()
        toZ = z.toFloat()
        since = gameTime
        job = what
    }

    fun tick(level: Level, foot: BlockPos) {
        val age = age(level.gameTime, 0f)
        if (job == null) return
        if (age > IDLE_TICKS) return reach(null, 0, HOME.toInt(), level.gameTime)
        if (!works(age) || level.random.nextInt(2) != 0) return
        val around = if (job == FieldJob.TEND) 1.0 else -.2
        val plot = AABB(foot).move(toX.toDouble(), 0.0, toZ.toDouble()).inflate(around, 0.0, around)
        FemtoParticles.show(level, FemtoParticles.orbiting(level.random, plot), NaniteArchetypes.GROWTH.color)
    }

    companion object {
        /** Folded up, the head hangs in front of the mast. */
        const val HOME = 1f
        private const val MOVE_TICKS = 9f
        private const val WORK_TICKS = FieldTenderState.TICKS * .9f
        private const val IDLE_TICKS = 60f
    }
}

/** A mast of three blocks, each knowing how far up it is ([FrameMultiblock.STOREY]). */
class FieldTenderBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<FieldTenderBlockEntity>(p, { IndustryContent.FIELD_TENDER_BE.get() }) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FrameMultiblock.STOREY, 0))
    }

    /** Only the foot's: it ticks for all. */
    override fun <T : BlockEntity> getTicker(level: Level, state: BlockState, type: BlockEntityType<T>): BlockEntityTicker<T>? =
        if (state.getValue(FrameMultiblock.STOREY) == 0) super.getTicker(level, state, type) else null

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FrameMultiblock.STOREY)
    }

    override fun triggerEvent(state: BlockState, level: Level, pos: BlockPos, id: Int, data: Int): Boolean = level.getBlockEntity(pos)?.triggerEvent(id, data) == true

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPES[state.getValue(FrameMultiblock.STOREY)]

    companion object {
        /** The solid parts of `FIELD_TENDER` in tools/gen_assets.py. */
        private val SHAPES = listOf(
            Shapes.or(box(1.0, 0.0, 1.0, 15.0, 4.0, 15.0), box(4.0, 4.0, 4.0, 12.0, 16.0, 12.0)),
            box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0),
            Shapes.or(box(4.0, 0.0, 4.0, 12.0, 5.0, 12.0), box(2.0, 5.0, 2.0, 14.0, 13.0, 14.0), box(5.0, 13.0, 5.0, 11.0, 16.0, 11.0)),
        )
    }
}

/** The field's seeds as a map of it, and the harvest. */
class FieldTenderMenu(containerId: Int, inventory: Inventory, be: FieldTenderBlockEntity?) : FemtoMenu<FieldTenderBlockEntity>(IndustryContent.FIELD_TENDER_MENU.get(), containerId, inventory, be) {
    @JvmField
    var battery = EnergyView()
    var progress = 0.0
    var waiting: List<Component> = listOf()
    var harvested = 0
    var size = FieldTenderState.SIZES.first()
    var tends = true
    var marked = true

    override val hives: MachineHives? = be?.let { MachineHives(this, it) }

    init {
        val storage = be?.storage ?: IItemStorage.Empty
        addStorageSlots(storage, 34, 18, columns = 3, count = if (be == null) 0 else FieldTenderState.PARTS)
        addStorageSlots(storage, 112, 18, columns = 3, first = FieldTenderState.PARTS, count = if (be == null) 0 else FieldTenderState.OUTPUTS, output = true)
        addPlayerInventorySlots(inventory, y = HEIGHT - 82)
        if (be != null) {
            battery = syncEnergy { be.battery }
            addSync(MenuSyncs.double({ be.state()?.progressFraction() ?: 0.0 }) { progress = it })
            addSync(MenuSync({ be.state()?.waitingFor(be.level?.gameTime ?: 0) ?: emptyList() }, { waiting = it }, WAITING))
            addSync(MenuSyncs.int({ be.state()?.harvested ?: 0 }, { harvested = it }))
            addSync(MenuSyncs.int({ be.state()?.size ?: size }, { size = it }))
            addSync(MenuSyncs.boolean({ be.state()?.tends == true }, { tends = it }))
            addSync(MenuSyncs.boolean({ be.state()?.marked == true }, { marked = it }))
        }
    }

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val state = blockEntity?.state() ?: return false
        when (action) {
            ACTION_SIZE -> state.cycleSize()
            ACTION_TEND -> state.toggleTends()
            ACTION_MARK -> state.toggleMarked()
            else -> return false
        }
        return true
    }

    companion object {
        const val ACTION_SIZE = 0
        const val ACTION_TEND = 1
        const val ACTION_MARK = 2

        /** The screen's: a line taller than most, for what it waits for. */
        const val HEIGHT = 178
    }
}
