package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.CatalystStandBlockEntity
import com.itszuvalex.femtocraft.arts.DrawersBlockEntity
import com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity
import com.itszuvalex.femtocraft.arts.IntegrationTableBlockEntity
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity
import com.itszuvalex.femtocraft.arts.Dissolutions
import com.itszuvalex.femtocraft.arts.VesselBlockEntity
import com.itszuvalex.femtocraft.arts.VesselTank
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.core.HorizontalFacing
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
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.EntityRenderersEvent

/** What moves in the nanite arts' blocks (DECISIONS D30): what a plate takes apart, what a vessel holds, and items floating over stands and tables. */
object ArtsRenderers {
    fun register(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(ArtsContent.PLATE_BE.get()) { PlateRenderer() }
        event.registerBlockEntityRenderer(ArtsContent.VESSEL_BE.get()) { VesselRenderer(it) }
        event.registerBlockEntityRenderer(ArtsContent.DRAWERS_BE.get()) { DrawersRenderer(it) }
        event.registerBlockEntityRenderer(ArtsContent.STAND_BE.get()) { FloatingItemRenderer(it, .95f, CatalystStandBlockEntity::stack) }
        event.registerBlockEntityRenderer(ArtsContent.TABLE_BE.get()) { FloatingItemRenderer(it, 1.2f, IntegrationTableBlockEntity::shown) }
        event.registerBlockEntityRenderer(ArtsContent.BENCH_BE.get()) { BenchRenderer(it) }
        event.registerBlockEntityRenderer(ArtsContent.PIT_BE.get()) { WorldPit.Renderer(it) }
    }

    private val WATER = Identifier.withDefaultNamespace("block/water_still")

    // Looked up each frame, so a resource reload's new atlas is used.
    private fun sprite(id: Identifier = WATER): TextureAtlasSprite = Minecraft.getInstance().atlasManager.getAtlasOrThrow(AtlasIds.BLOCKS).getSprite(id)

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

    class PlateState : BlockEntityRenderState() {
        var look: Dismantling.Look? = null
        var far = false
        var sides: List<Direction> = emptyList()
        var progress = 0f

        /** How far above its place the thing still is, in blocks, and its turn. */
        var above = 0f
        var turn = 0f
        var color = 0
        var white: TextureAtlasSprite? = null
    }

    /** The thing on a plate, as far as it is taken apart. The nanites have their own colour, tinged by what the plate holds. */
    class PlateRenderer : BlockEntityRenderer<DismantlingPlateBlockEntity, PlateState> {
        override fun createRenderState() = PlateState()

        override fun extractRenderState(be: DismantlingPlateBlockEntity, state: PlateState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            state.look = null
            val level = be.level ?: return
            val item = be.held()
            if (item.isEmpty) return
            state.look = Dismantling.look(item, level)
            state.far = isFar(be, cameraPosition)
            // A picture turns, and may show any side.
            state.sides = if (state.look?.flat == true) Direction.entries else NaniteCubes.seen(be.blockPos, cameraPosition)
            val ticks = Dissolutions.REGISTRY.of(level.registryAccess()).index.forItem(item)?.entry?.ticks ?: 1
            state.progress = ((be.worked + if (be.working) partialTicks else 0f) / ticks).coerceIn(0f, 1f)
            val time = FemtoRenderers.time(be, partialTicks)
            val falling = (1 - (be.age + partialTicks) / 6).coerceIn(0f, 1f)
            state.above = .016f * Mth.sin(time * .1) + falling * falling * .4f
            state.turn = time * 2
            val held = Microstructures.REGISTRY.of(level.registryAccess()).mix(be.tank.contents(), NaniteArchetypes.ARCHIVE.color)
            state.color = mix(NaniteArchetypes.ARCHIVE.color, held, be.tank.amount.toFloat() / be.tank.capacity * .8f)
            state.white = sprite(NaniteCubes.SPRITE)
        }

        override fun submit(state: PlateState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            val look = state.look ?: return
            val white = state.white ?: return
            poseStack.pushPose()
            poseStack.translate(.5f, 0f, .5f)
            if (look.flat) poseStack.mulPose(Axis.YP.rotationDegrees(state.turn))
            Dismantling.submit(look, state.progress, state.above, state.far, state.sides, white, state.color, state.lightCoords, poseStack, collector)
            poseStack.popPose()
        }
    }

    /** From how many blocks away things are made of fewer, larger cubes. */
    private const val FAR = 16.0

    private fun isFar(be: BlockEntity, camera: Vec3) = camera.distanceToSqr(be.blockPos.center) > FAR * FAR

    /** [from] to [to] by [t]. */
    private fun mix(from: Int, to: Int, t: Float): Int {
        fun channel(shift: Int) = Mth.lerp(t, (from shr shift and 0xFF).toFloat(), (to shr shift and 0xFF).toFloat()).toInt() shl shift
        return channel(16) or channel(8) or channel(0)
    }

    /** A small screen: the icon and amount of what a tank holds or is meant for. */
    class ScreenState {
        private val icon = ItemStackRenderState()
        private var amount: FormattedCharSequence = FormattedCharSequence.EMPTY
        private var amountWidth = 0
        private var amountColor = 0
        private var shown = false

        fun extract(tank: VesselTank, level: Level, near: Boolean, resolver: ItemModelResolver) {
            val kind = tank.kind
            shown = near && kind != null
            if (!shown) return
            val font = Minecraft.getInstance().font
            val text = Component.literal(tank.amount.toString())
            resolver.updateForTopItem(icon, Microstructures.REGISTRY.of(level.registryAccess())[kind!!]?.iconStack() ?: ItemStack.EMPTY, ItemDisplayContext.GUI, level, null, 0)
            amount = text.visualOrderText
            amountWidth = font.width(text)
            amountColor = if (tank.amount > 0) -1 else 0xFF808080.toInt()
        }

        /** Draws it around the pose's origin, facing south. */
        fun submit(poseStack: PoseStack, collector: SubmitNodeCollector) {
            if (!shown) return
            poseStack.pushPose()
            poseStack.pushPose()
            poseStack.translate(-1.7f / 16, 0f, 0f)
            poseStack.scale(ICON, ICON, .001f)
            icon.submit(poseStack, collector, BRIGHT, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
            poseStack.translate(1.6f / 16, 0f, .001f)
            poseStack.scale(LETTER, -LETTER, LETTER)
            collector.submitText(poseStack, -amountWidth / 2f, -3.5f, amount, false, Font.DisplayMode.NORMAL, BRIGHT, amountColor, 0, 0)
            poseStack.popPose()
        }

        companion object {
            /** Blocks from which screens are drawn. */
            private const val RANGE = 24.0
            private const val ICON = 2.8f / 16

            /** The size of a letter's pixel. */
            private const val LETTER = .25f / 16

            fun isNear(be: BlockEntity, camera: Vec3): Boolean = camera.distanceToSqr(be.blockPos.center) < RANGE * RANGE
        }
    }

    /** Fills [state] with [tank]'s cloud, rising in [inside]; an empty tank that is labelled shows its colour as a film on the bottom. */
    private fun cloud(state: CloudState, tank: VesselTank, inside: AABB, level: Level, alpha: Int = 0xC0) {
        state.box = null
        val kind = tank.kind ?: return
        state.sprite = sprite()
        state.color = Microstructures.REGISTRY.of(level.registryAccess()).color(kind) or (alpha shl 24)
        val height = maxOf(.02, inside.ysize * tank.amount / tank.capacity)
        state.box = AABB(inside.minX, inside.minY, inside.minZ, inside.maxX, inside.minY + height, inside.maxZ)
        state.faces = Direction.entries.toSet()
        state.light = BRIGHT
    }

    class VesselState : BlockEntityRenderState() {
        val screen = ScreenState()
        var amount = 0
        var color = 0
        var far = false
        var sides: List<Direction> = emptyList()
        var white: TextureAtlasSprite? = null
    }

    /** A cube for each one a vessel holds, and a screen on each of its sides. */
    class VesselRenderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<VesselBlockEntity, VesselState> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = VesselState()

        override fun extractRenderState(be: VesselBlockEntity, state: VesselState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            val level = be.level ?: return
            val kind = be.tank.kind
            state.white = if (kind == null) null else sprite(NaniteCubes.SPRITE)
            if (kind != null) state.color = Microstructures.REGISTRY.of(level.registryAccess()).color(kind)
            state.amount = be.tank.amount
            state.far = isFar(be, cameraPosition)
            state.sides = NaniteCubes.seen(be.blockPos, cameraPosition)
            state.screen.extract(be.tank, level, ScreenState.isNear(be, cameraPosition), resolver)
        }

        override fun submit(state: VesselState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            val white = state.white ?: return
            collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(white.atlasLocation())) { pose, buffer ->
                NaniteCubes.stack(pose, buffer, white, state.color, state.amount, state.sides, state.far)
            }
            for (side in 0..3) {
                // South, then counterclockwise from above.
                if (SCREENS[side] !in state.sides) continue
                poseStack.pushPose()
                poseStack.translate(.5f, 2f / 16, .5f)
                poseStack.mulPose(Axis.YP.rotationDegrees(90f * side))
                poseStack.translate(0f, 0f, 6.1f / 16 + .002f)
                state.screen.submit(poseStack, collector)
                poseStack.popPose()
            }
        }
    }

    private val SCREENS = listOf(Direction.SOUTH, Direction.EAST, Direction.NORTH, Direction.WEST)

    class DrawersState : BlockEntityRenderState() {
        val clouds = List(DrawersBlockEntity.SLOTS) { CloudState() }
        val screens = List(DrawersBlockEntity.SLOTS) { ScreenState() }
        var facing = Direction.NORTH
    }

    /** On the front of drawers, each slot fills with its cloud, dim enough to read the screen in front of it. */
    class DrawersRenderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<DrawersBlockEntity, DrawersState> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = DrawersState()

        override fun extractRenderState(be: DrawersBlockEntity, state: DrawersState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            val level = be.level ?: return
            state.facing = HorizontalFacing.front(be.blockState)
            val near = ScreenState.isNear(be, cameraPosition)
            for ((i, tank) in be.tanks.withIndex()) {
                cloud(state.clouds[i], tank, INSIDE.move(i % 2 * SLOT, (1 - i / 2) * SLOT, 0.0), level, alpha = 0x90)
                state.screens[i].extract(tank, level, near, resolver)
            }
        }

        override fun submit(state: DrawersState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            poseStack.pushPose()
            poseStack.translate(.5f, 0f, .5f)
            // From here the front is the south side.
            poseStack.mulPose(Axis.YP.rotationDegrees(-state.facing.toYRot()))
            poseStack.translate(-.5f, 0f, -.5f)
            for (i in state.clouds.indices) {
                submitCloud(state.clouds[i], poseStack, collector)
                poseStack.pushPose()
                poseStack.translate(4.25 / 16 + i % 2 * SLOT, 4.25 / 16 + (1 - i / 2) * SLOT, 15.6 / 16)
                state.screens[i].submit(poseStack, collector)
                poseStack.popPose()
            }
            poseStack.popPose()
        }

        private companion object {
            /** From one slot to the next, and the inside of the one at the bottom left, with the front to the south. */
            const val SLOT = 7.5 / 16
            val INSIDE = AABB(1.0 / 16, 1.0 / 16, 14.1 / 16, 7.5 / 16, 7.5 / 16, 15.0 / 16)
        }
    }

    open class ItemState : BlockEntityRenderState() {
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

    class BenchRenderState : ItemState() {
        val lattice = WorldLattice.State()
    }

    /** The item over the middle of a bench, large, and its inside for those who see it; drawn by the home block, at the bench's corner. */
    class BenchRenderer(context: BlockEntityRendererProvider.Context) :
        FloatingItemRenderer<IntegrationBenchBlockEntity>(context, 1.35f, IntegrationBenchBlockEntity::shown, middle = 1.5f, scale = 2f) {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = BenchRenderState()

        override fun extractRenderState(be: IntegrationBenchBlockEntity, state: ItemState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            if (state is BenchRenderState) WorldLattice.extract(be, state.lattice, partialTicks, cameraPosition, resolver)
        }

        override fun submit(state: ItemState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
            super.submit(state, poseStack, collector, camera)
            if (state is BenchRenderState) WorldLattice.submit(state.lattice, poseStack, collector)
        }

        override fun shouldRenderOffScreen(): Boolean = true

        override fun getRenderBoundingBox(be: IntegrationBenchBlockEntity): AABB = AABB(be.blockPos).expandTowards(2.0, 3.0, 2.0).inflate(1.0, 0.0, 1.0)
    }
}
