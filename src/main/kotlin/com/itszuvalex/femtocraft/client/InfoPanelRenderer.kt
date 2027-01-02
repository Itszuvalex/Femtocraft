package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.panel.InfoPanelBlockEntity
import com.itszuvalex.femtocraft.panel.PanelContent
import com.itszuvalex.femtocraft.panel.PanelHistory
import com.itszuvalex.femtocraft.panel.PanelMode
import com.itszuvalex.itszulib.api.storage.StorageEntries
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState
import net.minecraft.client.renderer.feature.ModelFeatureRenderer
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.state.level.CameraRenderState
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.EntityRenderersEvent

/**
 * What an info panel shows, laid out flat: [UNITS] across the block, x to the right and y down as seen from the front. Made once
 * when the panel's readings change (at most once a second) and only drawn in between.
 */
class PanelPicture(private val be: InfoPanelBlockEntity) {
    class Rect(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val color: Int)
    class Line(val x: Float, val y: Float, val scale: Float, val text: FormattedCharSequence, val color: Int)
    class Icon(val x: Float, val y: Float, val item: ItemStackRenderState)

    val revision = be.revision
    val rects = ArrayList<Rect>()
    val lines = ArrayList<Line>()
    val icons = ArrayList<Icon>()
    private val font: Font = Minecraft.getInstance().font

    init {
        if (be.mode == PanelMode.ITEMS) items() else flow()
    }

    private fun text(text: Component, x: Float, y: Float, color: Int, scale: Float = 1f, align: Float = 0f) {
        lines += Line(x - font.width(text) * scale * align, y, scale, text.visualOrderText, color)
    }

    private fun message(key: String) =
        font.split(Component.translatable("gui.femtocraft.info_panel.$key"), (WIDTH / .8f).toInt()).let { rows ->
            rows.forEachIndexed { i, row -> lines += Line(MIDDLE - font.width(row) * .4f, MIDDLE - rows.size * 4f + i * 8f, .8f, row, MUTED) }
        }

    private fun items() {
        if (be.watched.all { it.isEmpty }) return message("no_items")
        if (!be.connected && be.counts.any { it >= 0 }) return message("no_storage")
        val mc = Minecraft.getInstance()
        be.watched.forEachIndexed { i, stack ->
            if (stack.isEmpty) return@forEachIndexed
            val x = LEFT + (i % 3 + .5f) * CELL
            val y = LEFT + i / 3 * CELL
            val item = ItemStackRenderState()
            mc.itemModelResolver.updateForTopItem(item, stack, ItemDisplayContext.GUI, be.level, null, i)
            icons += Icon(x, y + 10f, item)
            val count = be.counts[i]
            text(Component.literal(if (count < 0) "..." else StorageEntries.formatCount(count)), x, y + 19f, if (count == 0L) EMPTY else TEXT, align = .5f)
        }
    }

    private fun flow() {
        val power = be.mode == PanelMode.POWER
        text(Component.translatable("gui.femtocraft.info_panel.title.${be.mode.key}"), LEFT + 1, LEFT + 1, TEXT)
        if (!be.connected) return message("no_${be.mode.key}")
        text(Component.translatable("gui.femtocraft.info_panel.span.${be.span.key}"), RIGHT - 1, LEFT + 2, MUTED, .7f, 1f)
        fun row(i: Int, key: String, value: String, color: Int) {
            val y = LEFT + 12 + i * 8
            text(Component.translatable("gui.femtocraft.info_panel.${be.mode.key}.$key"), LEFT + 1, y, color, .7f)
            text(Component.literal(value), RIGHT - 1, y, color, .7f, 1f)
        }
        val flow = be.flow
        row(0, "supply", amount(flow.supply), SUPPLY)
        row(1, "used", amount(flow.used), USED)
        row(2, "held", if (power) "${amount(flow.held)} / ${amount(flow.limit)}" else amount(flow.held), TEXT)
        var top = LEFT + 37
        if (power) {
            rects += Rect(LEFT + 1, top, RIGHT - 1, top + 4, WELL)
            if (flow.limit > 0) rects += Rect(LEFT + 1, top, LEFT + 1 + (WIDTH - 2) * (flow.held / flow.limit).coerceIn(0f, 1f), top + 4, SUPPLY)
            top += 6
        }
        graph(be.history, LEFT + 1, top, RIGHT - 1, RIGHT - 1)
    }

    /** What there was as a filled area, and what was used as a line over it. The newest point is at the right. */
    private fun graph(history: PanelHistory, x0: Float, y0: Float, x1: Float, y1: Float) {
        rects += Rect(x0, y0, x1, y1, WELL)
        val top = history.top()
        if (history.size == 0 || top <= 0f) return
        val step = (x1 - x0) / PanelHistory.SIZE
        val room = y1 - y0 - THICK - 1
        fun x(i: Int) = x1 - (history.size - i) * step
        fun y(value: Float) = y1 - room * value / top
        /** Runs of the same value, so that a steady network takes two rectangles and not sixty. */
        fun runs(value: (Int) -> Float, each: (Int, Int, Float) -> Unit) {
            var from = 0
            for (i in 1..history.size) if (i == history.size || value(i) != value(from)) {
                each(from, i, value(from))
                from = i
            }
        }
        runs(history::supply) { from, to, v -> if (v > 0) rects += Rect(x(from), y(v), x(to), y1, AREA) }
        runs(history::used) { from, to, v ->
            val before = if (from == 0) v else history.used(from - 1)
            rects += Rect(x(from), y(v) - THICK, x(to), y(v), USED)
            if (before != v) rects += Rect(x(from), minOf(y(v), y(before)) - THICK, x(from) + THICK, maxOf(y(v), y(before)), USED)
        }
        text(Component.literal(amount(top)), x0 + 1, y0 + 1, MUTED, .5f)
    }

    companion object {
        const val UNITS = 96f
        private const val LEFT = 6f
        private const val RIGHT = 90f
        private const val MIDDLE = 48f
        private const val WIDTH = RIGHT - LEFT
        private const val CELL = 28f
        private const val THICK = 1f

        private const val TEXT = 0xFFE0E8F0.toInt()
        private const val MUTED = 0xFF8090A0.toInt()
        private const val EMPTY = 0xFFFF6666.toInt()
        private const val SUPPLY = FemtoScreen.POWER
        private const val USED = 0xFFFFA040.toInt()
        private const val AREA = 0xFF155468.toInt()
        private const val WELL = 0xFF182028.toInt()

        fun amount(value: Float): String = if (value < 1000) FemtoScreen.fmt1(value.toDouble()).removeSuffix(".0") else StorageEntries.formatCount(value.toLong())

        /** [be]'s picture, made again only if its readings changed. */
        fun of(be: InfoPanelBlockEntity): PanelPicture =
            (be.picture as? PanelPicture)?.takeIf { it.revision == be.revision } ?: PanelPicture(be).also { be.picture = it }
    }
}

class InfoPanelState : BlockEntityRenderState() {
    var picture: PanelPicture? = null
    var facing: Direction = Direction.NORTH
}

/** Draws an info panel's [PanelPicture] on its screen, lit by itself, for a camera in front of it. */
class InfoPanelRenderer : BlockEntityRenderer<InfoPanelBlockEntity, InfoPanelState> {
    override fun createRenderState() = InfoPanelState()

    override fun extractRenderState(
        be: InfoPanelBlockEntity, state: InfoPanelState, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?,
    ) {
        super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
        state.facing = HorizontalFacing.front(be.blockState)
        val front = cameraPosition.subtract(Vec3.atCenterOf(be.blockPos)).dot(state.facing.unitVec3) > SCREEN
        state.picture = if (front) PanelPicture.of(be) else null
    }

    override fun submit(state: InfoPanelState, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) {
        val picture = state.picture ?: return
        poseStack.pushPose()
        poseStack.translate(.5f, .5f, .5f)
        poseStack.mulPose(Axis.YP.rotationDegrees(-state.facing.toYRot()))
        poseStack.translate(-.5f, .5f, SCREEN)
        poseStack.scale(1 / PanelPicture.UNITS, -1 / PanelPicture.UNITS, 1 / PanelPicture.UNITS)
        if (picture.rects.isNotEmpty()) collector.submitCustomGeometry(poseStack, RenderTypes.textBackground()) { pose, buffer ->
            picture.rects.forEachIndexed { i, r ->
                // Each a little in front of the one before.
                val z = LAYER * (1 + i.toFloat() / picture.rects.size)
                fun corner(x: Float, y: Float) = buffer.addVertex(pose, x, y, z).setColor(r.color).setLight(FULL_BRIGHT)
                corner(r.x0, r.y1)
                corner(r.x1, r.y1)
                corner(r.x1, r.y0)
                corner(r.x0, r.y0)
            }
        }
        for (icon in picture.icons) {
            poseStack.pushPose()
            poseStack.translate(icon.x, icon.y, LAYER)
            poseStack.scale(ICON, -ICON, .01f)
            icon.item.submit(poseStack, collector, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
        }
        for (line in picture.lines) {
            poseStack.pushPose()
            poseStack.translate(line.x, line.y, LAYER * 3)
            poseStack.scale(line.scale, line.scale, 1f)
            collector.submitText(poseStack, 0f, 0f, line.text, false, Font.DisplayMode.NORMAL, FULL_BRIGHT, line.color, 0, 0)
            poseStack.popPose()
        }
        poseStack.popPose()
    }

    override fun getViewDistance(): Int = InfoPanelBlockEntity.RANGE.toInt()

    companion object {
        private const val FULL_BRIGHT = 0xF000F0

        /** The screen's distance from the block's middle, towards the front (negative: behind it). */
        private const val SCREEN = -4.5f / 16

        /** Between two things in front of each other, in the picture's units. */
        private const val LAYER = .25f
        private const val ICON = 16f

        fun register(event: EntityRenderersEvent.RegisterRenderers) = event.registerBlockEntityRenderer(PanelContent.INFO_PANEL_BE.get()) { InfoPanelRenderer() }
    }
}
