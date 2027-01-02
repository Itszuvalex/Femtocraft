package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.BenchHands
import com.itszuvalex.femtocraft.arts.Gantry
import com.itszuvalex.femtocraft.arts.Grid
import com.itszuvalex.femtocraft.arts.GridState
import com.itszuvalex.femtocraft.arts.Grids
import com.itszuvalex.femtocraft.arts.LatticePitBlockEntity
import com.itszuvalex.femtocraft.arts.Materials
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.PieceItem
import com.itszuvalex.femtocraft.arts.PieceKind
import com.itszuvalex.femtocraft.arts.PitAction
import com.itszuvalex.femtocraft.arts.PitPayload
import com.itszuvalex.femtocraft.arts.Run
import com.itszuvalex.femtocraft.host.NaniteArchetypes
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
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.InputEvent
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.atan2

/**
 * The grid on the floor of a lattice pit (DECISIONS D30): its pieces, moving up, down and around as it changes, and for hosts a few lines
 * about what they look at, where they want them ([PitTexts]). Everything is done by looking and using, with pieces from the hand. Places here are in blocks from the
 * pit's lowest corner, where its home block is.
 */
object WorldPit {
    private const val FLOOR = LatticePitBlockEntity.FLOOR
    private const val MIDDLE = 2.5

    /** How much of its spot a piece fills. */
    private const val FILLS = .8

    /** How much of a fused piece still shows. */
    private const val FLUSH = .22

    /** How high what has to be pressed down in a last moment stands. */
    private const val RISEN = 1.4

    /** Half the height of what fills a piece, in pieces. */
    private const val FILL_HALF = 7.0 / 16

    /** How many lumps are on their way down a beam at a time. */
    private const val LUMPS = 4
    /** How fast the board pulses, in radians a tick: about twice a second. */
    private const val PULSE = Mth.TWO_PI / 10.0

    /** How wide the bars are that show the time left. */
    private const val TIMER = .09
    private const val BRIGHT = 0xF000F0
    private const val LETTER = .0135f
    private const val LINE = 10
    private const val TEXT_BACK = 0xB0101418.toInt()
    private const val TEXT_UP = 1.15
    private const val TEXT_AWAY = 2.3

    /** How far over the spot looked at texts are. */
    private const val TEXT_OVER = .5

    /** A piece that came out is shown small, hovering this far over its spot, in pieces: unlike one that is in place, which stands on the floor. */
    private const val GHOST_OVER = .75
    private const val GHOST_SIZE = .55

    /** What is worked on hovers over the core: its middle over the floor, and its size. */
    private const val BASE_OVER = .62
    private const val BASE_SIZE = .5

    /** How far from the eye texts are drawn. */
    private const val TEXT_NEAR = .6

    /** Blocks from which texts are drawn. */
    private const val RANGE = 9.0

    private const val BOARD = 0xFF12161C.toInt()
    private const val GROOVE = 0xFF2C3642.toInt()
    private const val ASLEEP = 0xFF6A7480.toInt()
    private const val LINKED = 0xFFE0C050.toInt()
    private const val WEAK = 0xFF5A4620.toInt()
    private const val VOID = 0xFF050608.toInt()
    private const val RIFT = 0xFF8A4A30.toInt()
    private const val AWAKE = 0xFF50E08A.toInt()
    private const val TROUBLE = 0xFFF04838.toInt()
    private const val LOOKED = 0xFFBFE8FF.toInt()
    private const val GAP = 0xFF4A1612.toInt()
    private const val STARVED = 0xFFF0A020.toInt()

    private class Looked(val pit: LatticePitBlockEntity, val spot: Int)

    private var looked: Looked? = null
    private var lookedAt = 0L

    private fun mayUse(player: Player) = !player.isSpectator && NaniteHost.isHost(player)

    private fun corner(pit: LatticePitBlockEntity) = Vec3.atLowerCornerOf(pit.blockPos)

    private class Board(val at: Vec3, val turn: Double, val tilt: Double)

    /** Where the texts are, turned to face [eye]: over the spot looked at, or over the far rim. */
    private fun board(eye: Vec3, spot: Pair<Double, Double>?, over: Double): Board {
        val at = if (spot != null) Vec3(spot.first, FLOOR + over, spot.second) else {
            val away = Vec3(MIDDLE - eye.x, 0.0, MIDDLE - eye.z).let { if (it.lengthSqr() < .01) Vec3(0.0, 0.0, -1.0) else it.normalize() }
            Vec3(MIDDLE + away.x * TEXT_AWAY, TEXT_UP, MIDDLE + away.z * TEXT_AWAY)
        }
        val to = at.subtract(eye)
        return Board(at, atan2(-to.x, -to.z), atan2(to.y, to.horizontalDistance()))
    }

    private var hud: List<Component> = emptyList()
    private var hudAt = 0L

    /** What to show on the screen about the spot the player looks at, if that is where they want it. */
    fun onScreen(): List<Component> = if ((Minecraft.getInstance().level?.gameTime ?: return emptyList()) - hudAt in 0..2) hud else emptyList()

    /** The spot the player looks at. */
    private fun target(pit: LatticePitBlockEntity, grid: Grid, state: GridState, player: Player, partialTicks: Float): Int? {
        val eye = player.getEyePosition(partialTicks).subtract(corner(pit))
        val look = player.getViewVector(partialTicks)
        val hit = Minecraft.getInstance().hitResult
        // Blocks in between are in the way, the floor itself and its rim are not.
        val far = if (hit == null || hit.type == HitResult.Type.MISS) BenchHands.REACH else minOf(BenchHands.REACH, hit.location.subtract(corner(pit)).distanceTo(eye) + .15)
        val step = LatticePitBlockEntity.WIDTH / grid.size
        val end = eye.add(look.scale(far))
        val blocks = (state.pieces.filterValues { !it.fused }.keys + state.run?.chance?.risen.orEmpty() + grid.core + grid.nodes.keys + grid.inclusions).mapNotNull { at ->
            val (x, z) = LatticePitBlockEntity.offset(grid, at)
            val half = step * FILLS / 2
            val high = if (state.run?.chance?.risen?.contains(at) == true) 2 * half * RISEN else if (at in state.pieces || at == grid.core) 2 * half else half
            AABB(x - half, FLOOR, z - half, x + half, FLOOR + high, z + half).clip(eye, end).map { at to it.distanceToSqr(eye) }.orElse(null)
        }
        blocks.minByOrNull { it.second }?.let { return it.first }
        if (look.y >= -1e-4) return null
        val t = (FLOOR - eye.y) / look.y
        val at = eye.add(look.scale(t))
        val column = Mth.floor((at.x - 1) / step)
        val row = Mth.floor((at.z - 1) / step)
        return if (t in 0.0..far + .1 && column in 0 until grid.size && row in 0 until grid.size) column + row * grid.size else null
    }

    // What moves: each piece glides to where it should be, by its id, and sinks once it is gone.

    private class Moving(var kind: PieceKind, var x: Double, var z: Double, var spot: Int) {
        val way = ArrayDeque<Int>()
        var up = 0.0
        var goal = 0.0
        var fill = 0.0
        var full = 0.0

        /** How much it still glows from locking down. */
        var glow = 0.0
    }

    private class Motion {
        val pieces = HashMap<Int, Moving>()
        var grid: Grid? = null
        var last = 0.0
        var board = 0.0

        /** When a last moment is over, as far as this client knows, and the beats left when it learned that. */
        var until = 0.0
        var beats = -1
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
        val chance = state?.run?.chance
        if (chance != null && chance.beats != motion.beats) motion.until = now + chance.beats * Run.BEAT_TICKS
        motion.beats = chance?.beats ?: -1
        motion.board = approach(motion.board, if (grid == null) 0.0 else 1.0, dt / 12)
        val shown = motion.grid ?: return motion
        val present = HashSet<Int>()
        if (state != null && grid != null) for ((at, piece) in state.pieces) {
            present += piece.id
            val (x, z) = LatticePitBlockEntity.offset(grid, at)
            val moving = motion.pieces.getOrPut(piece.id) { Moving(piece.kind, x, z, at) }
            if (moving.spot != at) {
                moving.way += at
                moving.spot = at
            }
            val risen = state.run?.chance?.risen?.contains(at) == true
            // It fills where it stands, and locks down into the floor once it is full.
            if (piece.fused && !risen && moving.goal != FLUSH) moving.glow = if (isNew) 0.0 else 1.0
            moving.full = if (piece.fused) 1.0 else (state.run?.filled?.get(at) ?: 0).toDouble() / piece.kind.need
            moving.goal = if (risen) RISEN else if (piece.fused) FLUSH else 1.0
        }
        val gone = motion.pieces.iterator()
        for ((id, moving) in gone) {
            if (id !in present) moving.goal = 0.0
            moving.fill = approach(moving.fill, moving.full, dt / 12)
            if (moving.fill >= moving.full) moving.up = approach(moving.up, moving.goal, dt / 7)
            if (moving.up <= FLUSH) moving.glow = approach(moving.glow, 0.0, dt / 25)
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
        internal class Block(val x: Double, val y: Double, val z: Double, val size: Double, val icon: ItemStackRenderState, val bright: Boolean, val tall: Double = 1.0, val turn: Float = 0f)
        internal class Beam(val from: Vec3, val to: Vec3, val color: Int, val now: Double)
        internal class Rect(val x0: Double, val z0: Double, val x1: Double, val z1: Double, val y: Double, val color: Int)
        internal class Text(val line: FormattedCharSequence, val width: Int)

        internal val blocks = ArrayList<Block>()
        internal val rects = ArrayList<Rect>()
        internal val beams = ArrayList<Beam>()
        internal var eye = Vec3.ZERO
        internal val texts = ArrayList<Text>()
        internal var board = Vec3.ZERO
        internal var turn = 0f
        internal var tilt = 0f
        internal var light = 0
    }

    class Renderer(context: BlockEntityRendererProvider.Context) : BlockEntityRenderer<LatticePitBlockEntity, State> {
        private val resolver: ItemModelResolver = context.itemModelResolver()

        override fun createRenderState() = State()

        override fun extractRenderState(be: LatticePitBlockEntity, state: State, partialTicks: Float, cameraPosition: Vec3, breakProgress: ModelFeatureRenderer.CrumblingOverlay?) {
            super.extractRenderState(be, state, partialTicks, cameraPosition, breakProgress)
            state.blocks.clear()
            state.rects.clear()
            state.texts.clear()
            state.beams.clear()
            state.eye = cameraPosition.subtract(corner(be))
            state.light = state.lightCoords
            if (be.isHome) extract(be, state, partialTicks, cameraPosition, resolver)
        }

        override fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector, camera: CameraRenderState) = WorldPit.submit(state, poseStack, collector)

        override fun shouldRenderOffScreen(): Boolean = true

        override fun getRenderBoundingBox(be: LatticePitBlockEntity): AABB = AABB(be.blockPos).expandTowards(4.0, 5.0, 4.0).inflate(1.0, 0.0, 1.0)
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
        // Most pieces are of the same few kinds: each is looked up once a frame.
        val icons = HashMap<Any, ItemStackRenderState>()
        val step = LatticePitBlockEntity.WIDTH / grid.size
        val size = step * FILLS
        val floor = FLOOR + .004
        // Four times [y] apart: closer, they flicker into each other from a few blocks away.
        fun rect(spot: Int, half: Double, y: Double, color: Int) {
            val (x, z) = LatticePitBlockEntity.offset(grid, spot)
            out.rects += State.Rect(x - half, z - half, x + half, z + half, floor + y * 4, color)
        }
        // All of it pulses in a last moment: red before the item goes, green before it is done. Slow enough not to flicker.
        val last = inside?.run?.chance
        val pulse = if (last == null) 0f else .5f - .5f * Mth.cos(now * PULSE)
        fun pulsing(color: Int, by: Float) = if (last == null) color else ARGB.srgbLerp(pulse * by, color, if (last.node != null) TROUBLE else AWAKE)
        // Spot by spot: these are drawn from far to near, so one large quad would cover half of what lies on it.
        for (spot in 0 until grid.size * grid.size) rect(spot, step / 2 * motion.board, 0.0, pulsing(BOARD, .9f))
        fun block(x: Double, z: Double, up: Double, stack: ItemStack, high: Double = 1.0, bright: Boolean = false) {
            out.blocks += State.Block(x, FLOOR + size * (up * high - .5), z, size, icons.getOrPut(stack.item) { icon(stack, ItemDisplayContext.NONE) }, bright)
        }

        val pressure = if (inside != null) pit.shownPressure else emptyMap()
        val awake = if (inside != null) pit.shownAwake else emptySet()
        val run = inside?.run
        // Redder the further it is pushed past what the pit holds.
        val hot = ARGB.srgbLerp(((inside?.let { grid.strain(it, pit.safe) } ?: 0) / 6f).coerceIn(0f, 1f), LINKED, TROUBLE)
        if (motion.board >= 1) {
            for (spot in 0 until grid.size * grid.size) rect(spot, step * .46, .002, pulsing(GROOVE, .6f))
            // The weaker, the darker, with a wave running outward.
            for ((spot, p) in pressure) if (spot !in grid.nodes) {
                val wave = .8f + .2f * Mth.sin(now * .25 - 1.1 * (abs(spot % grid.size - grid.core % grid.size) + abs(spot / grid.size - grid.core / grid.size)))
                rect(spot, step * .46, .004, ARGB.srgbLerp((p.toFloat() / maxOf(1, grid.source(inside!!)) * wave).coerceIn(0f, 1f), WEAK, hot))
            }
            for (spot in grid.cracks) {
                rect(spot, step * .4, .004, RIFT)
                rect(spot, step * .32, .006, VOID)
            }
            for (spot in grid.nodes.keys) rect(spot, step * .49, .004, if (spot in awake && run == null || run != null && spot in run.done) AWAKE else if ((pressure[spot] ?: 0) > grid.nodes.getValue(spot).most) TROUBLE else if (spot in pressure) LINKED else ASLEEP)
        }
        val flash = Mth.sin(now * .9) > 0
        for (spot in inside?.pieces.orEmpty().filterValues { it.burst }.keys + listOfNotNull(run?.trouble)) if (flash) rect(spot, step * .5, .006, TROUBLE)
        // What is being filled, as long as there is something to fill it with.
        val heads = pit.heads()
        if (run != null && run.chance == null) for ((head, step) in run.next(inside.pieces)) {
            val (spot, kind) = step
            val nozzle = heads.getOrNull(head)?.nozzle ?: continue
            val piece = inside.pieces[spot]
            if (kind == null || piece?.kind != kind || piece.burst || !run.free && pit.available.of(kind.unit) <= 0) continue
            val (x, z) = LatticePitBlockEntity.offset(grid, spot)
            out.beams += State.Beam(nozzle.subtract(corner(pit)), Vec3(x, FLOOR + size * (motion.pieces[piece.id]?.fill ?: 0.0), z),
                Microstructures.REGISTRY.of(level.registryAccess()).color(kind.microstructure), now)
        }
        // A hole with a steady red edge where a piece came out, and an edge around what gets nothing to be filled with. Flashing is only for what is about to go wrong.
        run?.chance?.let { chance ->
            val color = if (chance.node != null) TROUBLE else AWAKE
            for (spot in chance.risen) rect(spot, step * .5, .006, ARGB.srgbLerp(pulse, LOOKED, color))
            // The time left, along all four edges of the grid.
            val half = LatticePitBlockEntity.WIDTH / 2
            val long = half * ((motion.until - now) / (chance.of * Run.BEAT_TICKS)).coerceIn(0.0, 1.0)
            val y = floor + .05
            for (edge in listOf(-half + TIMER / 2, half - TIMER / 2)) {
                out.rects += State.Rect(MIDDLE - long, MIDDLE + edge - TIMER / 2, MIDDLE + long, MIDDLE + edge + TIMER / 2, y, color)
                out.rects += State.Rect(MIDDLE + edge - TIMER / 2, MIDDLE - long, MIDDLE + edge + TIMER / 2, MIDDLE + long, y + .01, color)
            }
        }
        val missing = if (run != null && run.chance == null) run.missing(inside.pieces) else emptyMap()
        for (spot in missing.keys) {
            rect(spot, step * .5, .004, TROUBLE)
            rect(spot, step * .4, .006, GAP)
        }
        if (run != null && run.chance == null) for (next in run.next(inside.pieces).values) if (next.at !in missing && lacks(grid, inside, next.at, pit.available) != null) rect(next.at, step * .5, .004, STARVED)

        val at = target
        if (at != null) rect(at, step * .5, .008, LOOKED)
        if (at != null && at !in (inside?.pieces?.filterValues { !it.fused }?.keys.orEmpty())) rect(at, step * .42, .010, GROOVE)

        LatticePitBlockEntity.offset(grid, grid.core).let { (x, z) -> block(x, z, motion.board, ItemStack(Items.LODESTONE), .9) }
        if (inside != null) LatticePitBlockEntity.offset(grid, grid.core).let { (x, z) ->
            out.blocks += State.Block(x, FLOOR + BASE_OVER + .03 * Mth.sin(now * .08), z, BASE_SIZE * motion.board, icon(pit.shownBase, ItemDisplayContext.NONE), true, turn = (now * .05 % Mth.TWO_PI).toFloat())
        }
        for (spot in grid.inclusions) LatticePitBlockEntity.offset(grid, spot).let { (x, z) -> block(x, z, motion.board, ItemStack(Items.COBBLED_DEEPSLATE), .75) }
        for ((spot, node) in grid.nodes) LatticePitBlockEntity.offset(grid, spot).let { (x, z) ->
            val item = node.catalystItem
            if (item == null) block(x, z, motion.board, ItemStack(Items.SEA_LANTERN), if (run?.chance?.risen?.contains(spot) == true) RISEN else .3, spot in awake || run?.chance != null)
            else {
                // The catalyst stands in its slot until it is used up.
                block(x, z, motion.board, ItemStack(Items.HOPPER), .3)
                if (spot in inside?.catalysts.orEmpty() && run?.done?.contains(spot) != true) block(x, z, motion.board, ItemStack(item), 1.3, true)
            }
        }
        for ((spot, kind) in missing) LatticePitBlockEntity.offset(grid, spot).let { (x, z) ->
            val over = GHOST_OVER + (if (inside?.pieces?.contains(spot) == true) 1.0 else 0.0) + .12 * Mth.sin(now * .15)
            out.blocks += State.Block(x, FLOOR + size * over, z, size * GHOST_SIZE, icons.getOrPut(kind.stack().item) { icon(kind.stack(), ItemDisplayContext.NONE) }, true, turn = (now * .05 % Mth.TWO_PI).toFloat())
        }
        val shaking = inside?.pieces?.filter { (spot, piece) -> piece.burst || spot == run?.trouble }?.values?.map { it.id }.orEmpty().toSet()
        for ((id, piece) in motion.pieces) {
            val shake = if (id in shaking) .02 * Mth.sin(now * 2.7) else 0.0
            val bright = piece.glow > 0
            block(piece.x + shake, piece.z - shake, piece.up, piece.kind.stack(), bright = bright)
            if (piece.fill > 0) out.blocks += State.Block(piece.x + shake, FLOOR + size * (piece.up - .5 + FILL_HALF * (piece.fill - 1)), piece.z - shake, size,
                icons.getOrPut(piece.kind) { icon(piece.kind.filling(), ItemDisplayContext.NONE) }, true, piece.fill)
            if (bright) (step * (.5 + .25 * (1 - piece.glow))).let { half ->
                out.rects += State.Rect(piece.x - half, piece.z - half, piece.x + half, piece.z + half, floor + .07, ARGB.color((piece.glow * 200).toInt(), LOOKED))
            }
        }

        if (!near || inside == null) return
        val lines = describe(pit.shownBase, grid, inside, target, player, pit.available, pit.safe, pressure, awake, heads.isNotEmpty())
        val where = FemtoClientConfig.pitTexts()
        if (where == PitTexts.SCREEN) {
            if (target != null) {
                hud = lines
                hudAt = level.gameTime
            }
            return
        }
        // Texts are in front of everything, so none for a pit behind something.
        if (target == null && !isInSight(pit, player, camera)) return
        val board = board(camera.subtract(corner(pit)), target?.takeIf { where == PitTexts.SPOT }?.let { LatticePitBlockEntity.offset(grid, it) },
            // Clear of what hovers over the core.
            if (target == grid.core) BASE_OVER + BASE_SIZE * .7 else TEXT_OVER)
        out.board = board.at
        out.turn = board.turn.toFloat()
        out.tilt = board.tilt.toFloat()
        val font = Minecraft.getInstance().font
        for (line in lines) out.texts += State.Text(line.visualOrderText, font.width(line))
    }

    private fun isInSight(pit: LatticePitBlockEntity, player: Player, camera: Vec3): Boolean {
        val hit = player.level().clip(ClipContext(camera, corner(pit).add(MIDDLE, FLOOR + .1, MIDDLE), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
        return hit.type == HitResult.Type.MISS || (player.level().getBlockEntity(hit.blockPos) as? LatticePitBlockEntity)?.home() === pit
    }

    /** What the spot is to be filled with next, if the run has to pay and there is none of it. */
    private fun lacks(grid: Grid, state: GridState, at: Int, available: Materials): Materials? {
        val run = state.run?.takeIf { !it.free } ?: return null
        val unit = state.pieces[at]?.kind?.unit ?: grid.nodes[at]?.units?.getOrNull(run.filled[at] ?: 0) ?: return null
        return unit.takeIf { available.of(it) <= 0 }
    }

    /** The name of what one unit is. */
    private fun name(unit: Materials): Component = unit.microstructures.keys.firstOrNull()?.let { Component.translatable("microstructure.femtocraft.${it.path}") }
        ?: Component.translatable("pit.femtocraft.say.nanites", NaniteArchetypes.byId(unit.nanites.keys.first())?.displayName ?: unit.nanites.keys.first())

    private fun describe(base: ItemStack, grid: Grid, state: GridState, at: Int?, player: Player, available: Materials, safe: Int, pressure: Map<Int, Int>, awake: Set<Int>, hasHead: Boolean): List<Component> {
        fun say(key: String, vararg args: Any) = Component.translatable("pit.femtocraft.say.$key", *args)
        fun hint(key: String, vararg args: Any) = say(key, *args).withStyle(ChatFormatting.AQUA)
        fun bad(key: String, vararg args: Any) = say(key, *args).withStyle(ChatFormatting.RED)
        fun less(key: String, vararg args: Any) = say(key, *args).withStyle(ChatFormatting.GRAY)
        val run = state.run
        val filling = run?.next(state.pieces)?.values.orEmpty().map { it.at }
        val progress = run?.let { say("running", it.done.size, it.plan.size) }
        val piece = state.pieces[at]
        val missing = run?.missing(state.pieces)?.get(at)
        val starved = if (at != null && at in filling) lacks(grid, state, at, available)?.let { bad("starved", name(it)) } else null
        val chance = run?.chance
        return when {
            chance != null -> listOf(say(if (chance.node != null) "chance.item" else "chance.end").withStyle(if (chance.node != null) ChatFormatting.RED else ChatFormatting.GREEN)) + (if (chance.risen.isEmpty()) emptyList() else listOf(hint("chance.press", chance.risen.size)))
            at == null -> listOf(progress ?: grid.displayName)
            at == grid.core -> buildList {
                add(grid.displayName)
                add(say("into", base.hoverName).withStyle(ChatFormatting.GRAY))
                val strain = grid.strain(state, safe)
                add(say("push", state.push, safe).withStyle(if (strain > 0) ChatFormatting.RED else ChatFormatting.GREEN))
                if (strain > 0) add(bad("strain"))
                val locked = grid.locked(state).filter { LatticePitBlockEntity.isNew(grid.nodes.getValue(it), base) }.size
                if (strain > 0 && locked == 0 && (run?.lost ?: 0) > 0) add(bad("last", base.hoverName))
                add(hint("scroll"))
                val adding = grid.nodes.filterValues { LatticePitBlockEntity.isNew(it, base) }.keys
                if (!hasHead) add(bad("no_head"))
                add(progress ?: if (awake.none { it in adding }) bad("nothing_awake") else if (grid.waiting(state).isNotEmpty()) bad("slot_waits") else hint("run", awake.count { it in adding }, adding.size))
                // What the pit cannot reach enough of.
                val lacking = if (run?.free ?: player.abilities.instabuild) emptyList() else grid.cost(state).let { cost -> cost.units().filter { available.of(it) < cost.of(it) }.map { it to cost.of(it) } }
                for ((unit, n) in lacking) add(bad("lacking", name(unit), available.of(unit), n))
                if (locked > 0) add(hint("stop", locked))
                add(less("clear"))
            }
            at in grid.nodes -> buildList {
                val node = grid.nodes.getValue(at)
                val item = node.catalystItem?.let(::ItemStack)
                add(if (item == null) node.adds else say("slot", item.hoverName))
                if (item == null && !LatticePitBlockEntity.isNew(node, base)) add(less("has"))
                val isIn = at in state.catalysts
                val here = pressure[at] ?: 0
                add((if (node.most == Int.MAX_VALUE) say("pressure", here, node.pressure) else say("pressure.range", here, node.pressure, node.most))
                    .withStyle(if (here > node.most) ChatFormatting.RED else if (here >= node.pressure) ChatFormatting.GREEN else ChatFormatting.GOLD))
                for ((archetype, n) in node.nanites) add(say("takes", n, name(Materials(nanites = mapOf(archetype to 1)))).withStyle(ChatFormatting.GOLD))
                add(if (run != null && at in run.done) say("done").withStyle(ChatFormatting.GREEN)
                    else if (run != null && at in filling) (run.filled[at] ?: 0).let { n -> if (n < node.units.size) say("filling", n, node.units.size) else say("setting", n - node.units.size, grid.setting(at)) }.withStyle(ChatFormatting.AQUA)
                    else if (item != null && !isIn) if (player.mainHandItem.`is`(item.item)) hint("put", item.hoverName) else bad("slot_empty")
                    else if (at in awake) say("awake").withStyle(ChatFormatting.GREEN) else if (here > node.most) bad("too_much") else if (at in pressure) hint("too_little") else hint("unlinked"))
                starved?.let(::add)
                if (isIn && run == null) add(hint("take"))
            }
            at in grid.inclusions -> listOf(say("inclusion"), less("inclusion.about"))
            at in grid.cracks -> listOf(say("crack"), less("crack.about"))
            missing != null -> buildList {
                add(bad("missing", missing.displayName))
                if (piece != null) add(hint("take_first", piece.kind.displayName))
                else if (PieceItem.kind(player.mainHandItem) == missing) add(hint("put", missing.displayName))
                else add(less("put_back"))
            }
            piece == null -> listOf(PieceItem.kind(player.mainHandItem)?.let { hint("put", it.displayName) } ?: less("empty"))
            piece.burst || run?.trouble == at -> listOf(piece.kind.displayName, bad("press"))
            piece.fused -> listOf(piece.kind.displayName, say("fused").withStyle(ChatFormatting.GREEN))
            else -> buildList {
                add(piece.kind.displayName)
                pressure[at]?.let { add(grid.leak(state, at).let { lost -> if (lost > 0) say("leaks", it, lost) else say("holds", it) }) }
                if (grid.canMisbehave(state, at)) add(say("risk.${piece.kind.name.lowercase()}").withStyle(ChatFormatting.GOLD))
                add(if (run == null) say("needs", piece.kind.need, name(piece.kind.unit)) else if (run.isStray(state.pieces, at)) bad("stray")
                    else if (at in filling) say("filling", run.filled[at] ?: 0, piece.kind.need).withStyle(ChatFormatting.AQUA) else say("in_place", piece.kind.need, name(piece.kind.unit)))
                starved?.let(::add)
                add(hint("take"))
            }
        }
    }

    private fun submit(state: State, poseStack: PoseStack, collector: SubmitNodeCollector) {
        val rects = state.rects.toList()
        if (rects.isNotEmpty()) collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, buffer -> for (r in rects) flat(pose, buffer, r) }
        for (beam in state.beams) collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads()) { pose, buffer -> beam(pose, buffer, beam, state.eye) }
        for (block in state.blocks) {
            poseStack.pushPose()
            poseStack.translate(block.x, block.y, block.z)
            if (block.turn != 0f) poseStack.mulPose(Axis.YP.rotation(block.turn))
            poseStack.scale(block.size.toFloat(), (block.size * block.tall).toFloat(), block.size.toFloat())
            block.icon.submit(poseStack, collector, if (block.bright) BRIGHT else state.light, OverlayTexture.NO_OVERLAY, 0)
            poseStack.popPose()
        }
        poseStack.pushPose()
        // Just before the eye and as much smaller: it looks the same, but no rim or piece is in front of it.
        val near = minOf(1.0, TEXT_NEAR / state.board.distanceTo(state.eye).coerceAtLeast(.01))
        poseStack.translate(state.eye.lerp(state.board, near))
        poseStack.mulPose(Axis.YP.rotation(state.turn))
        poseStack.mulPose(Axis.XP.rotation(state.tilt))
        poseStack.scale(near.toFloat(), near.toFloat(), near.toFloat())
        state.texts.forEachIndexed { i, text ->
            poseStack.pushPose()
            poseStack.translate(0f, (state.texts.size - i) * LINE * LETTER, 0f)
            poseStack.scale(LETTER, -LETTER, LETTER)
            collector.submitText(poseStack, -text.width / 2f, 0f, text.line, false, Font.DisplayMode.NORMAL, BRIGHT, -1, TEXT_BACK, 0)
            poseStack.popPose()
        }
        poseStack.popPose()
    }

    /** From the head down to what it fills: a faint beam, with what is sent running along it. */
    private fun beam(pose: PoseStack.Pose, buffer: VertexConsumer, beam: State.Beam, eye: Vec3) {
        val way = beam.to.subtract(beam.from)
        val side = way.cross(eye.subtract(beam.from)).normalize()
        fun part(start: Double, end: Double, half: Double, alpha: Int) {
            fun v(t: Double, s: Double) = beam.from.add(way.scale(t)).add(side.scale(s * half)).let { buffer.addVertex(pose, it.x.toFloat(), it.y.toFloat(), it.z.toFloat()).setColor(ARGB.color(alpha, beam.color)) }
            v(start, -1.0)
            v(start, 1.0)
            v(end, 1.0)
            v(end, -1.0)
        }
        part(0.0, 1.0, .05, 70)
        part(0.0, 1.0, .015, 200)
        for (i in 0 until LUMPS) ((beam.now * .05 + i.toDouble() / LUMPS) % 1).let { part(it, minOf(1.0, it + .04), .04, 255) }
    }

    private fun flat(pose: PoseStack.Pose, buffer: VertexConsumer, r: State.Rect) {
        fun v(x: Double, z: Double) = buffer.addVertex(pose, x.toFloat(), r.y.toFloat(), z.toFloat()).setColor(r.color)
        v(r.x0, r.z0)
        v(r.x0, r.z1)
        v(r.x1, r.z1)
        v(r.x1, r.z0)
    }

    /** Scrolling while looking at the core sets its pressure. */
    fun scroll(event: InputEvent.MouseScrollingEvent) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val level = minecraft.level ?: return
        val looked = looked?.takeIf { level.gameTime - lookedAt <= 2 && !it.pit.isRemoved && mayUse(player) } ?: return
        val grid = looked.pit.shown?.let { Grids[it.grid] } ?: return
        val by = Mth.sign(event.scrollDeltaY)
        if (looked.spot != grid.core || by == 0) return
        event.isCanceled = true
        ClientPacketDistributor.sendToServer(PitPayload(looked.pit.blockPos, PitAction.PUSH, by))
    }

    /** Using what the player looks at, before the game uses the block or item behind it. */
    fun click(event: InputEvent.InteractionKeyMappingTriggered) {
        if (!event.isUseItem || event.hand != InteractionHand.MAIN_HAND) return
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return
        val level = minecraft.level ?: return
        // That goes over the pit.
        if (Gantry.takes(player.mainHandItem)) return
        val looked = looked?.takeIf { level.gameTime - lookedAt <= 2 && !it.pit.isRemoved && mayUse(player) } ?: return
        val state = looked.pit.shown ?: return
        val grid = Grids[state.grid] ?: return
        event.isCanceled = true
        event.setSwingHand(false)
        val at = looked.spot
        val piece = state.pieces[at]
        val chance = state.run?.chance
        val action = when {
            chance != null -> if (at in chance.risen) PitAction.PRESS else return
            at == grid.core -> if (player.isShiftKeyDown) PitAction.CLEAR else if (state.run == null) PitAction.RUN else PitAction.STOP
            at in grid.nodes -> {
                val item = grid.nodes.getValue(at).catalystItem
                if (item == null || state.run != null) return
                if (at in state.catalysts) PitAction.TAKE else if (player.mainHandItem.`is`(item)) PitAction.PUT else return
            }
            state.run?.trouble == at -> PitAction.PRESS
            grid.isTaken(at) || piece?.fused == true -> return
            piece == null -> if (PieceItem.kind(player.mainHandItem) != null) PitAction.PUT else return
            piece.burst -> PitAction.PRESS
            else -> PitAction.TAKE
        }
        ClientPacketDistributor.sendToServer(PitPayload(looked.pit.blockPos, action, at))
        event.setSwingHand(true)
    }
}
