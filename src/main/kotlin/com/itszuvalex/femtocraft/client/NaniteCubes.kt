package com.itszuvalex.femtocraft.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.Vec3

/** Draws what a vessel holds as small glowing cubes (DECISIONS D38). Sizes are in pixels, a sixteenth of a block. */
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
     * [amount] cubes in layers of [LAYER], from the bottom, only their [sides]; none leaves a film, for what the vessel is meant for.
     * From [far] away each layer is one piece.
     */
    fun stack(pose: PoseStack.Pose, buffer: VertexConsumer, sprite: TextureAtlasSprite, color: Int, amount: Int, sides: List<Direction>, far: Boolean) {
        val quads = Dismantling.Quads(pose, buffer)
        fun box(x: Float, y: Float, z: Float, w: Float, h: Float, shade: Float, face: Direction) {
            fun channel(shift: Int) = ((color shr shift and 0xFF) * shade).toInt() shl shift
            quads.face(face, x / 16, y / 16, z / 16, w / 16, h / 16, sprite, 0f, 0f, 0f, 1f, channel(16) or channel(8) or channel(0) or (0xFF shl 24), 0xF000F0)
        }
        if (amount == 0) return box(3.4f, 4.02f, 3.4f, 9.2f, .2f, .5f, Direction.UP)
        val full = amount / LAYER
        if (far) {
            for (face in sides) box(3.4f, FLOOR, 3.4f, 9.2f, amount * STEP / LAYER, .8f, face)
            return
        }
        for (i in 0 until minOf(amount, 4 * LAYER)) {
            val x = i % 4
            val z = i / 4 % 4
            val y = i / LAYER
            for (face in sides) {
                val nx = x + face.stepX
                val ny = y + face.stepY
                val nz = z + face.stepZ
                if (ny < 0 || nx in 0..3 && nz in 0..3 && ny * LAYER + nz * 4 + nx < amount) continue
                box(3.4f + x * STEP, FLOOR + y * STEP, 3.4f + z * STEP, 2f, 2f, .7f + .3f * Dismantling.noise(i), face)
            }
        }
        // Dark behind the gaps between them.
        if (full > 0) for (face in sides) box(3.6f, FLOOR, 3.6f, 8.8f, full * STEP - .6f, .3f, face)
    }
}
