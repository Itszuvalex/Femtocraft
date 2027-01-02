package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.industry.FrameItem
import com.itszuvalex.femtocraft.industry.MultiblockPlacement
import com.itszuvalex.femtocraft.industry.ShiftItem
import com.itszuvalex.femtocraft.logistics.ChipNodes
import com.itszuvalex.femtocraft.logistics.ChipPlacement
import com.itszuvalex.femtocraft.logistics.Chips
import com.itszuvalex.femtocraft.logistics.ConduitBlockEntity
import com.itszuvalex.femtocraft.logistics.LogisticsConduit
import com.mojang.blaze3d.pipeline.RenderPipeline
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.rendertype.LayeringTransform
import net.minecraft.client.renderer.rendertype.OutputTarget
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent
import org.joml.Vector3f
import java.util.Optional

/**
 * Previews of where held items act (v3's `IPreviewable` items): a frame item, or a multiblock packed into its item,
 * shows the multiblock it would place where the player is looking, outlined green where it fits and red where it does
 * not (v3 `FramePreviewableRenderer`), with the machine inside, turned as it will be ([MultiblockPlacement]); a shift
 * device outlines where it would put the player (v3 `ItemShiftTest`'s previewable), drawn over terrain so the
 * destination shows on the far side of walls.
 */
object Previews {
    private const val FITS = 0xFF40FF40.toInt()
    private const val BLOCKED = 0xFFFF4040.toInt()
    private const val GHOST_FITS = 0x90FFFFFF.toInt()
    private const val GHOST_BLOCKED = 0x90FF6060.toInt()
    private const val INNER_ALPHA = 0x60000000
    private const val SHIFT = 0xFF40E0FF.toInt()

    /**
     * Vanilla's lines pipeline without a depth test, so the lines show through blocks. Registered by [registerPipelines].
     */
    private val SEE_THROUGH_PIPELINE: RenderPipeline = RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
        .withLocation(Identifier.fromNamespaceAndPath(Femtocraft.ID, "pipeline/lines_see_through"))
        .withDepthStencilState(Optional.empty())
        .build()

    private val SEE_THROUGH_LINES: RenderType = RenderType.create(
        "${Femtocraft.ID}_lines_see_through",
        RenderSetup.builder(SEE_THROUGH_PIPELINE)
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            .createRenderSetup(),
    )

    fun registerPipelines(event: RegisterRenderPipelinesEvent) = event.registerPipeline(SEE_THROUGH_PIPELINE)

    fun submit(event: SubmitCustomGeometryEvent) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        val level = mc.level ?: return
        val camera = event.levelRenderState.cameraRenderState.pos
        val held = listOf(player.mainHandItem, player.offhandItem)

        MultiblockPlacement.held(player)?.let { (stack, multi) ->
            // Sneaking with a frame opens its selection instead.
            if (stack.item is FrameItem && player.isShiftKeyDown) return@let
            val hit = mc.hitResult as? BlockHitResult ?: return@let
            if (hit.type != HitResult.Type.BLOCK) return@let
            val anchor = MultiblockPlacement.anchor(level, hit.blockPos, hit.direction)
            val fits = multi.canPlaceAt(level, anchor) && (stack.item !is FrameItem || hasFrames(player, stack, multi.numFrames))
            val color = if (fits) FITS else BLOCKED
            val (x, y, z) = multi.size
            val boxes = ArrayList<Pair<AABB, Int>>()
            boxes += AABB(anchor).expandTowards(x - 1.0, y - 1.0, z - 1.0) to color
            multi.takenLocations(anchor).forEach { boxes += AABB(it).deflate(.05) to ((color and 0xFFFFFF) or INNER_ALPHA) }
            lines(event, camera, boxes)
            // The machine itself, see-through, facing the way it will.
            val pose = event.poseStack
            pose.pushPose()
            pose.translate(anchor.x - camera.x, anchor.y - camera.y, anchor.z - camera.z)
            MultiblockGhost.of(level, multi, anchor, MultiblockPlacement.facing(player)).submit(pose, event.submitNodeCollector, if (fits) GHOST_FITS else GHOST_BLOCKED)
            pose.popPose()
            return
        }

        chip(event, camera, player, level)?.let { return }

        held.firstOrNull { it.item is ShiftItem }?.let {
            val dest = shiftDestination(player, level) ?: return@let
            lines(event, camera, listOf(player.boundingBox.move(dest.subtract(player.position())) to SHIFT), SEE_THROUGH_LINES)
        }
    }

    /** Where the chip in [player]'s hand would go into the conduit looked at: blue takes from the block, orange puts into it, red is full. */
    private fun chip(event: SubmitCustomGeometryEvent, camera: Vec3, player: net.minecraft.world.entity.player.Player, level: net.minecraft.world.level.Level): Unit? {
        val kind = Chips.kindOf(player.mainHandItem) ?: return null
        val hit = (Minecraft.getInstance().hitResult as? BlockHitResult)?.takeIf { it.type == HitResult.Type.BLOCK } ?: return null
        val be = level.getBlockEntity(hit.blockPos) as? ConduitBlockEntity ?: return null
        val plan = ChipPlacement.plan(be, kind, hit.location, hit.direction, player.isShiftKeyDown) ?: return null
        val arm = be.hasArm(be.blockState, plan.face)
        val first = plan.face.get3DDataValue() * LogisticsConduit.CHIPS_PER_FACE
        val slots = if (plan.isFull) first until first + LogisticsConduit.CHIPS_PER_FACE else plan.slot..plan.slot
        val color = if (plan.isFull) BLOCKED else ConduitFaces.directionColor(plan.direction) ?: FITS
        // Over the conduit, so that it shows from every side.
        lines(event, camera, slots.map { ChipNodes.box(it, arm).inflate(.005).move(be.blockPos) to color }, SEE_THROUGH_LINES)
        return Unit
    }

    private var shiftKey: Triple<Long, Vec3, Vec3>? = null
    private var shiftDest: Vec3? = null

    /**
     * [ShiftItem.destination], recomputed only when the tick, position or look changes (it can take a thousand
     * collision checks when the way is blocked).
     */
    private fun shiftDestination(player: net.minecraft.world.entity.player.Player, level: net.minecraft.world.level.Level): Vec3? {
        val key = Triple(level.gameTime, player.position(), player.lookAngle)
        if (key != shiftKey) {
            shiftKey = key
            shiftDest = ShiftItem.destination(level, player)
        }
        return shiftDest
    }

    private fun hasFrames(player: net.minecraft.world.entity.player.Player, stack: ItemStack, needed: Int) =
        player.abilities.instabuild || stack.count >= needed

    private fun lines(event: SubmitCustomGeometryEvent, camera: Vec3, boxes: List<Pair<AABB, Int>>, type: RenderType = RenderTypes.lines()) {
        event.submitNodeCollector.submitCustomGeometry(event.poseStack, type) { pose, buffer ->
            for ((box, color) in boxes) {
                val b = box.move(-camera.x, -camera.y, -camera.z)
                for ((from, to) in edges(b)) {
                    val normal = Vector3f((to.x - from.x).toFloat(), (to.y - from.y).toFloat(), (to.z - from.z).toFloat()).normalize()
                    buffer.addVertex(pose, from.x.toFloat(), from.y.toFloat(), from.z.toFloat()).setColor(color).setNormal(pose, normal).setLineWidth(2f)
                    buffer.addVertex(pose, to.x.toFloat(), to.y.toFloat(), to.z.toFloat()).setColor(color).setNormal(pose, normal).setLineWidth(2f)
                }
            }
        }
    }

    /**
     * The twelve edges of [b].
     */
    private fun edges(b: AABB): List<Pair<Vec3, Vec3>> {
        val c = listOf(
            Vec3(b.minX, b.minY, b.minZ), Vec3(b.maxX, b.minY, b.minZ), Vec3(b.maxX, b.minY, b.maxZ), Vec3(b.minX, b.minY, b.maxZ),
            Vec3(b.minX, b.maxY, b.minZ), Vec3(b.maxX, b.maxY, b.minZ), Vec3(b.maxX, b.maxY, b.maxZ), Vec3(b.minX, b.maxY, b.maxZ),
        )
        return listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 4 to 5, 5 to 6, 6 to 7, 7 to 4, 0 to 4, 1 to 5, 2 to 6, 3 to 7).map { (a, z) -> c[a] to c[z] }
    }
}
