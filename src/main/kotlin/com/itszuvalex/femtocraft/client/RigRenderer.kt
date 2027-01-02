package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.core.Zones
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.industry.MiningRigBlockEntity
import com.itszuvalex.femtocraft.industry.RigWork
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.data.AtlasIds
import net.minecraft.util.Mth
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * What moves on a Mining Rig, and what it does to the land (DECISIONS D41), drawn by its home block:
 * - the drill, and rings that climb it, while it works; over the hub the block it takes, put together as its nanites bring it up;
 * - its zone: a glow stick just outside each corner, with beams between them and to the rig, unless a player hid it;
 * - a square on the ground over the block it takes, and for who looks at the rig, through the rock: that block, its layer and all of the zone.
 *
 * All of it follows from the synced view of the rig and the time; nothing here asks the server for anything.
 */
class RigRenderer : BlockEntityRenderer<MiningRigBlockEntity, RigRenderer.State> {
    class State : BlockEntityRenderState() {
        var home = false
        var far = false
        var time = 0f
        var working = false
        var light = 0
        var color = 0

        val markers = ZoneMarkers()

        var look: Dismantling.Look? = null
        var white: TextureAtlasSprite? = null
        var sides: List<Direction> = emptyList()
        var progress = 0f

        /** Lines from the home block, and those that are seen through rock. */
        var outlines: List<Pair<AABB, Int>> = emptyList()
        var through: List<Pair<AABB, Int>> = emptyList()
    }

    override fun createRenderState() = State()
    override fun shouldRenderOffScreen() = true
    override fun getViewDistance() = VIEW
    override fun getRenderBoundingBox(be: MiningRigBlockEntity): AABB {
        val reach = (if (be.isHome && be.viewMarked) be.viewReach + 2 else 3).toDouble()
        return if (!be.isHome) AABB(be.blockPos) else AABB(be.middle).inflate(reach, 0.0, reach).expandTowards(0.0, 6.0, 0.0).expandTowards(0.0, -Zones.GROUND.toDouble(), 0.0)
    }

    override fun extractRenderState(be: MiningRigBlockEntity, state: State, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
        super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
        state.home = be.isHome
        val level = be.level
        if (!state.home || level == null) return
        val mc = Minecraft.getInstance()
        val middle = be.middle
        val now = level.gameTime + partialTicks
        state.time = FemtoRenderers.time(be, partialTicks)
        state.far = cameraPosition.distanceToSqr(middle.center) > FAR * FAR
        state.light = net.minecraft.client.renderer.LevelRenderer.getLightCoords(level, middle.above(3))
        state.color = if (be.viewStrip) STRIP else NaniteArchetypes.INDUSTRY.color and 0xFFFFFF

        // It is at a block as long as that stands there, and a little while after, so that it does not flicker from one to the next.
        val work = be.work?.takeIf { now - it.since < it.ticks + IDLE && (level.getBlockState(it.at) == it.state || now - it.since < IDLE) }
        state.working = work != null
        state.look = null
        if (work != null) {
            state.progress = ((now - work.since) / work.ticks).coerceIn(0f, 1f)
            val item = work.state.block.asItem()
            if (!state.far && work.ticks >= SHOWN_TICKS) state.look = Dismantling.look(ItemStack(item), level)
            state.sides = NaniteCubes.seen(middle.above(3), cameraPosition)
            state.white = mc.atlasManager.getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(NaniteCubes.SPRITE)
        }

        state.markers.extract(be.zone, level, be.blockPos, if (be.viewMarked) zone(middle, be.viewReach, level.minY) else null, state.color, partialTicks)
        lines(be, state, work, mc, level)
    }

    private fun lines(be: MiningRigBlockEntity, state: State, work: RigWork?, mc: Minecraft, level: net.minecraft.world.level.Level) {
        val home = be.blockPos
        val color = state.color or (0xFF shl 24)
        fun box(at: BlockPos) = AABB(at.subtract(home))
        state.outlines = if (work == null || state.far) emptyList() else {
            val ground = be.ground(level, work.at.x, work.at.z)
            // Closing in on the middle as the block goes.
            val wide = .5 - .35 * state.progress
            listOf(box(work.at.atY(ground)).let { AABB(it.center.x - wide, it.minY + .03, it.center.z - wide, it.center.x + wide, it.minY + .06, it.center.z + wide) to color }, box(work.at).inflate(.01) to color)
        }
        val eye = mc.gameRenderer.mainCamera.position()
        val looked = mc.cameraEntity?.let { AABB(home).expandTowards(2.0, 2.0, 2.0).clip(eye, eye.add(it.getViewVector(1f).scale(LOOKED))).isPresent } == true
        state.through = if (!looked) emptyList() else buildList {
            val zone = zone(be.middle.subtract(home), be.viewReach, level.minY - home.y)
            add(zone to (state.color or (0x60 shl 24)))
            if (work != null) {
                val y = (work.at.y - home.y).toDouble()
                add(AABB(zone.minX, y, zone.minZ, zone.maxX, y + 1, zone.maxZ) to (state.color or (0xA0 shl 24)))
                add(box(work.at) to -1)
                // Straight down from the drill to the layer, and along it to the block.
                add(AABB(1.5, y + .5, 1.5, 1.5, 0.0, 1.5) to (-1 and 0xC0FFFFFF.toInt()))
            }
        }
    }

    override fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        if (!state.home) return
        poseStack.pushPose()
        // Up and down by a quarter of a block, slowly up and fast down.
        val stroke = (state.time % STROKE) / STROKE
        val down = if (!state.working) 0f else .25f * if (stroke < .75f) 1 - stroke / .75f else (stroke - .75f) * 4
        poseStack.translate(1f, .12f - down, 1f)
        FemtoRenderers.draw(poseStack, collector, ObjParts.RIG_DRILL, -1, state.lightCoords)
        poseStack.popPose()
        if (state.working) for (i in 0 until RINGS) {
            val up = (state.time / CLIMB + i.toFloat() / RINGS) % 1f
            poseStack.pushPose()
            poseStack.translate(1f, .9f + up * .65f, 1f)
            FemtoRenderers.draw(poseStack, collector, ObjParts.RIG_RING, -1, 0xF000F0)
            poseStack.popPose()
        }
        val look = state.look
        val white = state.white
        if (look != null && white != null) {
            poseStack.pushPose()
            poseStack.translate(1.5f, 2.7f, 1.5f)
            poseStack.scale(SHOWN, SHOWN, SHOWN)
            Dismantling.submit(look, 1 - state.progress, .03f * Mth.sin(state.time * .1), false, state.sides, white, state.color, state.light, poseStack, collector)
            poseStack.popPose()
        }
        state.markers.submit(state.blockPos, HUB, poseStack, collector, camera)
        lines(state.outlines, RenderTypes.lines(), poseStack, collector)
        lines(state.through, Previews.SEE_THROUGH_LINES, poseStack, collector)
    }

    private fun lines(boxes: List<Pair<AABB, Int>>, type: RenderType, poseStack: PoseStack, collector: SubmitNodeCollector) {
        if (boxes.isEmpty()) return
        collector.submitCustomGeometry(poseStack, type) { pose, buffer -> Previews.boxes(pose, buffer, boxes) }
    }

    companion object {
        /** What a rig reaches around [middle], the block in the middle of its foot, down to [bottom]. */
        fun zone(middle: BlockPos, reach: Int, bottom: Int) =
            AABB(middle.x - reach.toDouble(), bottom.toDouble(), middle.z - reach.toDouble(), middle.x + reach + 1.0, middle.y.toDouble(), middle.z + reach + 1.0)

        /** The beams to the rig meet in its deck. */
        private val HUB = Vec3(1.0, 2.0, 1.0)
        private const val VIEW = 96

        /** From how far away looking at a rig shows its zone through the rock. */
        private const val LOOKED = 16.0

        /** From here on only the drill, the markers and the beams are drawn. */
        private const val FAR = 40.0

        /** Work that is over sooner shows no block over the hub: it would only flicker. */
        private const val SHOWN_TICKS = 20
        private const val SHOWN = 1.4f
        private const val IDLE = 15
        private const val STROKE = 30f
        private const val CLIMB = 50f
        private const val RINGS = 2
        private const val STRIP = 0xFF4838
    }
}
