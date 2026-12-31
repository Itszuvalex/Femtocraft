package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.Lattice
import com.itszuvalex.femtocraft.arts.LatticeMenu
import com.itszuvalex.femtocraft.arts.LatticeState
import com.itszuvalex.femtocraft.arts.Lattices
import com.itszuvalex.femtocraft.arts.Strain
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.NodeLook
import com.itszuvalex.itszulib.client.screen.NodeState
import com.itszuvalex.itszulib.client.screen.NodeTreeModel
import com.itszuvalex.itszulib.client.screen.NodeTreeView
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/**
 * The inside of the item on an integration bench: its nodes, how much of each strain is on it and held, the room left and how far what was
 * picked last is drawn in. Shows the numbers, and leaves it to the player to see where a path leads.
 */
class LatticeScreen(menu: LatticeMenu, inventory: Inventory, title: Component) : FemtoScreen<LatticeMenu>(menu, inventory, title, WIDTH, HEIGHT) {
    private var selected: Identifier? = null

    private fun stack(): ItemStack = menu.stack()
    private fun lattice(): Lattice? = Lattices.of(stack())
    private fun state(): LatticeState = Lattices.state(stack())

    private fun send(action: Int, data: Int = 0) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))

    private fun canAdd(): Boolean {
        val id = selected ?: return false
        val player = minecraft.player ?: return false
        return lattice()?.canAdd(state(), id) == true && (player.abilities.instabuild || menu.available.covers(lattice()!!.nodes.getValue(id).cost)) && NaniteHost.archiveNanites(player) >= Lattices.NANITES
    }

    override fun addComponents() {
        // Goes on with an item where it was left; a new one starts with the explanation.
        if (selected == null && state().nodes.isNotEmpty()) selected = lattice()?.let { l -> l.nodes.keys.firstOrNull { l.canAdd(state(), it) } }
        addComponent(ButtonComponent(64, 14, { Component.translatable("gui.femtocraft.lattice.take") }, { send(LatticeMenu.ACTION_TAKE) },
            Component.translatable("gui.femtocraft.lattice.take.tip"), ButtonAccents.IO), WIDTH - 8 - 64, BUTTON_Y - 17)
        addComponent(NodeTreeView(WIDTH - 16, TREE_H, ::model, { selected }, { selected = it }), 8, TREE_Y)
        addComponent(ButtonComponent(40, 14, { Component.translatable("gui.femtocraft.lattice.add") }, { selected?.let { id -> send(LatticeMenu.ACTION_ADD, lattice()?.nodes?.keys?.indexOf(id) ?: -1) } },
            Component.translatable("gui.femtocraft.lattice.add.tip"), ButtonAccents.UPGRADE, ::canAdd), WIDTH - 8 - 40, DETAILS_Y)
        addComponent(ButtonComponent(64, 14, { Component.translatable("gui.femtocraft.lattice.close") }, { send(LatticeMenu.ACTION_CLOSE) },
            Component.translatable("gui.femtocraft.lattice.close.tip"), ButtonAccents.DANGER) { state().open }, WIDTH - 8 - 64, BUTTON_Y)
    }

    private fun model(): NodeTreeModel {
        val lattice = lattice() ?: return NodeTreeModel.EMPTY
        val state = state()
        return object : NodeTreeModel {
            override val layout = lattice.layout

            override fun look(id: Identifier): NodeLook? {
                val node = lattice.nodes[id] ?: return null
                val look = when {
                    id in state.nodes -> NodeState.DONE
                    state.infusing.any { it.node == id } -> NodeState.AVAILABLE
                    lattice.canAdd(state, id) -> NodeState.AVAILABLE
                    else -> NodeState.LOCKED
                }
                val infusion = state.infusing.firstOrNull { it.node == id }
                return NodeLook(ItemStack(BuiltInRegistries.ITEM.getValue(node.icon)), look, infusion?.progress(node.cost) ?: 0f, glow = infusion?.let { WorldLattice.CAN })
            }

            override fun tooltip(id: Identifier): List<Component> = LatticeLooks.describe(lattice, state, id, menu.available)
        }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val lattice = lattice() ?: return
        val state = state()
        val room = Component.translatable("gui.femtocraft.lattice.room", state.nodes.size + state.infusing.size, lattice.room)
        text(graphics, room, WIDTH - 8 - font.width(room), 6)

        val node = selected?.let(lattice.nodes::get)
        if (node == null) font.split(Component.translatable("gui.femtocraft.lattice.pick"), WIDTH - 64).take(3).forEachIndexed { i, line -> graphics.text(font, line, leftPos + 8, topPos + DETAILS_Y + 10 * i, TEXT, false) }
        else {
            text(graphics, node.displayName, 8, DETAILS_Y)
            LatticeLooks.effects(node).take(2).forEachIndexed { i, line -> text(graphics, line, 8, DETAILS_Y + 10 + 10 * i) }
            LatticeLooks.effects(node).drop(2).forEachIndexed { i, line -> text(graphics, line, 100, DETAILS_Y + 20 + 10 * i) }
            var x = 8
            for (cost in LatticeLooks.costs(node, state.infusing.firstOrNull { it.node == node.id }?.got ?: menu.available)) {
                if (cost.icon.isEmpty) {
                    text(graphics, cost.name, x, COSTS_Y + 4)
                    x += font.width(cost.name) + 4
                } else {
                    graphics.item(cost.icon, leftPos + x, topPos + COSTS_Y)
                    x += 18
                }
                text(graphics, cost.amount, x, COSTS_Y + 4)
                x += font.width(cost.amount) + 8
            }
        }

        Strain.entries.forEachIndexed { i, kind ->
            val y = GAUGES_Y + 11 * i
            val strain = lattice.strain(state, kind)
            val holds = lattice.holds(state, kind)
            text(graphics, LatticeLooks.strain(lattice, state, kind), 8, y)
            // A cell for each point: lit is strain, framed is held, and red is what nothing holds.
            for (n in 0 until maxOf(strain, holds)) {
                val x = leftPos + 104 + 8 * n
                val top = topPos + y
                graphics.fill(x, top, x + 7, top + 8, if (n < holds) kind.color else UNHELD)
                if (n >= strain) graphics.fill(x + 1, top + 1, x + 6, top + 7, ScreenStyle.DARK)
            }
        }

        val infusing = state.infusing
        progress(graphics, 8, BUTTON_Y + 11, WIDTH - 16 - 70, 3, infusing.firstOrNull()?.let { i -> lattice.nodes[i.node]?.let { i.progress(it.cost) } }?.toDouble() ?: 0.0,
            if (infusing.size >= Lattice.SHATTERS_AT) UNHELD else WorldLattice.CAN)
        val line = font.split(LatticeLooks.calm(infusing.size), WIDTH - 16 - 68)
        line.firstOrNull()?.let { graphics.text(font, it, leftPos + 8, topPos + BUTTON_Y, TEXT, false) }
        text(graphics, LatticeLooks.holding(lattice, state, menu.available, menu.steadied), 8, BUTTON_Y + 17)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false)
    }

    companion object {
        const val WIDTH = 256
        const val TREE_Y = 18
        const val TREE_H = 114
        const val DETAILS_Y = TREE_Y + TREE_H + 5
        const val COSTS_Y = DETAILS_Y + 28
        const val GAUGES_Y = COSTS_Y + 19
        const val BUTTON_Y = GAUGES_Y + 25
        const val HEIGHT = BUTTON_Y + 29
        private const val UNHELD = 0xFFE04040.toInt()
    }
}
