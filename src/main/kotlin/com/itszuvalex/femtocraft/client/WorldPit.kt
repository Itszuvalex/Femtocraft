package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.BenchHands
import com.itszuvalex.femtocraft.arts.Grid
import com.itszuvalex.femtocraft.arts.GridState
import com.itszuvalex.femtocraft.arts.Grids
import com.itszuvalex.femtocraft.arts.LatticePitBlockEntity
import com.itszuvalex.femtocraft.arts.LoosePieceItem
import com.itszuvalex.femtocraft.arts.Piece
import com.itszuvalex.femtocraft.arts.PieceKind
import com.itszuvalex.femtocraft.arts.PitAction
import com.itszuvalex.femtocraft.arts.PitPayload
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.ChatFormatting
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
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.InputEvent
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import java.util.WeakHashMap
import kotlin.math.atan2

/**
 * The grid on the floor of a lattice pit (DECISIONS D30): its pieces, moving up, down and around as it changes, and for hosts a row of
 * microstructures floating over the far rim to pick from. Everything is done by looking and using. Places here are in blocks from the
 * pit's lowest corner, where its home block is.
 */
object WorldPit {
    private const val FLOOR = LatticePitBlockEntity.FLOOR
    private const val MIDDLE = 2.5

    /** How much of its spot a piece fills. */
    private const val FILLS = .8

    /** How much of a fused piece still shows. */
    private const val FLUSH = .12
    private const val BRIGHT = 0xF000F0
    private const val LETTER = .0135f
    private const val LINE = 10
    private const val TEXT_BACK = 0xB0101418.toInt()
    private const val PALETTE_STEP = .5
    private const val PALETTE_UP = 1.35
    private const val PALETTE_AWAY = 2.3
    private const val HALF_ICON = .17

    /** Blocks from which texts and the row are drawn. */
    private const val RANGE = 9.0

    private const val BOARD = 0xFF12161C.toInt()
    private const val GROOVE = 0xFF2C3642.toInt()
    private const val ASLEEP = 0xFF6A7480.toInt()
    private const val LINKED = 0xFFE0C050.toInt()
    private const val AWAKE = 0xFF50E08A.toInt()
    private const val TROUBLE = 0xFFF04838.toInt()
    private const val LOOKED = 0xFFBFE8FF.toInt()
    private const val WAY = 0xFF3A6A80.toInt()
    private const val MISSING = 0xFFB04030.toInt()

    /** What the next piece is made of, and the piece (by id) about to be slid. */
    var chosen: PieceKind = PieceKind.FILAMENTS
    private var carried: Int? = null

    private sealed interface Target
    private data class Spot(val at: Int) : Target
    private data class Choice(val kind: PieceKind) : Target

    private class Looked(val pit: LatticePitBlockEntity, val target: Target)

    private var looked: Looked? = null
    private var lookedAt = 0L

    private fun mayUse(player: Player) = !player.isSpectator && NaniteHost.isHost(player)

    private fun corner(pit: LatticePitBlockEntity) = Vec3.atLowerCornerOf(pit.blockPos)

    /** The row's middle and how far it is turned, seen from [eye]. */
    private fun palette(eye: Vec3): Pair<Vec3, Double> {
        val away = Vec3(MIDDLE - eye.x, 0.0, MIDDLE - eye.z).let { if (it.lengthSqr() < .01) Vec3(0.0, 0.0, -1.0) else it.normalize() }
        return Vec3(MIDDLE + away.x * PALETTE_AWAY, PALETTE_UP, MIDDLE + away.z * PALETTE_AWAY) to atan2(-away.x, -away.z)
    }

    private fun target(pit: LatticePitBlockEntity, grid: Grid, state: GridState, player: Player, partialTicks: Float): Target? {
        val eye = player.getEyePosition(partialTicks).subtract(corner(pit))
        val look = player.getViewVector(partialTicks)
        val hit = Minecraft.getInstance().hitResult
        // Blocks in between are in the way, the floor itself and its rim are not.
        val far = if (hit == null || hit.type == HitResult.Type.MISS) BenchHands.REACH else minOf(BenchHands.REACH, hit.location.subtract(corner(pit)).distanceTo(eye) + .15)
        val (middle, turn) = palette(eye)
        val from = eye.subtract(middle).yRot(-turn.toFloat())
        val along = look.yRot(-turn.toFloat())
        if (along.z < -1e-4) {
            val t = -from.z / along.z
            val at = from.add(along.scale(t))
            if (t < BenchHands.REACH) PieceKind.entries.forEach { if (Math.abs(at.x - paletteX(it)) < PALETTE_STEP / 2 && Math.abs(at.y) < HALF_ICON * 1.4) return Choice(it) }
        }
        val step = LatticePitBlockEntity.WIDTH / grid.size
        val end = eye.add(look.scale(far))
        val blocks = (state.pieces.filterValues { !it.fused }.keys + grid.core + grid.nodes.keys).mapNotNull { at ->
            val (x, z) = LatticePitBlockEntity.offset(grid, at)
            val half = step * FILLS / 2
            val high = if (at in state.pieces || at == grid.core) 2 * half else half
            AABB(x - half, FLOOR, z - half, x + half, FLOOR + high, z + half).clip(eye, end).map { at to it.distanceToSqr(eye) }.orElse(null)
        }
        blocks.minByOrNull { it.second }?.let { return Spot(it.first) }
        if (look.y >= -1e-4) return null
        val t = (FLOOR - eye.y) / look.y
        val at = eye.add(look.scale(t))
        val column = Mth.floor((at.x - 1) / step)
        val row = Mth.floor((at.z - 1) / step)
        return if (t in 0.0..far + .1 && column in 0 until grid.size && row in 0 until grid.size) Spot(column + row * grid.size) else null
    }

    private fun paletteX(kind: PieceKind) = (kind.ordinal - (PieceKind.entries.size - 1) / 2.0) * PALETTE_STEP

    // What moves: each piece glides to where it should be, by its id, and sinks once it is gone.

    private class Moving(var kind: PieceKind, var x: Double, var z: Double, var spot: Int) {
        val way = ArrayDeque<Int>()
        var up = 0.0
        var goal = 0.0
    }

    private class Motion {
        val pieces = HashMap<Int, Moving>()
        var grid: Grid? = null
        var last = 0.0
        var board = 0.0
        var before: GridState? = null
    }

    private val motions = WeakHashMap<LatticePitBlockEntity, Motion>()

    private fun move(pit: LatticePitBlockEntity, state: GridState?, now: Double): Motion {
        val isNew = pit !in motions
        val motion = motions.getOrPut(pit) { Motion() }
        // Out of sight for long: no catching up.
        val dt = if (isNew) 100.0 else (now - motion.last).coerceIn(0.0, 100.0)
        motion.last = now
        val grid = state?.let { Grids[it.grid] }
        if (grid != null && grid !== motion.grid) {
            motion.pieces.clear()
            motion.grid = grid
        }
        motion.board = approach(motion.board, if (grid == null) 0.0 else 1.0, dt / 12)
        val shown = motion.grid ?: return motion
        val present = HashSet<Int>()
        if (state != null && grid != null) for ((at, piece) in state.pieces) {
            present += piece.id
            val (x, z) = LatticePitBlockEntity.offset(grid, at)
            val moving = motion.pieces.getOrPut(piece.id) { Moving(piece.kind, x, z, at) }
            if (moving.spot != at) {
                val before = motion.before?.takeIf { it.grid == state.grid }
                moving.way += before?.let { grid.path(it, moving.spot, at) }?.drop(1) ?: listOf(at)
                moving.spot = at
            }
            moving.goal = if (piece.fused) FLUSH else (.15 + .85 * piece.got / Piece.COST).coerceAtMost(1.0)
        }
        motion.before = state
        val gone = motion.pieces.iterator()
        for ((id, moving) in gone) {
            if (id !in present) moving.goal = 0.0
            moving.up = approach(moving.up, moving.goal, dt / 7)
            var left = dt * .25
            while (left > 0 && moving.way.isNotEmpty()) {
                val (x, z) = LatticePitBlockEntity.offset(shown, moving.way.first())
                val far = Math.hypot(x - moving.x, z - moving.z)
                if (far <= left) {
                    moving.x = x
                    moving.z = z
                    moving.way.removeFirst()
                } else {
                    moving.x += (x - moving.x) / far * left
                    moving.z += (z - moving.z) / far * left
                }
                left -= far
            }
            if (id !in present && moving.up <= 0) gone.remove()
        }
        if (motion.board <= 0) motion.grid = null
        return motion
    }

    private fun approach(from: Double, to: Double, by: Double) = if (from < to) minOf(to, from + by) else maxOf(to, from - by)

    class State : BlockEntityRenderState() {
        internal class Block(val x: Double, val y: Double, val z: Double, val size: Double, val icon: ItemStackRenderState, val bright: Boolean)
        internal class Rect(val x0: Double, val z0: Double, val x1: Double, val z1: Double, val y: Double, val color: Int)
        internal class Choice(val x: Double, val icon: ItemStackRenderState, val color: Int, val amount: FormattedCharSequence, val width: Int)
        internal class Text(val line: FormattedCharSequence, val width: Int)

        internal val blocks = ArrayList<Block>()
        internal val rects = ArrayList<Rect>()
        internal val choices = ArrayList<Choice>()
        internal val texts = ArrayList<Text>()
        internal var palette = Vec3.ZERO
        internal var turn = 0f
        internal var light = 0
    }

    class Renderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<LatticePitBlockEntity, State> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = State()

        override fun extractRenderState(be: LatticePitBlockEntity, state: State, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            state.blocks.clear()
            state.rects.clear()
            state.choices.clear()
            state.texts.clear()
            state.light = state.lightCoords
            if (be.isHome) extract(be, state, partialTicks, cameraPosition, resolver)
        }

        override fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) = WorldPit.submit(state, poseStack, collector)

        override fun shouldRenderOffScreen(): Boolean = true

        override fun getRenderBoundingBox(be: LatticePitBlockEntity): AABB = AABB(be.blockPos).expandTowards(4.0, 2.0, 4.0).inflate(1.0, 0.0, 1.0)
    }

    private fun extract(pit: LatticePitBlockEntity, out: State, partialTicks: Float, camera: Vec3, resolver: ItemModelResolver) {
        val level = pit.level ?: return
        val inside = pit.shown
        val now = level.gameTime + partialTicks.toDouble()
        val motion = move(pit, inside, now)
        val grid = motion.grid ?: return
        val player = Minecraft.getInstance().player ?: return
        val near = mayUse(player) && camera.distanceToSqr(corner(pit).add(MIDDLE, FLOOR, MIDDLE)) < RANGE * RANGE
        val target = if (near && inside != null) target(pit, grid, inside, player, partialTicks) else null
        if (target != null) {
            looked = Looked(pit, target)
            lookedAt = level.gameTime
        } else if (looked?.pit === pit) looked = null

        fun icon(stack: ItemStack, context: ItemDisplayContext) = ItemStackRenderState().also { resolver.updateForTopItem(it, stack, context, level, null, 0) }
        val step = LatticePitBlockEntity.WIDTH / grid.size
        val size = step * FILLS
        val floor = FLOOR + .004
        // Four times [y] apart: closer, they flicker into each other from a few blocks away.
        fun rect(spot: Int, half: Double, y: Double, color: Int) {
            val (x, z) = LatticePitBlockEntity.offset(grid, spot)
            out.rects += State.Rect(x - half, z - half, x + half, z + half, floor + y * 4, color)
        }
        // Spot by spot: these are drawn from far to near, so one large quad would cover half of what lies on it.
        for (spot in 0 until grid.size * grid.size) rect(spot, step / 2 * motion.board, 0.0, BOARD)
        fun block(x: Double, z: Double, up: Double, stack: ItemStack, high: Double = 1.0, bright: Boolean = false) {
            out.blocks += State.Block(x, FLOOR + size * (up * high - .5), z, size, icon(stack, ItemDisplayContext.NONE), bright)
        }

        val live = inside?.let(grid::live).orEmpty()
        val awake = inside?.let(grid::awake).orEmpty()
        if (motion.board >= 1) {
            for (spot in 0 until grid.size * grid.size) rect(spot, step * .46, .002, GROOVE)
            for (spot in live) if (spot !in grid.nodes) rect(spot, step * .46, .004, LINKED)
            for (spot in grid.nodes.keys) rect(spot, step * .49, .004, if (spot in awake) AWAKE else if (spot in live) LINKED else ASLEEP)
        }
        val run = inside?.run
        val flash = Mth.sin(now * .9) > 0
        for (spot in inside?.pieces.orEmpty().filterValues { it.burst }.keys + listOfNotNull(run?.trouble)) if (flash) rect(spot, step * .5, .006, TROUBLE)
        // Where the run waits for something.
        run?.left(inside.pieces)?.let { (spot, kind) -> if (inside.pieces[spot]?.isBuiltAs(kind) != true) rect(spot, step * .46, .006, if (flash) MISSING else LINKED) }

        val at = (target as? Spot)?.at
        val lifted = inside?.pieces?.entries?.firstOrNull { it.value.id == carried && !it.value.fused }?.key
        if (lifted == null) carried = null
        val way = if (lifted != null && at != null) grid.path(inside, lifted, at) else null
        way?.forEach { rect(it, step * .46, .007, WAY) }
        if (at != null) rect(at, step * .5, .008, LOOKED)
        if (at != null && at !in (inside?.pieces?.filterValues { !it.fused }?.keys.orEmpty())) rect(at, step * .42, .010, GROOVE)

        LatticePitBlockEntity.offset(grid, grid.core).let { (x, z) -> block(x, z, motion.board, ItemStack(Items.LODESTONE), .9) }
        // A node shows what it wants, low in the floor.
        for ((spot, kind) in grid.nodes) LatticePitBlockEntity.offset(grid, spot).let { (x, z) -> block(x, z, motion.board, kind.icon(), .3, spot in awake) }
        val shaking = inside?.pieces?.filter { (spot, piece) -> piece.burst || spot == run?.trouble }?.values?.map { it.id }.orEmpty().toSet()
        for ((id, piece) in motion.pieces) {
            val shake = if (id in shaking) .02 * Mth.sin(now * 2.7) else 0.0
            val lift = if (id == carried) .25 + .05 * Mth.sin(now * .2) else 0.0
            block(piece.x + shake, piece.z - shake, piece.up + lift, piece.kind.icon())
        }

        if (!near || inside == null) return
        val (middle, turn) = palette(camera.subtract(corner(pit)))
        out.palette = middle
        out.turn = turn.toFloat()
        val font = Minecraft.getInstance().font
        val held = player.mainHandItem.get(LoosePieceItem.KIND.get())
        for (kind in PieceKind.entries) {
            val n = pit.available[kind.microstructure] ?: 0
            val amount = Component.literal(n.toString()).withStyle(if (n >= Piece.COST) ChatFormatting.WHITE else ChatFormatting.RED)
            val color = if ((target as? Choice)?.kind == kind) LOOKED else if (kind == (held ?: chosen)) AWAKE else ASLEEP
            out.choices += State.Choice(paletteX(kind), icon(kind.icon(), ItemDisplayContext.GUI), color, amount.visualOrderText, font.width(amount))
        }
        for (line in describe(grid, inside, target, lifted, way != null, held, live, awake)) out.texts += State.Text(line.visualOrderText, font.width(line))
    }

    private fun describe(grid: Grid, state: GridState, target: Target?, lifted: Int?, canSlide: Boolean, held: PieceKind?, live: Set<Int>, awake: Set<Int>): List<Component> {
        fun say(key: String, vararg args: Any) = Component.translatable("pit.femtocraft.say.$key", *args)
        fun hint(key: String, vararg args: Any) = say(key, *args).withStyle(ChatFormatting.AQUA)
        fun bad(key: String, vararg args: Any) = say(key, *args).withStyle(ChatFormatting.RED)
        val run = state.run
        return when (target) {
            null -> if (run != null) listOf(say("running", run.plan.count { (at, _) -> state.pieces[at]?.fused == true }, run.plan.size)) else listOf(grid.displayName)
            is Choice -> listOf(target.kind.displayName, target.kind.about.copy().withStyle(ChatFormatting.GRAY), hint("choose"))
            is Spot -> {
                val piece = state.pieces[target.at]
                when {
                    target.at == grid.core -> buildList {
                        add(grid.displayName)
                        when {
                            run != null -> add(say("running", run.plan.count { (at, _) -> state.pieces[at]?.fused == true }, run.plan.size))
                            awake.isEmpty() -> add(bad("nothing_awake"))
                            state.pieces.values.any { !it.isBuilt } -> add(bad("still_building"))
                            else -> add(hint("run", awake.size, grid.nodes.size))
                        }
                        add(say("clear").withStyle(ChatFormatting.GRAY))
                    }
                    target.at in grid.nodes -> listOf(say("node", grid.nodes.getValue(target.at).displayName),
                        if (target.at in awake) say("awake").withStyle(ChatFormatting.GREEN) else if (target.at in live) hint("wants") else hint("unlinked"))
                    piece == null && lifted != null -> listOf(if (canSlide) hint("slide") else bad("no_way"))
                    piece == null -> listOf(held?.let { hint("put_back", it.displayName) } ?: hint("add", chosen.displayName))
                    piece.burst || run?.trouble == target.at -> listOf(piece.kind.displayName, bad("press"))
                    piece.fused -> listOf(piece.kind.displayName, say("fused").withStyle(ChatFormatting.GREEN))
                    else -> buildList {
                        add(piece.kind.displayName)
                        if (!piece.isBuilt) add(say("building", piece.got, Piece.COST))
                        else if (grid.canMisbehave(state, target.at)) add(say("risk.${piece.kind.name.lowercase()}").withStyle(ChatFormatting.GOLD))
                        add(hint(if (state.pieces[lifted]?.id == piece.id) "put_down" else "pick_up"))
                        add(say("remove").withStyle(ChatFormatting.GRAY))
                    }
                }
            }
        }
    }

    private fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector) {
        val rects = state.rects.toList()
        if (rects.isNotEmpty()) collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, buffer -> for (r in rects) flat(pose, buffer, r) }
        for (block in state.blocks) {
            poseStack.pushPose()
            poseStack.translate(block.x, block.y, block.z)
            poseStack.scale(block.size.toFloat(), block.size.toFloat(), block.size.toFloat())
            block.icon.submit(poseStack, collector, if (block.bright) BRIGHT else state.light, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
        }
        if (state.choices.isEmpty()) return
        poseStack.pushPose()
        poseStack.translate(state.palette)
        poseStack.mulPose(Axis.YP.rotation(state.turn))
        val choices = state.choices.toList()
        collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, buffer ->
            for (c in choices) {
                upright(pose, buffer, c.x, HALF_ICON + .02, 0f, c.color)
                upright(pose, buffer, c.x, HALF_ICON, .004f, BOARD)
            }
        }
        fun letters(x: Double, y: Double, line: FormattedCharSequence, width: Int, back: Int) {
            poseStack.pushPose()
            poseStack.translate(x, y, .03)
            poseStack.scale(LETTER, -LETTER, LETTER)
            collector.submitText(poseStack, -width / 2f, 0f, line, false, Font.DisplayMode.NORMAL, BRIGHT, -1, back, 0)
            poseStack.popPose()
        }
        for (c in state.choices) {
            poseStack.pushPose()
            poseStack.translate(c.x, 0.0, .01)
            poseStack.scale(.26f, .26f, .001f)
            c.icon.submit(poseStack, collector, BRIGHT, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
            letters(c.x, -HALF_ICON - .04, c.amount, c.width, TEXT_BACK)
        }
        val top = HALF_ICON + .06 + state.texts.size * LINE * LETTER
        state.texts.forEachIndexed { i, text -> letters(0.0, top - i * LINE * LETTER, text.line, text.width, TEXT_BACK) }
        poseStack.popPose()
    }

    private fun flat(pose: PoseStack.Pose, buffer: VertexConsumer, r: State.Rect) {
        fun v(x: Double, z: Double) = buffer.addVertex(pose, x.toFloat(), r.y.toFloat(), z.toFloat()).setColor(r.color)
        v(r.x0, r.z0)
        v(r.x0, r.z1)
        v(r.x1, r.z1)
        v(r.x1, r.z0)
    }

    private fun upright(pose: PoseStack.Pose, buffer: VertexConsumer, x: Double, half: Double, z: Float, color: Int) {
        fun v(dx: Double, dy: Double) = buffer.addVertex(pose, (x + dx).toFloat(), dy.toFloat(), z).setColor(color)
        v(-half, -half)
        v(half, -half)
        v(half, half)
        v(-half, half)
    }

    /** Using what the player looks at, before the game uses the block or item behind it. */
    fun click(event: InputEvent.InteractionKeyMappingTriggered) {
        if (!event.isUseItem || event.hand != InteractionHand.MAIN_HAND) return
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val level = minecraft.level ?: return
        val looked = looked?.takeIf { level.gameTime - lookedAt <= 2 && !it.pit.isRemoved && mayUse(player) } ?: return
        val state = looked.pit.shown ?: return
        val grid = Grids[state.grid] ?: return
        event.isCanceled = true
        event.setSwingHand(false)
        fun send(action: PitAction, spot: Int, other: Int = 0) {
            ClientPacketDistributor.sendToServer(PitPayload(looked.pit.blockPos, action, spot, other))
            event.setSwingHand(true)
        }
        when (val target = looked.target) {
            is Choice -> {
                chosen = target.kind
                carried = null
            }
            is Spot -> {
                val at = target.at
                val piece = state.pieces[at]
                val lifted = state.pieces.entries.firstOrNull { it.value.id == carried }?.key
                when {
                    at == grid.core -> if (player.isShiftKeyDown) send(PitAction.CLEAR, at) else send(PitAction.RUN, at)
                    piece != null && (piece.burst || state.run?.trouble == at) -> send(PitAction.PRESS, at)
                    piece != null && piece.fused -> Unit
                    piece != null && player.isShiftKeyDown -> send(PitAction.REMOVE, at)
                    piece != null -> carried = if (carried == piece.id) null else piece.id
                    lifted != null -> {
                        send(PitAction.SLIDE, lifted, at)
                        carried = null
                    }
                    at !in grid.nodes -> send(PitAction.ADD, at, chosen.ordinal)
                }
            }
        }
    }
}
