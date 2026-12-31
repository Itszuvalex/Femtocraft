package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.QuadInstance
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.resources.model.geometry.BakedQuad
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.util.RandomSource
import net.minecraft.world.level.block.Block

/**
 * A frame multiblock's machine drawn see-through where it is not built yet: inside the frames that build it
 * ([FemtoRenderers.FrameRenderer]) and where the player is about to place it ([Previews]). Its block models only, untinted
 * and full bright; parts a block entity renderer draws are left out.
 */
class MultiblockGhost private constructor(private val blocks: List<Pair<BlockPos, List<BakedQuad>>>) {
    /** Draws it with its anchor at [poseStack]'s origin, its colours and opacity multiplied by [color] (ARGB). */
    fun submit(poseStack: PoseStack, collector: SubmitNodeCollector, color: Int) {
        val quad = QuadInstance()
        quad.setColor(color)
        quad.setLightCoords(FULL_BRIGHT)
        quad.setOverlayCoords(OverlayTexture.NO_OVERLAY)
        for ((offset, quads) in blocks) {
            poseStack.pushPose()
            poseStack.translate(offset.x.toFloat(), offset.y.toFloat(), offset.z.toFloat())
            collector.submitCustomGeometry(poseStack, RenderTypes.translucentMovingBlock()) { pose, buffer ->
                for (baked in quads) buffer.putBakedQuad(pose, baked, quad)
            }
            poseStack.popPose()
        }
    }

    companion object {
        private const val FULL_BRIGHT = 0xF000F0

        /** [multiblock]'s machine as it would stand at [anchor] facing [facing], without the faces between its blocks. */
        fun of(level: ClientLevel, multiblock: FrameMultiblock, anchor: BlockPos, facing: Direction): MultiblockGhost {
            val models = Minecraft.getInstance().modelManager.blockStateModelSet
            val slots = multiblock.shape.slots.keys
            val blocks = slots.mapNotNull { offset ->
                val state = multiblock.machineState(offset == BlockPos.ZERO, facing)
                val at = anchor.offset(offset)
                val parts = ArrayList<BlockStateModelPart>()
                models.get(state).collectParts(level, at, state, RandomSource.create(at.asLong()), parts)
                val sides = Direction.entries.filter { side ->
                    val next = offset.relative(side)
                    next !in slots || Block.shouldRenderFace(level, at, state, multiblock.machineState(next == BlockPos.ZERO, facing), side)
                }
                parts.flatMap { part -> part.getQuads(null) + sides.flatMap(part::getQuads) }.takeIf { it.isNotEmpty() }?.let { offset to it }
            }
            return MultiblockGhost(blocks)
        }
    }
}
