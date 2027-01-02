package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.panel.InfoPanelMenu
import com.itszuvalex.femtocraft.panel.PanelMode
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.ThemedButton
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import java.util.Optional

/** An info panel's settings: what it shows, and then the items it counts or how far back its graph goes. */
class InfoPanelScreen(menu: InfoPanelMenu, inventory: Inventory, title: Component) : FemtoScreen<InfoPanelMenu>(menu, inventory, title) {
    private val panel get() = menu.blockEntity
    private val showsItems get() = panel?.mode == PanelMode.ITEMS
    private var modes = emptyList<ThemedButton>()
    private var span: ThemedButton? = null

    private fun send(action: Int, data: Int = 0) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))

    override fun init() {
        super.init()
        modes = PanelMode.entries.mapIndexed { i, mode ->
            addRenderableWidget(ThemedButton(leftPos + 8 + i * 54, topPos + 18, 52, 14, Component.translatable("gui.femtocraft.info_panel.mode.${mode.key}"),
                { send(InfoPanelMenu.ACTION_MODE, mode.ordinal) }, Component.translatable("gui.femtocraft.info_panel.mode.${mode.key}.tip"),
                selected = { panel?.mode == mode }))
        }
        span = addRenderableWidget(ThemedButton(leftPos + 8, topPos + 37, 80, 14, Component.empty(),
            { send(InfoPanelMenu.ACTION_SPAN) }, Component.translatable("gui.femtocraft.info_panel.span.tip"), accent = ButtonAccents.IO))
    }

    override fun addComponents() {
        addComponent(Cells(), 7, 36)
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val panel = panel ?: return
        modes.forEachIndexed { i, button -> button.accent = if (i == panel.mode.ordinal) ButtonAccents.INFO else null }
        span?.visible = !showsItems
        span?.message = Component.translatable("gui.femtocraft.info_panel.graph", Component.translatable("gui.femtocraft.info_panel.span.${panel.span.key}"))
        val status = if (panel.connected) "reading" else "no"
        text(graphics, Component.translatable("gui.femtocraft.info_panel.status.$status.${panel.mode.key}"), 8, 59)
    }

    /** A cell for each item to count: clicked with an item it counts that, with an empty hand nothing. */
    private inner class Cells : ScreenComponent(9 * SIZE, SIZE) {
        private fun cellAt(mx: Double, my: Double): Int =
            if (!showsItems || mx < x || my < y || mx >= x + width || my >= y + height) -1 else ((mx - x) / SIZE).toInt()

        override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
            val panel = panel ?: return
            if (!showsItems) return
            panel.watched.forEachIndexed { i, stack ->
                ScreenStyle.slot(graphics, x + i * SIZE + 1, y + 1)
                if (!stack.isEmpty) graphics.fakeItem(stack, x + i * SIZE + 1, y + 1)
            }
            val over = cellAt(mouseX.toDouble(), mouseY.toDouble())
            if (over < 0) return
            val stack = panel.watched[over]
            val tip = if (stack.isEmpty) listOf(Component.translatable("gui.femtocraft.info_panel.cell.empty"))
            else listOf(Component.translatable("gui.femtocraft.info_panel.cell", stack.hoverName, "%,d".format(java.util.Locale.ROOT, panel.counts[over].coerceAtLeast(0))),
                Component.translatable("gui.femtocraft.info_panel.cell.clear"))
            graphics.setTooltipForNextFrame(font, tip, Optional.empty(), mouseX, mouseY)
        }

        override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
            val cell = cellAt(event.x(), event.y())
            if (cell < 0) return false
            send(InfoPanelMenu.ACTION_CELL, cell)
            return true
        }
    }

    private companion object {
        const val SIZE = 18
    }
}
