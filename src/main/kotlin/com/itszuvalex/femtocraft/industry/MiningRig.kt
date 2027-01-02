package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.Weave
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FemtoServerConfig
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.hive.FragHiveLinks
import com.itszuvalex.femtocraft.hive.HiveMachine
import com.itszuvalex.femtocraft.hive.MachineHives
import com.itszuvalex.femtocraft.hive.NaniteBoost
import com.itszuvalex.femtocraft.host.NaniteArchetypes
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
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.storage.ItemStorageSlice
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.SidedItemStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragItemAutoIO
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import com.itszuvalex.itszulib.menu.EnergyView
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.itszulib.menu.MenuSyncs
import com.itszuvalex.itszulib.util.Task
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.common.Tags
import net.neoforged.neoforge.common.util.FakePlayerFactory
import net.neoforged.neoforge.event.level.block.BreakBlockEvent
import kotlin.math.ceil

/**
 * What a mining rig works with (DECISIONS D41): a head made in a lattice pit ([com.itszuvalex.femtocraft.arts.Grids.MINING_HEAD]), of which each node
 * that woke does one of these.
 */
object MiningHeads {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    /** What a mining head can be made of in a pit, and heads that may lack something still. */
    @JvmField val TAKES_MINING_HEAD: TagKey<Item> = TagKey.create(Registries.ITEM, id("takes_mining_head"))

    // AI-DESIGN: mining-rig
    /** Reaches [WIDE] blocks out instead of [REACH]. */
    @JvmField val WIDE_HEAD = Weaves.register(Weave(id("wide_head"), null))

    /** Ores take two thirds of the time. */
    @JvmField val QUICK_HEAD = Weaves.register(Weave(id("quick_head"), null))

    /** Ores come up as they are, which a crystallizer makes more of than of raw ore. */
    @JvmField val WHOLE_HEAD = Weaves.register(Weave(id("whole_head"), null))

    const val REACH = 8
    const val WIDE = 12

    fun init() {}

    fun isHead(stack: ItemStack): Boolean = stack.`is`(ArtsContent.MINING_HEAD.get())

    fun reach(head: ItemStack): Int = if (Weaves.has(head, WIDE_HEAD.id)) WIDE else REACH

    fun speed(head: ItemStack): Double = if (Weaves.has(head, QUICK_HEAD.id)) 1.5 else 1.0
}

/** Which ores a rig takes, and what it leaves. */
object Mining {
    /** Ores that rigs leave alone. */
    @JvmField val SPARED: TagKey<Block> = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Femtocraft.ID, "mining_rig_spares"))

    fun isOre(state: BlockState): Boolean = state.`is`(Tags.Blocks.ORES) && !state.hasBlockEntity() && !state.`is`(SPARED)

    /** What strip mining takes: all but fluids, machines and what is spared. */
    fun isGround(state: BlockState): Boolean = !state.isAir && !state.liquid() && !state.hasBlockEntity() && !state.`is`(SPARED)

    fun takes(state: BlockState, strip: Boolean): Boolean = if (strip) isGround(state) else isOre(state)

    /** The rock an [ore] sits in, which stays. */
    fun rock(ore: BlockState): BlockState = when {
        ore.`is`(Tags.Blocks.ORES_IN_GROUND_DEEPSLATE) -> Blocks.DEEPSLATE
        ore.`is`(Tags.Blocks.ORES_IN_GROUND_NETHERRACK) -> Blocks.NETHERRACK
        else -> Blocks.STONE
    }.defaultBlockState()

    /** What comes up of the [ore] at [pos]. */
    fun drops(level: ServerLevel, pos: BlockPos, ore: BlockState, whole: Boolean): List<ItemStack> {
        val tool = ItemStack(Items.NETHERITE_PICKAXE)
        if (whole) tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1)
        return Block.getDrops(ore, level, pos, null, null, tool)
    }
}

/**
 * Takes the ores out of the ground below it (DECISIONS D41): nanites seep down, bring up one ore after another and leave the rock, so that the land stays whole.
 * It looks at a few blocks a tick, layer by layer from the top, in chunks that are loaded, and rests once it has been over all of it. It takes power and Industry
 * nanites, and does nothing without a head ([MiningHeads]).
 *
 * Switched to [strip], it takes everything and leaves a pit, if the server's owner lets it ([FemtoServerConfig.STRIP_MINING]).
 */
class MiningRigBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(IndustryContent.MINING_RIG_BE.get(), pos, state), HiveMachine {
    @JvmField
    val inventory: ItemStorageArray = object : ItemStorageArray(1 + OUTPUTS, {
        markDirty()
        blocked = false
    }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = index == HEAD && (stack.isEmpty() || MiningHeads.isHead(stack.toMinecraft()))
        override fun maxStackSize(index: Int): Int = if (index == HEAD) 1 else super.maxStackSize(index)
    }

    @JvmField
    val outputs: IItemStorage = ItemStorageSlice(inventory, IntArray(OUTPUTS) { 1 + it })

    @JvmField
    val battery = PowerBattery(BATTERY_SIZE) { markDirty() }

    @JvmField
    val boost = NaniteBoost(NaniteArchetypes.INDUSTRY.id) { markDirty() }

    @JvmField
    val hiveLinks = FragHiveLinks(listOf(boost.archetype)) { boost.tank.amount > 0 }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { TRANSFER_RATE })

    @JvmField
    val task = Task(0.0, TICKS)

    /** The ore being taken, if any. */
    var target: BlockPos? = null
        private set

    private var speed = 1.0

    /** How many blocks of the area it has looked at. */
    var cursor = 0
        private set

    /** Whether this pass found anything to take. */
    private var found = false

    /** The game time until which it rests, having found nothing in a whole pass. */
    var rests = 0L
        private set

    /** Blocks taken, for the screen. */
    var mined = 0
        private set

    /** It has too few nanites for the ore it found. */
    private var short = false

    /** The reach it has been searching with. */
    private var searched = MiningHeads.REACH

    /** Whether a player switched it to strip mining, which may not be allowed: [stripping]. */
    var strip = false
        private set

    /** Whether it was strip mining while it searched. */
    private var searchedStrip = false

    val stripping: Boolean get() = strip && FemtoServerConfig.stripMining()

    /** What came up does not fit, until something changes. */
    private var blocked = false

    val head: ItemStack get() = inventory.get(HEAD).toMinecraft()

    /** The layer it looks at. */
    val depth: Int get() = blockPos.y - 1 - cursor / area(searched)

    override fun boost(): NaniteBoost = boost
    override fun hiveLinks(): FragHiveLinks = hiveLinks

    init {
        val items = mapOf(ProcessingMachineBlockEntity.NONE to IItemStorage.Empty, ProcessingMachineBlockEntity.OUTPUT to outputs)
        fragList.addFragment(FragSidedConfiguration("ItemConfig", SidedItemStorageConfiguration({ ProcessingMachineBlockEntity.OUTPUT }, items) { Direction.NORTH }, Modules.ITEM_STORAGE_CONFIGURABLE))
        fragList.addItemStorage(FragItemStorage(inventory))
        fragList.addInternalFragment(FragDropInventory(inventory))
        fragList.addTickableFragment(FragItemAutoIO())
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER) { TRANSFER_RATE })
        fragList.addFragment(FragSidedConfiguration("NaniteConfig", SidedNaniteStorageConfiguration({ NANITES }, mapOf(ProcessingMachineBlockEntity.NONE to INaniteTank.EMPTY, NANITES to boost.tank)) { Direction.NORTH }, NaniteModules.NANITE_STORAGE_CONFIGURABLE))
        fragList.addFragment(FragNaniteTank(boost.tank, persist = false))
        fragList.addTickableFragment(FragNaniteAutoIO())
        fragList.addTickableFragment(hiveLinks)
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.mining_rig"), { id, inv, _ -> MiningRigMenu(id, inv, this) }))
        fragList.addInternalFragment(FragData("Rig", FragData.LEVEL, { _, o ->
            boost.serialize(o)
            task.serialize(o.child("Task"))
            target?.let { o.store("Target", BlockPos.CODEC, it) }
            o.putDouble("Speed", speed)
            o.putInt("Cursor", cursor)
            o.putInt("Reach", searched)
            o.putBoolean("Strip", strip)
            o.putBoolean("SearchedStrip", searchedStrip)
            o.putBoolean("Found", found)
            o.putLong("Rests", rests)
            o.putInt("Mined", mined)
        }, { _, i ->
            boost.deserialize(i)
            i.child("Task").ifPresent(task::deserialize)
            target = i.read("Target", BlockPos.CODEC).orElse(null)
            speed = i.getDoubleOr("Speed", 1.0)
            cursor = i.getIntOr("Cursor", 0)
            searched = i.getIntOr("Reach", MiningHeads.REACH)
            strip = i.getBooleanOr("Strip", false)
            searchedStrip = i.getBooleanOr("SearchedStrip", false)
            found = i.getBooleanOr("Found", false)
            rests = i.getLongOr("Rests", 0)
            mined = i.getIntOr("Mined", 0)
        }))
    }

    override fun onPlaced(placer: LivingEntity?, stack: ItemStack) {
        if (isServer) (placer as? Player)?.let { hiveLinks.claim(it.uuid) }
    }

    /** Switches strip mining on or off; on only where it is allowed. */
    fun toggleStrip() {
        if (!strip && !FemtoServerConfig.stripMining()) return
        strip = !strip
        blocked = false
        markDirty()
    }

    fun progressFraction(): Double = if (target == null) 0.0 else task.fraction(0.0)

    /** What it lacks, as a machine's ([ProcessingMachineBlockEntity.waitingFor]). */
    fun waitingFor(): List<Component> = when {
        head.isEmpty -> no(Component.translatable("item.femtocraft.mining_head"), "gui.femtocraft.mining_rig.no_head")
        blocked -> listOf(Component.translatable("gui.femtocraft.mining_rig.full"), Component.translatable("gui.femtocraft.mining_rig.full.tip"))
        target == null && (short || !hasNanites()) -> no(Component.translatable("gui.femtocraft.machine.nanites", NaniteArchetypes.INDUSTRY.displayName), "gui.femtocraft.machine.no_nanites")
        isResting() -> listOf(Component.translatable("gui.femtocraft.mining_rig.done"), Component.translatable("gui.femtocraft.mining_rig.done.tip"))
        else -> emptyList()
    }

    private fun no(what: Component, how: String) = listOf<Component>(Component.translatable("gui.femtocraft.machine.no", what), Component.translatable(how))

    private fun hasNanites() = boost.tank.amount > 0

    /** A head that reaches further finds more, and so may another way of mining, so it does not wait for those. */
    private fun isResting() = (level?.gameTime ?: 0) < rests && MiningHeads.reach(head) <= searched && stripping == searchedStrip

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        if (head.isEmpty || blocked) return
        val at = target
        if (at == null) {
            if (hasNanites() && !isResting()) search(level)
            return
        }
        if (!task.completed(0.0)) {
            if (task.contributeFrom(battery, speed - 1, 0.0) > 0) markDirty()
            if (!task.completed(0.0)) return
        }
        bringUp(level, at)
    }

    /** Looks at the next [LOOKS] blocks, or until there is one to take. Sections of a chunk that have none are passed over whole layers at a time. */
    private fun search(level: ServerLevel) {
        val reach = MiningHeads.reach(head)
        val area = area(reach)
        val side = 2 * reach + 1
        val strip = stripping
        if (reach != searched || strip != searchedStrip) {
            cursor = 0
            rests = 0
        }
        searched = reach
        searchedStrip = strip
        val top = blockPos.y - 1
        val at = BlockPos.MutableBlockPos()
        var section = Long.MIN_VALUE
        var hasAny = false
        for (i in 0 until LOOKS) {
            val y = top - cursor / area
            if (y < level.minY) return endPass(level)
            val inLayer = cursor++ % area
            at.set(blockPos.x - reach + inLayer % side, y, blockPos.z - reach + inLayer / side)
            val here = SectionPos.asLong(at)
            if (here != section) {
                section = here
                // What is not loaded is left for the next pass.
                hasAny = level.isLoaded(at) && level.getChunkAt(at).getSection(level.getSectionIndex(y)).let { !it.hasOnlyAir() && it.maybeHas { state -> Mining.takes(state, strip) } }
            }
            if (!hasAny) continue
            val state = level.getBlockState(at)
            if (Mining.takes(state, strip) && state.getDestroySpeed(level, at) >= 0) return begin(level, at.immutable(), state)
        }
        markDirty()
    }

    private fun endPass(level: ServerLevel) {
        cursor = 0
        if (!found) rests = level.gameTime + REST_TICKS
        found = false
        markDirty()
    }

    private fun begin(level: ServerLevel, at: BlockPos, block: BlockState) {
        val hardness = block.getDestroySpeed(level, at)
        val isOre = Mining.isOre(block)
        val ticks = ceil(if (isOre) TICKS * maxOf(1f, hardness / ORE_HARDNESS) else GROUND_TICKS * maxOf(1f, hardness / GROUND_HARDNESS)).toInt()
        // Nanites are only shown coming for ores: plain ground goes too fast for that.
        val paid = boost.start(ticks * NANITE_RATE, hiveLinks, level.takeIf { isOre }, blockPos)
        // Without enough for this one it waits for more, and looks here again.
        short = paid == 1.0
        if (short) {
            cursor--
            return
        }
        task.reset()
        task.minTicks = ticks
        task.baseGoal = (ticks * POWER_PER_TICK).toDouble()
        speed = paid * MiningHeads.speed(head)
        target = at
        markDirty()
    }

    private fun bringUp(level: ServerLevel, at: BlockPos) {
        // It may be gone, or somebody may not want it taken, by now.
        if (!level.isLoaded(at)) return
        val block = level.getBlockState(at)
        val isOre = Mining.isOre(block)
        val strip = stripping
        val miner = FakePlayerFactory.getMinecraft(level)
        if (!Mining.takes(block, strip) || NeoForge.EVENT_BUS.post(BreakBlockEvent(level, at, block, miner)).isCanceled) return done()
        val drops = Mining.drops(level, at, block, Weaves.has(head, MiningHeads.WHOLE_HEAD.id))
        val room = MutableList(OUTPUTS) { outputs.get(it).toMinecraft().copy() }
        if (!Autocrafter.fitsInto(room, drops)) {
            blocked = true
            return
        }
        // Rock in place of an ore changes nothing around it; a hole does, and keeps the water that was in a block.
        if (strip) level.setBlock(at, block.fluidState.createLegacyBlock(), Block.UPDATE_ALL) else level.setBlock(at, Mining.rock(block), Block.UPDATE_CLIENTS)
        for (i in room.indices) if (!ItemStack.matches(room[i], outputs.get(i).toMinecraft())) inventory.setSlot(1 + i, IItemStack.of(room[i]))
        mined++
        found = true
        if (!isOre) return done()
        // They come up out of the ground around it.
        val angle = level.random.nextDouble() * Math.PI * 2
        val from = Vec3(blockPos.x + .5 + Math.cos(angle) * SEEP, blockPos.y + .05, blockPos.z + .5 + Math.sin(angle) * SEEP)
        FemtoParticles.naniteFlow(level, from, blockPos.center, NaniteArchetypes.INDUSTRY.color, MOTES)
        done()
    }

    private fun done() {
        target = null
        task.reset()
        markDirty()
    }

    companion object {
        const val HEAD = 0
        const val OUTPUTS = 9
        private const val NANITES = "Tank"
        private const val SEEP = 1.6
        private const val MOTES = 4

        /** Blocks looked at in a tick without work. */
        const val LOOKS = 64
        private const val ORE_HARDNESS = 3f
        private const val GROUND_HARDNESS = 1.5f

        // AI-DESIGN: mining-rig
        const val BATTERY_SIZE = 5000.0
        const val TRANSFER_RATE = 50.0

        /** For an ore as hard as iron's; harder ones take longer. */
        const val TICKS = 100
        const val POWER_PER_TICK = 10

        /** For ground as hard as stone, while strip mining. */
        const val GROUND_TICKS = 10

        /** How many times as many nanites it takes as another machine does in the same time. */
        const val NANITE_RATE = 4

        /** How long it rests once there was nothing left. */
        const val REST_TICKS = 20L * 60 * 10

        @JvmField
        val TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "mechanical_precision")

        /** The blocks in a layer. */
        fun area(reach: Int): Int = (2 * reach + 1) * (2 * reach + 1)
    }
}

class MiningRigBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<MiningRigBlockEntity>(p, { IndustryContent.MINING_RIG_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    companion object {
        private val SHAPE: VoxelShape = Shapes.or(box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0), box(5.0, 3.0, 5.0, 11.0, 10.0, 11.0), box(0.0, 10.0, 0.0, 16.0, 13.0, 16.0), box(3.0, 13.0, 3.0, 13.0, 16.0, 13.0))
    }
}

/** The rig's head, what came up, and where it is. */
class MiningRigMenu(containerId: Int, inventory: Inventory, be: MiningRigBlockEntity?) : FemtoMenu<MiningRigBlockEntity>(IndustryContent.MINING_RIG_MENU.get(), containerId, inventory, be) {
    @JvmField
    var battery = EnergyView()
    var progress = 0.0
    var waiting: List<Component> = listOf()
    var depth = 0
    var mined = 0
    var strip = false
    var stripAllowed = false

    override val hives: MachineHives? = be?.let { MachineHives(this, it) }

    init {
        val storage = be?.inventory ?: IItemStorage.Empty
        addStorageSlots(storage, 30, 18, count = if (be == null) 0 else 1, hint = ItemStack(ArtsContent.MINING_HEAD.get()))
        addStorageSlots(storage, 112, 18, columns = 3, first = 1, count = if (be == null) 0 else MiningRigBlockEntity.OUTPUTS, output = true)
        addPlayerInventorySlots(inventory)
        if (be != null) {
            battery = syncEnergy { be.battery }
            addSync(MenuSyncs.double(be::progressFraction) { progress = it })
            addSync(MenuSync(be::waitingFor, { waiting = it }, WAITING))
            addSync(MenuSyncs.int({ be.depth }, { depth = it }))
            addSync(MenuSyncs.int({ be.mined }, { mined = it }))
            addSync(MenuSyncs.boolean({ be.strip }, { strip = it }))
            addSync(MenuSyncs.boolean(FemtoServerConfig::stripMining) { stripAllowed = it })
        }
    }

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        if (action != ACTION_STRIP) return false
        blockEntity?.toggleStrip()
        return true
    }

    companion object {
        const val ACTION_STRIP = 0
    }
}
