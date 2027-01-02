package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.logistics.DynamicNaniteTank
import com.itszuvalex.femtocraft.logistics.MultiblockSidedNaniteStorageConfiguration
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.MultiblockInstance
import com.itszuvalex.itszulib.core.frag.FragMultiblockTickable
import com.itszuvalex.itszulib.api.multiblock.MultiblockSidedItemStorageConfiguration
import com.itszuvalex.itszulib.api.storage.DynamicIBattery
import com.itszuvalex.itszulib.api.storage.DynamicIItemStorage
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import io.netty.buffer.ByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.neoforged.neoforge.network.PacketDistributor
import com.itszuvalex.femtocraft.core.ResearchBlockItem
import com.itszuvalex.femtocraft.core.ZoneView
import com.itszuvalex.femtocraft.core.Zones
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.core.registries.BuiltInRegistries
import java.util.IdentityHashMap
import com.mojang.serialization.Codec
import com.itszuvalex.itszulib.api.filter.ResourceFilter
import com.itszuvalex.itszulib.api.filter.FilterMode
import com.itszuvalex.itszulib.api.filter.FilterKinds
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.entity.BlockEntity
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.Weave
import com.itszuvalex.femtocraft.arts.Weaves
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
 * A rig's list of what to take or to leave ([filter]). An entry stands for its own block, and one that is an ore or comes of one (raw iron, a diamond) for every
 * ore of that kind, whatever rock it is in: both are in `c:ores/<kind>`.
 */
class MiningList(val filter: ResourceFilter<ItemStack> = ResourceFilter(FilterKinds.ITEM, SIZE, matchComponents = false)) {
    private val listed = filter.listed()
    private val kinds = listed.flatMapTo(HashSet(), ::kinds)
    private val known = IdentityHashMap<Block, Boolean>()

    fun passes(state: BlockState): Boolean = listed.isEmpty() || known.getOrPut(state.block) { lists(state) == (filter.mode == FilterMode.ALLOW) }

    private fun lists(state: BlockState): Boolean {
        val item = state.block.asItem()
        return listed.any { it.`is`(item) } || kinds.isNotEmpty() && state.tags().anyMatch { it.location.let { id -> id.namespace == "c" && id.path.startsWith(ORES) && id.path.removePrefix(ORES) in kinds } }
    }

    companion object {
        const val SIZE = 9
        private const val ORES = "ores/"

        /** Tags (`c:raw_materials/iron`) that name the ore something comes of. */
        private val COMES_OF_ORE = listOf(ORES, "raw_materials/", "gems/", "dusts/", "ingots/")
        val CODEC: Codec<ResourceFilter<ItemStack>> = ResourceFilter.codec(FilterKinds.ITEM, SIZE)

        private fun kinds(stack: ItemStack): List<String> = stack.tags().toList().filter { it.location.namespace == "c" }
            .mapNotNull { tag -> COMES_OF_ORE.firstOrNull { tag.location.path.startsWith(it) }?.let { tag.location.path.removePrefix(it) } } +
            // Coal has no such tag.
            BuiltInRegistries.ITEM.getKey(stack.item).path
    }
}

/** What a rig works on, for those who watch: the block at [at], which was [state] when it began at [since] and takes [ticks]. */
class RigWork(val at: BlockPos, val state: BlockState, val since: Long, val ticks: Int)

/** Tells those near a rig at [rig] (its home block) that it began to take the block at [target], for [ticks]. */
data class RigWorkPayload(val rig: BlockPos, val target: BlockPos, val ticks: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<RigWorkPayload> = TYPE

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<RigWorkPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath(Femtocraft.ID, "rig_work"))

        @JvmField
        val STREAM_CODEC: StreamCodec<ByteBuf, RigWorkPayload> = StreamCodec.composite(BlockPos.STREAM_CODEC, RigWorkPayload::rig, BlockPos.STREAM_CODEC, RigWorkPayload::target, ByteBufCodecs.VAR_INT, RigWorkPayload::ticks, ::RigWorkPayload)
    }
}

/**
 * A mining rig's work (DECISIONS D41), shared by its 27 blocks: nanites seep down, bring up one ore after another and leave the rock, so that the land stays whole.
 * It looks at a few blocks a tick, layer by layer from the top, in chunks that are loaded, and rests once it has been over all of it. It takes power and Industry
 * nanites, and does nothing without a head ([MiningHeads]).
 *
 * Switched to [strip], it takes everything and leaves a pit, if the server's owner lets it ([FemtoServerConfig.STRIP_MINING]).
 *
 * Broken, it becomes one item with all it holds ([PackedState]), to be put up elsewhere.
 */
class MiningRigState(private val onChanged: Runnable) : PackedState {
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
    val battery = PowerBattery(BATTERY_SIZE, onChanged)

    @JvmField
    val boost = NaniteBoost(NaniteArchetypes.INDUSTRY.id, onChanged)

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

    /** Whether its zone is marked out for everybody near. */
    var marked = true
        private set

    /** Whether it starts with the deepest layer; a player needs [DEEP_TECHNOLOGY] to switch that on. */
    var deepest = false
        private set

    /** What it takes or leaves, of all it could. */
    var list = MiningList()
        private set

    val head: ItemStack get() = inventory.get(HEAD).toMinecraft()

    val reach: Int get() = MiningHeads.reach(head)

    /** The layer it looks at, below the blocks at [floor] and down to [bottom]. */
    fun depth(floor: Int, bottom: Int): Int = target?.y ?: layer(floor, bottom, area(searched))

    private fun layer(floor: Int, bottom: Int, area: Int) = if (deepest) bottom + cursor / area else floor - 1 - cursor / area

    private fun markDirty() = onChanged.run()

    override fun serialize(output: ValueOutput) {
        inventory.serialize(output.child("Items"))
        battery.serialize(output.child("Battery"))
        boost.serialize(output.child("Nanites"))
        task.serialize(output.child("Task"))
        target?.let { output.store("Target", BlockPos.CODEC, it) }
        output.putDouble("Speed", speed)
        output.putInt("Cursor", cursor)
        output.putInt("Reach", searched)
        output.putBoolean("Strip", strip)
        output.putBoolean("SearchedStrip", searchedStrip)
        output.putBoolean("Found", found)
        output.putLong("Rests", rests)
        output.putInt("Mined", mined)
        output.putBoolean("Marked", marked)
        output.putBoolean("Deepest", deepest)
        if (list.filter != MiningList().filter) output.store("List", MiningList.CODEC, list.filter)
    }

    override fun deserialize(input: ValueInput) {
        input.child("Items").ifPresent(inventory::deserialize)
        input.child("Battery").ifPresent(battery::deserialize)
        input.child("Nanites").ifPresent(boost::deserialize)
        input.child("Task").ifPresent(task::deserialize)
        target = input.read("Target", BlockPos.CODEC).orElse(null)
        speed = input.getDoubleOr("Speed", 1.0)
        cursor = input.getIntOr("Cursor", 0)
        searched = input.getIntOr("Reach", MiningHeads.REACH)
        strip = input.getBooleanOr("Strip", false)
        searchedStrip = input.getBooleanOr("SearchedStrip", false)
        found = input.getBooleanOr("Found", false)
        rests = input.getLongOr("Rests", 0)
        mined = input.getIntOr("Mined", 0)
        marked = input.getBooleanOr("Marked", true)
        deepest = input.getBooleanOr("Deepest", false)
        list = input.read("List", MiningList.CODEC).map(::MiningList).orElseGet(::MiningList)
    }

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) {
        // Where it was means nothing to where it goes.
        done()
        cursor = 0
        rests = 0
        found = false
        mined = 0
        PackedMultiblocks.drop(level, anchor, FrameMultiblocks.MINING_RIG, this)
    }

    override fun isPackedEmpty(): Boolean = (0 until inventory.size()).all { inventory.get(it).isEmpty() } && battery.storage() <= 0 && boost.tank.amount <= 0 && !strip && marked && !deepest && list.filter.isEmpty

    override fun describe(): List<Component> = buildList {
        if (!head.isEmpty) add(head.hoverName)
        val items = (0 until OUTPUTS).sumOf { outputs.get(it).stackSize() }
        if (items > 0) add(Component.translatable("tooltip.femtocraft.contents.mined", items))
        if (boost.tank.amount > 0) add(Component.translatable("tooltip.femtocraft.contents.nanites", boost.tank.amount, boost.tank.capacity))
    }

    /** Switches strip mining on or off; on only where it is allowed. */
    fun toggleStrip() {
        if (!strip && !FemtoServerConfig.stripMining()) return
        strip = !strip
        blocked = false
        markDirty()
    }

    fun progressFraction(): Double = if (target == null) 0.0 else task.fraction(0.0)

    fun toggleMarked() {
        marked = !marked
        markDirty()
    }

    fun toggleDeepest() {
        deepest = !deepest
        // From the other end, over what it may not have been over yet.
        cursor = 0
        markDirty()
    }

    /** Changes the list as a screen asks ([FilterActions]), with [held] in hand. */
    fun changeList(action: Int, held: ItemStack): Boolean {
        list = MiningList(list.filter.apply(action, held) ?: return false)
        // It may have passed over what it is to take now.
        cursor = 0
        rests = 0
        markDirty()
        return true
    }

    private fun takes(state: BlockState, strip: Boolean) = Mining.takes(state, strip) && list.passes(state)

    /** What it lacks, as a machine's ([ProcessingMachineBlockEntity.waitingFor]). */
    fun waitingFor(time: Long): List<Component> = when {
        head.isEmpty -> no(Component.translatable("item.femtocraft.mining_head"), "gui.femtocraft.mining_rig.no_head")
        blocked -> listOf(Component.translatable("gui.femtocraft.mining_rig.full"), Component.translatable("gui.femtocraft.mining_rig.full.tip"))
        target == null && (short || !hasNanites()) -> no(Component.translatable("gui.femtocraft.machine.nanites", NaniteArchetypes.INDUSTRY.displayName), "gui.femtocraft.machine.no_nanites")
        isResting(time) -> listOf(Component.translatable("gui.femtocraft.mining_rig.done"), Component.translatable("gui.femtocraft.mining_rig.done.tip"))
        else -> emptyList()
    }

    private fun no(what: Component, how: String) = listOf<Component>(Component.translatable("gui.femtocraft.machine.no", what), Component.translatable(how))

    private fun hasNanites() = boost.tank.amount > 0

    /** A head that reaches further finds more, and so may another way of mining, so it does not wait for those. */
    private fun isResting(time: Long) = time < rests && reach <= searched && stripping == searchedStrip

    /** A tick of the rig whose home block is [home], over the blocks around the middle of its foot. */
    fun tick(level: ServerLevel, home: MiningRigBlockEntity) {
        if (head.isEmpty || blocked) return
        val at = target
        if (at == null) {
            if (hasNanites() && !isResting(level.gameTime)) search(level, home)
            return
        }
        if (!task.completed(0.0)) {
            if (task.contributeFrom(battery, speed - 1, 0.0) > 0) markDirty()
            if (!task.completed(0.0)) return
        }
        bringUp(level, at, home)
    }

    /** Looks at the next [LOOKS] blocks, or until there is one to take. Sections of a chunk that have none are passed over whole layers at a time. */
    private fun search(level: ServerLevel, home: MiningRigBlockEntity) {
        val reach = this.reach
        val middle = home.middle
        val area = area(reach)
        val side = 2 * reach + 1
        val strip = stripping
        if (reach != searched || strip != searchedStrip) {
            cursor = 0
            rests = 0
        }
        searched = reach
        searchedStrip = strip
        val at = BlockPos.MutableBlockPos()
        var section = Long.MIN_VALUE
        var hasAny = false
        for (i in 0 until LOOKS) {
            val y = layer(middle.y, level.minY, area)
            if (y < level.minY || y >= middle.y) return endPass(level)
            val inLayer = cursor++ % area
            at.set(middle.x - reach + inLayer % side, y, middle.z - reach + inLayer / side)
            val here = SectionPos.asLong(at)
            if (here != section) {
                section = here
                // What is not loaded is left for the next pass.
                hasAny = level.isLoaded(at) && level.getChunkAt(at).getSection(level.getSectionIndex(y)).let { !it.hasOnlyAir() && it.maybeHas { state -> takes(state, strip) } }
            }
            if (!hasAny) continue
            val state = level.getBlockState(at)
            if (takes(state, strip) && state.getDestroySpeed(level, at) >= 0) return begin(level, home, at.immutable(), state)
        }
        markDirty()
    }

    private fun endPass(level: ServerLevel) {
        cursor = 0
        if (!found) rests = level.gameTime + REST_TICKS
        found = false
        markDirty()
    }

    private fun begin(level: ServerLevel, home: MiningRigBlockEntity, at: BlockPos, block: BlockState) {
        val hardness = block.getDestroySpeed(level, at)
        val isOre = Mining.isOre(block)
        val ticks = ceil(if (isOre) TICKS * maxOf(1f, hardness / ORE_HARDNESS) else GROUND_TICKS * maxOf(1f, hardness / GROUND_HARDNESS)).toInt()
        // Nanites are only shown coming for ores: plain ground goes too fast for that.
        val paid = boost.start(ticks * NANITE_RATE, home.links, level.takeIf { isOre }, home.middle.above())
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
        home.show(level, at, ceil(ticks / speed).toInt(), isOre)
    }

    private fun bringUp(level: ServerLevel, at: BlockPos, home: MiningRigBlockEntity) {
        // It may be gone, or somebody may not want it taken, by now.
        if (!level.isLoaded(at)) return
        val block = level.getBlockState(at)
        val isOre = Mining.isOre(block)
        val strip = stripping
        val miner = FakePlayerFactory.getMinecraft(level)
        if (!takes(block, strip) || NeoForge.EVENT_BUS.post(BreakBlockEvent(level, at, block, miner)).isCanceled) return done()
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
        // They come out of the ground over where it was, and go in at the drill.
        val middle = home.middle
        val from = if (strip) at.center else Vec3(at.x + .5, home.ground(level, at.x, at.z) + .05, at.z + .5)
        FemtoParticles.naniteFlow(level, from, middle.center.add(0.0, 1.0, 0.0), NaniteArchetypes.INDUSTRY.color, MOTES)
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
        /** To start with the deepest layer. */
        val DEEP_TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "deep_boring")

        /** The blocks in a layer. */
        fun area(reach: Int): Int = (2 * reach + 1) * (2 * reach + 1)
    }
}

/**
 * A block of a mining rig (3x3x3, built from frames; [MiningRigState]). Each gives what came up and takes nanites on its outer faces, and takes power by wire; the
 * home block is its wireless power consumer and tells clients what it is at ([work]).
 */
class MiningRigBlockEntity(pos: BlockPos, state: BlockState) : FrameMachineBlockEntity<MiningRigState>(IndustryContent.MINING_RIG_BE.get(), pos, state, { FrameMultiblocks.MINING_RIG }), HiveMachine {
    @JvmField
    val storage: IItemStorage = DynamicIItemStorage { state()?.inventory ?: IItemStorage.Empty }

    @JvmField
    val battery: IBattery = DynamicIBattery { state()?.battery ?: IBattery.Empty }

    @JvmField
    val nanites: INaniteTank = DynamicNaniteTank { state()?.boost?.tank }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { MiningRigState.TRANSFER_RATE }, active = { isHome })

    /** The home block's are the rig's. */
    val links = FragHiveLinks(listOf(NaniteArchetypes.INDUSTRY.id), { isHome }) { nanites.amount > 0 }

    override fun boost(): NaniteBoost? = state()?.boost
    override fun hiveLinks(): FragHiveLinks? = home()?.links

    /** The rig's home block, from any of its blocks. */
    fun home(): MiningRigBlockEntity? = homeEntity<MiningRigBlockEntity>()

    private var wrapped: ILevel? = null

    /** Kept, as it is asked for often. */
    private fun iLevel(): ILevel? = wrapped ?: level?.let(ILevel::of)?.also { wrapped = it }

    /** Of the home block: the block in the middle of the rig's foot, which the zone is centred on. */
    val middle: BlockPos get() = blockPos.offset(1, 0, 1)

    // What clients know of it, on the home block.
    private class View(val reach: Int, val strip: Boolean, val marked: Boolean, val ready: Boolean)

    private var view = View(MiningHeads.REACH, false, true, false)

    /** What it is at. On a client it is there as long as the block is. */
    var work: RigWork? = null
        private set

    private var shown = 0L

    val viewReach: Int get() = view.reach
    val viewStrip: Boolean get() = view.strip

    /** Whether its zone is to be marked out: it has a head, and nobody turned that off. */
    val viewMarked: Boolean get() = view.marked && view.ready

    /** On a client: the markers of its zone. */
    val zone = ZoneView()

    init {
        addFrameMachineFragments("block.femtocraft.mining_rig") { id, inv -> MiningRigMenu(id, inv, this) }
        val outputs = DynamicIItemStorage { state()?.outputs ?: IItemStorage.Empty }
        fragList.addFragment(FragSidedConfiguration<SidedItemStorageConfiguration>("ItemConfig",
            MultiblockSidedItemStorageConfiguration(::iLevel, { blockPos }, part, NONE, { OUTPUT }, mapOf(NONE to IItemStorage.Empty, OUTPUT to outputs), { Direction.NORTH }),
            Modules.ITEM_STORAGE_CONFIGURABLE))
        fragList.addItemStorage(FragItemStorage(storage, persist = false))
        fragList.addTickableFragment(FragItemAutoIO({ if (isHome) FragItemAutoIO.TICKS_DEFAULT else 1 }))
        fragList.addFragment(FragPowerStorage({ battery }, persist = false))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER) { MiningRigState.TRANSFER_RATE })
        fragList.addFragment(FragSidedConfiguration<SidedNaniteStorageConfiguration>("NaniteConfig",
            MultiblockSidedNaniteStorageConfiguration(::iLevel, { blockPos }, part, NONE, { NANITES }, mapOf(NONE to INaniteTank.EMPTY, NANITES to nanites), { Direction.NORTH }),
            NaniteModules.NANITE_STORAGE_CONFIGURABLE))
        fragList.addFragment(FragNaniteTank(nanites, persist = false))
        fragList.addTickableFragment(FragNaniteAutoIO { if (isHome) FragNaniteAutoIO.TICKS_DEFAULT else 1 })
        fragList.addTickableFragment(links)
        fragList.addInternalFragment(FragData("RigView", setOf(NBTSerializationScope.DESCRIPTION), { _, o ->
            if (isHome) state()?.let { s ->
                o.putInt("Reach", s.reach)
                o.putBoolean("Strip", s.stripping)
                o.putBoolean("Marked", s.marked)
                o.putBoolean("Ready", !s.head.isEmpty)
                work?.takeIf { it.at == s.target }?.let {
                    o.store("Target", BlockPos.CODEC, it.at)
                    o.putInt("Ticks", it.ticks)
                }
            }
        }, { _, i ->
            view = View(i.getIntOr("Reach", MiningHeads.REACH), i.getBooleanOr("Strip", false), i.getBooleanOr("Marked", true), i.getBooleanOr("Ready", false))
            zone.changed()
            i.read("Target", BlockPos.CODEC).ifPresent { if (work?.at != it) look(it, i.getIntOr("Ticks", 1)) }
        }))
        fragList.addTickableFragment(object : FragMultiblockTickable(part) {
            override fun name(): String = "Mining"
            override fun serverStructureTick(level: ILevel, instance: MultiblockInstance) {
                (level.toMinecraft() as? ServerLevel)?.let { home()?.step(it) }
            }
        })
    }

    /** A tick of the whole rig, on its home block. */
    fun step(level: ServerLevel) {
        val state = state() ?: return
        state.tick(level, this)
        if (view.reach != state.reach || view.strip != state.stripping || view.marked != state.marked || view.ready == state.head.isEmpty) {
            view = View(state.reach, state.stripping, state.marked, !state.head.isEmpty)
            markDirtyAndSync()
        }
    }

    /** The other blocks have no ticks of their own ([MiningRigBlock.getTicker]), so that a rig costs little more than a single block: now and then this one lets them move things in and out. */
    override fun serverTick() {
        leaf.refreshRegistration()
        val level = level ?: return
        if (!isHome || (level.gameTime + blockPos.hashCode()) % FragItemAutoIO.TICKS_DEFAULT != 0L) return
        val wrapped = iLevel() ?: return
        for (at in FrameMultiblocks.MINING_RIG.takenLocations(blockPos)) if (at != blockPos && level.isLoaded(at)) (level.getBlockEntity(at) as? MiningRigBlockEntity)?.let { it.tick(wrapped, at, it.blockState) }
    }

    /** Tells clients what it begins to take; of plain ground, which goes fast, only now and then. */
    fun show(level: ServerLevel, at: BlockPos, ticks: Int, isOre: Boolean) {
        work = RigWork(at, level.getBlockState(at), level.gameTime, ticks)
        if (!isOre && level.gameTime - shown < SHOW_TICKS) return
        shown = level.gameTime
        PacketDistributor.sendToPlayersTrackingChunk(level, ChunkPos.containing(blockPos), RigWorkPayload(blockPos, at, ticks))
    }

    /** On a client: it begins to take the block at [at]. */
    fun look(at: BlockPos, ticks: Int) {
        val level = level ?: return
        work = RigWork(at, level.getBlockState(at), level.gameTime, ticks)
    }

    /** The top of the ground at [x], [z] near the rig's foot, which the rig itself is not. */
    fun ground(level: Level, x: Int, z: Int): Int = if (x - blockPos.x in 0..2 && z - blockPos.z in 0..2) blockPos.y else Zones.ground(level, x, blockPos.y, z)

    companion object {
        const val NONE = "None"
        const val OUTPUT = "Output"
        private const val NANITES = "Tank"

        /** How often clients hear of plain ground being taken, at most. */
        private const val SHOW_TICKS = 10
    }
}

/** The model is a tower spanning all 27 blocks, so each block's state says which it is ([FrameMultiblock.CELL]). */
class MiningRigBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<MiningRigBlockEntity>(p, { IndustryContent.MINING_RIG_BE.get() }) {
    init {
        registerDefaultState(stateDefinition.any().setValue(FrameMultiblock.CELL, 0))
    }

    /** Only the home block's: it ticks for all. */
    override fun <T : BlockEntity> getTicker(level: Level, state: BlockState, type: BlockEntityType<T>): BlockEntityTicker<T>? =
        if (state.getValue(FrameMultiblock.CELL) == 0) super.getTicker(level, state, type) else null

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FrameMultiblock.CELL)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPES[state.getValue(FrameMultiblock.CELL)]

    companion object {
        private fun around(x0: Int, y0: Int, z0: Int, x1: Int, y1: Int, z1: Int) =
            listOf(listOf(x0, y0, z0, x1, y1, z1), listOf(48 - z1, y0, x0, 48 - z0, y1, x1), listOf(48 - x1, y0, 48 - z1, 48 - x0, y1, 48 - z0), listOf(z0, y0, 48 - x1, z1, y1, 48 - x0))

        /** The solid parts of `MINING_RIG` in tools/gen_assets.py, in sixteenths of a block over the whole rig, and the drill. */
        private val SOLID = around(0, 0, 0, 12, 5, 12) + around(12, 0, 2, 36, 3, 6) + around(2, 5, 2, 8, 40, 8) + around(8, 20, 3, 40, 23, 6) +
            listOf(listOf(0, 40, 0, 48, 44, 48), listOf(14, 44, 14, 34, 48, 34), listOf(16, 26, 16, 32, 40, 32), listOf(18, 0, 18, 30, 26, 30))

        private val SHAPES = List(27) { cell ->
            val at = listOf(cell % 3 * 16, cell / 3 % 3 * 16, cell / 9 * 16)
            SOLID.mapNotNull { box ->
                val from = (0..2).map { (box[it] - at[it]).coerceIn(0, 16).toDouble() }
                val to = (0..2).map { (box[it + 3] - at[it]).coerceIn(0, 16).toDouble() }
                if ((0..2).any { from[it] >= to[it] }) null else box(from[0], from[1], from[2], to[0], to[1], to[2])
            }.fold(Shapes.empty(), Shapes::or)
        }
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
    var marked = true
    var deepest = false
    var list = MiningList().filter

    /** The name of what it is taking, if anything. */
    var taking: List<Component> = listOf()

    override val hives: MachineHives? = be?.let { MachineHives(this, it) }

    init {
        val storage = be?.storage ?: IItemStorage.Empty
        addStorageSlots(storage, 30, 18, count = if (be == null) 0 else 1, hint = ItemStack(ArtsContent.MINING_HEAD.get()))
        addStorageSlots(storage, 112, 18, columns = 3, first = 1, count = if (be == null) 0 else MiningRigState.OUTPUTS, output = true)
        addPlayerInventorySlots(inventory)
        if (be != null) {
            battery = syncEnergy { be.battery }
            addSync(MenuSyncs.double({ be.state()?.progressFraction() ?: 0.0 }) { progress = it })
            addSync(MenuSync({ be.state()?.waitingFor(be.level?.gameTime ?: 0) ?: emptyList() }, { waiting = it }, WAITING))
            addSync(MenuSyncs.int({ be.state()?.depth(be.home()?.blockPos?.y ?: 0, be.level?.minY ?: 0) ?: 0 }, { depth = it }))
            addSync(MenuSyncs.int({ be.state()?.mined ?: 0 }, { mined = it }))
            addSync(MenuSyncs.boolean({ be.state()?.strip == true }, { strip = it }))
            addSync(MenuSyncs.boolean(FemtoServerConfig::stripMining) { stripAllowed = it })
            addSync(MenuSyncs.boolean({ be.state()?.marked == true }, { marked = it }))
            addSync(MenuSyncs.boolean({ be.state()?.deepest == true }, { deepest = it }))
            addSync(MenuSync({ be.state()?.list?.filter ?: list }, { list = it }, LIST))
            addSync(MenuSync({ listOfNotNull(be.state()?.target?.let { be.level?.getBlockState(it)?.block?.name }) }, { taking = it }, WAITING))
        }
    }

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val state = blockEntity?.state() ?: return false
        when (action) {
            ACTION_STRIP -> state.toggleStrip()
            ACTION_MARK -> state.toggleMarked()
            ACTION_DEEPEST -> if (state.deepest || ResearchBlockItem.canPlace(player, MiningRigState.DEEP_TECHNOLOGY)) state.toggleDeepest()
            ACTION_LIST -> return state.changeList(data, carried)
            else -> return false
        }
        return true
    }

    companion object {
        const val ACTION_STRIP = 0
        const val ACTION_MARK = 1
        const val ACTION_DEEPEST = 2

        /** With a [com.itszuvalex.itszulib.api.filter.FilterActions] action. */
        const val ACTION_LIST = 3
        private val LIST: StreamCodec<RegistryFriendlyByteBuf, ResourceFilter<ItemStack>> = ByteBufCodecs.fromCodecWithRegistries(MiningList.CODEC)
    }
}
