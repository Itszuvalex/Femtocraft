package com.itszuvalex.femtocraft.arts

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.component.DataComponentType
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.Identifier
import net.minecraft.util.ExtraCodecs
import net.neoforged.neoforge.registries.DeferredHolder
import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.itszulib.research.TechTreeLayout
import java.util.Optional

/**
 * A strain that what is added to an item puts on it. What its lattice does not hold when it is closed becomes a flaw of the
 * item, for as long as it stays that way.
 */
enum class Strain(val color: Int) {
    /** Unheld: the tool runs hot, and burns whoever digs with it now and then. */
    HEAT(0xFFE8703A.toInt()),

    /** Unheld: the tool is brittle. It comes out damaged and wears faster. */
    TENSION(0xFF7FB4E8.toInt());

    val displayName: Component get() = Component.translatable("lattice.femtocraft.strain.${name.lowercase()}")
    val flaw: Component get() = Component.translatable("lattice.femtocraft.flaw.${name.lowercase()}")
}

/**
 * Something that can be added inside an item, once all of [needs] is in: it puts [strain] on the item and lets the lattice
 * hold [holds] more. One that gives an ability names its [weave]. It is made of [cost]. Named by `lattice.<ns>.<path>`.
 */
data class LatticeNode(
    val id: Identifier,
    val icon: Identifier,
    val needs: List<Identifier>,
    val strain: Map<Strain, Int>,
    val holds: Map<Strain, Int>,
    val weave: Identifier? = null,
    val position: TechTreeLayout.Point? = null,
    val cost: Materials = Materials.NONE,
) {
    val displayName: Component get() = Component.translatable("lattice.${id.namespace}.${id.path}")
}

/** A node on its way into an item: what of its cost it has [got] so far. A [free] one (creative mode) takes nothing from anywhere. */
data class Infusion(val node: Identifier, val got: Materials = Materials.NONE, val free: Boolean = false) {
    /** The one thing to draw next for [cost] out of what is [available]: of all it lacks, what it has the smallest share of. Null while nothing it lacks is there. */
    fun next(cost: Materials, available: Materials): Materials? =
        cost.units().filter { got.of(it) < cost.of(it) && (free || available.of(it) > 0) }.minByOrNull { got.of(it).toFloat() / cost.of(it) }

    fun progress(cost: Materials): Float = if (cost.total == 0) 1f else got.total.toFloat() / cost.total

    companion object {
        @JvmField
        val CODEC: Codec<Infusion> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.fieldOf("node").forGetter(Infusion::node),
                Materials.CODEC.optionalFieldOf("got", Materials.NONE).forGetter(Infusion::got),
                Codec.BOOL.optionalFieldOf("free", false).forGetter(Infusion::free),
            ).apply(i, ::Infusion)
        }
    }
}

/**
 * What it takes to keep an item open that is being worked on: how often in a row nothing paid for it ([starved]). A [free] one (creative
 * mode) costs nothing.
 */
data class Holding(val free: Boolean = false, val starved: Int = 0) {
    companion object {
        @JvmField
        val CODEC: Codec<Holding> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.BOOL.optionalFieldOf("free", false).forGetter(Holding::free),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("starved", 0).forGetter(Holding::starved),
            ).apply(i, ::Holding)
        }
    }
}

/** What came of picking a node to add. */
enum class Added { NOT_POSSIBLE, STEADY, RUSHED, SHATTERED }

/**
 * What an item holds inside. The same item always has the same [Lattice], and [nodes] keeps the order they went in, so that
 * how somebody made it can be repeated.
 *
 * @param nodes What is in and locked.
 * @param infusing What is still being drawn in, in the order it was picked.
 * @param rushed Heat left by going too fast; it never leaves.
 * @param open Whether it is being worked on. An open tool does nothing.
 * @param paid The unheld tension the item was damaged for already.
 * @param holding What keeps it open, from the first node picked since it was opened; null while somebody only looks inside.
 */
data class LatticeState(
    val nodes: List<Identifier> = emptyList(), val infusing: List<Infusion> = emptyList(), val rushed: Int = 0, val open: Boolean = false, val paid: Int = 0,
    val holding: Holding? = null,
) {
    companion object {
        @JvmField val EMPTY = LatticeState()

        @JvmField
        val CODEC: Codec<LatticeState> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.listOf().fieldOf("nodes").forGetter(LatticeState::nodes),
                Infusion.CODEC.listOf().optionalFieldOf("infusing", emptyList()).forGetter(LatticeState::infusing),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("rushed", 0).forGetter(LatticeState::rushed),
                Codec.BOOL.optionalFieldOf("open", false).forGetter(LatticeState::open),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("paid", 0).forGetter(LatticeState::paid),
                Holding.CODEC.optionalFieldOf("holding").forGetter { Optional.ofNullable(it.holding) },
            ).apply(i) { nodes, infusing, rushed, open, paid, holding -> LatticeState(nodes, infusing, rushed, open, paid, holding.orElse(null)) }
        }

        @JvmField
        val COMPONENT: DeferredHolder<DataComponentType<*>, DataComponentType<LatticeState>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("lattice") { b -> b.persistent(CODEC).networkSynchronized(ByteBufCodecs.fromCodec(CODEC)) }
    }
}

/**
 * The puzzle inside a kind of item (DECISIONS D30, first draft of its rework): open it, add nodes, close it. Abilities strain the item, supports
 * hold strain (and may bring some of another kind), and only [room] nodes fit. Nothing can be taken out again. Pure rules,
 * so that a screen, something in the world or a machine can all play it.
 */
class Lattice(nodes: List<LatticeNode>, val room: Int) {
    val nodes: Map<Identifier, LatticeNode> = nodes.associateBy(LatticeNode::id)

    /** Where the nodes are drawn. */
    val layout: TechTreeLayout.Result = TechTreeLayout.layoutGraph(nodes.associate { it.id to it.needs }, nodes.mapNotNull { n -> n.position?.let { n.id to it } }.toMap())

    private fun known(state: LatticeState) = state.nodes.mapNotNull(nodes::get)

    fun strain(state: LatticeState, kind: Strain): Int = known(state).sumOf { it.strain[kind] ?: 0 } + if (kind == Strain.HEAT) state.rushed else 0

    fun holds(state: LatticeState, kind: Strain): Int = known(state).sumOf { it.holds[kind] ?: 0 }

    /** How much of [kind] nothing holds. */
    fun unheld(state: LatticeState, kind: Strain): Int = maxOf(0, strain(state, kind) - holds(state, kind))

    fun isSound(state: LatticeState): Boolean = Strain.entries.all { unheld(state, it) == 0 }

    fun canAdd(state: LatticeState, id: Identifier): Boolean {
        val node = nodes[id] ?: return false
        return state.open && id !in state.nodes && state.infusing.none { it.node == id } && state.nodes.size + state.infusing.size < room && state.nodes.containsAll(node.needs)
    }

    /** Picks [id] to be drawn in. Picking it while others still are leaves heat, and one too many shatters the item. */
    fun add(state: LatticeState, id: Identifier, free: Boolean = false): Pair<Added, LatticeState> {
        if (!canAdd(state, id)) return Added.NOT_POSSIBLE to state
        val hasty = state.infusing.isNotEmpty()
        if (state.infusing.size >= SHATTERS_AT) return Added.SHATTERED to state
        return (if (hasty) Added.RUSHED else Added.STEADY) to state.copy(
            infusing = state.infusing + Infusion(id, free = free), rushed = state.rushed + if (hasty) 1 else 0, holding = Holding(free, state.holding?.starved ?: 0))
    }

    /**
     * Draws one more thing in for everything on its way, as far as [draw] gets it (called with what is wanted and whether it is free), and
     * locks in what is complete. The same state comes back if nothing came.
     */
    fun infuse(state: LatticeState, available: Materials, draw: (Materials, Boolean) -> Boolean): LatticeState {
        var next = state
        for (infusion in state.infusing) {
            val cost = nodes[infusion.node]?.cost
            // A node that is no more.
            if (cost == null) {
                next = next.copy(infusing = next.infusing - infusion)
                continue
            }
            val unit = infusion.next(cost, available)
            val now = if (unit != null && draw(unit, infusion.free)) infusion.copy(got = infusion.got + unit) else infusion
            if (now.got.covers(cost)) next = next.copy(nodes = next.nodes + infusion.node, infusing = next.infusing - infusion)
            else if (now != infusion) next = next.copy(infusing = next.infusing.map { if (it == infusion) now else it })
        }
        return next
    }

    /** What it takes every [HOLD_TICKS] to keep the item open: more with more in it, less with every few of the [steadied] blocks around it. */
    fun upkeep(state: LatticeState, steadied: Int): Int =
        if (!state.open || state.holding?.free != false) 0 else maxOf(0, 1 + (state.nodes.size + state.infusing.size) / NODES_PER_UPKEEP - steadied / STEADIED_PER_UPKEEP)

    /** Keeps the item open for another [HOLD_TICKS]. If that was not [fed] it heats up, and after [STARVES_AT] times in a row it closes as it is. */
    fun hold(state: LatticeState, fed: Boolean): LatticeState {
        val holding = state.holding ?: return state
        if (fed) return if (holding.starved == 0) state else state.copy(holding = holding.copy(starved = 0))
        val hotter = state.copy(rushed = state.rushed + 1, holding = holding.copy(starved = holding.starved + 1))
        return if (holding.starved + 1 >= STARVES_AT) close(hotter) else hotter
    }

    /** Takes the item, still being worked on, from what holds it open: that leaves heat, so that it is no way to pause for free. */
    fun letGo(state: LatticeState): LatticeState = if (state.open && state.holding?.free == false) state.copy(rushed = state.rushed + 1) else state

    /** Closes the item. Whatever is not all in is lost, and leaves heat behind. */
    fun close(state: LatticeState): LatticeState {
        val closed = state.copy(open = false, rushed = state.rushed + state.infusing.size, infusing = emptyList(), holding = null)
        return closed.copy(paid = maxOf(state.paid, unheld(closed, Strain.TENSION)))
    }

    /** The abilities of what is in [state]. */
    fun weaves(state: LatticeState): List<Identifier> = known(state).mapNotNull(LatticeNode::weave)

    companion object {
        // AI-DESIGN: arts-lattice
        /** Ticks between one thing drawn into a node and the next. */
        const val INFUSE_TICKS = 8

        /** Picking another while this many are still being drawn in breaks the item. */
        const val SHATTERS_AT = 3

        /** Ticks that one payment keeps an item open for. */
        const val HOLD_TICKS = 200

        /** So many nodes make it cost one more to hold open. */
        const val NODES_PER_UPKEEP = 3

        /** So many steadying blocks nearby ([ArtsContent.STEADIES]) make it cost one less. */
        const val STEADIED_PER_UPKEEP = 2

        /** An item closes itself when nothing has held it open for so many times [HOLD_TICKS] in a row. */
        const val STARVES_AT = 5
    }
}
