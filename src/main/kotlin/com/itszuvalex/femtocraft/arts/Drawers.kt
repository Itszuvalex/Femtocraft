package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoHorizontalEntityBlock
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.itszulib.core.IBreakContents
import com.itszuvalex.itszulib.core.frag.InternalBlockEntityFragment
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.util.RandomSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3

/** One place for one kind of microstructure, in the block [owner]. */
class StoreSlot(val owner: BlockEntity, val tank: VesselTank)

/** What plates fill and tables drink from at [pos] (DECISIONS D30): a vessel, a cartridge set down, or a drawer port with every drawer of its wall. */
class MicrostructureStore(val pos: BlockPos, val slots: List<StoreSlot>) {
    companion object {
        fun isStore(state: BlockState): Boolean = state.`is`(ArtsContent.DRAWER_PORT) || state.`is`(ArtsContent.VESSEL) || state.`is`(ArtsContent.CARTRIDGE)

        /** The store at [pos], which is loaded and is [state]; null if there is none. */
        fun at(level: Level, pos: BlockPos, state: BlockState): MicrostructureStore? {
            if (state.`is`(ArtsContent.DRAWER_PORT)) return MicrostructureStore(pos.immutable(), DrawerWalls.drawers(level, pos).flatMap { be -> be.tanks.map { StoreSlot(be, it) } })
            if (!isStore(state)) return null
            val be = level.getBlockEntity(pos) ?: return null
            val tank = (be as? VesselBlockEntity)?.tank ?: (be as? CartridgeBlockEntity)?.tank ?: return null
            return MicrostructureStore(be.blockPos, listOf(StoreSlot(be, tank)))
        }

        /** The stores within [radius] blocks of [center] in every direction, the nearest first. */
        fun near(level: Level, center: BlockPos, radius: Int): List<MicrostructureStore> =
            BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))
                .mapNotNull { if (level.isLoaded(it)) at(level, it, level.getBlockState(it)) else null }.sortedBy { it.pos.distSqr(center) }
    }
}

/** Drawers and ports that touch are one wall, whichever way they face. */
object DrawerWalls {
    // AI-DESIGN: arts-numbers
    /** Blocks a wall may have; those farther from the port are left out. */
    const val MAX_BLOCKS = 256

    fun isPart(state: BlockState): Boolean = state.`is`(ArtsContent.DRAWERS) || state.`is`(ArtsContent.DRAWER_PORT)

    /** The drawers of the wall that [from] is part of, the nearest (along the wall) first. */
    fun drawers(level: Level, from: BlockPos): List<DrawersBlockEntity> {
        val seen = linkedSetOf(from.immutable())
        val queue = ArrayDeque(seen)
        while (queue.isNotEmpty() && seen.size < MAX_BLOCKS) {
            val at = queue.removeFirst()
            for (d in Direction.entries) {
                val next = at.relative(d)
                if (seen.size < MAX_BLOCKS && next !in seen && level.isLoaded(next) && isPart(level.getBlockState(next))) {
                    seen += next
                    queue += next
                }
            }
        }
        return seen.mapNotNull { level.getBlockEntity(it) as? DrawersBlockEntity }
    }
}

/** Saves drawers' [tanks], sends them to clients and keeps them on the broken block's item. */
class FragDrawers(val tanks: List<VesselTank>) : InternalBlockEntityFragment(), IBreakContents {
    override val breakBehavior: BreakBehavior get() = BreakBehavior.KEEP
    override fun isContentEmpty(): Boolean = tanks.all { it.isBlank }
    override fun describe(): List<Component> = listOf(Component.translatable("tooltip.femtocraft.contents.microstructures", tanks.sumOf { it.amount }, tanks.sumOf { it.capacity }))
    override fun name(): String = "Drawers"
    override fun handlesScope(scope: NBTSerializationScope): Boolean = true
    override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) = tanks.forEachIndexed { i, tank -> tank.serialize(output.child("Slot$i")) }
    override fun deserialize(input: ValueInput, scope: NBTSerializationScope) = tanks.forEachIndexed { i, tank -> tank.deserialize(input.childOrEmpty("Slot$i")) }
}

/**
 * Four slots, two by two, each for one kind of microstructure like a [VesselBlockEntity] (DECISIONS D30). Drawers that touch
 * make a wall ([DrawerWalls]); a port in it is what plates and tables reach.
 */
class DrawersBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.DRAWERS_BE.get(), pos, state) {
    /** By row from the top, each from the left as seen from the front. */
    @JvmField
    val tanks: List<VesselTank> = List(SLOTS) { VesselTank(CAPACITY) { markDirtyAndSync() } }

    init {
        fragList.addInternalFragment(FragDrawers(tanks))
    }

    /** What all slots hold together. */
    fun contents(): Map<Identifier, Int> = DrawersBlockEntity.contents(listOf(this))

    companion object {
        const val SLOTS = 4

        // AI-DESIGN: arts-numbers
        /** What each slot holds. */
        const val CAPACITY = 64

        fun contents(drawers: List<DrawersBlockEntity>): Map<Identifier, Int> =
            drawers.flatMap { it.tanks }.flatMap { it.contents().entries }.groupingBy { it.key }.fold(0) { sum, e -> sum + e.value }

        /** The slot at [at] on the front of a block facing [facing]; [at] is from the block's lowest corner. */
        fun slotAt(facing: Direction, at: Vec3): Int {
            val right = facing.counterClockWise
            val across = (at.x - .5) * right.stepX + (at.z - .5) * right.stepZ
            return (if (at.y >= .5) 0 else 2) + if (across >= 0) 1 else 0
        }
    }
}

class DrawersBlock(properties: BlockBehaviour.Properties) : FemtoHorizontalEntityBlock<DrawersBlockEntity>(properties, { ArtsContent.DRAWERS_BE.get() }) {
    init {
        registerDefaultState(JOINED.fold(defaultBlockState()) { state, p -> state.setValue(p, false) })
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(UP, DOWN, LEFT, RIGHT)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState? =
        super.getStateForPlacement(context)?.let { placed ->
            Direction.entries.fold(placed) { state, d -> join(state, d, context.level.getBlockState(context.clickedPos.relative(d))) }
        }

    override fun updateShape(
        state: BlockState, level: LevelReader, ticks: ScheduledTickAccess, pos: BlockPos, directionToNeighbour: Direction,
        neighbourPos: BlockPos, neighbourState: BlockState, random: RandomSource,
    ): BlockState = join(state, directionToNeighbour, neighbourState)

    /** Whether the front's edge towards [side] runs on into [neighbour]: drawers facing the same way, or a port. */
    private fun join(state: BlockState, side: Direction, neighbour: BlockState): BlockState {
        val facing = state.getValue(HorizontalFacing.FACING)
        val edge = when (side) {
            Direction.UP -> UP
            Direction.DOWN -> DOWN
            facing.clockWise -> LEFT
            facing.counterClockWise -> RIGHT
            else -> return state
        }
        return state.setValue(edge, neighbour.`is`(ArtsContent.DRAWER_PORT) || neighbour.`is`(this) && neighbour.getValue(HorizontalFacing.FACING) == facing)
    }

    override fun mirror(state: BlockState, mirror: Mirror): BlockState {
        val turned = super.mirror(state, mirror)
        return if (mirror == Mirror.NONE) turned else turned.setValue(LEFT, state.getValue(RIGHT)).setValue(RIGHT, state.getValue(LEFT))
    }

    /** The slot that was clicked, on the front only. */
    private fun clicked(state: BlockState, level: Level, pos: BlockPos, hit: BlockHitResult): VesselTank? = clicked(state, level, pos, hit.direction, hit.location)

    fun clicked(state: BlockState, level: Level, pos: BlockPos, side: Direction, hit: Vec3): VesselTank? {
        val facing = state.getValue(HorizontalFacing.FACING)
        if (side != facing) return null
        return (level.getBlockEntity(pos) as? DrawersBlockEntity)?.tanks?.get(DrawersBlockEntity.slotAt(facing, hit.subtract(Vec3.atLowerCornerOf(pos))))
    }

    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult {
        val tank = clicked(state, level, pos, hit)
        if (tank == null || stack.isEmpty || Dissolutions.REGISTRY.of(level.registryAccess()).index.forItem(stack) == null) return super.useItemOn(stack, state, level, pos, player, hand, hit)
        return VesselTanks.label(tank, level, player, stack)
    }

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        clicked(state, level, pos, hitResult)?.let { return VesselTanks.use(it, level, player) }
        val be = level.getBlockEntity(pos) as? DrawersBlockEntity ?: return InteractionResult.PASS
        if (level is ServerLevel) player.sendOverlayMessage(
            if (be.contents().isEmpty()) Component.translatable("message.femtocraft.drawers.empty") else Microstructures.REGISTRY.of(level.registryAccess()).describe(be.contents()))
        return InteractionResult.SUCCESS
    }

    companion object {
        @JvmField val UP: BooleanProperty = BooleanProperty.create("joined_up")
        @JvmField val DOWN: BooleanProperty = BooleanProperty.create("joined_down")

        /** Left and right as seen from the front. */
        @JvmField val LEFT: BooleanProperty = BooleanProperty.create("joined_left")
        @JvmField val RIGHT: BooleanProperty = BooleanProperty.create("joined_right")
        private val JOINED = listOf(UP, DOWN, LEFT, RIGHT)
    }
}

/** The part of a wall of drawers that plates and integration tables reach, for all of it (DECISIONS D30). A click says what the wall holds. */
class DrawerPortBlock(properties: BlockBehaviour.Properties) : Block(properties) {
    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val drawers = DrawerWalls.drawers(level, pos)
        val contents = DrawersBlockEntity.contents(drawers)
        player.sendOverlayMessage(when {
            drawers.isEmpty() -> Component.translatable("message.femtocraft.drawer_port.alone")
            contents.isEmpty() -> Component.translatable("message.femtocraft.drawer_port.empty", drawers.size)
            else -> Component.translatable("message.femtocraft.drawer_port.holds", drawers.size, Microstructures.REGISTRY.of(level.registryAccess()).describe(contents))
        })
        return InteractionResult.SUCCESS
    }
}
