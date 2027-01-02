package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.industry.MiningHeads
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
import java.util.stream.IntStream

/**
 * A piece of a grid: crafted empty, put in by hand, and filled with [need] units of its [microstructure] in the run. It always does the same, in every grid (DECISIONS D30): each goes wrong its own way while the
 * grid is being fused ([Grid.canMisbehave]). A good layout gives it no reason to, until the pit is pushed harder than it holds ([Grid.strain]).
 */
enum class PieceKind(path: String, val itemName: String, val need: Int) {
    // AI-DESIGN: arts-grid
    /** Carries pressure from the core, and leaks through sides that are not closed ([Grid.leak]). A loose end sparks and knocks a neighbour out. */
    LINK("conductive_filaments", "lattice_link", 4),

    /** Only closes the sides of what touches it, and nothing moves it. Braces channels, boxes in cells and steadies what touches it, but each takes [Grid.BRACING] pressure off the core. */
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
 * A node of a grid, which gives what is built the [weave]. It needs [pressure] to wake but no more than [most], and takes [nanites] (by archetype) in the run.
 * With a [catalyst], an item's id, it is a slot instead: it adds nothing, but the run needs it awake, with that item put in by hand, which is used up.
 */
data class Node(val id: String, val pressure: Int, val nanites: Map<String, Int> = emptyMap(), val catalyst: Identifier? = null, val weave: Identifier? = null, val most: Int = Int.MAX_VALUE) {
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

    /** What comes out of it: the item with the same id. */
    val item: Item get() = BuiltInRegistries.ITEM.getValue(id)

    operator fun contains(spot: Int): Boolean = spot in 0 until size * size

    /** Whether something that never moves is there. */
    fun isTaken(spot: Int): Boolean = spot == core || spot in nodes || spot in inclusions || spot in cracks

    // Written out: inside buildList, `size` would be the list's.
    fun neighbours(spot: Int): List<Int> = listOfNotNull(
        (spot - 1).takeIf { spot % size > 0 }, (spot + 1).takeIf { spot % size < size - 1 },
        (spot - size).takeIf { spot >= size }, (spot + size).takeIf { it < size * size })

    /** How much pressure goes out from the core: what it is set to, less what the braces take. */
    fun source(state: GridState): Int = maxOf(0, state.push - BRACING * state.pieces.values.count { it.kind == PieceKind.BRACE })

    /** How far [state] is pushed past what the pit [holds]: nothing is safe then, however well it is laid out. */
    fun strain(state: GridState, holds: Int): Int = maxOf(0, state.push - holds)

    /** Sets the core's pressure, also during a run, which then goes for the nodes that it wakes. */
    fun push(state: GridState, to: Int): GridState? {
        if (to == state.push || to !in LEAST..MOST || state.run?.chance != null) return null
        val next = state.copy(push = to)
        val run = state.run ?: return next
        // By what was laid out, whatever is missing from it just now.
        val whole = next.copy(pieces = run.plan.filter { it.kind != null }.associate { it.at to Piece(0, it.kind!!) })
        val plan = order(whole, awake(whole) + run.nodes.filter { it in run.done || nodes.getValue(it).catalyst != null })
        return next.copy(run = run.copy(plan = plan, filled = run.filled.filterKeys { at -> plan.any { it.at == at } }))
    }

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
        val source = source(state)
        val flow = hashMapOf(core to source)
        val open = java.util.PriorityQueue<Pair<Int, Int>>(compareBy({ -it.second }, { it.first }))
        open += core to source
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

    /** The nodes with enough pressure and not too much, and what goes into them. */
    fun awake(state: GridState): Set<Int> = pressure(state).filter { (at, p) -> nodes[at]?.let { p in it.pressure..it.most && (it.catalyst == null || at in state.catalysts) } ?: false }.keys

    /** The slots a run still waits for. */
    fun waiting(state: GridState): Set<Int> = nodes.filterValues { it.catalyst != null }.keys - awake(state)

    /** Puts the catalyst into the slot at [spot], or takes it out again. */
    fun fill(state: GridState, spot: Int, isIn: Boolean = true): GridState? =
        if (nodes[spot]?.catalyst == null || state.run != null || isIn == spot in state.catalysts) null else state.copy(catalysts = if (isIn) state.catalysts + spot else state.catalysts - spot)

    fun canAdd(state: GridState, spot: Int): Boolean = spot in this && !isTaken(spot) && spot !in state.pieces

    // Once a run has started the layout is locked: what came out is pressed back in.

    fun add(state: GridState, spot: Int, kind: PieceKind): GridState? =
        if (!canAdd(state, spot) || state.run != null) null else state.copy(pieces = state.pieces + (spot to Piece(state.next, kind)), next = state.next + 1)

    fun remove(state: GridState, spot: Int): GridState? = if (state.pieces[spot]?.fused != false || state.run != null) null else state.copy(pieces = state.pieces - spot)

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
        return state.copy(run = Run(order(state, awake(state)), free))
    }

    /** From the core outward through what touches, with the nodes in [awake], then whatever touches nothing. */
    private fun order(state: GridState, awake: Set<Int>): List<Step> {
        val seen = linkedSetOf(core)
        val open = ArrayDeque(seen)
        while (open.isNotEmpty()) for (next in neighbours(open.removeFirst())) if ((next in state.pieces || next in nodes) && seen.add(next)) open += next
        return (seen + state.pieces.keys.sorted()).mapNotNull { at -> if (at in awake) Step(at, null) else state.pieces[at]?.let { Step(at, it.kind) } }
    }

    /** What [step] is filled with, unit by unit. */
    private fun units(step: Step): List<Materials> = step.kind?.let { kind -> List(kind.need) { kind.unit } } ?: nodes[step.at]?.units.orEmpty()

    /** How many beats a node has to stay awake, once it has what it takes, until its effect is locked in. */
    fun setting(at: Int): Int = if (nodes[at]?.weave == null) 0 else Run.SETTING

    /** The nodes whose effects are locked in, in that order. */
    fun locked(state: GridState): List<Int> = state.run?.done.orEmpty().filter { nodes[it]?.weave != null }

    /** What can go wrong: what has a reason to, and under strain everything but braces, fused or not. Each as often as it is likely: least beside a brace. */
    private fun risks(state: GridState, strain: Int): List<Int> = state.pieces.keys.sorted().flatMap { at ->
        val times = if (canMisbehave(state, at)) 3 else if (strain == 0 || !canShake(state, at)) 0 else if (neighbours(at).any { state.pieces[it]?.kind == PieceKind.BRACE }) 1 else 2
        List(times) { at }
    }

    private fun canShake(state: GridState, at: Int) = state.pieces[at]?.let { !it.burst && it.kind != PieceKind.BRACE } == true

    /** The [count] pieces that lead pressure to [node], from there toward the core. */
    private fun lead(state: GridState, node: Int, count: Int): List<Int> {
        val pressure = pressure(state)
        val seen = linkedSetOf(node)
        repeat(count) { neighbours(seen.last()).filter { it !in seen && carries(state, it) && it in pressure }.maxByOrNull { pressure.getValue(it) }?.let(seen::add) }
        return seen.drop(1)
    }

    /** The nodes that would add something and only just do not wake, with what has to be pressed down for that: the node and what leads to it. [kept] are those the item has already. */
    fun nearly(state: GridState, kept: Set<Int> = emptySet()): Map<Int, List<Int>> = pressure(state).filter { (at, p) ->
        nodes[at]?.let { it.weave != null && at !in kept && state.run?.done?.contains(at) != true && p !in it.pressure..it.most && p in it.pressure - Chance.NEAR..minOf(it.most, MOST) + Chance.NEAR } == true
    }.keys.associateWith { listOf(it) + lead(state, it, Chance.PARTS - 1) }

    /** Everything is fused, but for a moment [nearly] awake nodes can still be pressed down; a shorter one if there are none. Null if that was it already. */
    fun ending(state: GridState, kept: Set<Int>): GridState? {
        val run = state.run?.takeIf { !it.ended } ?: return null
        val risen = nearly(state, kept).values.flatten().toSet()
        val beats = if (risen.isEmpty()) Chance.LEAST else Chance.BEATS
        return state.copy(run = run.copy(trouble = null, chance = Chance(beats, beats, risen)))
    }

    /** The item is about to go: pressing what leads to a node down brings that node back, and saves it. Each time there is less time for it. Null if nothing is left to press. */
    private fun saving(state: GridState): GridState? {
        val run = state.run ?: return null
        val open = run.nodes.filter { nodes.getValue(it).weave != null && it !in run.done }
        // The one that takes the most, or if nothing leads to any, whatever is near the core.
        val (node, risen) = open.map { it to lead(state, it, Chance.PARTS) }.maxByOrNull { it.second.size } ?: return null
        val parts = risen.ifEmpty { state.pieces.keys.filter { carries(state, it) }.sortedBy { kotlin.math.abs(it % size - core % size) + kotlin.math.abs(it / size - core / size) }.take(Chance.PARTS) }.ifEmpty { return null }
        val beats = maxOf(Chance.LEAST, Chance.BEATS - run.saves)
        return state.copy(run = run.copy(trouble = null, saves = run.saves + 1, chance = Chance(beats, beats, parts.toSet(), node)))
    }

    /** One beat of a [chance], in which the rest stands still. */
    private fun chance(state: GridState, chance: Chance, take: (Materials, Int) -> Boolean, tell: (RunEvent) -> Unit, kept: Set<Int>): GridState {
        val run = state.run!!
        if ((chance.risen.isNotEmpty() || chance.node == null) && chance.beats > 1) return state.copy(run = run.copy(chance = chance.copy(beats = chance.beats - 1)))
        if (chance.node == null) {
            val woken = nearly(state, kept).filterValues { parts -> parts.none { it in chance.risen } }.keys.filter { at -> nodes.getValue(at).units.all { take(it, at) }.also { if (!it) tell(RunEvent.Stalled(at)) } }
            woken.forEach { tell(RunEvent.Fused(it)) }
            return state.copy(run = run.copy(chance = null, ended = true, done = run.done + woken))
        }
        if (chance.risen.isNotEmpty()) {
            tell(RunEvent.Shattered)
            return state
        }
        tell(RunEvent.Saved(chance.node))
        return state.copy(run = run.copy(chance = null, done = run.done + chance.node, filled = run.filled - chance.node, wait = Run.PAUSE))
    }

    /**
     * One beat of a run, in which each of [heads] works on a step of its own, bringing as many units as it says. [roll] gives a number below the one it gets; [take] brings one unit to a spot and says whether there was one.
     * What happened goes to [tell]; [RunEvent.Shattered] ends it all. The pit [holds] that much pressure safely, and [kept] are the nodes whose effects the item had before.
     */
    fun beat(state: GridState, roll: (Int) -> Int, take: (Materials, Int) -> Boolean, tell: (RunEvent) -> Unit, heads: List<Int> = listOf(1), holds: Int = MOST, kept: Set<Int> = emptySet()): GridState {
        state.run?.chance?.let { return chance(state, it, take, tell, kept) }
        val strain = strain(state, holds)
        val pause = maxOf(1, Run.PAUSE - strain)
        var run = state.run ?: return state
        var pieces = state.pieces
        fun now() = state.copy(pieces = pieces, run = run)
        /** Nodes that what is missing has put to sleep wait, and leave their head to the rest. */
        fun assign() = awake(now()).let { awake -> run.assign(pieces, heads.size, run.nodes.filterTo(HashSet()) { it !in awake }) }
        run = assign()

        // What is about to go wrong does, unless somebody pressed it, mended the layout, or it was fused just in time.
        val trouble = run.trouble
        if (trouble != null && !canMisbehave(now(), trouble) && !(strain > 0 && canShake(now(), trouble))) run = run.copy(trouble = null, wait = pause + roll(pause))
        else if (run.wait > 0) run = run.copy(wait = run.wait - 1)
        else if (trouble == null) {
            val spots = risks(now(), strain)
            if (spots.isNotEmpty()) {
                val at = spots[roll(spots.size)]
                run = run.copy(trouble = at, wait = warning(strain))
                tell(RunEvent.Warned(at, pieces.getValue(at).kind))
            }
        } else {
            val piece = pieces.getValue(trouble)
            if (!canMisbehave(now(), trouble)) {
                // Shaken loose: what was in it is lost, and it has to be filled again.
                pieces = pieces + (trouble to piece.copy(fused = false))
                run = run.copy(filled = run.filled - trouble, done = run.done - trouble)
                tell(RunEvent.Loosened(trouble))
            } else when (piece.kind) {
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
                    run = run.copy(filled = run.filled - out)
                }
            }
            run = run.copy(trouble = null, wait = pause + roll(pause))
            if (strain > 0) {
                // Materials first, then what was locked in, the last of it first, and once all of that is gone the item itself.
                val last = locked(now()).lastOrNull { it !in kept } ?: kept.maxOrNull()
                if (last == null && run.lost > 0) {
                    saving(now())?.let {
                        tell(RunEvent.LastChance(it.run!!.chance!!.node!!))
                        return it
                    }
                    tell(RunEvent.Shattered)
                    return now()
                }
                if (last != null && roll(Run.WORST) < strain) {
                    run = run.copy(done = run.done - last, filled = run.filled - last, lost = run.lost + 1)
                    tell(RunEvent.Lost(last))
                }
            }
        }

        run = run.copy(beat = run.beat + 1)
        if (run.beat % Run.SPILL == 0) pieces.filterValues { it.burst }.keys.forEach { take(PieceKind.CHANNEL.unit, it) }
        run = assign()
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
            val whole = units.size + if (step.kind == null) setting(step.at) else 0
            var filled = before
            while (filled < minOf(units.size, before + heads[head]) && take(units[filled], step.at)) filled++
            // Time does the rest, however fast the head.
            if (before >= units.size && filled < whole) filled++
            if (filled > before) run = run.copy(filled = run.filled + (step.at to filled))
            else if (filled < units.size && stall) tell(RunEvent.Stalled(step.at))
            if (filled >= whole) {
                if (piece != null) pieces = pieces + (step.at to piece.copy(fused = true))
                run = run.copy(filled = run.filled - step.at, done = run.done + step.at)
                tell(RunEvent.Fused(step.at))
            }
        }
        run = assign()
        return now()
    }

    /** Calms the piece at [spot], shuts it if it has burst, puts one back that came out of there or crept there, or takes a [Chance] on it. */
    fun press(state: GridState, spot: Int, holds: Int = MOST): GridState? {
        val run = state.run ?: return null
        run.chance?.let { return if (spot in it.risen) state.copy(run = run.copy(chance = it.copy(risen = it.risen - spot))) else null }
        val missing = run.missing(state.pieces)
        missing[spot]?.let { return state.copy(pieces = back(run, state.pieces, spot, it, state.next), next = state.next + 1) }
        val piece = state.pieces[spot] ?: return null
        if (run.isStray(state.pieces, spot)) return missing.entries.firstOrNull { it.value == piece.kind && it.key !in state.pieces }?.let { press(state, it.key, holds) }
        return when {
            piece.burst -> state.copy(pieces = state.pieces + (spot to piece.copy(burst = false)))
            run.trouble == spot -> state.copy(run = run.copy(trouble = null, wait = maxOf(1, Run.PAUSE - strain(state, holds))))
            else -> null
        }
    }

    /** [pieces] with one of [kind] back at [spot]: the one that crept off, if there is one, or else a new one with the [id]. What crept into its place goes home first. */
    private fun back(run: Run, pieces: Map<Int, Piece>, spot: Int, kind: PieceKind, id: Int): Map<Int, Piece> {
        val there = pieces[spot]
        val home = there?.let { run.missing(pieces).entries.firstOrNull { (at, k) -> k == it.kind && at !in pieces }?.key }
        val rest = (pieces - spot).let { if (there != null && home != null) it + (home to there) else it }
        val crept = rest.entries.firstOrNull { (at, piece) -> piece.kind == kind && run.isStray(rest, at) }
        return if (crept != null) rest - crept.key + (spot to crept.value) else rest + (spot to Piece(id, kind))
    }

    companion object {
        // AI-DESIGN: arts-grid
        /** What the core can be set to, and what it is set to at first, which any pit holds. */
        const val LEAST = 4
        const val MOST = 14
        const val CALM = 6

        /** What each brace takes off that. */
        const val BRACING = 1

        /** What a seed adds to each node touching it. */
        const val PUSH = 1

        /** For how many open sides a crack counts. */
        const val CRACK = 2

        /** Beats in which something can still be stopped: fewer the further the pit is pushed. */
        fun warning(strain: Int): Int = maxOf(3, Run.WARNING - strain / 3)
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

    /** Strain shook the piece at [at] out of its place: it has to be filled again. */
    data class Loosened(val at: Int) : RunEvent

    /** The effect of the node at [at] is gone again. */
    data class Lost(val at: Int) : RunEvent

    /** Nothing is left to lose but the item itself, unless what leads to [node] is pressed down in time. */
    data class LastChance(val node: Int) : RunEvent

    /** It was, and [node] is back. */
    data class Saved(val node: Int) : RunEvent

    /** Nothing was left to lose but the item itself. */
    data object Shattered : RunEvent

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
 * A last moment of [beats] (of [of]) in which what has [risen], pieces and nodes, can be pressed down. With a [node] the item is lost unless all of it is down then,
 * which brings that node back; without one a run is about to end, and each node that is down with what leads to it wakes after all.
 */
data class Chance(val beats: Int, val of: Int, val risen: Set<Int>, val node: Int? = null) {
    companion object {
        // AI-DESIGN: arts-grid
        /** Beats it lasts, one fewer each time an item is saved, and at least. */
        const val BEATS = 4
        const val LEAST = 2

        /** What rises at most for a node. */
        const val PARTS = 3

        /** How much pressure a node may have too little or too much of to rise at the end. */
        const val NEAR = 2

        @JvmField
        val CODEC: Codec<Chance> = RecordCodecBuilder.create { i ->
            i.group(
                ExtraCodecs.NON_NEGATIVE_INT.fieldOf("beats").forGetter(Chance::beats),
                ExtraCodecs.POSITIVE_INT.fieldOf("of").forGetter(Chance::of),
                Codec.INT.listOf().xmap({ it.toSet() }, { it.toList() }).fieldOf("risen").forGetter(Chance::risen),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("node").forGetter { Optional.ofNullable(it.node) },
            ).apply(i) { beats, of, risen, node -> Chance(beats, of, risen, node.orElse(null)) }
        }
    }
}

/**
 * A run under way: the [plan] is what was laid out, in the order it is filled, [done] what is, and [filled] how many units are in each
 * of those being worked on. [heads] are the spots they work on, [IDLE] for none: a head stays with its spot until that is done.
 * [trouble] goes wrong in [wait] beats. [lost] counts the effects lost to strain,
 * [saves] how often the item was saved from that by a [chance]; it has [ended] once the one at the end is over.
 */
data class Run(
    val plan: List<Step>, val free: Boolean = false, val done: Set<Int> = emptySet(), val filled: Map<Int, Int> = emptyMap(), val beat: Int = 0, val trouble: Int? = null, val wait: Int = PAUSE, val heads: List<Int> = emptyList(), val lost: Int = 0,
    val saves: Int = 0, val chance: Chance? = null, val ended: Boolean = false,
) {
    private fun isLeft(step: Step, pieces: Map<Int, Piece>) = if (step.kind == null) step.at !in done else pieces[step.at]?.fused != true

    /** The next to fill; null when all is done. */
    fun left(pieces: Map<Int, Piece>): Step? = plan.firstOrNull { isLeft(it, pieces) }

    /** The pieces that came out, or were moved, by the spot they have to be put back to. */
    fun missing(pieces: Map<Int, Piece>): Map<Int, PieceKind> = plan.filter { it.kind != null && pieces[it.at]?.kind != it.kind }.associate { it.at to it.kind!! }

    /** Whether the piece at [spot] is where the plan has none of its kind: it crept there, or somebody put it there. */
    fun isStray(pieces: Map<Int, Piece>, spot: Int): Boolean = pieces[spot]?.let { piece -> plan.none { it.at == spot && it.kind == piece.kind } } == true

    /** What is being filled, by the head that does. */
    fun next(pieces: Map<Int, Piece>): Map<Int, Step> = heads.withIndex().mapNotNull { (head, at) -> plan.firstOrNull { it.at == at && isLeft(it, pieces) }?.let { head to it } }.toMap()

    /** Gives each of [count] heads something to do: what it was at, or else the next that nobody works on. None works on [waiting]. */
    fun assign(pieces: Map<Int, Piece>, count: Int, waiting: Set<Int> = emptySet()): Run {
        val left = plan.filter { it.at !in waiting && isLeft(it, pieces) }.mapTo(ArrayList()) { it.at }
        val kept = List(count) { i -> heads.getOrNull(i)?.takeIf(left::remove) }
        return copy(heads = kept.map { it ?: left.removeFirstOrNull() ?: IDLE })
    }

    /** The nodes it goes for. */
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

        /** Beats in which something can still be stopped, without strain. */
        const val WARNING = 5

        /** Beats in which a node sets. */
        const val SETTING = 16

        /** With this much strain, every failure costs an effect; with less, as much less often. */
        const val WORST = 8

        private val FILLED: Codec<Pair<Int, Int>> = RecordCodecBuilder.create { i ->
            i.group(ExtraCodecs.NON_NEGATIVE_INT.fieldOf("spot").forGetter { it.first }, ExtraCodecs.NON_NEGATIVE_INT.fieldOf("units").forGetter { it.second }).apply(i) { spot, units -> spot to units }
        }

        @JvmField
        val CODEC: Codec<Run> = RecordCodecBuilder.create { i ->
            i.group(
                Step.CODEC.listOf().fieldOf("steps").forGetter(Run::plan),
                Codec.BOOL.optionalFieldOf("free", false).forGetter(Run::free),
                Codec.INT.listOf().xmap({ it.toSet() }, { it.toList() }).optionalFieldOf("done", emptySet()).forGetter(Run::done),
                FILLED.listOf().xmap({ it.toMap() }, { it.toList() }).optionalFieldOf("filling", emptyMap()).forGetter(Run::filled),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("beat", 0).forGetter(Run::beat),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("trouble").forGetter { Optional.ofNullable(it.trouble) },
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("wait", PAUSE).forGetter(Run::wait),
                Codec.INT.listOf().optionalFieldOf("heads", emptyList()).forGetter(Run::heads),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("lost", 0).forGetter(Run::lost),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("saves", 0).forGetter(Run::saves),
                Chance.CODEC.optionalFieldOf("chance").forGetter { Optional.ofNullable(it.chance) },
                Codec.BOOL.optionalFieldOf("ended", false).forGetter(Run::ended),
            ).apply(i) { plan, free, done, filled, beat, trouble, wait, heads, lost, saves, chance, ended ->
                Run(plan, free, done, filled, beat, trouble.orElse(null), wait, heads, lost, saves, chance.orElse(null), ended)
            }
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

/** What is being built in the [grid], by spot, with the slots that have their [catalysts], the core set to the pressure [push], and the [run] once it is being fused. */
data class GridState(val grid: Identifier, val pieces: Map<Int, Piece> = emptyMap(), val next: Int = 0, val run: Run? = null, val catalysts: Set<Int> = emptySet(), val push: Int = Grid.CALM) {
    /** The pieces that came out in the run and did not creep elsewhere. */
    fun out(): List<PieceKind> = run?.let { run ->
        val strays = pieces.filterKeys { run.isStray(pieces, it) }.values.mapTo(ArrayList()) { it.kind }
        run.missing(pieces).values.filterNot(strays::remove)
    }.orEmpty()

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
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("push", Grid.CALM).forGetter(GridState::push),
            ).apply(i) { grid, pieces, next, run, catalysts, push -> GridState(grid, pieces, next, run.orElse(null), catalysts, push) }
        }

        /** The same as numbers, a fraction of the size of [CODEC]: for telling clients, as a run changes twice a second. Not for saving, as it goes by the order of [PieceKind]. */
        @JvmField
        val SHOWN: Codec<GridState> = RecordCodecBuilder.create { i ->
            i.group(Identifier.CODEC.fieldOf("grid").forGetter(GridState::grid), Codec.INT_STREAM.fieldOf("n").forGetter { IntStream.of(*it.packed()) })
                .apply(i) { grid, numbers -> unpacked(grid, numbers.toArray()) }
        }

        private const val FUSED = 1 shl 16
        private const val BURST = 1 shl 17

        /** Reads what [packed] wrote, in the same order. */
        private fun unpacked(grid: Identifier, numbers: IntArray): GridState {
            val from = numbers.iterator()
            fun <T> list(read: () -> T): List<T> = List(from.nextInt()) { read() }
            val next = from.nextInt()
            val push = from.nextInt()
            val catalysts = list(from::nextInt).toSet()
            val pieces = list {
                val n = from.nextInt()
                (n and 0xFF) to Piece(from.nextInt(), PieceKind.entries[n shr 8 and 0xFF], n and FUSED != 0, n and BURST != 0)
            }.toMap()
            if (!from.hasNext()) return GridState(grid, pieces, next, null, catalysts, push)
            val plan = list { from.nextInt().let { n -> Step(n and 0xFF, PieceKind.entries.getOrNull((n shr 8) - 1)) } }
            val run = Run(
                plan, from.nextInt() != 0, list(from::nextInt).toSet(), list { from.nextInt() to from.nextInt() }.toMap(),
                from.nextInt(), from.nextInt().takeIf { it >= 0 }, from.nextInt(), list(from::nextInt), from.nextInt(), from.nextInt(),
                if (from.nextInt() == 0) null else Chance(from.nextInt(), from.nextInt(), list(from::nextInt).toSet(), from.nextInt().takeIf { it >= 0 }), from.nextInt() != 0,
            )
            return GridState(grid, pieces, next, run, catalysts, push)
        }
    }

    private fun packed(): IntArray = buildList {
        fun <T> list(all: Collection<T>, write: (T) -> Unit) {
            add(all.size)
            all.forEach(write)
        }
        add(next)
        add(push)
        list(catalysts) { add(it) }
        list(pieces.entries) { (at, piece) ->
            add(at or (piece.kind.ordinal shl 8) or (if (piece.fused) FUSED else 0) or (if (piece.burst) BURST else 0))
            add(piece.id)
        }
        run?.let { run ->
            list(run.plan) { add(it.at or ((it.kind?.ordinal ?: -1) + 1 shl 8)) }
            add(if (run.free) 1 else 0)
            list(run.done) { add(it) }
            list(run.filled.entries) { (at, n) ->
                add(at)
                add(n)
            }
            add(run.beat)
            add(run.trouble ?: -1)
            add(run.wait)
            list(run.heads) { add(it) }
            add(run.lost)
            add(run.saves)
            add(if (run.chance == null) 0 else 1)
            run.chance?.let { chance ->
                add(chance.beats)
                add(chance.of)
                list(chance.risen) { add(it) }
                add(chance.node ?: -1)
            }
            add(if (run.ended) 1 else 0)
        }
    }.toIntArray()
}

/** The grids there are. */
object Grids {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    /** What a cutting edge can be made of in a pit, and a cutting edge that may lack something still. */
    @JvmField val TAKES_CUTTING_EDGE: TagKey<Item> = TagKey.create(Registries.ITEM, id("takes_cutting_edge"))

    /** What can be built into [stack]: always the same for the same item, and nothing while it is open on a bench. */
    fun of(stack: ItemStack): Grid? = when {
        Lattices.state(stack).open -> null
        stack.`is`(TAKES_CUTTING_EDGE) -> CUTTING_EDGE
        stack.`is`(MachineCores.TAKES_MACHINE_CORE) -> MACHINE_CORE
        stack.`is`(MiningHeads.TAKES_MINING_HEAD) -> MINING_HEAD
        else -> null
    }

    // AI-DESIGN: arts-grid
    /** The first one: three nodes around the core and a slot. What any pit holds wakes the first node; the others take pushing it, which the first and the slot do not
     * stand: on the way to those, pressure has to be lost. */
    @JvmField
    val CUTTING_EDGE = Grid(id("cutting_edge"),
        listOf(Node("supple", 5, weave = id("supple_edge"), most = 6), Node("swift", 10, weave = id("swift_edge")),
            Node("crystalline", 12, mapOf("Industry" to 4), weave = id("crystalline_edge")), Node("slot", 4, catalyst = Identifier.withDefaultNamespace("flint"), most = 7)),
        "..1..#.",
        ".....~.",
        ".#.....",
        "...C..3",
        "..~....",
        ".2...#.",
        "....4..")

    /** One way to lay it out that gives no piece a reason to go wrong, and wakes all of it at [SOLVED_PUSH]; for tests and the showcase. */
    internal val CUTTING_EDGE_SOLVED: Map<Int, PieceKind> = mapOf(
        PieceKind.LINK to listOf(9, 16, 23, 25, 26, 31, 37, 38, 45),
        PieceKind.SEED to listOf(18, 20, 29, 32, 35, 43), PieceKind.CELL to listOf(19, 44),
    ).flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    internal const val SOLVED_PUSH = 11

    // AI-DESIGN: machine-cores
    /** The second: the core sits at the edge, so that everything is far from it, with cracks in the way. What any pit holds wakes the nearest node; each of the others
     * takes more, and the slot, where industry's circuit goes, stands the least of all. */
    @JvmField
    val MACHINE_CORE = Grid(id("machine_core"),
        listOf(Node("thrifty", 4, weave = id("thrifty_core"), most = 7), Node("quick", 9, weave = id("quick_core")),
            Node("fertile", 11, mapOf("Industry" to 6), weave = id("fertile_core")), Node("circuit", 3, catalyst = id("basic_circuit"), most = 5)),
        "~..1...",
        ".....#.",
        "#..~..2",
        "C......",
        "..#..~.",
        "....3.#",
        ".4.....")

    /** As [CUTTING_EDGE_SOLVED], at [CORE_PUSH]. */
    internal val MACHINE_CORE_SOLVED: Map<Int, PieceKind> = mapOf(
        PieceKind.LINK to listOf(2, 4, 5, 6, 8, 9, 13, 15, 22, 23, 24, 25, 29, 32, 36),
        PieceKind.SEED to listOf(11, 19, 27, 38, 40, 46, 48), PieceKind.CELL to listOf(7, 16, 18, 31),
    ).flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    internal const val CORE_PUSH = 10

    // AI-DESIGN: mining-rig
    /** The third: everything lies below the core, the slot for the diamond at the far tip. What any pit holds reaches the nearest node and the tip; the deep ones
     * want more than either of those stands. */
    @JvmField
    val MINING_HEAD = Grid(id("mining_head"),
        listOf(Node("wide", 4, weave = id("wide_head"), most = 7), Node("drill", 8, weave = id("quick_head")),
            Node("whole", 11, mapOf("Industry" to 6), weave = id("whole_head")), Node("tip", 3, catalyst = Identifier.withDefaultNamespace("diamond"), most = 5)),
        "...C...",
        "~~....~",
        "....1..",
        ".3.....",
        "...#2..",
        "...#...",
        "......4")

    /** As [CUTTING_EDGE_SOLVED], at [HEAD_PUSH]. */
    internal val MINING_HEAD_SOLVED: Map<Int, PieceKind> = mapOf(
        PieceKind.LINK to listOf(9, 10, 16, 23, 24, 25, 39, 40, 47), PieceKind.SEED to listOf(1, 15, 21, 30, 33), PieceKind.CELL to listOf(2, 17),
    ).flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    internal const val HEAD_PUSH = 10

    private val all = listOf(CUTTING_EDGE, MACHINE_CORE, MINING_HEAD).associateBy(Grid::id)

    /** Everything some node gives. */
    val weaves: Set<Identifier> get() = all.values.flatMap { it.nodes.values }.mapNotNullTo(HashSet()) { it.weave }

    operator fun get(id: Identifier): Grid? = all[id]
}
