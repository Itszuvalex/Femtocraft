package com.itszuvalex.femtocraft.logistics

import com.itszuvalex.itszulib.api.adapters.IItemStack
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import kotlin.math.abs

/**
 * Putting chips into a conduit by hand, and taking them out (DECISIONS D41). Using a held chip on a conduit puts it into the
 * face aimed at if the block there has something for that kind of chip, otherwise into the nearest face whose block does:
 * taking from the block, or putting into it when sneaking. Sneaking with empty hands on a chip takes it out.
 *
 * [plan] only reads what the conduit syncs, so the server and the client's preview (`client/Previews`) agree.
 */
object ChipPlacement {
    /** A chip going into [face]'s slot [index] (-1: the face is full), set to [direction]. */
    data class Plan(val face: Direction, val index: Int, val direction: ConnectionDirection) {
        val isFull: Boolean get() = index < 0
        val slot: Int get() = face.get3DDataValue() * LogisticsConduit.CHIPS_PER_FACE + index
    }

    /** Half the core's width, in blocks, with some slack for hits on its surface. */
    private const val CORE = 2.0 / 16 + 1e-4

    private fun offset(hit: Vec3) = hit.subtract(0.5, 0.5, 0.5)

    /** The face meant by a hit at [local] (relative to the block's corner) on a surface facing [side]: the arm it is on, or on the core that side. */
    fun aimedFace(local: Vec3, side: Direction): Direction {
        val o = offset(local)
        val axis = Direction.Axis.entries.maxBy { abs(o.get(it)) }
        if (abs(o.get(axis)) <= CORE) return side
        return Direction.get(if (o.get(axis) < 0) Direction.AxisDirection.NEGATIVE else Direction.AxisDirection.POSITIVE, axis)
    }

    /** Where a chip of [kind] used on [be] at [hit] (a point in the world) goes, or null if no block around it has anything for it. */
    fun plan(be: ConduitBlockEntity, kind: ChipKind<*>, hit: Vec3, side: Direction, sneaking: Boolean): Plan? {
        val local = hit.subtract(Vec3.atLowerCornerOf(be.blockPos))
        val aimed = aimedFace(local, side)
        val face = if (be.conduit.reaches(kind, aimed)) aimed
        else Direction.entries.filter { be.conduit.reaches(kind, it) }.maxByOrNull { offset(local).dot(Vec3.atLowerCornerOf(it.unitVec3i)) } ?: return null
        val arm = be.hasArm(be.blockState, face)
        val first = face.get3DDataValue() * LogisticsConduit.CHIPS_PER_FACE
        val index = (0 until LogisticsConduit.CHIPS_PER_FACE).filter { ChipNodes.kindAt(be.conduit.chipLayout, first + it) == 0 }
            .minByOrNull { ChipNodes.box(first + it, arm).center.distanceToSqr(local) } ?: -1
        return Plan(face, index, if (sneaking) ConnectionDirection.OUTPUT else ConnectionDirection.INPUT)
    }

    /** Uses [held] on [be]; opens the conduit's screen as before (by passing the use on) if nothing around takes it. */
    fun use(be: ConduitBlockEntity, held: ItemStack, player: Player, hit: Vec3, side: Direction): InteractionResult {
        val kind = Chips.kindOf(held) ?: return InteractionResult.TRY_WITH_EMPTY_HAND
        val plan = plan(be, kind, hit, side, player.isShiftKeyDown) ?: return InteractionResult.TRY_WITH_EMPTY_HAND
        val level = be.level ?: return InteractionResult.PASS
        if (level.isClientSide) return InteractionResult.SUCCESS
        val block = level.getBlockState(be.blockPos.relative(plan.face)).block.name
        if (plan.isFull) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.chip.full", block))
            return InteractionResult.SUCCESS
        }
        val chip = Chips.placed(held.copyWithCount(1), plan.face, plan.direction)
        be.conduit.chips[plan.face.get3DDataValue()].setSlot(plan.index, IItemStack.of(chip))
        if (!player.abilities.instabuild) held.shrink(1)
        level.playSound(null, be.blockPos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 1f)
        player.sendOverlayMessage(Component.translatable("message.femtocraft.chip.${if (plan.direction == ConnectionDirection.INPUT) "takes" else "puts"}", block))
        return InteractionResult.SUCCESS
    }

    /** Takes the chip in [slot] out of [be] into [player]'s hand (server side). */
    fun takeOut(be: ConduitBlockEntity, slot: Int, player: Player) {
        val storage = be.conduit.chips[slot / LogisticsConduit.CHIPS_PER_FACE]
        val index = slot % LogisticsConduit.CHIPS_PER_FACE
        val chip = storage.get(index).toMinecraft()
        if (chip.isEmpty) return
        storage.setSlot(index, IItemStack.Empty)
        player.inventory.placeItemBackInInventory(Chips.blankIfUnset(chip.copy()))
        be.level?.playSound(null, be.blockPos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f)
    }

    // A conduit's arms are thin: while a chip is held, the end of each arm with something for it is this much wider to aim at.
    private const val LOW = 4.0 / 16
    private const val HIGH = 12.0 / 16
    private const val DEPTH = 4.0 / 16

    private fun socket(face: Direction): AABB {
        fun range(axis: Direction.Axis): Pair<Double, Double> = when {
            axis != face.axis -> LOW to HIGH
            face.axisDirection == Direction.AxisDirection.NEGATIVE -> 0.0 to DEPTH
            else -> 1.0 - DEPTH to 1.0
        }
        val (x, y, z) = Direction.Axis.entries.map(::range)
        return AABB(x.first, y.first, z.first, x.second, y.second, z.second)
    }

    private val SOCKETS: Map<Direction, VoxelShape> = Direction.entries.associateWith { Shapes.create(socket(it)) }

    /** The wider ends to aim at for a chip of [kind]. */
    fun sockets(be: ConduitBlockEntity, kind: ChipKind<*>): VoxelShape =
        Direction.entries.filter { be.conduit.reaches(kind, it) }.fold(Shapes.empty()) { shape, face -> Shapes.or(shape, SOCKETS.getValue(face)) }
}
