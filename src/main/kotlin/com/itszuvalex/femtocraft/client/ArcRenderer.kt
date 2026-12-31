package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.power.Arcing
import com.itszuvalex.femtocraft.power.AtmosphericChargingBaseBlockEntity
import com.itszuvalex.femtocraft.power.ChargingPole
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.util.Mth
import net.minecraft.util.RandomSource
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3

/** The arc's path this frame, relative to the block that draws it, and how bright it is; empty for no arc. */
class ArcState : BlockEntityRenderState() {
    var path: List<Vec3> = emptyList()
    var brightness = 0f
}

/**
 * The Jacob's ladder between two charging poles ([Arcing]), drawn by the base that started it: a jagged, flickering
 * streak that climbs from the bases to the horns, bowing further up as it goes, then stretches off the top and fades.
 */
class ArcRenderer : BlockEntityRenderer<AtmosphericChargingBaseBlockEntity, ArcState> {
    override fun createRenderState() = ArcState()

    override fun extractRenderState(
        be: AtmosphericChargingBaseBlockEntity, state: ArcState, partialTicks: Float, cameraPosition: Vec3,
        breakProgress: ModelFeatureRenderer.CrumblingOverlay?,
    ) {
        super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
        state.path = emptyList()
        val level = be.level ?: return
        val shown = be.shownArc ?: return
        if (!Arcing.burning(shown.start, level.gameTime)) return
        val near = ChargingPole.scan(level, be.blockPos)
        val far = ChargingPole.scan(level, shown.partner)
        if (!near.horned || !far.horned) return
        val age = level.gameTime - shown.start + partialTicks
        val climb = Arcing.climb(age)
        // The last part of a climb is the snap: the feet stay on the horns while the arc stretches off them and fades.
        val rise = (climb / SNAP).coerceAtMost(1f)
        val snap = ((climb - SNAP) / (1 - SNAP)).coerceIn(0f, 1f)
        val origin = Vec3.atLowerCornerOf(be.blockPos)
        val from = foot(near, shown.partner, rise).subtract(origin)
        val to = foot(far, be.blockPos, rise).subtract(origin)
        val random = RandomSource.create(shown.start * 31 + (age / FLICKER).toLong())
        val bow = .1 + .5 * rise + 1.5 * snap
        state.path = (0..SEGMENTS).map { i ->
            val s = i.toDouble() / SEGMENTS
            val loose = Mth.sin(Math.PI * s).toDouble()
            fun jitter() = (random.nextDouble() - .5) * 2 * JITTER * loose
            from.lerp(to, s).add(jitter(), jitter() + bow * loose, jitter())
        }
        state.brightness = (1 - snap) * (.75f + .25f * random.nextFloat())
    }

    /** Where the arc touches [pole] on the side facing [other], [rise] of the way up. */
    private fun foot(pole: ChargingPole, other: net.minecraft.core.BlockPos, rise: Float): Vec3 {
        val out = Vec3((other.x - pole.base.x).toDouble(), 0.0, (other.z - pole.base.z).toDouble()).normalize().scale(Mth.lerp(rise, .27f, .36f).toDouble())
        val bottom = pole.base.y + 1.1
        val top = pole.horn!!.y + 13.0 / 16
        return Vec3(pole.base.x + .5, Mth.lerp(rise.toDouble(), bottom, top), pole.base.z + .5).add(out)
    }

    override fun submit(state: ArcState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        val path = state.path
        if (path.isEmpty()) return
        val eye = camera.pos.subtract(Vec3.atLowerCornerOf(state.blockPos))
        // At every joint, the way to widen the strip so that it faces the camera; shared, so the segments meet.
        val sides = path.indices.map { i ->
            val along = path[minOf(i + 1, path.size - 1)].subtract(path[maxOf(i - 1, 0)])
            eye.subtract(path[i]).cross(along).normalize()
        }
        collector.submitCustomGeometry(poseStack, RenderTypes.lightning()) { pose, buffer ->
            for ((layer, style) in LAYERS.withIndex()) {
                val (width, color) = style
                val alpha = ((color ushr 24) * state.brightness).toInt()
                val argb = (color and 0xFFFFFF) or (alpha shl 24)
                fun corner(i: Int, sign: Int) {
                    // Each layer a little nearer the camera, since they write depth.
                    val p = path[i].add(sides[i].scale(width * sign)).add(eye.subtract(path[i]).normalize().scale(LAYER_GAP * layer))
                    buffer.addVertex(pose, p.x.toFloat(), p.y.toFloat(), p.z.toFloat()).setColor(argb)
                }
                for (i in 0 until path.size - 1) {
                    corner(i, -1); corner(i + 1, -1); corner(i + 1, 1); corner(i, 1)
                    corner(i, 1); corner(i + 1, 1); corner(i + 1, -1); corner(i, -1)
                }
            }
        }
    }

    override fun shouldRenderOffScreen(): Boolean = true

    override fun getRenderBoundingBox(be: AtmosphericChargingBaseBlockEntity): AABB {
        val here = AABB(be.blockPos)
        val partner = be.shownArc?.partner ?: return here
        return here.minmax(AABB(partner)).expandTowards(0.0, AtmosphericChargingBaseBlockEntity.MAX_COILS + 4.0, 0.0).inflate(1.0)
    }

    companion object {
        private const val SEGMENTS = 14
        private const val JITTER = .14

        /** Ticks between the arc's shapes. */
        private const val FLICKER = 1.5f

        /** The part of a climb after which the arc has reached the horns. */
        private const val SNAP = .8f

        private const val LAYER_GAP = .02

        /** Half widths and colours, from the glow to the core. */
        private val LAYERS = listOf(.16 to 0x303060FF, .07 to 0x705080FF, .025 to 0xF0D0E8FF.toInt())
    }
}
