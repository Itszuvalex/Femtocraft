package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.core.Zones
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.industry.FieldTenderBlockEntity
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.math.ceil

/**
 * What moves on a Field Tender (DECISIONS D42), drawn by its foot: the arm, a rail out from the mast and one across to the plot it works on, with a head that is let
 * down over it; and the markers around its field, unless a player hid them. The server only says which plot is next (`FieldTenderBlockEntity.show`).
 */
class FieldTenderRenderer : BlockEntityRenderer<FieldTenderBlockEntity, FieldTenderRenderer.State> {
    class State : BlockEntityRenderState() {
        var home = false
        var light = 0
        var time = 0f
        var x = 0f
        var z = 0f
        var down = 0f
        val markers = ZoneMarkers()
    }

    override fun createRenderState() = State()
    override fun shouldRenderOffScreen() = true
    override fun getViewDistance() = VIEW
    override fun getRenderBoundingBox(be: FieldTenderBlockEntity): AABB =
        if (!be.isHome) AABB(be.blockPos) else be.field(be.viewSize).inflate(2.0, 0.0, 2.0).expandTowards(0.0, 3.0, 0.0).expandTowards(0.0, -Zones.GROUND.toDouble(), 0.0)

    override fun extractRenderState(be: FieldTenderBlockEntity, state: State, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
        super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
        state.home = be.isHome
        val level = be.level
        if (!state.home || level == null) return
        // The mast's top, in the open.
        state.light = net.minecraft.client.renderer.LevelRenderer.getLightCoords(level, be.blockPos.above(3))
        val age = be.arm.age(level.gameTime, partialTicks)
        state.x = be.arm.x(age)
        state.z = be.arm.z(age)
        state.down = be.arm.down(age)
        state.markers.extract(be.zone, level, be.blockPos, if (be.viewMarked) be.field(be.viewSize) else null, NaniteArchetypes.GROWTH.color and 0xFFFFFF, partialTicks)
    }

    override fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        if (!state.home) return
        poseStack.pushPose()
        poseStack.translate(.5f, ARM, .5f)
        rail(poseStack, collector, state, state.x, if (state.x < 0) 180f else 0f)
        poseStack.translate(state.x, 0f, 0f)
        rail(poseStack, collector, state, state.z, if (state.z < 0) 90f else -90f)
        poseStack.translate(-.5f, -state.down * LOWERED, state.z - .5f)
        FemtoRenderers.draw(poseStack, collector, ObjParts.TENDER_HEAD, -1, state.light)
        poseStack.popPose()
        state.markers.submit(state.blockPos, HUB, poseStack, collector, camera)
    }

    /** A rail of [length] blocks in pieces of up to one, turned by [degrees] from east. */
    private fun rail(poseStack: PoseStack, collector: SubmitNodeCollector, state: State, length: Float, degrees: Float) {
        val long = abs(length)
        if (long < .01f) return
        poseStack.pushPose()
        poseStack.mulPose(Axis.YP.rotationDegrees(degrees))
        val pieces = ceil(long).toInt()
        for (i in 0 until pieces) {
            poseStack.pushPose()
            poseStack.translate(i.toFloat(), 0f, 0f)
            // The last is cut to length.
            poseStack.scale((long - i).coerceAtMost(1f), 1f, 1f)
            poseStack.translate(0f, 0f, -.5f)
            FemtoRenderers.draw(poseStack, collector, ObjParts.TENDER_RAIL, -1, state.light)
            poseStack.popPose()
        }
        poseStack.popPose()
    }

    private companion object {
        private const val VIEW = 96

        /** The bottom of the parts' block, over the foot: the rails run through the mast's housing. */
        private const val ARM = 2.1f
        private const val LOWERED = .35f
        private val HUB = Vec3(0.0, 2.0, 0.0)
    }
}
