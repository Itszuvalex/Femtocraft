package com.itszuvalex.femtocraft.panel

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.computation.ComputationModules
import com.itszuvalex.femtocraft.computation.ComputationNetwork
import com.itszuvalex.femtocraft.computation.FragComputationLeaf
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoHorizontalEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.FragExpose
import com.itszuvalex.femtocraft.logistics.ILogisticsReader
import com.itszuvalex.femtocraft.logistics.LogisticsModules
import com.itszuvalex.femtocraft.power.FragWiredPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerModules
import com.itszuvalex.femtocraft.power.PowerNetworksView
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.wiredNetworkOf
import com.itszuvalex.femtocraft.power.wirelessNetworkOf
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.DistributionStatistics
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.itszulib.core.frag.FragMenu
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.Collections
import java.util.IdentityHashMap
import java.util.function.UnaryOperator

/**
 * An info panel (DECISIONS D42): a flat screen on a wall that shows what the block behind it knows ([PanelMode]). Conduits of
 * every kind attach to its back.
 *
 * What it costs: it takes what its network works out anyway, adds it up every tick and looks at it once a second. Items are only
 * counted while a player is near, [SLOTS_PER_TICK] slots at a time. Its chunk carries only its settings; the readings go to
 * players within [RANGE] blocks in a [PanelPayload]: everything once, then what changed, and nothing while nothing does.
 */
class InfoPanelBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PanelContent.INFO_PANEL_BE.get(), pos, state), ILogisticsReader {
    var mode = PanelMode.ITEMS
        private set
    var span = PanelSpan.MINUTE
        private set

    /** The items it counts, by cell; empty stacks for unused ones. */
    var watched: List<ItemStack> = List(PanelPayload.CELLS) { ItemStack.EMPTY }
        private set

    // What it shows: worked out on the server, and told to clients by payloads.
    var connected = false
        private set
    var flow = PanelFlow.NONE
        private set
    val history = PanelHistory()

    /** By cell; -1 while not counted yet. */
    val counts = LongArray(PanelPayload.CELLS) { -1L }

    /** Client side: goes up with every change, for what the renderer keeps ([picture]). */
    var revision = 0
        private set

    /** Client side: what the renderer made of the readings. */
    var picture: Any? = null

    init {
        fragList.addFragment(FragComputationLeaf({ it == back }) { null })
        fragList.addFragment(FragWiredPowerLeafNode({ NO_BATTERY }, PowerStorageNodeType.NONE, connects = { it == back }) { 0.0 })
        fragList.addFragment(FragExpose("LogisticsReader", LogisticsModules.READER) { this })
        fragList.addInternalFragment(FragData("Panel", FragData.LEVEL_AND_DESCRIPTION, { scope, o ->
            o.putString(MODE_KEY, mode.name)
            o.putString(SPAN_KEY, span.name)
            o.store(WATCHED_KEY, ItemStack.OPTIONAL_CODEC.listOf(), watched)
            // Someone is being sent this block anew, and knows none of its readings.
            if (scope == NBTSerializationScope.DESCRIPTION) viewers.clear()
        }, { _, i ->
            mode = PanelMode.entries.firstOrNull { it.name == i.getStringOr(MODE_KEY, "") } ?: PanelMode.ITEMS
            span = PanelSpan.entries.firstOrNull { it.name == i.getStringOr(SPAN_KEY, "") } ?: PanelSpan.MINUTE
            val stacks = i.read(WATCHED_KEY, ItemStack.OPTIONAL_CODEC.listOf()).orElse(emptyList())
            watched = List(PanelPayload.CELLS) { stacks.getOrNull(it) ?: ItemStack.EMPTY }
            revision++
        }))
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.info_panel"), { id, inv, _ -> InfoPanelMenu(id, inv, this) }))
    }

    /** The side on the wall, where it reads. */
    val back: Direction get() = HorizontalFacing.front(blockState).opposite

    override fun readsLogistics(face: Direction): Boolean = face == back

    // --- Settings ------------------------------------------------------------------------------------------------------

    fun setMode(mode: PanelMode) {
        if (mode == this.mode) return
        this.mode = mode
        restart()
    }

    fun setSpan(span: PanelSpan) {
        if (span == this.span) return
        this.span = span
        restart()
    }

    /** Watches one of [stack] in [cell] (nothing, if it is empty). */
    fun watch(cell: Int, stack: ItemStack) {
        if (cell !in watched.indices) return
        watched = watched.toMutableList().also { it[cell] = stack.copyWithCount(if (stack.isEmpty) 0 else 1) }
        restart()
    }

    private fun restart() {
        history.clear()
        sum.take()
        spanSum.take()
        seconds = 0
        flow = PanelFlow.NONE
        counts.fill(-1)
        counter = null
        source = null
        connected = false
        soon = true
        sync()
    }

    // --- Reading (server) ----------------------------------------------------------------------------------------------

    private val sum = FlowSum()

    /** Since the graph's last point. */
    private val spanSum = FlowSum()
    private var seconds = 0
    private var counter: ItemCounter? = null

    /** Adds what the network did last tick to [sum]; looked up once a second. */
    private var source: (() -> Unit)? = null

    /** Whether to look at the next tick instead of the next second. */
    private var soon = true

    /** Whom [send] told everything, and what it told them last. */
    private val viewers: MutableSet<ServerPlayer> = Collections.newSetFromMap(IdentityHashMap())
    private var told: PanelPayload? = null

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        source?.invoke()
        counter?.let { if (it.step(SLOTS_PER_TICK)) finish(it, level) }
        if (!soon && (level.gameTime + blockPos.hashCode()) % SECOND != 0L) return
        val near = playersNear(level)
        val point = if (mode.isFlow) second(level) else null
        if (!mode.isFlow && counter == null && near.isNotEmpty()) counter = ItemCounter.of(level, blockPos.relative(back), back.opposite, watched)
        soon = false
        send(near, point)
    }

    private fun finish(counter: ItemCounter, level: ServerLevel) {
        connected = counter.isConnected
        counter.counts.copyInto(counts)
        this.counter = null
        send(playersNear(level), null)
    }

    /** Averages the last second. @return The point it added to the graph, if the span wants one. */
    private fun second(level: ServerLevel): FloatArray? {
        val had = source != null
        if (had) flow = sum.take()
        source = if (mode == PanelMode.POWER) powerSource(level) else computationSource(level)
        connected = source != null
        if (source == null) flow = PanelFlow.NONE
        if (!had) return null
        spanSum.add(flow.supply.toDouble(), flow.used.toDouble(), 0.0, 0.0)
        if (++seconds < span.seconds) return null
        seconds = 0
        val average = spanSum.take()
        val flat = history.isFlatAt(average.supply, average.used)
        history.add(average.supply, average.used)
        return if (flat) null else floatArrayOf(average.supply, average.used)
    }

    private fun behind(level: ServerLevel): IBlockEntity? = blockPos.relative(back).let { at -> if (level.isLoaded(at)) level.getBlockEntity(at)?.let(IBlockEntity::of) else null }

    /** The wired network of a conduit, the wireless or wired network of any other block with power, or only its battery. */
    private fun powerSource(level: ServerLevel): (() -> Unit)? {
        val be = behind(level) ?: return null
        val blocks by lazy { PowerNetworksView.powerBlocks(be.toMinecraft()) }
        val statistics: DistributionStatistics? = be.getModule(PowerModules.WIRED_CONDUIT, back.opposite)?.getNetwork()?.statistics
            ?: blocks.firstNotNullOfOrNull(::wirelessNetworkOf)?.statistics
            ?: blocks.firstNotNullOfOrNull(::wiredNetworkOf)?.statistics
        if (statistics != null) return {
            val storage = statistics.dedicatedStorage > 0
            sum.add(statistics.produced, statistics.consumed, if (storage) statistics.dedicatedStored else statistics.totalStored, if (storage) statistics.dedicatedStorage else statistics.totalStorage)
        }
        val battery: IBattery = be.getModule(PowerModules.POWER_STORAGE, back.opposite) ?: return null
        return { sum.add(0.0, 0.0, battery.storage(), battery.maxStorage()) }
    }

    private fun computationSource(level: ServerLevel): (() -> Unit)? {
        val network: ComputationNetwork = behind(level)?.getModule(ComputationModules.CONDUIT, back.opposite)?.getNetwork() ?: return null
        network.watch()
        return { sum.add(network.load.available, network.statistics.consumed, network.load.demand, 0.0) }
    }

    // --- Telling players -----------------------------------------------------------------------------------------------

    private fun playersNear(level: ServerLevel): List<ServerPlayer> {
        val center = Vec3.atCenterOf(blockPos)
        return level.chunkSource.chunkMap.getPlayers(ChunkPos.containing(blockPos), false).filter { it.distanceToSqr(center) < RANGE * RANGE }
    }

    private fun send(near: List<ServerPlayer>, point: FloatArray?) {
        viewers.retainAll { one -> near.any { it === one } }
        if (near.isEmpty()) return
        val changes = changes(point)
        for (player in near) {
            val payload = if (viewers.add(player)) everything() else changes ?: continue
            FemtoNetwork.sendToPlayer(player, payload)
        }
        told = everything()
    }

    fun everything(): PanelPayload {
        val points = FloatArray(history.size * 2) { if (it % 2 == 0) history.supply(it / 2) else history.used(it / 2) }
        return PanelPayload(blockPos, true, connected, flow.takeIf { mode.isFlow }, points, if (mode.isFlow) emptyMap() else counted().associateWith { counts[it] })
    }

    /** What is different from what was [told] last, with the graph's new [point]; null if nothing is. */
    private fun changes(point: FloatArray?): PanelPayload? {
        val told = told ?: return everything()
        val flow = flow.takeIf { mode.isFlow && it != told.flow }
        val counts = if (mode.isFlow) emptyMap() else counted().filter { counts[it] != told.counts[it] }.associateWith { counts[it] }
        if (flow == null && point == null && counts.isEmpty() && connected == told.connected) return null
        return PanelPayload(blockPos, false, connected, flow, point ?: FloatArray(0), counts)
    }

    private fun counted(): List<Int> = counts.indices.filter { counts[it] >= 0 && !watched[it].isEmpty }

    /** Client side: takes in [payload]. */
    fun accept(payload: PanelPayload) {
        if (payload.full) {
            history.clear()
            counts.fill(-1)
            flow = PanelFlow.NONE
        }
        connected = payload.connected
        payload.flow?.let { flow = it }
        for (i in payload.points.indices step 2) history.add(payload.points[i], payload.points[i + 1])
        for ((cell, count) in payload.counts) if (cell in counts.indices) counts[cell] = count
        revision++
    }

    companion object {
        private const val MODE_KEY = "Mode"
        private const val SPAN_KEY = "Span"
        private const val WATCHED_KEY = "Watched"
        private const val SECOND = 20
        private const val SLOTS_PER_TICK = 256

        /** How near a player must be for the panel to be drawn and its readings sent. */
        // AI-DESIGN: info-panels
        const val RANGE = 32.0

        private val NO_BATTERY: IBattery = PowerBattery(0.0) {}
    }
}

class InfoPanelBlock(properties: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<InfoPanelBlockEntity>(properties, { PanelContent.INFO_PANEL_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPES.getValue(HorizontalFacing.front(state))

    companion object {
        private val SHAPES = mapOf(
            Direction.NORTH to box(0.0, 0.0, 12.0, 16.0, 16.0, 16.0), Direction.SOUTH to box(0.0, 0.0, 0.0, 16.0, 16.0, 4.0),
            Direction.WEST to box(12.0, 0.0, 0.0, 16.0, 16.0, 16.0), Direction.EAST to box(0.0, 0.0, 0.0, 4.0, 16.0, 16.0),
        )
    }
}

/** An info panel's settings. Cells are set by clicking them with an item, which stays in the hand. */
class InfoPanelMenu(containerId: Int, inventory: Inventory, be: InfoPanelBlockEntity?) :
    FemtoMenu<InfoPanelBlockEntity>(PanelContent.INFO_PANEL_MENU.get(), containerId, inventory, be) {
    init {
        addPlayerInventorySlots(inventory)
    }

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val be = blockEntity ?: return false
        when (action) {
            ACTION_MODE -> be.setMode(PanelMode.entries.getOrNull(data) ?: return false)
            ACTION_SPAN -> be.setSpan(be.span.next())
            ACTION_CELL -> if (data in be.watched.indices) be.watch(data, carried) else return false
            else -> return super.handleAction(player, action, data)
        }
        return true
    }

    companion object {
        const val ACTION_MODE = 0
        const val ACTION_SPAN = 1
        const val ACTION_CELL = 2
    }
}

object PanelContent {
    private val R = FemtoRegistries

    @JvmField
    val INFO_PANEL = R.BLOCKS.registerBlock("info_panel", ::InfoPanelBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion() })
        .also { R.ITEMS.registerSimpleBlockItem("info_panel", it) }

    @JvmField
    val INFO_PANEL_BE = R.blockEntity("info_panel", ::InfoPanelBlockEntity, INFO_PANEL::get)

    @JvmField
    val INFO_PANEL_MENU = R.blockMenu<InfoPanelBlockEntity, InfoPanelMenu>("info_panel", ::InfoPanelMenu)

    fun init() {
        FemtoNetwork.toClient(PanelPayload.TYPE, PanelPayload.STREAM_CODEC) { payload, context ->
            (context.player().level().getBlockEntity(payload.pos) as? InfoPanelBlockEntity)?.accept(payload)
        }
    }
}
