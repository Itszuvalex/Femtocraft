package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.power.FragPowerStorage
import com.itszuvalex.femtocraft.power.FragWiredPowerLeafNode
import com.itszuvalex.femtocraft.power.FragWirelessPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.addWirelessLeaf
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.storage.PowerBattery
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Vec3i
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.IntegerProperty
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * The frame over a lattice pit (DECISIONS D30): a post on each corner of the rim and beams across the top, with places for what works
 * on the pit. Lattice Heads hang under its five mounts, pumps stand on a mount over their head, and pressure clamps on the corners. It is one
 * thing in many blocks: it rises from the rim when its item is used on a pit, and all of it goes when a block of it is broken. Places here are from the
 * pit's lowest corner.
 */
object Gantry {
    private const val LAST = LatticePitBlockEntity.SIDE - 1

    /** How high over the pit's bottom the beams are. */
    const val TOP = 4

    private val CORNERS = listOf(0, LAST).flatMap { z -> listOf(0, LAST).map { x -> Vec3i(x, 0, z) } }

    /** Where each block of it is, by [GantryBlock.PART]: the posts from the bottom up, then the beams row by row. `tools/gen_assets.py` has the same list. */
    val PARTS: List<Vec3i> = (1 until TOP).flatMap { y -> CORNERS.map { it.above(y) } } +
        (0..LAST).flatMap { z -> (0..LAST).filter { x -> x == 0 || x == LAST || z == 0 || z == LAST || x == 2 || z == 2 }.map { x -> Vec3i(x, TOP, z) } }

    /** Where heads hang, one below, and pumps stand, from one above: the middle first. */
    val MOUNTS: List<Vec3i> = listOf(Vec3i(2, TOP, 2), Vec3i(1, TOP, 2), Vec3i(3, TOP, 2), Vec3i(2, TOP, 1), Vec3i(2, TOP, 3))

    /** Where clamps stand. */
    val CLAMPS: List<Vec3i> = CORNERS.map { it.above(TOP + 1) }

    private fun isPart(level: LevelReader, anchor: BlockPos, part: Int): Boolean =
        level.getBlockState(anchor.offset(PARTS[part])).let { it.`is`(ArtsContent.GANTRY.get()) && it.getValue(GantryBlock.PART) == part }

    fun isWhole(level: LevelReader, anchor: BlockPos): Boolean = PARTS.indices.all { isPart(level, anchor, it) }

    /** Whether [pos] is a place on a gantry that [places] holds. */
    private fun holds(level: LevelReader, pos: BlockPos, places: (Vec3i) -> Boolean): Boolean =
        level.getBlockState(pos).let { it.`is`(ArtsContent.GANTRY.get()) && places(PARTS[it.getValue(GantryBlock.PART)]) }

    fun isMount(level: LevelReader, pos: BlockPos) = holds(level, pos) { it in MOUNTS }
    fun isCorner(level: LevelReader, pos: BlockPos) = holds(level, pos) { it.y == TOP && it.above() in CLAMPS }

    /** Starts raising it from the rim of the pit at [anchor]; false if something is in the way or it is there already. */
    fun raise(level: Level, anchor: BlockPos): Boolean {
        if (PARTS.any { !level.getBlockState(anchor.offset(it)).canBeReplaced() || !level.isInWorldBounds(anchor.offset(it)) }) return false
        return grow(level, anchor)
    }

    /** The next layer, if there is one left and nothing got in its way. */
    fun grow(level: Level, anchor: BlockPos): Boolean {
        val layer = (1..TOP).firstOrNull { y -> PARTS.indices.any { PARTS[it].y == y && !isPart(level, anchor, it) } } ?: return false
        val parts = PARTS.indices.filter { PARTS[it].y == layer }
        if (parts.any { !isPart(level, anchor, it) && !level.getBlockState(anchor.offset(PARTS[it])).canBeReplaced() }) return false
        for (part in parts) level.setBlock(anchor.offset(PARTS[part]), ArtsContent.GANTRY.get().defaultBlockState().setValue(GantryBlock.PART, part), Block.UPDATE_ALL)
        level.playSound(null, anchor.offset(2, layer, 2), if (layer == TOP) SoundEvents.PISTON_CONTRACT else SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .6f, .6f + .1f * layer)
        if (layer < TOP) level.scheduleTick(anchor.offset(PARTS[0]), ArtsContent.GANTRY.get(), GantryBlock.LAYER_TICKS)
        return true
    }

    /** Takes the rest of it away after one block of it has gone. */
    fun fall(level: Level, anchor: BlockPos) {
        for (part in PARTS.indices) if (isPart(level, anchor, part)) level.destroyBlock(anchor.offset(PARTS[part]), false)
    }

    fun clamps(level: Level, anchor: BlockPos): List<PressureClampBlockEntity> =
        CLAMPS.mapNotNull { level.getBlockEntity(anchor.offset(it)) as? PressureClampBlockEntity }.filter { isCorner(level, it.blockPos.below()) }

    /** Whether [stack] is something for [mount]. */
    fun takes(stack: ItemStack): Boolean = listOf(ArtsContent.GANTRY_ITEM, ArtsContent.PIT_HEAD_ITEM, ArtsContent.PIT_PUMP_ITEM, ArtsContent.CLAMP_ITEM).any { stack.`is`(it.get()) }

    /** Puts [stack] where it belongs over the pit at [anchor], in the free place nearest to [near]; null if it is not for this. */
    fun mount(level: Level, anchor: BlockPos, player: Player, stack: ItemStack, near: BlockPos): InteractionResult? {
        if (!takes(stack)) return null
        fun refuse(key: String): InteractionResult {
            if (player is ServerPlayer) player.sendOverlayMessage(Component.translatable("message.femtocraft.pit.$key"))
            return InteractionResult.FAIL
        }
        if (stack.`is`(ArtsContent.GANTRY_ITEM.get())) {
            if (PARTS.any { !level.mayInteract(player, anchor.offset(it)) }) return InteractionResult.FAIL
            if (level.isClientSide) return InteractionResult.SUCCESS
            if (isPart(level, anchor, 0)) return refuse("gantry_there")
            if (!raise(level, anchor)) return refuse("gantry_blocked")
            stack.consume(1, player)
            return InteractionResult.SUCCESS
        }
        if (!isWhole(level, anchor)) return refuse("no_gantry")
        fun free(at: BlockPos) = level.getBlockState(at).canBeReplaced() && level.mayInteract(player, at)
        fun far(at: BlockPos) = (at.x - near.x) * (at.x - near.x) + (at.z - near.z) * (at.z - near.z)
        val (block, at) = when {
            stack.`is`(ArtsContent.PIT_HEAD_ITEM.get()) -> ArtsContent.PIT_HEAD.get() to MOUNTS.map { anchor.offset(it).below() }.filter(::free).minByOrNull(::far)
            stack.`is`(ArtsContent.CLAMP_ITEM.get()) -> ArtsContent.CLAMP.get() to CLAMPS.map { anchor.offset(it) }.filter(::free).minByOrNull(::far)
            // On the lowest tower first.
            else -> ArtsContent.PIT_PUMP.get() to MOUNTS.map { anchor.offset(it) }.filter { level.getBlockState(it.below()).`is`(ArtsContent.PIT_HEAD.get()) }
                .mapNotNull { mount -> (1..PitHead.PUMPS).firstOrNull { !level.getBlockState(mount.above(it)).`is`(ArtsContent.PIT_PUMP.get()) }?.let { it to mount.above(it) } }
                .filter { free(it.second) }.minWithOrNull(compareBy({ it.first }, { far(it.second) }))?.second
        }
        if (at == null) return refuse("no_room")
        if (!level.isClientSide) {
            level.setBlockAndUpdate(at, block.defaultBlockState())
            level.playSound(null, at, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .6f, .9f)
            stack.consume(1, player)
        }
        return InteractionResult.SUCCESS
    }
}

/** A block of a [Gantry]. */
class GantryBlock(properties: BlockBehaviour.Properties) : Block(properties) {
    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(PART)
    }

    private fun anchor(state: BlockState, pos: BlockPos) = pos.subtract(Gantry.PARTS[state.getValue(PART)])

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPES[state.getValue(PART)]

    override fun tick(state: BlockState, level: ServerLevel, pos: BlockPos, random: RandomSource) {
        Gantry.grow(level, anchor(state, pos))
    }

    /** The lowest posts stand on the pit's rim. */
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean =
        Gantry.PARTS[state.getValue(PART)].y > 1 || level.getBlockState(pos.below()).`is`(ArtsContent.PIT.get())

    override fun updateShape(
        state: BlockState, level: LevelReader, ticks: ScheduledTickAccess, pos: BlockPos, directionToNeighbour: Direction,
        neighbourPos: BlockPos, neighbourState: BlockState, random: RandomSource,
    ): BlockState = if (state.canSurvive(level, pos)) state else Blocks.AIR.defaultBlockState()

    override fun affectNeighborsAfterRemoval(state: BlockState, level: ServerLevel, pos: BlockPos, movedByPiston: Boolean) = Gantry.fall(level, anchor(state, pos))

    override fun useItemOn(itemStack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hitResult: BlockHitResult): InteractionResult =
        Gantry.mount(level, anchor(state, pos), player, itemStack, pos) ?: InteractionResult.TRY_WITH_EMPTY_HAND

    companion object {
        @JvmField val PART: IntegerProperty = IntegerProperty.create("part", 0, Gantry.PARTS.lastIndex)

        /** Ticks between one layer and the next as it rises. */
        const val LAYER_TICKS = 8

        private val SHAPES: List<VoxelShape> = Gantry.PARTS.map { at ->
            if (at.y < Gantry.TOP) return@map box(3.0, 0.0, 3.0, 13.0, 16.0, 13.0)
            fun isBeam(x: Int, z: Int) = Vec3i(x, Gantry.TOP, z) in Gantry.PARTS
            Shapes.or(box(3.0, 4.0, 3.0, 13.0, 16.0, 13.0), *listOfNotNull(
                box(0.0, 6.0, 4.0, 3.0, 14.0, 12.0).takeIf { isBeam(at.x - 1, at.z) }, box(13.0, 6.0, 4.0, 16.0, 14.0, 12.0).takeIf { isBeam(at.x + 1, at.z) },
                box(4.0, 6.0, 0.0, 12.0, 14.0, 3.0).takeIf { isBeam(at.x, at.z - 1) }, box(4.0, 6.0, 13.0, 12.0, 14.0, 16.0).takeIf { isBeam(at.x, at.z + 1) },
                box(3.0, 0.0, 3.0, 13.0, 4.0, 13.0).takeIf { at in Gantry.MOUNTS || at.above() in Gantry.CLAMPS }).toTypedArray())
        }
    }
}

/** Raises a [Gantry] where it is used on a pit, and is no use anywhere else. */
class GantryItem(block: Block, properties: Properties) : BlockItem(block, properties) {
    override fun place(context: BlockPlaceContext): InteractionResult = InteractionResult.FAIL
}

/** Something that stays only where a [Gantry] [holds] it. */
open class GantryAddonBlock(properties: BlockBehaviour.Properties, private val holds: (LevelReader, BlockPos) -> Boolean) : Block(properties) {
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean = holds(level, pos)

    override fun updateShape(
        state: BlockState, level: LevelReader, ticks: ScheduledTickAccess, pos: BlockPos, directionToNeighbour: Direction,
        neighbourPos: BlockPos, neighbourState: BlockState, random: RandomSource,
    ): BlockState = if (holds(level, pos)) state else Blocks.AIR.defaultBlockState()
}

/** On a corner of a pit's gantry, it holds the pit together at [HOLDS] more pressure, which takes [COST] power a beat of a run that needs it. */
class PressureClampBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.CLAMP_BE.get(), pos, state) {
    @JvmField
    val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }

    init {
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { RATE }))
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER) { RATE })
    }

    /** Whether it has power for another beat. */
    val works: Boolean get() = battery.storage() >= COST

    fun spend() = battery.setStorage(battery.storage() - COST)

    override fun onUse(player: Player): InteractionResult {
        if (player is ServerPlayer) player.sendOverlayMessage(FragPowerStorage.describePower(battery))
        return InteractionResult.SUCCESS
    }

    companion object {
        // AI-DESIGN: arts-pit-head
        const val HOLDS = 2
        const val CAPACITY = 10_000.0
        const val COST = 50.0
        const val RATE = 100.0
    }
}

class PressureClampBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<PressureClampBlockEntity>(properties, { ArtsContent.CLAMP_BE.get() }) {
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean = Gantry.isCorner(level, pos.below())

    override fun updateShape(
        state: BlockState, level: LevelReader, ticks: ScheduledTickAccess, pos: BlockPos, directionToNeighbour: Direction,
        neighbourPos: BlockPos, neighbourState: BlockState, random: RandomSource,
    ): BlockState = if (state.canSurvive(level, pos)) state else Blocks.AIR.defaultBlockState()
}
