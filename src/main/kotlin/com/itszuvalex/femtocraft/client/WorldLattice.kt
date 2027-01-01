package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.BenchAction
import com.itszuvalex.femtocraft.arts.BenchPayload
import com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity
import com.itszuvalex.femtocraft.arts.Lattice
import com.itszuvalex.femtocraft.arts.LatticeState
import com.itszuvalex.femtocraft.arts.Lattices
import com.itszuvalex.femtocraft.arts.Strain
import com.itszuvalex.itszulib.research.TechTreeLayout.Point
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.SubmitNodeCollector
import net.minecraft.client.renderer.item.ItemModelResolver
import net.minecraft.client.renderer.item.ItemStackRenderState
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.InputEvent
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * The inside of an open item, floating over its integration bench (DECISIONS D30): the same nodes as on [LatticeScreen], on an
 * upright pane that turns to whoever looks at it. Looking at a node tells about it and using it adds it; using the item opens
 * it, and sneaking closes and takes it. Only nanite hosts see it, and only if they want to ([FemtoClientConfig]).
 */
object WorldLattice {
    // The pane, in blocks from its middle, which is over the bench's.
    private const val MIDDLE = 2.95
    private const val COLUMN = .62
    private const val ROW = .42
    private const val HALF_NODE = .16f
    private const val ITEM_RADIUS = .45

    /** A letter's pixel. */
    private const val LETTER = .0115f
    private const val LINE = 10
    private const val BRIGHT = 0xF000F0
    private const val TEXT_BACK = 0xB0101418.toInt()

    private const val IN = 0xFF55D080.toInt()
    internal const val CAN = 0xFFF0D860.toInt()
    private const val SHORT = 0xFFB07040.toInt()
    private const val STUCK = 0xFFE04040.toInt()
    private const val FILL = 0xFF2E7A50.toInt()
    private const val LOCKED = 0x70808890

    // Later: only to hosts who let the nanites change their eyes.
    /** Whether [player] sees such things in the world. */
    fun isShownTo(player: Player): Boolean = FemtoClientConfig.inWorldIndicators() && !player.isSpectator && NaniteHost.isHost(player)

    /** The pane over [bench] as seen from [eye]: from here x is to the viewer's right, y up and z towards them. */
    private class Pane(bench: IntegrationBenchBlockEntity, val eye: Vec3) {
        val middle: Vec3 = bench.center().let { Vec3(it.x, it.y - IntegrationBenchBlockEntity.FLOATS_AT + MIDDLE, it.z) }
        val turn: Double = atan2(eye.x - middle.x, eye.z - middle.z)

        fun local(v: Vec3): Vec3 = v.yRot(-turn.toFloat())

        /** Where somebody looking along [direction] sees the pane, and how far away; null if they do not. */
        fun seen(direction: Vec3): Pair<Vec3, Double>? {
            val from = local(eye.subtract(middle))
            val along = local(direction)
            val t = if (along.z >= -1e-4) return null else -from.z / along.z
            return from.add(along.scale(t)) to t
        }
    }

    private fun place(lattice: Lattice, at: Point): Vec3 =
        Vec3((at.x - (lattice.layout.width - 1) / 2) * COLUMN, ((lattice.layout.height - 1) / 2 - at.y) * ROW, 0.0)

    /** What the player looks at: a node, or for null the item. */
    private class Target(val bench: IntegrationBenchBlockEntity, val node: Identifier?)

    private fun target(bench: IntegrationBenchBlockEntity, player: Player, partialTicks: Float): Target? {
        val stack = bench.shown
        val lattice = Lattices.of(stack) ?: return null
        val eye = player.getEyePosition(partialTicks)
        val direction = player.getViewVector(partialTicks)
        // Not through what stands in between; the bench itself may be behind.
        val hit = Minecraft.getInstance().hitResult
        val blocked = if (hit == null || hit.type == HitResult.Type.MISS) Double.MAX_VALUE else hit.location.distanceTo(eye) + .1
        val far = minOf(blocked, com.itszuvalex.femtocraft.arts.BenchHands.REACH)
        if (Lattices.state(stack).open) Pane(bench, eye).seen(direction)?.takeIf { it.second < far }?.let { (at, _) ->
            lattice.layout.positions.entries.firstOrNull { (_, p) -> place(lattice, p).let { maxOf(Math.abs(it.x - at.x), Math.abs(it.y - at.y)) < HALF_NODE + .02 } }
                ?.let { return Target(bench, it.key) }
        }
        val item = bench.center().subtract(eye)
        val along = item.dot(direction)
        return if (along in 0.0..far && item.subtract(direction.scale(along)).length() < ITEM_RADIUS) Target(bench, null) else null
    }

    /** What a bench's renderer draws, worked out for one frame. */
    class State {
        internal class Node(val x: Float, val y: Float, val color: Int, val size: Float, val icon: ItemStackRenderState, val filled: Float)
        internal class Line(val from: Vec3, val to: Vec3, val color: Int)
        internal class Text(val x: Float, val y: Float, val text: FormattedCharSequence, val centered: Int)

        internal var turn = 0f
        internal val nodes = ArrayList<Node>()
        internal val lines = ArrayList<Line>()
        internal val texts = ArrayList<Text>()
    }

    /** The home block of the bench last drawn whose item the player looks at, so that clicks need no search. */
    private var looked: Target? = null
    private var lookedAt = 0L

    fun extract(bench: IntegrationBenchBlockEntity, state: State, partialTicks: Float, camera: Vec3, resolver: ItemModelResolver) {
        state.nodes.clear()
        state.lines.clear()
        state.texts.clear()
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val level = bench.level ?: return
        val stack = bench.shown
        val lattice = Lattices.of(stack) ?: return
        if (!isShownTo(player) || camera.distanceToSqr(bench.center()) > RANGE * RANGE) return
        val target = target(bench, player, partialTicks)
        if (target != null) {
            looked = target
            lookedAt = level.gameTime
        } else if (looked?.bench === bench) looked = null

        val pane = Pane(bench, camera)
        state.turn = pane.turn.toFloat()
        val inside = Lattices.state(stack)
        val font = minecraft.font
        fun text(x: Float, y: Float, line: Component, centered: Boolean = false) {
            state.texts += State.Text(x, y, line.visualOrderText, if (centered) font.width(line) else 0)
        }
        val time = FemtoRenderers.time(bench, partialTicks)
        if (inside.open) drawTree(lattice, inside, bench, state, target?.node, time, resolver, { x, y, line, centered -> text(x, y, line, centered) })
        if (target != null && target.node == null) {
            val hints = if (inside.open) listOf("close") else listOf("open", "take")
            hints.forEachIndexed { i, hint -> text(0f, (IntegrationBenchBlockEntity.FLOATS_AT - MIDDLE - .4 - .13 * i).toFloat(), Component.translatable("message.femtocraft.bench.$hint").withStyle(ChatFormatting.AQUA), true) }
        }
    }

    private fun drawTree(
        lattice: Lattice, inside: LatticeState, bench: IntegrationBenchBlockEntity, state: State, target: Identifier?, time: Float,
        resolver: ItemModelResolver, text: (Float, Float, Component, Boolean) -> Unit,
    ) {
        val creative = Minecraft.getInstance().player?.abilities?.instabuild == true
        // Lines tremble under tension that nothing holds.
        val shaking = .012 * lattice.unheld(inside, Strain.TENSION).coerceAtMost(4)
        fun shaken(at: Vec3, i: Int) = at.add(shaking * Mth.sin(time * 1.9 + i * 2.1), shaking * Mth.sin(time * 2.3 + i * 1.3), 0.0)
        for ((i, edge) in lattice.layout.edges.withIndex()) {
            val path = listOf(lattice.layout.positions.getValue(edge.from)) + edge.waypoints + lattice.layout.positions.getValue(edge.to)
            val color = if (edge.from in inside.nodes && edge.to in inside.nodes) IN else if (edge.from in inside.nodes) CAN else LOCKED
            path.zipWithNext { a, b -> state.lines += State.Line(shaken(place(lattice, a), i), shaken(place(lattice, b), i + 1), color) }
        }
        val infusing = inside.infusing.associateBy { it.node }
        for ((id, at) in lattice.layout.positions) {
            val node = lattice.nodes.getValue(id)
            val place = place(lattice, at)
            val color = when {
                id in infusing -> if (LatticeLooks.isStuck(node, infusing.getValue(id), bench.available)) STUCK else blend(CAN, IN, .5f + .5f * Mth.sin(time * .3))
                id in inside.nodes -> IN
                !lattice.canAdd(inside, id) -> LOCKED
                creative || bench.available.covers(node.cost) -> CAN
                else -> SHORT
            }
            val icon = ItemStackRenderState()
            resolver.updateForTopItem(icon, ItemStack(BuiltInRegistries.ITEM.getValue(node.icon)), ItemDisplayContext.GUI, bench.level, null, 0)
            state.nodes += State.Node(place.x.toFloat(), place.y.toFloat(), color, HALF_NODE * if (id == target) 1.2f else 1f, icon, infusing[id]?.progress(node.cost) ?: 0f)
        }
        // Over the tree, clear of the item under it.
        val high = (lattice.layout.height / 2 * ROW).toFloat() + .12f
        val lines = Strain.entries.map { LatticeLooks.strain(lattice, inside, it) }
        text(-.57f, high + .13f, lines[0], true)
        text(.57f, high + .13f, lines[1], true)
        text(0f, high + .26f, LatticeLooks.holding(lattice, inside, bench.available, bench.steadied), true)
        text(0f, high, LatticeLooks.calm(inside.infusing.size), true)
        if (target != null) {
            val about = LatticeLooks.describe(lattice, inside, target, bench.available) +
                if (lattice.canAdd(inside, target) && (creative || bench.available.covers(lattice.nodes.getValue(target).cost))) listOf(Component.translatable("message.femtocraft.bench.add").withStyle(ChatFormatting.AQUA)) else emptyList()
            val left = (lattice.layout.width / 2 * COLUMN).toFloat() + .02f
            val top = about.size * LINE * LETTER / 2
            about.forEachIndexed { i, line -> text(left, top - i * LINE * LETTER, line, false) }
        }
    }

    private fun blend(from: Int, to: Int, t: Float): Int {
        fun channel(shift: Int) = Mth.lerp(t, (from ushr shift and 0xFF).toFloat(), (to ushr shift and 0xFF).toFloat()).toInt() shl shift
        return channel(24) or channel(16) or channel(8) or channel(0)
    }

    /** Draws [state] with the pose at the lowest corner of the bench's home block. */
    fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector) {
        if (state.nodes.isEmpty() && state.texts.isEmpty()) return
        poseStack.pushPose()
        poseStack.translate(1.5, MIDDLE, 1.5)
        poseStack.mulPose(Axis.YP.rotation(state.turn))
        val nodes = state.nodes.toList()
        val lines = state.lines.toList()
        if (nodes.isNotEmpty()) collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, buffer ->
            for (line in lines) line(pose, buffer, line)
            for (node in nodes) {
                val s = node.size
                rect(pose, buffer, node.x - s, node.y - s, node.x + s, node.y + s, .004f, node.color)
                val inner = s - .022f
                rect(pose, buffer, node.x - inner, node.y - inner, node.x + inner, node.y + inner, .008f, 0xFF14181E.toInt())
                // What is being drawn in fills it from below.
                if (node.filled > 0) rect(pose, buffer, node.x - inner, node.y - inner, node.x + inner, node.y - inner + 2 * inner * node.filled, .011f, FILL)
            }
        }
        for (node in nodes) {
            poseStack.pushPose()
            poseStack.translate(node.x, node.y, .014f)
            val size = node.size * 1.6f
            poseStack.scale(size, size, .001f)
            node.icon.submit(poseStack, collector, BRIGHT, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
        }
        for (text in state.texts) {
            poseStack.pushPose()
            poseStack.translate(text.x, text.y, .03f)
            poseStack.scale(LETTER, -LETTER, LETTER)
            collector.submitText(poseStack, -text.centered / 2f, 0f, text.text, false, Font.DisplayMode.NORMAL, BRIGHT, -1, TEXT_BACK, 0)
            poseStack.popPose()
        }
        poseStack.popPose()
    }

    private fun rect(pose: PoseStack.Pose, buffer: VertexConsumer, x0: Float, y0: Float, x1: Float, y1: Float, z: Float, color: Int) {
        buffer.addVertex(pose, x0, y0, z).setColor(color)
        buffer.addVertex(pose, x1, y0, z).setColor(color)
        buffer.addVertex(pose, x1, y1, z).setColor(color)
        buffer.addVertex(pose, x0, y1, z).setColor(color)
    }

    private fun line(pose: PoseStack.Pose, buffer: VertexConsumer, line: State.Line) {
        val dx = line.to.x - line.from.x
        val dy = line.to.y - line.from.y
        val length = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-4)
        val nx = (-dy / length * .012).toFloat()
        val ny = (dx / length * .012).toFloat()
        fun vertex(v: Vec3, side: Int) = buffer.addVertex(pose, v.x.toFloat() + side * nx, v.y.toFloat() + side * ny, 0f).setColor(line.color)
        vertex(line.from, 1)
        vertex(line.from, -1)
        vertex(line.to, -1)
        vertex(line.to, 1)
    }

    /** Using what the player looks at, before the game uses the block or item behind it. */
    fun click(event: InputEvent.InteractionKeyMappingTriggered) {
        if (!event.isUseItem || event.hand != InteractionHand.MAIN_HAND) return
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val level = minecraft.level ?: return
        if (!isShownTo(player)) return
        val target = looked?.takeIf { level.gameTime - lookedAt <= 2 && !it.bench.isRemoved }
        fun send(bench: IntegrationBenchBlockEntity, action: BenchAction, node: Identifier = BenchPayload.NO_NODE) {
            ClientPacketDistributor.sendToServer(BenchPayload(bench.blockPos, action, node))
            event.isCanceled = true
            event.setSwingHand(true)
        }
        if (target != null) {
            val open = Lattices.state(target.bench.shown).open
            when {
                target.node != null -> send(target.bench, BenchAction.ADD, target.node)
                player.isShiftKeyDown -> send(target.bench, if (open) BenchAction.CLOSE else BenchAction.TAKE)
                !open -> send(target.bench, BenchAction.OPEN)
                // Nothing by mistake: an open item needs sneaking.
                else -> event.isCanceled = true
            }
            return
        }
        // The bench itself: what lies closed on it opens here rather than on a screen. Once it is open, the bench still shows the screen.
        val hit = minecraft.hitResult as? BlockHitResult ?: return
        if (hit.type != HitResult.Type.BLOCK || player.isShiftKeyDown) return
        val bench = level.getBlockEntity(hit.blockPos) as? IntegrationBenchBlockEntity ?: return
        val stack = bench.stack()
        if (!stack.isEmpty && !Lattices.state(stack).open) send(bench, BenchAction.OPEN)
    }

    /** Blocks from which it is drawn. */
    private const val RANGE = 12.0
}
