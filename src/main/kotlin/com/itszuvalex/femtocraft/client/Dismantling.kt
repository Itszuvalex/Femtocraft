package com.itszuvalex.femtocraft.client

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.block.dispatch.BlockStateModel
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.Direction
import net.minecraft.util.Mth
import net.minecraft.util.RandomSource
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import java.util.WeakHashMap

/**
 * Draws a thing being taken apart on a dismantling plate (DECISIONS D38), from the bottom up. A block is cut into cubes that each keep
 * their bit of its texture, an item into the pixels of its picture. Each has a moment at which it goes: later the higher it is, and by a fixed
 * random amount. Shortly before that nanites cover it, and then some carry it down to the plate. All of it follows from the
 * progress alone.
 */
object Dismantling {
    /** What a thing looks like: a sprite and a colour for each side of a block, by the ordinal of [Direction], or the picture of an item. */
    class Look(val sprites: List<TextureAtlasSprite>, val colors: IntArray, val flat: Boolean) {
        /** The pixels that are there, for a picture. */
        val pixels: BooleanArray? = if (!flat) null else sprites[0].contents().let { picture ->
            BooleanArray(PIXELS * PIXELS) { !picture.isTransparent(0, (it % PIXELS * 2 + 1) * picture.width() / (2 * PIXELS), (it / PIXELS * 2 + 1) * picture.height() / (2 * PIXELS)) }
        }
    }

    private const val PIXELS = 16

    // Kept until a resource reload makes new models and sprites.
    private val blocks = WeakHashMap<BlockStateModel, Look>()
    private val pictures = WeakHashMap<TextureAtlasSprite, Look>()
    private val scratch = ItemStackRenderState()

    fun look(stack: ItemStack, level: Level): Look? {
        val mc = Minecraft.getInstance()
        mc.itemModelResolver.updateForTopItem(scratch, stack, ItemDisplayContext.GROUND, level, null, 0)
        val picture = scratch.pickParticleMaterial(RandomSource.create(0))?.sprite() ?: return null
        val state = (stack.item as? BlockItem)?.block?.defaultBlockState()
        if (state == null || !scratch.usesBlockLight()) return pictures.getOrPut(picture) { Look(listOf(picture), intArrayOf(-1), true) }
        return blocks.getOrPut(mc.modelManager.blockStateModelSet.get(state)) { block(mc.modelManager.blockStateModelSet.get(state), state) }
    }

    private fun block(model: BlockStateModel, state: BlockState): Look {
        val parts = ArrayList<BlockStateModelPart>()
        @Suppress("DEPRECATION")
        model.collectParts(RandomSource.create(0), parts)
        val quads = Direction.entries.map { side -> parts.firstNotNullOfOrNull { part -> (part.getQuads(side) + part.getQuads(null)).firstOrNull { it.direction == side } }?.materialInfo }
        @Suppress("DEPRECATION")
        val other = model.particleMaterial().sprite()
        val colors = Minecraft.getInstance().blockColors
        return Look(quads.map { it?.sprite ?: other }, IntArray(6) { i ->
            quads[i]?.takeIf { it.isTinted }?.let { colors.getTintSource(state, it.tintIndex)?.color(state) }?.or(0xFF shl 24) ?: -1
        }, false)
    }

    /** Cells [n] to a side, or a sheet of them, with the moment (0 to 1) each goes. */
    private class Cells(val n: Int, val depth: Int) {
        val gone = FloatArray(n * n * depth) { i -> START + (END - START) * (i / n % n + ROUGH * n * noise(i)) / (n - 1 + ROUGH * n) }

        /** Those whose bits are seen falling. */
        val falls = BooleanArray(gone.size) { noise(it + 7919) < .45f }

        fun index(x: Int, y: Int, z: Int) = if (x in 0 until n && y in 0 until n && z in 0 until depth) (z * n + y) * n + x else -1
    }

    private const val START = .12f
    private const val END = .88f
    private const val ROUGH = .28f

    /** For how long nanites cover a cell before it goes, and its bits fall after. */
    private const val COVER = .07f
    private const val FALL = .11f

    private val NEAR = Cells(8, 8)
    private val FAR = Cells(4, 4)
    private val SHEET = Cells(PIXELS, 1)

    /** The same for the same cell, 0 to 1. */
    fun noise(i: Int): Float {
        var h = i * -0x61c88647
        h = (h xor (h ushr 15)) * -0x7a143589
        return (h xor (h ushr 13) and 1023) / 1023f
    }

    /** The side of a block, or of a picture, and its height over the block's bottom, in blocks. */
    private const val SIZE = 10f / 16
    private const val PICTURE = 13f / 16
    private const val HOVER = 6.5f / 16
    private const val PLATE = 4f / 16

    /** Draws it around the pose's vertical axis, [above] its place, only the [sides] that can be seen. */
    fun submit(look: Look, progress: Float, above: Float, far: Boolean, sides: List<Direction>, white: TextureAtlasSprite, color: Int, light: Int, poseStack: PoseStack, collector: SubmitNodeCollector) {
        val cells = if (look.flat) SHEET else if (far) FAR else NEAR
        val bottom = HOVER + above
        // All from one atlas goes to the graphics card together.
        collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(look.sprites[0].atlasLocation())) { pose, buffer ->
            val quads = Quads(pose, buffer)
            if (!look.flat && progress < START - COVER) for (face in sides) quads.face(face, -SIZE / 2, bottom, -SIZE / 2, SIZE, SIZE, look.sprites[face.ordinal], 0f, 0f, 0f, 1f, look.colors[face.ordinal], light)
            else rest(look, cells, progress, bottom, light, sides, quads)
        }
        if (progress > START - COVER) collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(white.atlasLocation())) { pose, buffer ->
            nanites(look, cells, progress, bottom, white, color or (0xFF shl 24), sides, Quads(pose, buffer))
        }
    }

    private inline fun each(look: Look, cells: Cells, body: (i: Int, x: Int, y: Int, z: Int) -> Unit) {
        val n = cells.n
        for (i in cells.gone.indices) {
            val x = i % n
            val y = i / n % n
            if (look.pixels?.get((n - 1 - y) * n + x) != false) body(i, x, y, i / (n * n))
        }
    }

    /** Whether something is left next to the cell on that side. */
    private fun covered(look: Look, cells: Cells, progress: Float, x: Int, y: Int, z: Int, face: Direction): Boolean {
        val i = cells.index(x + face.stepX, y + face.stepY, z + face.stepZ)
        return i >= 0 && progress < cells.gone[i] && look.pixels?.get((cells.n - 1 - y - face.stepY) * cells.n + x + face.stepX) != false
    }

    private fun rest(look: Look, cells: Cells, progress: Float, bottom: Float, light: Int, sides: List<Direction>, quads: Quads) {
        val size = if (look.flat) PICTURE else SIZE
        val s = size / cells.n
        val front = -s * cells.depth / 2
        each(look, cells) { i, x, y, z ->
            if (progress < cells.gone[i] - COVER) for (face in sides) if (!covered(look, cells, progress, x, y, z, face)) {
                val k = if (look.flat) 0 else face.ordinal
                quads.face(face, -size / 2 + x * s, bottom + y * s, front + z * s, s, s, look.sprites[k],
                    x.toFloat() / cells.n, y.toFloat() / cells.n, z.toFloat() / cells.n, 1f / cells.n, look.colors[k], light, look.flat)
            }
        }
    }

    private fun nanites(look: Look, cells: Cells, progress: Float, bottom: Float, white: TextureAtlasSprite, color: Int, sides: List<Direction>, quads: Quads) {
        val size = if (look.flat) PICTURE else SIZE
        val s = size / cells.n
        val front = -s * cells.depth / 2
        each(look, cells) { i, x, y, z ->
            val since = progress - cells.gone[i]
            val px = -size / 2 + x * s
            val py = bottom + y * s
            val pz = front + z * s
            if (since in -COVER..0f) {
                for (face in sides) if (!covered(look, cells, progress, x, y, z, face)) quads.face(face, px - SWELL, py - SWELL, pz - SWELL, s + 2 * SWELL, s + 2 * SWELL, white, 0f, 0f, 0f, 1f, color, BRIGHT)
            } else if (since > 0 && since < FALL && cells.falls[i]) {
                val t = since / FALL
                val w = (.8f - .3f * t) / 16
                for (face in sides) quads.face(face, Mth.lerp(t * t, px, -w / 2), Mth.lerp(t * t, py, PLATE), Mth.lerp(t * t, pz, -w / 2), w, w, white, 0f, 0f, 0f, 1f, color, BRIGHT)
            }
        }
    }

    private const val SWELL = .06f / 16
    private const val BRIGHT = 0xF000F0

    class Quads(private val pose: PoseStack.Pose, private val buffer: VertexConsumer) {
        /**
         * One [face] of the box of [w] by [h] by [w] at ([x], [y], [z]), showing the part [span] wide of [sprite] that the cell at ([u], [v], [t])
         * of the whole has on that side; [picture] shows a picture's pixel on every side.
         */
        fun face(face: Direction, x: Float, y: Float, z: Float, w: Float, h: Float, sprite: TextureAtlasSprite, u: Float, v: Float, t: Float, span: Float, color: Int, light: Int, picture: Boolean = false) {
            val corners = CORNERS[face.ordinal]
            for (i in 0 until 4) {
                val cx = corners[i * 3]
                val cy = corners[i * 3 + 1]
                val cz = corners[i * 3 + 2]
                // Across and down the texture, as vanilla lays it on each side.
                val across = when {
                    picture -> u + cx * span
                    face == Direction.NORTH -> 1 - u - cx * span
                    face == Direction.EAST -> 1 - t - cz * span
                    face == Direction.WEST -> t + cz * span
                    else -> u + cx * span
                }
                val down = when {
                    picture || face.axis != Direction.Axis.Y -> 1 - v - cy * span
                    face == Direction.UP -> t + cz * span
                    else -> 1 - t - cz * span
                }
                // Within one pixel for a picture, whose sides would otherwise show the next one's edge.
                val a = if (picture) u + span * (.1f + .8f * cx) else across
                val b = if (picture) 1 - v - span * (.1f + .8f * cy) else down
                buffer.addVertex(pose, x + cx * w, y + cy * h, z + cz * w).setColor(color).setUv(sprite.getU(a), sprite.getV(b))
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, face.stepX.toFloat(), face.stepY.toFloat(), face.stepZ.toFloat())
            }
        }

        private companion object {
            /** Each side's corners, counterclockwise from outside, by the ordinal of [Direction]: down, up, north, south, west, east. */
            val CORNERS = arrayOf(
                floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 1f),
                floatArrayOf(0f, 1f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0f),
                floatArrayOf(0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 0f, 0f),
                floatArrayOf(0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f, 0f, 1f, 1f),
                floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f, 0f),
                floatArrayOf(1f, 0f, 0f, 1f, 1f, 0f, 1f, 1f, 1f, 1f, 0f, 1f),
            )
        }
    }
}
