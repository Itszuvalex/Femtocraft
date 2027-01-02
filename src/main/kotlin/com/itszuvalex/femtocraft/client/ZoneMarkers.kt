package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.core.ZoneView
import com.itszuvalex.femtocraft.core.Zones
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.world.level.Level
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/**
 * The marks around what a machine reaches: a glow stick that comes up just outside each corner, with v3's logistics beam between them and to the
 * machine. Keep one in the render state of its home block: [extract] it, then [submit] it in that block's pose. The renderer needs
 * `shouldRenderOffScreen` and a bounding box around the zone.
 */
class ZoneMarkers {
    /** From the home block. */
    private var corners: List<Vec3> = emptyList()

    /** How far each is out of the ground. */
    private val out = FloatArray(4)
    private var color = 0
    private var time = 0f

    /** Marks [zone] (whole blocks, in the world) for the machine at [home] in [rgb], or nothing if it is null. */
    fun extract(view: ZoneView, level: Level, home: BlockPos, zone: AABB?, rgb: Int, partialTicks: Float) {
        if (zone == null) {
            corners = emptyList()
            view.since = 0
            return
        }
        if (level.gameTime >= view.until) {
            view.corners = Zones.corners(level, zone, home.y)
            view.until = level.gameTime + LOOK_TICKS
        }
        if (view.since == 0L) view.since = level.gameTime
        corners = view.corners.map { Vec3.atLowerCornerOf(it.subtract(home)) }
        for (i in out.indices) {
            val t = ((level.gameTime - view.since - i * 3 + partialTicks) / POP_TICKS).coerceIn(0f, 1f)
            out[i] = 1 - (1 - t) * (1 - t)
        }
        // Halfway to white: the textures are dark.
        color = (rgb and 0xFEFEFE) / 2 + 0x7F7F7F or (0xFF shl 24)
        time = Math.floorMod(level.gameTime, 24000L) + partialTicks
    }

    /** Draws them for the machine at [home]; the beams go to the middle of the block [hub] blocks from it. */
    fun submit(home: BlockPos, hub: Vec3, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        corners.forEachIndexed { i, at ->
            poseStack.pushPose()
            poseStack.translate(at.x, at.y - 1 + out[i], at.z)
            FemtoRenderers.draw(poseStack, collector, ObjParts.ZONE_MARKER, color, 0xF000F0)
            poseStack.popPose()
        }
        if (out.any { it < 1 }) return
        corners.forEachIndexed { i, at ->
            val from = home.offset(at.x.toInt(), at.y.toInt(), at.z.toInt())
            val next = corners[(i + 1) % corners.size].subtract(at)
            poseStack.pushPose()
            poseStack.translate(at.x, at.y + TOP, at.z)
            FemtoRenderers.Beams.submit(poseStack, collector, camera, from, next, time, BEAM_OUTER, FemtoRenderers.PowerNodeState.BEAM_OUTER_COLOR)
            FemtoRenderers.Beams.submit(poseStack, collector, camera, from, next, time, BEAM_COLORED, color)
            FemtoRenderers.Beams.submit(poseStack, collector, camera, from, hub.subtract(at), time, BEAM_COLORED, color)
            poseStack.popPose()
        }
    }

    private companion object {
        private val BEAM_OUTER = Identifier.fromNamespaceAndPath(Femtocraft.ID, "textures/logistics_beam_outer.png")
        private val BEAM_COLORED = Identifier.fromNamespaceAndPath(Femtocraft.ID, "textures/logistics_beam_colored.png")
        private const val LOOK_TICKS = 100
        private const val POP_TICKS = 12f
        private const val TOP = .4
    }
}
