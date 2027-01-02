package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import java.util.Optional

/**
 * A piece of a grid: crafted empty, put in by hand, and filled with [need] units of its [microstructure] in the run. It always does the same, in every grid (DECISIONS D30): each goes wrong its own way while the
 * grid is being fused ([Grid.canMisbehave]), and a good layout gives it no reason to.
 */
enum class PieceKind(path: String, val itemName: String, val need: Int) {
    // AI-DESIGN: arts-grid
    /** Carries pressure from the core, and leaks through sides that are not closed ([Grid.leak]). A loose end sparks and knocks a neighbour out. */
    LINK("conductive_filaments", "lattice_link", 4),

    /** Only closes the sides of what touches it, and nothing moves it. Braces channels and boxes in cells. */
    BRACE("mineral_mesh", "lattice_brace", 8),

    /** Seals links: those touching it leak nothing. Its gel creeps into an empty spot next to it. */
    CELL("gel_matrix", "gel_cell", 8),

    /** Carries pressure without leaking. Bursts unless a brace is next to it, and spills until somebody presses it shut. */
    CHANNEL("capillaries", "lattice_channel", 8),

    /** Presses on the nodes touching it ([Grid.PUSH]). Grows: with no empty spot next to it, it pushes a neighbour out. */
    SEED("crystal_grains", "crystal_seed", 8);

    /** Whether pressure goes through it. */
    val carries: Boolean get() = this == LINK || this == CHANNEL

    val microstructure: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    val displayName: Component get() = Component.translatable("item.femtocraft.$itemName")

    /** One unit of what fills it. */
    val unit: Materials = Materials(mapOf(microstructure to 1))
    val about: Component get() = Component.translatable("pit.femtocraft.piece.${name.lowercase()}")

    /** The piece in hand, which is also what it looks like in the pit. */
    fun stack(count: Int = 1): ItemStack = ItemStack(ArtsContent.PIECES.getValue(this).get(), count)

    /** What rises inside it while it is filled: the same item, looking like its material alone. */
    fun filling(): ItemStack = stack().also { it.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(Femtocraft.ID, "${itemName}_fill")) }

    companion object {
        fun of(microstructure: Identifier?): PieceKind? = entries.firstOrNull { it.microstructure == microstructure }

        @JvmField val CODEC: Codec<PieceKind> = Codec.STRING.xmap({ n -> entries.firstOrNull { it.name.lowercase() == n } ?: LINK }, { it.name.lowercase() })
    }
}

/**
 * A node of a grid, which gives what is built the [weave]. It needs [pressure] to wake, and takes [nanites] (by archetype) in the run.
 * With a [catalyst], an item's id, it is a slot instead: it adds nothing, but the run needs it awake, with that item put in by hand, which is used up.
 */
data class Node(val id: String, val pressure: Int, val nanites: Map<String, Int> = emptyMap(), val catalyst: Identifier? = null, val weave: Identifier? = null) {
    val catalystItem: Item? get() = catalyst?.let(BuiltInRegistries.ITEM::getValue)
    val adds: Component get() = Component.translatable("pit.femtocraft.adds.$id")

    /** What it takes, unit by unit. */
    val units: List<Materials> = nanites.flatMap { (archetype, n) -> List(n) { Materials(nanites = mapOf(archetype to 1)) } }
}

/**
 * What can be built inside something: a square of [size] by [size] spots, the same one every time, with the core and the [nodes] to wake
 * in it from the start. Pressure goes out from the core through links and channels, less with every leak, and a node wakes once enough reaches it. Spots are
 * numbered row by row. Pure rules, so that a mainframe can play it as well.
 *
 * @param rows `C` the core, `1` to `9` the nodes in order, `#` an inclusion and `~` a crack (locked spots: an inclusion only closes sides, a crack
 * leaks [CRACK] times), `.` an empty spot.
 */
class Grid(val id: Identifier, nodes: List<Node>, vararg rows: String) {
    val size: Int = rows.size
    val core: Int
    val nodes: Map<Int, Node>
    val inclusions: Set<Int>
    val cracks: Set<Int>

    init {
        require(rows.all { it.length == size }) { "$id is not square" }
        fun all(c: Char) = (0 until size * size).filter { rows[it / size][it % size] == c }
        core = all('C').single()
        inclusions = all('#').toSet()
        cracks = all('~').toSet()
        this.nodes = nodes.withIndex().associate { (i, node) -> all('1' + i).single() to node }
    }

    val displayName: Component get() = Component.translatable("pit.${id.namespace}.${id.path}")

    operator fun contains(spot: Int): Boolean = spot in 0 until size * size

    /** Whether something that never moves is there. */
    fun isTaken(spot: Int): Boolean = spot == core || spot in nodes || spot in inclusions || spot in cracks

    // Written out: inside buildList, `size` would be the list's.
    fun neighbours(spot: Int): List<Int> = listOfNotNull(
        (spot - 1).takeIf { spot % size > 0 }, (spot + 1).takeIf { spot % size < size - 1 },
        (spot - size).takeIf { spot >= size }, (spot + size).takeIf { it < size * size })

    private fun carries(state: GridState, spot: Int) = state.pieces[spot]?.kind?.carries == true

    /**
     * How much pressure is lost on the way through [spot]. A link has four sides: two are for its way in and out, and it loses one through each
     * further one that is not closed by the grid's edge, an inclusion or a piece that carries nothing. So a straight one in the open loses two.
     */
    fun leak(state: GridState, spot: Int): Int {
        if (state.pieces[spot]?.kind != PieceKind.LINK) return 0
        val around = neighbours(spot)
        if (around.any { state.pieces[it]?.kind == PieceKind.CELL }) return 0
        val open = around.sumOf { if (it in cracks) CRACK else if (it == core || it in nodes || carries(state, it) || isEmpty(state, it)) 1 else 0 }
        return maxOf(0, open - 2)
    }

    /** The pressure behind each link, channel and node it gets to, by the best way from the core; branches do not share it. A node passes on what it gets. */
    fun pressure(state: GridState): Map<Int, Int> {
        val flow = hashMapOf(core to PRESSURE)
        val open = java.util.PriorityQueue<Pair<Int, Int>>(compareBy({ -it.second }, { it.first }))
        open += core to PRESSURE
        while (open.isNotEmpty()) {
            val (at, here) = open.remove()
            if (here < flow.getValue(at)) continue
            for (next in neighbours(at)) {
                if (next !in nodes && !carries(state, next)) continue
                val there = here - leak(state, next)
                if (there > (flow[next] ?: 0)) {
                    flow[next] = there
                    open += next to there
                }
            }
        }
        flow -= core
        // What seeds add stays in the node.
        return flow.mapValues { (at, p) -> if (at in nodes) p + PUSH * neighbours(at).count { state.pieces[it]?.kind == PieceKind.SEED } else p }
    }

    /** The nodes with enough pressure, and what goes into them. */
    fun awake(state: GridState): Set<Int> = pressure(state).filter { (at, p) -> nodes[at]?.let { p >= it.pressure && (it.catalyst == null || at in state.catalysts) } ?: false }.keys

    /** The slots a run still waits for. */
    fun waiting(state: GridState): Set<Int> = nodes.filterValues { it.catalyst != null }.keys - awake(state)

    /** Puts the catalyst into the slot at [spot], or takes it out again. */
    fun fill(state: GridState, spot: Int, isIn: Boolean = true): GridState? =
        if (nodes[spot]?.catalyst == null || state.run != null || isIn == spot in state.catalysts) null else state.copy(catalysts = if (isIn) state.catalysts + spot else state.catalysts - spot)

    fun canAdd(state: GridState, spot: Int): Boolean = spot in this && !isTaken(spot) && spot !in state.pieces

    fun add(state: GridState, spot: Int, kind: PieceKind): GridState? =
        if (!canAdd(state, spot)) null else state.copy(pieces = state.pieces + (spot to Piece(state.next, kind)), next = state.next + 1)

    fun remove(state: GridState, spot: Int): GridState? = if (state.pieces[spot]?.fused != false) null else state.copy(pieces = state.pieces - spot)

    // The run: pieces fuse one by one, outward from the core, and until they are, they may misbehave.

    private fun isEmpty(state: GridState, spot: Int) = canAdd(state, spot)

    /** The neighbours that can be knocked out. */
    private fun loose(state: GridState, spot: Int) = neighbours(spot).filter { n -> state.pieces[n]?.let { !it.fused && it.kind != PieceKind.BRACE } ?: false }

    /** Whether the piece at [spot] has a reason to go wrong where it is. */
    fun canMisbehave(state: GridState, spot: Int): Boolean {
        val piece = state.pieces[spot]?.takeIf { !it.fused && !it.burst } ?: return false
        val around = neighbours(spot)
        return when (piece.kind) {
            PieceKind.BRACE -> false
            PieceKind.LINK -> around.count { it == core || it in nodes || carries(state, it) } < 2
            PieceKind.CELL -> around.any { isEmpty(state, it) }
            PieceKind.CHANNEL -> around.none { state.pieces[it]?.kind == PieceKind.BRACE }
            PieceKind.SEED -> around.none { isEmpty(state, it) } && loose(state, spot).isNotEmpty()
        }
    }

    /** What filling everything in [state] still takes. */
    fun cost(state: GridState): Materials =
        (state.pieces.values.filter { !it.fused }.map { Materials(mapOf(it.kind.microstructure to it.kind.need)) } +
            awake(state).filter { state.run?.done?.contains(it) != true }.map { Materials(nanites = nodes.getValue(it).nanites) }).fold(Materials.NONE, Materials::plus)

    /** Starts filling and fusing what is laid out, [free] of cost in creative mode; null unless every slot and a node that adds something is awake. */
    fun start(state: GridState, free: Boolean = false): GridState? {
        if (state.run != null || waiting(state).isNotEmpty() || awake(state).all { nodes.getValue(it).catalyst != null }) return null
        return state.copy(run = Run(order(state), free))
    }

    /** From the core outward through what touches, with the nodes that are awake, then whatever touches nothing. */
    private fun order(state: GridState): List<Step> {
        val seen = linkedSetOf(core)
        val open = ArrayDeque(seen)
        while (open.isNotEmpty()) for (next in neighbours(open.removeFirst())) if ((next in state.pieces || next in nodes) && seen.add(next)) open += next
        val awake = awake(state)
        return (seen + state.pieces.keys.sorted()).mapNotNull { at -> if (at in awake) Step(at, null) else state.pieces[at]?.let { Step(at, it.kind) } }
    }

    /** What [step] is filled with, unit by unit. */
    private fun units(step: Step): List<Materials> = step.kind?.let { kind -> List(kind.need) { kind.unit } } ?: nodes[step.at]?.units.orEmpty()

    /**
     * One beat of a run, in which each of [heads] works on a step of its own, bringing as many units as it says. [roll] gives a number below the one it gets; [take] brings one unit to a spot and says whether there was one.
     * What happened goes to [tell].
     */
    fun beat(state: GridState, roll: (Int) -> Int, take: (Materials, Int) -> Boolean, tell: (RunEvent) -> Unit, heads: List<Int> = listOf(1)): GridState {
        var run = state.run?.assign(state.pieces, heads.size) ?: return state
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
                PieceKind.CELL -> neighbours(trouble).filter { isEmpty(now(), it) }.let { to ->
                    val at = to[roll(to.size)]
                    pieces = pieces - trouble + (at to piece)
                    tell(RunEvent.Crept(trouble, at))
                }
                PieceKind.CHANNEL -> {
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
        if (run.beat % Run.SPILL == 0) pieces.filterValues { it.burst }.keys.forEach { take(PieceKind.CHANNEL.unit, it) }
        run = run.assign(pieces, heads.size)
        for ((head, step) in run.next(pieces)) {
            val piece = pieces[step.at]
            val units = units(step)
            val stall = run.beat % Run.STALL == 0
            if (step.kind != null && piece?.kind != step.kind) {
                // A gap holds it up, and what flows into it is lost.
                run = run.copy(filled = run.filled - step.at)
                if (stall) {
                    take(units.first(), step.at)
                    tell(RunEvent.Stalled(step.at))
                }
                continue
            }
            if (piece?.burst == true) continue
            val before = run.filled[step.at] ?: 0
            var filled = before
            while (filled < minOf(units.size, before + heads[head]) && take(units[filled], step.at)) filled++
            if (filled > before) run = run.copy(filled = run.filled + (step.at to filled))
            else if (filled < units.size && stall) tell(RunEvent.Stalled(step.at))
            if (filled >= units.size) {
                if (piece != null) pieces = pieces + (step.at to piece.copy(fused = true))
                run = run.copy(filled = run.filled - step.at, done = run.done + step.at)
                tell(RunEvent.Fused(step.at))
            }
        }
        run = run.assign(pieces, heads.size)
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

    companion object {
        // AI-DESIGN: arts-grid
        /** What the core gives. */
        const val PRESSURE = 10

        /** What a seed adds to each node touching it. */
        const val PUSH = 3

        /** For how many open sides a crack counts. */
        const val CRACK = 2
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

    /** What belongs at [at] is missing, or no more of what fills it came. */
    data class Stalled(val at: Int) : RunEvent
}

/** What is filled at the spot [at]: a piece of [kind], or for null a node. */
data class Step(val at: Int, val kind: PieceKind?) {
    companion object {
        @JvmField
        val CODEC: Codec<Step> = RecordCodecBuilder.create { i ->
            i.group(ExtraCodecs.NON_NEGATIVE_INT.fieldOf("spot").forGetter(Step::at), PieceKind.CODEC.optionalFieldOf("kind").forGetter { Optional.ofNullable(it.kind) })
                .apply(i) { at, kind -> Step(at, kind.orElse(null)) }
        }
    }
}

/**
 * A run under way: the [plan] is what was laid out, in the order it is filled, [done] what is, and [filled] how many units are in each
 * of those being worked on. [heads] are the spots they work on, [IDLE] for none: a head stays with its spot until that is done.
 * [trouble] goes wrong in [wait] beats.
 */
data class Run(
    val plan: List<Step>, val free: Boolean = false, val done: Set<Int> = emptySet(), val filled: Map<Int, Int> = emptyMap(), val beat: Int = 0, val trouble: Int? = null, val wait: Int = PAUSE, val heads: List<Int> = emptyList(),
) {
    private fun isLeft(step: Step, pieces: Map<Int, Piece>) = if (step.kind == null) step.at !in done else pieces[step.at]?.fused != true

    /** The next to fill; null when all is done. */
    fun left(pieces: Map<Int, Piece>): Step? = plan.firstOrNull { isLeft(it, pieces) }

    /** What is being filled, by the head that does. */
    fun next(pieces: Map<Int, Piece>): Map<Int, Step> = heads.withIndex().mapNotNull { (head, at) -> plan.firstOrNull { it.at == at && isLeft(it, pieces) }?.let { head to it } }.toMap()

    /** Gives each of [count] heads something to do: what it was at, or else the next that nobody works on. */
    fun assign(pieces: Map<Int, Piece>, count: Int): Run {
        val left = plan.filter { isLeft(it, pieces) }.mapTo(ArrayList()) { it.at }
        val kept = List(count) { i -> heads.getOrNull(i)?.takeIf(left::remove) }
        return copy(heads = kept.map { it ?: left.removeFirstOrNull() ?: IDLE })
    }

    /** How many nodes it wakes. */
    val nodes: List<Int> get() = plan.filter { it.kind == null }.map { it.at }

    companion object {
        /** In [heads], one with nothing to do. */
        const val IDLE = -1

        // AI-DESIGN: arts-grid
        /** Ticks in a beat, which the rest is counted in. */
        const val BEAT_TICKS = 10

        /** Beats between complaints while it is held up, each of which also loses a unit into a gap. */
        const val STALL = 3

        /** Beats between one unit spilled from a burst and the next. */
        const val SPILL = 2

        /** Beats between troubles, up to twice as many. */
        const val PAUSE = 6

        /** Beats in which something can still be stopped. */
        const val WARNING = 5

        private val FILLED: Codec<Pair<Int, Int>> = RecordCodecBuilder.create { i ->
            i.group(ExtraCodecs.NON_NEGATIVE_INT.fieldOf("spot").forGetter { it.first }, ExtraCodecs.NON_NEGATIVE_INT.fieldOf("units").forGetter { it.second }).apply(i) { spot, units -> spot to units }
        }

        @JvmField
        val CODEC: Codec<Run> = RecordCodecBuilder.create { i ->
            i.group(
                Step.CODEC.listOf().fieldOf("steps").forGetter(Run::plan),
                Codec.BOOL.optionalFieldOf("free", false).forGetter(Run::free),
                Codec.INT.listOf().xmap({ it.toSet() }, { it.sorted() }).optionalFieldOf("done", emptySet()).forGetter(Run::done),
                FILLED.listOf().xmap({ it.toMap() }, { it.toList() }).optionalFieldOf("filling", emptyMap()).forGetter(Run::filled),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beat", 0).forGetter(Run::beat),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("trouble").forGetter { Optional.ofNullable(it.trouble) },
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("wait", PAUSE).forGetter(Run::wait),
                Codec.INT.listOf().optionalFieldOf("heads", emptyList()).forGetter(Run::heads),
            ).apply(i) { plan, free, done, filled, beat, trouble, wait, heads -> Run(plan, free, done, filled, beat, trouble.orElse(null), wait, heads) }
        }
    }
}

/** A piece in a grid. The [id] stays with it while it moves. */
data class Piece(val id: Int, val kind: PieceKind, val fused: Boolean = false, val burst: Boolean = false) {
    companion object {
        @JvmField
        val CODEC: Codec<Piece> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.INT.fieldOf("id").forGetter(Piece::id),
                PieceKind.CODEC.fieldOf("kind").forGetter(Piece::kind),
                Codec.BOOL.optionalFieldOf("fused", false).forGetter(Piece::fused),
                Codec.BOOL.optionalFieldOf("burst", false).forGetter(Piece::burst),
            ).apply(i, ::Piece)
        }
    }
}

/** What is being built in the [grid], by spot, with the slots that have their [catalysts], and the [run] once it is being fused. */
data class GridState(val grid: Identifier, val pieces: Map<Int, Piece> = emptyMap(), val next: Int = 0, val run: Run? = null, val catalysts: Set<Int> = emptySet()) {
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
                Codec.INT.listOf().xmap({ it.toSet() }, { it.sorted() }).optionalFieldOf("catalysts", emptySet()).forGetter(GridState::catalysts),
            ).apply(i) { grid, pieces, next, run, catalysts -> GridState(grid, pieces, next, run.orElse(null), catalysts) }
        }
    }
}

/** The grids there are. */
object Grids {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    /** What a cutting edge can be made of in a pit, and a cutting edge that may lack something still. */
    @JvmField val TAKES_CUTTING_EDGE: TagKey<Item> = TagKey.create(Registries.ITEM, id("takes_cutting_edge"))

    /** What can be built into [stack]: always the same for the same item, and nothing while it is open on a bench. */
    fun of(stack: ItemStack): Grid? = if (stack.`is`(TAKES_CUTTING_EDGE) && !Lattices.state(stack).open) CUTTING_EDGE else null

    // AI-DESIGN: arts-grid
    /** The first one: three nodes around the core and a slot. Links alone wake the first node; it can be laid out so that nothing goes wrong. */
    @JvmField
    val CUTTING_EDGE = Grid(id("cutting_edge"),
        listOf(Node("supple", 5, weave = id("supple_edge")), Node("swift", 8, weave = id("swift_edge")),
            Node("crystalline", 11, mapOf("Industry" to 4), weave = id("crystalline_edge")), Node("slot", 7, catalyst = Identifier.withDefaultNamespace("flint"))),
        "..1..#.",
        ".....~.",
        ".#.....",
        "...C..3",
        "..~....",
        ".2...#.",
        "....4..")

    /** One way to lay it out with no trouble at all, for tests and the showcase. */
    internal val CUTTING_EDGE_SOLVED: Map<Int, PieceKind> = mapOf(
        PieceKind.LINK to listOf(9, 16, 17, 26, 37, 38, 39), PieceKind.CHANNEL to listOf(25, 31), PieceKind.BRACE to listOf(32, 35),
        PieceKind.SEED to listOf(34, 43), PieceKind.CELL to listOf(42),
    ).flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    private val all = listOf(CUTTING_EDGE).associateBy(Grid::id)

    /** Everything some node gives. */
    val weaves: Set<Identifier> get() = all.values.flatMap { it.nodes.values }.mapNotNullTo(HashSet()) { it.weave }

    operator fun get(id: Identifier): Grid? = all[id]
}
