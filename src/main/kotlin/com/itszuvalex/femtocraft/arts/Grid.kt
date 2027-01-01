package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.Optional

/**
 * A microstructure as a piece of a grid. It always does the same, in every grid (DECISIONS D30): each goes wrong its own way while the
 * grid is being fused ([Grid.canMisbehave]), and a good layout gives it no reason to.
 */
enum class PieceKind(path: String, private val block: () -> Item) {
    // AI-DESIGN: arts-grid
    /** Connect nodes to the core. A loose end sparks and knocks a neighbour out. */
    FILAMENTS("conductive_filaments", { Items.COPPER_BLOCK }),

    /** Does nothing, and nothing moves it. Braces capillaries and boxes in gel. */
    MESH("mineral_mesh", { Items.IRON_BLOCK }),

    /** Creeps into an empty spot next to it. */
    GEL("gel_matrix", { Items.SLIME_BLOCK }),

    /** Burst unless mesh is next to them, and spill until somebody presses them shut. */
    CAPILLARIES("capillaries", { Items.NETHER_WART_BLOCK }),

    /** Grow: with no empty spot next to them, they push a neighbour out. */
    GRAINS("crystal_grains", { Items.AMETHYST_BLOCK });

    val microstructure: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    val displayName: Component get() = Component.translatable("microstructure.femtocraft.${microstructure.path}")
    val about: Component get() = Component.translatable("pit.femtocraft.piece.${name.lowercase()}")

    /** What it looks like in the pit. */
    fun icon(): ItemStack = ItemStack(block())

    companion object {
        @JvmField val CODEC: Codec<PieceKind> = Codec.STRING.xmap({ n -> entries.firstOrNull { it.name.lowercase() == n } ?: FILAMENTS }, { it.name.lowercase() })
    }
}

/**
 * What can be built inside something: a square of [size] by [size] spots, the same one every time, with the core and the [nodes] to wake
 * in it from the start. A node wakes once filaments connect it to the core and the microstructure it wants is next to it. Spots are
 * numbered row by row. Pure rules, so that a mainframe can play it as well.
 *
 * @param rows `C` the core, `G`, `P` and `R` nodes wanting gel, capillaries and grains, `.` an empty spot.
 */
class Grid(val id: Identifier, vararg rows: String) {
    val size: Int = rows.size
    val core: Int
    val nodes: Map<Int, PieceKind>

    init {
        require(rows.all { it.length == size }) { "$id is not square" }
        fun all(c: Char) = (0 until size * size).filter { rows[it / size][it % size] == c }
        core = all('C').single()
        nodes = mapOf('G' to PieceKind.GEL, 'P' to PieceKind.CAPILLARIES, 'R' to PieceKind.GRAINS).flatMap { (c, kind) -> all(c).map { it to kind } }.toMap()
    }

    val displayName: Component get() = Component.translatable("pit.${id.namespace}.${id.path}")

    operator fun contains(spot: Int): Boolean = spot in 0 until size * size

    /** Whether something that never moves is there. */
    fun isTaken(spot: Int): Boolean = spot == core || spot in nodes

    // Written out: inside buildList, `size` would be the list's.
    fun neighbours(spot: Int): List<Int> = listOfNotNull(
        (spot - 1).takeIf { spot % size > 0 }, (spot + 1).takeIf { spot % size < size - 1 },
        (spot - size).takeIf { spot >= size }, (spot + size).takeIf { it < size * size })

    /** The nodes and filaments connected to the core. Pieces still being built connect nothing yet; a node that is awake passes it on. */
    fun live(state: GridState): Set<Int> {
        val seen = linkedSetOf(core)
        val open = ArrayDeque(seen)
        while (open.isNotEmpty()) for (next in neighbours(open.removeFirst())) {
            val piece = state.pieces[next]
            if (next !in seen && (next in nodes || piece != null && piece.isBuilt && piece.kind == PieceKind.FILAMENTS)) {
                seen += next
                open += next
            }
        }
        return seen - core
    }

    /** The connected nodes that also have what they want next to them. */
    fun awake(state: GridState): Set<Int> = live(state).filter { at -> nodes[at]?.let { want -> neighbours(at).any { state.pieces[it]?.isBuiltAs(want) == true } } ?: false }.toSet()

    fun canAdd(state: GridState, spot: Int): Boolean = spot in this && !isTaken(spot) && spot !in state.pieces

    /** The spots a piece passes from [from] to [to] over empty ones, both included; null if nothing leads there. */
    fun path(state: GridState, from: Int, to: Int): List<Int>? {
        if (from !in this || !canAdd(state, to)) return null
        val before = HashMap<Int, Int>()
        val open = ArrayDeque(listOf(from))
        while (open.isNotEmpty()) {
            val at = open.removeFirst()
            if (at == to) return generateSequence(to) { if (it == from) null else before[it] }.toList().reversed()
            for (next in neighbours(at)) if (next != from && next !in before && canAdd(state, next)) {
                before[next] = at
                open += next
            }
        }
        return null
    }

    fun add(state: GridState, spot: Int, kind: PieceKind, free: Boolean = false, built: Boolean = false): GridState? =
        if (!canAdd(state, spot)) null
        else state.copy(pieces = state.pieces + (spot to Piece(state.next, kind, if (built) Piece.COST else 0, free)), next = state.next + 1)

    fun slide(state: GridState, from: Int, to: Int): GridState? {
        val piece = state.pieces[from]?.takeUnless { it.fused } ?: return null
        path(state, from, to) ?: return null
        return state.copy(pieces = state.pieces - from + (to to piece))
    }

    fun remove(state: GridState, spot: Int): GridState? = if (state.pieces[spot]?.fused != false) null else state.copy(pieces = state.pieces - spot)

    // The run: pieces fuse one by one, outward from the core, and until they are, they may misbehave.

    private fun isEmpty(state: GridState, spot: Int) = canAdd(state, spot)

    /** The neighbours that can be knocked out. */
    private fun loose(state: GridState, spot: Int) = neighbours(spot).filter { n -> state.pieces[n]?.let { !it.fused && it.kind != PieceKind.MESH } ?: false }

    /** Whether the piece at [spot] has a reason to go wrong where it is. */
    fun canMisbehave(state: GridState, spot: Int): Boolean {
        val piece = state.pieces[spot]?.takeIf { it.isBuilt && !it.fused && !it.burst } ?: return false
        val around = neighbours(spot)
        return when (piece.kind) {
            PieceKind.MESH -> false
            PieceKind.FILAMENTS -> around.count { it == core || it in nodes || state.pieces[it]?.kind == PieceKind.FILAMENTS } < 2
            PieceKind.GEL -> around.any { isEmpty(state, it) }
            PieceKind.CAPILLARIES -> around.none { state.pieces[it]?.isBuiltAs(PieceKind.MESH) ?: false }
            PieceKind.GRAINS -> around.none { isEmpty(state, it) } && loose(state, spot).isNotEmpty()
        }
    }

    /** Starts fusing what is laid out; null unless everything is built and a node is awake. */
    fun start(state: GridState): GridState? {
        if (state.run != null || state.pieces.values.any { !it.isBuilt } || awake(state).isEmpty()) return null
        return state.copy(run = Run(order(state), awake(state).size))
    }

    /** From the core outward through what touches, then whatever touches nothing. */
    private fun order(state: GridState): List<Pair<Int, PieceKind>> {
        val seen = linkedSetOf(core)
        val open = ArrayDeque(seen)
        while (open.isNotEmpty()) for (next in neighbours(open.removeFirst())) if ((next in state.pieces || next in nodes) && seen.add(next)) open += next
        return (seen + state.pieces.keys.sorted()).mapNotNull { at -> state.pieces[at]?.let { at to it.kind } }
    }

    /**
     * One beat of a run. [roll] gives a number below the one it gets; [take] brings one unit of a microstructure and says whether there was one.
     * What happened goes to [tell].
     */
    fun beat(state: GridState, roll: (Int) -> Int, take: (PieceKind, Int) -> Boolean, tell: (RunEvent) -> Unit): GridState {
        var run = state.run ?: return state
        var pieces = state.pieces
        fun now() = state.copy(pieces = pieces, run = run)

        // What is about to go wrong does, unless somebody pressed it, mended the layout, or it was fused just in time.
        val trouble = run.trouble
        if (trouble != null && !canMisbehave(now(), trouble)) run = run.copy(trouble = null, wait = Run.PAUSE + roll(Run.PAUSE))
        else if (run.wait > 0) run = run.copy(wait = run.wait - 1)
        else if (trouble == null) {
            val spots = pieces.keys.filter { canMisbehave(now(), it) }.sorted()
            if (spots.isNotEmpty()) {
                val at = spots[roll(spots.size)]
                run = run.copy(trouble = at, wait = Run.WARNING)
                tell(RunEvent.Warned(at, pieces.getValue(at).kind))
            }
        } else {
            val piece = pieces.getValue(trouble)
            when (piece.kind) {
                PieceKind.GEL -> neighbours(trouble).filter { isEmpty(now(), it) }.let { to ->
                    val at = to[roll(to.size)]
                    pieces = pieces - trouble + (at to piece)
                    tell(RunEvent.Crept(trouble, at))
                }
                PieceKind.CAPILLARIES -> {
                    pieces = pieces + (trouble to piece.copy(burst = true))
                    tell(RunEvent.Burst(trouble))
                }
                else -> {
                    val out = loose(now(), trouble).let { if (it.isEmpty()) trouble else it[roll(it.size)] }
                    tell(RunEvent.Popped(trouble, out, pieces.getValue(out).kind))
                    pieces = pieces - out
                }
            }
            run = run.copy(trouble = null, wait = Run.PAUSE + roll(Run.PAUSE))
        }

        run = run.copy(beat = run.beat + 1)
        if (run.beat % Run.SPILL == 0) pieces.filterValues { it.burst }.keys.forEach { take(PieceKind.CAPILLARIES, it) }
        if (run.beat % Run.FUSE == 0) run.left(pieces)?.let { (at, kind) ->
            // A gap holds it up, and what it reaches for is lost.
            val piece = pieces[at]
            if (take(kind, at) && piece != null && piece.isBuiltAs(kind) && !piece.burst) {
                pieces = pieces + (at to piece.copy(fused = true))
                tell(RunEvent.Fused(at))
            } else tell(RunEvent.Stalled(at, kind))
        }
        return now()
    }

    /** Calms the piece at [spot], or shuts it if it has burst. */
    fun press(state: GridState, spot: Int): GridState? {
        val run = state.run ?: return null
        val piece = state.pieces[spot] ?: return null
        return when {
            piece.burst -> state.copy(pieces = state.pieces + (spot to piece.copy(burst = false)))
            run.trouble == spot -> state.copy(run = run.copy(trouble = null, wait = Run.PAUSE))
            else -> null
        }
    }
}

/** What happens in a beat of a run. */
sealed interface RunEvent {
    /** The piece at [at] is about to go wrong. */
    data class Warned(val at: Int, val kind: PieceKind) : RunEvent
    data class Crept(val from: Int, val to: Int) : RunEvent
    data class Burst(val at: Int) : RunEvent

    /** The piece at [by] threw the one at [out] out of the grid. */
    data class Popped(val by: Int, val out: Int, val kind: PieceKind) : RunEvent
    data class Fused(val at: Int) : RunEvent

    /** [kind] is missing at [at], or no more of it came. */
    data class Stalled(val at: Int, val kind: PieceKind) : RunEvent
}

/** A run under way: the [plan] is what was laid out, in the order it is fused, and [awake] how many nodes were. [trouble] goes wrong in [wait] beats. */
data class Run(val plan: List<Pair<Int, PieceKind>>, val awake: Int, val beat: Int = 0, val trouble: Int? = null, val wait: Int = PAUSE) {
    /** The next spot to fuse, and what belongs there; null when all is done. */
    fun left(pieces: Map<Int, Piece>): Pair<Int, PieceKind>? = plan.firstOrNull { (at, _) -> pieces[at]?.fused != true }

    companion object {
        // AI-DESIGN: arts-grid
        /** Ticks in a beat, which the rest is counted in. */
        const val BEAT_TICKS = 10

        /** Beats between one piece fused and the next. */
        const val FUSE = 3

        /** Beats between one unit spilled from a burst and the next. */
        const val SPILL = 2

        /** Beats between troubles, up to twice as many. */
        const val PAUSE = 6

        /** Beats in which something can still be stopped. */
        const val WARNING = 5

        @JvmField
        val CODEC: Codec<Run> = RecordCodecBuilder.create { i ->
            i.group(
                RecordCodecBuilder.create { p ->
                    p.group(ExtraCodecs.NON_NEGATIVE_INT.fieldOf("spot").forGetter { it: Pair<Int, PieceKind> -> it.first }, PieceKind.CODEC.fieldOf("kind").forGetter { it.second })
                        .apply(p) { spot, kind -> spot to kind }
                }.listOf().fieldOf("plan").forGetter(Run::plan),
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("awake").forGetter(Run::awake),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beat", 0).forGetter(Run::beat),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("trouble").forGetter { Optional.ofNullable(it.trouble) },
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("wait", PAUSE).forGetter(Run::wait),
            ).apply(i) { plan, awake, beat, trouble, wait -> Run(plan, awake, beat, trouble.orElse(null), wait) }
        }
    }
}

/** A piece in a grid, [got] so far of the [COST] it is built from. The [id] stays with it while it moves. A [free] one (creative mode) takes nothing. */
data class Piece(val id: Int, val kind: PieceKind, val got: Int = 0, val free: Boolean = false, val fused: Boolean = false, val burst: Boolean = false) {
    val isBuilt: Boolean get() = got >= COST

    fun isBuiltAs(kind: PieceKind): Boolean = isBuilt && this.kind == kind

    companion object {
        // AI-DESIGN: arts-grid
        /** How much of its microstructure a piece is made of. */
        const val COST = 2

        /** Ticks between one unit for a piece and the next. */
        const val BUILD_TICKS = 6

        @JvmField
        val CODEC: Codec<Piece> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.INT.fieldOf("id").forGetter(Piece::id),
                PieceKind.CODEC.fieldOf("kind").forGetter(Piece::kind),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("got", 0).forGetter(Piece::got),
                Codec.BOOL.optionalFieldOf("free", false).forGetter(Piece::free),
                Codec.BOOL.optionalFieldOf("fused", false).forGetter(Piece::fused),
                Codec.BOOL.optionalFieldOf("burst", false).forGetter(Piece::burst),
            ).apply(i, ::Piece)
        }
    }
}

/** What is being built in the [grid], by spot, and the [run] once it is being fused. */
data class GridState(val grid: Identifier, val pieces: Map<Int, Piece> = emptyMap(), val next: Int = 0, val run: Run? = null) {
    companion object {
        private val PLACED: Codec<Pair<Int, Piece>> = RecordCodecBuilder.create { i ->
            i.group(ExtraCodecs.NON_NEGATIVE_INT.fieldOf("spot").forGetter { it.first }, Piece.CODEC.fieldOf("piece").forGetter { it.second }).apply(i) { spot, piece -> spot to piece }
        }

        @JvmField
        val CODEC: Codec<GridState> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.fieldOf("grid").forGetter(GridState::grid),
                PLACED.listOf().xmap({ it.toMap() }, { it.toList() }).optionalFieldOf("pieces", emptyMap()).forGetter(GridState::pieces),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("next", 0).forGetter(GridState::next),
                Run.CODEC.optionalFieldOf("run").forGetter { Optional.ofNullable(it.run) },
            ).apply(i) { grid, pieces, next, run -> GridState(grid, pieces, next, run.orElse(null)) }
        }
    }
}

/** The grids there are. */
object Grids {
    // AI-DESIGN: arts-grid
    /** The first one: three nodes around the core. It can be laid out so that nothing goes wrong. */
    @JvmField
    val CUTTING_EDGE = Grid(Identifier.fromNamespaceAndPath(Femtocraft.ID, "cutting_edge"),
        "..G....",
        ".......",
        ".......",
        "...C...",
        "......R",
        ".P.....",
        ".......")

    /** One way to lay it out with no trouble at all, for tests and the showcase. */
    internal val CUTTING_EDGE_SOLVED: Map<Int, PieceKind> = mapOf(
        PieceKind.FILAMENTS to listOf(17, 16, 9, 25, 26, 33, 31, 38, 37), PieceKind.GEL to listOf(1), PieceKind.GRAINS to listOf(27),
        PieceKind.CAPILLARIES to listOf(35), PieceKind.MESH to listOf(0, 8, 28),
    ).flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    private val all = listOf(CUTTING_EDGE).associateBy(Grid::id)

    operator fun get(id: Identifier): Grid? = all[id]
}
