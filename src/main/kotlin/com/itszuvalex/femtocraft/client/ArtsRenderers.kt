package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.CatalystStandBlockEntity
import com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity
import com.itszuvalex.femtocraft.arts.IntegrationTableBlockEntity
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.NaniteBasinBlockEntity
import com.itszuvalex.femtocraft.arts.VesselBlock
import com.itszuvalex.femtocraft.arts.VesselBlockEntity
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.item.ItemModelResolver
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import net.minecraft.core.Direction
import net.minecraft.data.AtlasIds
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Mth
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.EntityRenderersEvent

/** What moves in the nanite arts' blocks (DECISIONS D30): the pool in a basin, the cloud in a vessel, and items floating over stands and tables. */
object ArtsRenderers {
    fun register(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(ArtsContent.BASIN_BE.get()) { BasinRenderer() }
        event.registerBlockEntityRenderer(ArtsContent.VESSEL_BE.get()) { VesselRenderer(it) }
        event.registerBlockEntityRenderer(ArtsContent.STAND_BE.get()) { FloatingItemRenderer(it, .95f, CatalystStandBlockEntity::stack) }
        event.registerBlockEntityRenderer(ArtsContent.TABLE_BE.get()) { FloatingItemRenderer(it, 1.2f, IntegrationTableBlockEntity::shown) }
        event.registerBlockEntityRenderer(ArtsContent.BENCH_BE.get()) { BenchRenderer(it) }
    }

    private val WATER = Identifier.withDefaultNamespace("block/water_still")

    // Looked up each frame, so a resource reload's new atlas is used.
    private fun sprite(): TextureAtlasSprite = Minecraft.getInstance().atlasManager.getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(WATER)

    /** A box of tinted liquid; [color] is ARGB. */
    open class CloudState : BlockEntityRenderState() {
        var sprite: TextureAtlasSprite? = null
        var box: AABB? = null
        var color = 0
        var faces: Set<Direction> = emptySet()
        var light = 0
    }

    private fun submitCloud(state: CloudState, poseStack: PoseStack, collector: SubmitNodeCollector) {
        val sprite = state.sprite ?: return
        val box = state.box ?: return
        collector.submitCustomGeometry(poseStack, RenderTypes.translucentMovingBlock()) { pose, buffer ->
            FemtoRenderers.Boxes.box(pose, buffer, sprite, box.minX.toFloat(), box.minY.toFloat(), box.minZ.toFloat(),
                box.maxX.toFloat(), box.maxY.toFloat(), box.maxZ.toFloat(), state.color, state.light, state.faces)
        }
    }

    private const val BRIGHT = 0xF000F0

    class BasinRenderer : BlockEntityRenderer<NaniteBasinBlockEntity, CloudState> {
        override fun createRenderState() = CloudState()

        override fun extractRenderState(be: NaniteBasinBlockEntity, state: CloudState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            val level = be.level ?: return
            state.sprite = sprite()
            // The nanites' own colour, tinged by what it holds.
            val held = Microstructures.REGISTRY.of(level.registryAccess()).mix(be.tank.contents(), NaniteArchetypes.ARCHIVE.color)
            state.color = mix(NaniteArchetypes.ARCHIVE.color, held, be.tank.amount.toFloat() / be.tank.capacity * .8f) or (0xD0 shl 24)
            val surface = NaniteBasinBlockEntity.SURFACE + .015f * Mth.sin(FemtoRenderers.time(be, partialTicks) * .08)
            state.box = AABB(.125, .25, .125, .875, surface, .875)
            state.faces = setOf(Direction.UP)
            state.light = BRIGHT
        }

        override fun submit(state: CloudState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) = submitCloud(state, poseStack, collector)
    }

    /** [from] to [to] by [t]. */
    private fun mix(from: Int, to: Int, t: Float): Int {
        fun channel(shift: Int) = Mth.lerp(t, (from shr shift and 0xFF).toFloat(), (to shr shift and 0xFF).toFloat()).toInt() shl shift
        return channel(16) or channel(8) or channel(0)
    }

    class VesselState : CloudState() {
        /** What its screens show; empty for nothing. */
        val icon = ItemStackRenderState()
        var amount: FormattedCharSequence = FormattedCharSequence.EMPTY
        var amountWidth = 0
        var amountColor = 0
        var screens = false
    }

    /** The cloud in a vessel, and on the screen on each of its sides the icon and amount of what it holds or is meant for. */
    class VesselRenderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<VesselBlockEntity, VesselState> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = VesselState()

        override fun extractRenderState(be: VesselBlockEntity, state: VesselState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            val level = be.level ?: return
            val kind = be.tank.kind
            state.box = null
            state.screens = kind != null && cameraPosition.distanceToSqr(be.blockPos.center) < SCREEN_RANGE * SCREEN_RANGE
            if (kind == null) return
            if (state.screens) {
                val font = Minecraft.getInstance().font
                val text = Component.literal(be.tank.amount.toString())
                val icon = Microstructures.REGISTRY.of(level.registryAccess())[kind]?.iconStack() ?: ItemStack.EMPTY
                resolver.updateForTopItem(state.icon, icon, ItemDisplayContext.GUI, level, null, 0)
                state.amount = text.visualOrderText
                state.amountWidth = font.width(text)
                state.amountColor = if (be.tank.amount > 0) -1 else 0xFF808080.toInt()
            }
            state.sprite = sprite()
            state.color = Microstructures.REGISTRY.of(level.registryAccess()).color(kind) or (0xC0 shl 24)
            val inside = VesselBlock.INSIDE
            // An empty one that is labelled shows its colour as a film on the bottom.
            val height = maxOf(.02, inside.ysize * be.tank.amount / be.tank.capacity)
            state.box = AABB(inside.minX, inside.minY, inside.minZ, inside.maxX, inside.minY + height, inside.maxZ)
            state.faces = Direction.entries.toSet()
            state.light = BRIGHT
        }

        override fun submit(state: VesselState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            submitCloud(state, poseStack, collector)
            if (!state.screens) return
            for (side in 0..3) {
                poseStack.pushPose()
                poseStack.translate(.5f, SCREEN_MIDDLE, .5f)
                poseStack.mulPose(Axis.YP.rotationDegrees(90f * side))
                poseStack.translate(0f, 0f, SCREEN_FACE)
                poseStack.pushPose()
                poseStack.translate(-1.7f / 16, 0f, 0f)
                poseStack.scale(ICON, ICON, .001f)
                state.icon.submit(poseStack, collector, BRIGHT, OverlayTexture.NO_OVERLAY, 0)
                poseStack.popPose()
                poseStack.translate(1.6f / 16, 0f, .001f)
                poseStack.scale(LETTER, -LETTER, LETTER)
                collector.submitText(poseStack, -state.amountWidth / 2f, -3.5f, state.amount, false, Font.DisplayMode.NORMAL, BRIGHT, state.amountColor, 0, 0)
                poseStack.popPose()
            }
        }

        private companion object {
            /** Blocks from which the screens are drawn. */
            const val SCREEN_RANGE = 24.0
            const val SCREEN_MIDDLE = 3.25f / 16
            const val SCREEN_FACE = 4.4f / 16 + .002f
            const val ICON = 2.8f / 16

            /** The size of a letter's pixel. */
            const val LETTER = .25f / 16
        }
    }

    class ItemState : BlockEntityRenderState() {
        val item = ItemStackRenderState()
        var time = 0f
        var working = false
    }

    /** The item a block shows, turning slowly at [height]; faster over a working table. */
    open class FloatingItemRenderer<T : BlockEntity>(
        context: BlockEntityRendererProvider.Context, private val height: Float, private val shown: (T) -> ItemStack, private val middle: Float = .5f, private val scale: Float = 1f,
    ) : BlockEntityRenderer<T, ItemState> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = ItemState()

        override fun extractRenderState(be: T, state: ItemState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            resolver.updateForTopItem(state.item, shown(be), ItemDisplayContext.GROUND, be.level, null, be.blockPos.asLong().toInt())
            state.time = FemtoRenderers.time(be, partialTicks)
            state.working = (be as? IntegrationTableBlockEntity)?.drawsOn?.isNotEmpty() == true
        }

        override fun submit(state: ItemState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            if (state.item.isEmpty) return
            poseStack.pushPose()
            poseStack.translate(middle, height + .04f * Mth.sin(state.time * .1), middle)
            poseStack.mulPose(Axis.YP.rotationDegrees(state.time * if (state.working) 12f else 2f))
            poseStack.scale(scale, scale, scale)
            state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
        }
    }

    /** The item over the middle of a bench, large; drawn by the home block, at the bench's corner. */
    class BenchRenderer(context: BlockEntityRendererProvider.Context) :
        FloatingItemRenderer<IntegrationBenchBlockEntity>(context, 1.35f, IntegrationBenchBlockEntity::shown, middle = 1.5f, scale = 2f) {
        override fun shouldRenderOffScreen(): Boolean = true

        override fun getRenderBoundingBox(be: IntegrationBenchBlockEntity): AABB = AABB(be.blockPos).expandTowards(2.0, 2.0, 2.0)
    }
}
