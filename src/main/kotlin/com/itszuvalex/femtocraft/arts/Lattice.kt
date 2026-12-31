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

/** What came of adding a node. */
enum class Added { NOT_POSSIBLE, STEADY, RUSHED, SHATTERED }

/**
 * What an item holds inside. The same item always has the same [Lattice], and [nodes] keeps the order they went in, so that
 * how somebody made it can be repeated.
 *
 * @param rushed Heat left by going too fast; it never leaves.
 * @param settled The game time at which everything added so far has settled.
 * @param open Whether it is being worked on. An open tool does nothing.
 * @param paid The unheld tension the item was damaged for already.
 */
data class LatticeState(val nodes: List<Identifier> = emptyList(), val rushed: Int = 0, val settled: Long = 0, val open: Boolean = false, val paid: Int = 0) {
    companion object {
        @JvmField val EMPTY = LatticeState()

        @JvmField
        val CODEC: Codec<LatticeState> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.listOf().fieldOf("nodes").forGetter(LatticeState::nodes),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("rushed", 0).forGetter(LatticeState::rushed),
                Codec.LONG.optionalFieldOf("settled", 0L).forGetter(LatticeState::settled),
                Codec.BOOL.optionalFieldOf("open", false).forGetter(LatticeState::open),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("paid", 0).forGetter(LatticeState::paid),
            ).apply(i, ::LatticeState)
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
        return state.open && id !in state.nodes && state.nodes.size < room && state.nodes.containsAll(node.needs)
    }

    /** Adds [id] at the game time [now]. What is added needs [SETTLE] ticks to settle, one after the other. */
    fun add(state: LatticeState, id: Identifier, now: Long): Pair<Added, LatticeState> {
        if (!canAdd(state, id)) return Added.NOT_POSSIBLE to state
        val settling = settling(state, now)
        if (settling >= SHATTERS_AT) return Added.SHATTERED to state
        val next = state.copy(nodes = state.nodes + id, rushed = state.rushed + if (settling > 0) 1 else 0, settled = maxOf(now, state.settled) + SETTLE)
        return (if (settling > 0) Added.RUSHED else Added.STEADY) to next
    }

    /** Closes the item. Whatever has not settled by [now] leaves its heat behind. */
    fun close(state: LatticeState, now: Long): LatticeState {
        val closed = state.copy(open = false, rushed = state.rushed + settling(state, now), settled = 0)
        return closed.copy(paid = maxOf(state.paid, unheld(closed, Strain.TENSION)))
    }

    /** The abilities of what is in [state]. */
    fun weaves(state: LatticeState): List<Identifier> = known(state).mapNotNull(LatticeNode::weave)

    companion object {
        // AI-DESIGN: arts-lattice
        /** Ticks something added takes to settle. */
        const val SETTLE = 60

        /** Adding to an item while this many are still settling breaks it. */
        const val SHATTERS_AT = 3

        /** How many nodes are still settling at the game time [now]. */
        fun settling(state: LatticeState, now: Long): Int = if (state.settled <= now) 0 else ((state.settled - now + SETTLE - 1) / SETTLE).toInt()
    }
}
