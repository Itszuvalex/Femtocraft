package com.itszuvalex.femtocraft.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.Vec3

/** Draws what vessels and drawers hold as small glowing cubes (DECISIONS D38). Sizes are in pixels, a sixteenth of a block. */
object NaniteCubes {
    @JvmField
    val SPRITE: Identifier = Identifier.withDefaultNamespace("block/white_concrete")
    private const val LAYER = 16
    private const val STEP = 2.4f
    private const val FLOOR = 4.2f

    /** The sides of anything in the block at [pos] that [camera] may see: those that do not face away from it. */
    fun seen(pos: BlockPos, camera: Vec3): List<Direction> = Direction.entries.filter {
        val at = camera.get(it.axis)
        val from = pos.get(it.axis)
        if (it.axisDirection == Direction.AxisDirection.POSITIVE) at > from else at < from + 1.5
    }

    /**
     * [amount] cubes in layers, from the bottom, only their [sides]; none leaves a film, for what the vessel is meant for.
     * From [far] away it is all one piece. A layer is [wide] cubes across.
     */
    fun stack(pose: PoseStack.Pose, buffer: VertexConsumer, sprite: TextureAtlasSprite, color: Int, amount: Int, sides: List<Direction>, far: Boolean, wide: Int = 4) {
        val layer = wide * wide
        val from = 8 - wide * STEP / 2 + .2f
        val across = wide * STEP - .4f
        val quads = Dismantling.Quads(pose, buffer)
        fun box(x: Float, y: Float, z: Float, w: Float, h: Float, shade: Float, face: Direction) {
            fun channel(shift: Int) = ((color shr shift and 0xFF) * shade).toInt() shl shift
            quads.face(face, x / 16, y / 16, z / 16, w / 16, h / 16, sprite, 0f, 0f, 0f, 1f, channel(16) or channel(8) or channel(0) or (0xFF shl 24), 0xF000F0)
        }
        if (amount == 0) return box(from, 4.02f, from, across, .2f, .5f, Direction.UP)
        val full = amount / layer
        if (far) {
            for (face in sides) box(from, FLOOR, from, across, amount * STEP / layer, .8f, face)
            return
        }
        for (i in 0 until minOf(amount, 4 * layer)) {
            val x = i % wide
            val z = i / wide % wide
            val y = i / layer
            for (face in sides) {
                val nx = x + face.stepX
                val ny = y + face.stepY
                val nz = z + face.stepZ
                if (ny < 0 || nx in 0 until wide && nz in 0 until wide && ny * layer + nz * wide + nx < amount) continue
                box(from + x * STEP, FLOOR + y * STEP, from + z * STEP, 2f, 2f, .7f + .3f * Dismantling.noise(i), face)
            }
        }
        // Dark behind the gaps between them.
        if (full > 0) for (face in sides) box(from + .2f, FLOOR, from + .2f, across - .4f, full * STEP - .6f, .3f, face)
    }

    /** A picture of eight by eight cubes, for where there are too many to draw each. */
    @JvmField
    val PACKED: Identifier = Identifier.fromNamespaceAndPath("femtocraft", "block/microstructure_cubes")

    /** Cubes side by side in a drawer's slot; two rows of them make a layer. */
    private const val ROW = 8
    private const val SLOT = 6.5f
    private const val CUBE = SLOT / ROW
    private const val FRONT = 14.9f

    /**
     * [amount] cubes in layers of [LAYER] on the shelf of a drawer's slot, which starts at ([x], [y]) with the front to the south, only their
     * [sides]; none leaves a film. Whole rows are one piece each, showing [packed] ([PACKED]): a wall of drawers holds thousands.
     */
    fun shelf(pose: PoseStack.Pose, buffer: VertexConsumer, packed: TextureAtlasSprite, color: Int, x: Float, y: Float, amount: Int, sides: List<Direction>) {
        val tint = color or (0xFF shl 24)
        fun corner(dx: Float, dy: Float, back: Float, u: Float, v: Float, face: Direction) {
            buffer.addVertex(pose, (x + dx * CUBE) / 16, (y + dy * CUBE) / 16, (FRONT - back * CUBE) / 16).setColor(tint).setUv(packed.getU(u / ROW), packed.getV(1 - v / ROW))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, face.stepX.toFloat(), face.stepY.toFloat(), face.stepZ.toFloat())
        }
        // All in cubes, from the left, the bottom and the front.
        fun front(left: Float, right: Float, row: Float, from: Float, to: Float) {
            if (left >= right) return
            corner(left, from, row, left, from, Direction.SOUTH)
            corner(right, from, row, right, from, Direction.SOUTH)
            corner(right, to, row, right, to, Direction.SOUTH)
            corner(left, to, row, left, to, Direction.SOUTH)
        }
        fun top(from: Float, to: Float, row: Float, height: Float) {
            if (from >= to) return
            corner(from, height, row, from, row, Direction.UP)
            corner(to, height, row, to, row, Direction.UP)
            corner(to, height, row + 1, to, row + 1, Direction.UP)
            corner(from, height, row + 1, from, row + 1, Direction.UP)
        }
        fun side(face: Direction, at: Float, row: Float, deep: Float, from: Float, to: Float) {
            if (from >= to) return
            val (near, far) = if (face == Direction.EAST) row to row + deep else row + deep to row
            corner(at, from, near, near, from, face)
            corner(at, from, far, far, from, face)
            corner(at, to, far, far, to, face)
            corner(at, to, near, near, to, face)
        }
        val wide = ROW.toFloat()
        if (Direction.SOUTH !in sides) return
        if (amount <= 0) return front(0f, wide, 0f, 0f, .2f)
        val layers = (amount / LAYER).toFloat()
        // How many of the unfinished layer are in the back row, which fills first since the front one hides it, and how many before it.
        val behind = (amount % LAYER).coerceAtMost(ROW).toFloat()
        val before = (amount % LAYER - ROW).coerceAtLeast(0).toFloat()
        if (layers > 0) front(0f, wide, 0f, 0f, layers)
        front(0f, before, 0f, layers, layers + 1)
        front(before, behind, 1f, layers, layers + 1)
        if (Direction.UP in sides) for ((row, n) in listOf(0f to before, 1f to behind)) {
            top(0f, n, row, layers + 1)
            if (layers > 0) top(n, wide, row, layers)
        }
        if (Direction.WEST in sides) {
            side(Direction.WEST, 0f, 0f, 2f, 0f, layers)
            if (before > 0) side(Direction.WEST, 0f, 0f, 1f, layers, layers + 1)
            if (behind > 0) side(Direction.WEST, 0f, 1f, 1f, layers, layers + 1)
        }
        if (Direction.EAST in sides) {
            side(Direction.EAST, wide, 0f, 2f, 0f, layers)
            if (before > 0) side(Direction.EAST, before, 0f, 1f, layers, layers + 1)
            if (behind > 0) side(Direction.EAST, behind, 1f, 1f, layers, layers + 1)
        }
    }
}
