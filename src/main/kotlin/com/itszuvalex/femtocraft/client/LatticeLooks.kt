package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.Infusion
import com.itszuvalex.femtocraft.arts.Lattice
import com.itszuvalex.femtocraft.arts.LatticeNode
import com.itszuvalex.femtocraft.arts.LatticeState
import com.itszuvalex.femtocraft.arts.Materials
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.Strain
import com.itszuvalex.femtocraft.arts.Supply
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack

/** What there is to say about a lattice, for its screen ([LatticeScreen]) and in the world ([WorldLattice]). */
object LatticeLooks {
    class Cost(val icon: ItemStack, val name: Component, have: Int, need: Int) {
        val amount: Component = Component.literal("$have/$need").withStyle(if (have >= need) ChatFormatting.WHITE else ChatFormatting.RED)
    }

    /** What [node] does: its ability, the strain it brings and the strain it holds. */
    fun effects(node: LatticeNode): List<Component> = buildList {
        node.weave?.let(Weaves::get)?.let { add(it.description.copy().withStyle(ChatFormatting.AQUA)) }
        for ((kind, n) in node.strain) add(Component.translatable("gui.femtocraft.lattice.strain", n, kind.displayName).withStyle(ChatFormatting.GOLD))
        for ((kind, n) in node.holds) add(Component.translatable("gui.femtocraft.lattice.holds", n, kind.displayName).withStyle(ChatFormatting.GREEN))
    }

    /** What [node] is made of, next to what is [available]. Nanites have no icon. */
    fun costs(node: LatticeNode, available: Materials): List<Cost> {
        val kinds = Minecraft.getInstance().level?.registryAccess()?.let(Microstructures.REGISTRY::of) ?: return emptyList()
        return node.cost.microstructures.map { (kind, n) -> Cost(kinds[kind]?.iconStack() ?: ItemStack.EMPTY, kinds.displayName(kind), available.microstructures[kind] ?: 0, n) } +
            node.cost.nanites.map { (id, n) ->
                val archetype = NaniteArchetypes.byId(id)
                Cost(ItemStack.EMPTY, Component.translatable("gui.femtocraft.table.nanites", archetype?.displayName ?: Component.literal(id)).withColor(archetype?.color ?: 0xFFFFFF), available.nanites[id] ?: 0, n)
            }
    }

    /** Everything about the node [id], line by line. */
    fun describe(lattice: Lattice, state: LatticeState, id: Identifier, available: Materials): List<Component> {
        val node = lattice.nodes[id] ?: return emptyList()
        return listOf(node.displayName) + effects(node) +
            if (id in state.nodes) listOf(Component.translatable("gui.femtocraft.lattice.in").withStyle(ChatFormatting.GREEN))
            else state.infusing.firstOrNull { it.node == id }?.let { infusion ->
                val drawing = Component.translatable(if (isStuck(node, infusion, available)) "gui.femtocraft.lattice.stuck" else "gui.femtocraft.lattice.drawing", (infusion.progress(node.cost) * 100).toInt())
                listOf(drawing.withStyle(if (isStuck(node, infusion, available)) ChatFormatting.RED else ChatFormatting.YELLOW)) +
                    costs(node, infusion.got).map { it.name.copy().append(" ").append(it.amount) }
            } ?: costs(node, available).map { it.name.copy().append(" ").append(it.amount) } +
                node.needs.filter { it !in state.nodes }.map { Component.translatable("gui.femtocraft.lattice.needs", lattice.nodes[it]?.displayName ?: it.toString()).withStyle(ChatFormatting.RED) }
    }

    /** "Heat 5, held 2", red when it is not held. */
    fun strain(lattice: Lattice, state: LatticeState, kind: Strain): Component {
        val strain = lattice.strain(state, kind)
        val holds = lattice.holds(state, kind)
        return Component.translatable("gui.femtocraft.lattice.gauge", kind.displayName, strain, holds).withStyle(if (strain > holds) ChatFormatting.RED else ChatFormatting.WHITE)
    }

    /** Whether nothing that [infusion] still lacks is [available]. */
    fun isStuck(node: LatticeNode, infusion: Infusion, available: Materials): Boolean = infusion.next(node.cost, available) == null

    /** What keeps the open item open, or that nothing does. */
    fun holding(lattice: Lattice, state: LatticeState, available: Materials, steadied: Int): Component {
        val holding = state.holding ?: return Component.translatable("gui.femtocraft.lattice.looking").withStyle(ChatFormatting.GRAY)
        val upkeep = lattice.upkeep(state, steadied)
        return when {
            upkeep == 0 -> Component.translatable("gui.femtocraft.lattice.held").withStyle(ChatFormatting.GREEN)
            Supply.canHold(available, upkeep) -> (if (upkeep == 1) Component.translatable("gui.femtocraft.lattice.holding.one", Lattice.HOLD_TICKS / 20) else Component.translatable("gui.femtocraft.lattice.holding", upkeep, Lattice.HOLD_TICKS / 20)).withStyle(ChatFormatting.LIGHT_PURPLE)
            else -> Component.translatable("gui.femtocraft.lattice.starving", (Lattice.STARVES_AT - holding.starved) * Lattice.HOLD_TICKS / 20).withStyle(ChatFormatting.RED)
        }
    }

    /** Whether something can be added calmly while so many are still being drawn in. */
    fun calm(infusing: Int): Component =
        if (infusing == 0) Component.translatable("gui.femtocraft.lattice.calm").withStyle(ChatFormatting.GREEN)
        else if (infusing < Lattice.SHATTERS_AT) Component.translatable("gui.femtocraft.lattice.infusing").withStyle(ChatFormatting.YELLOW)
        else Component.translatable("gui.femtocraft.lattice.breaking").withStyle(ChatFormatting.RED)
}
