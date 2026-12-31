package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.itszulib.api.utility.DirectionUtil
import com.itszuvalex.itszulib.client.scene.BlockSceneBlock
import com.itszuvalex.itszulib.client.scene.BlockSceneGeometry
import com.itszuvalex.itszulib.client.scene.BlockSceneRenderState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Block
import org.joml.Vector3f

/**
 * A small 3D view of [multiblock]'s finished machine for a screen, its front turned towards the viewer. Its block models
 * and their lights in their first colours; parts a block entity renderer moves or fills are left out, as in
 * [MultiblockGhost]. The blocks are looked up once, the first time it is drawn.
 */
class MultiblockPicture(private val multiblock: FrameMultiblock) {
    private val rotation = BlockSceneGeometry.rotation(BlockSceneGeometry.defaultYaw(DirectionUtil.DEFAULT_HORIZONTAL_FACING), PITCH)
    private var blocks: List<BlockSceneBlock>? = null

    /** Draws it, as large as fits, in the square of [size] pixels at ([x], [y]). */
    fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, size: Int) {
        val blocks = blocks ?: collect()?.also { blocks = it } ?: return
        val (sx, sy, sz) = multiblock.size
        val scale = BlockSceneGeometry.fitScale(rotation, sx.toFloat(), sy.toFloat(), sz.toFloat(), size.toFloat(), size.toFloat())
        graphics.submitPictureInPictureRenderState(
            BlockSceneRenderState(blocks, emptyList(), rotation, x, y, x + size, y + size, scale, graphics.peekScissorStack()),
        )
    }

    private fun collect(): List<BlockSceneBlock>? {
        val level = Minecraft.getInstance().level ?: return null
        val nowhere = BlockSceneBlock.nowhere(level)
        val (sx, sy, sz) = multiblock.size
        val offsets = multiblock.shape.slots.keys
        return offsets.map { offset ->
            val state = multiblock.machineState(offset)
            val hidden = Direction.entries.filterTo(HashSet()) { side ->
                val next = offset.relative(side)
                next in offsets && !Block.shouldRenderFace(level, nowhere, state, multiblock.machineState(next), side)
            }
            val centre = Vector3f(offset.x + (1 - sx) / 2f, offset.y + (1 - sy) / 2f, offset.z + (1 - sz) / 2f)
            BlockSceneBlock.of(level, nowhere, centre, 1f, state, hidden)
        }
    }

    companion object {
        private const val PITCH = 0.5f
    }
}
