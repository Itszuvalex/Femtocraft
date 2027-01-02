package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.core.ResearchBlockItem
import com.itszuvalex.femtocraft.industry.MiningList
import com.itszuvalex.femtocraft.industry.MiningRigMenu
import com.itszuvalex.femtocraft.industry.MiningRigState
import com.itszuvalex.itszulib.api.filter.FilterActions
import com.itszuvalex.itszulib.api.filter.FilterMode
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.Column
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.SidePanel
import com.itszuvalex.itszulib.client.screen.ThemedButton
import com.itszuvalex.itszulib.client.screen.TitledPanel
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/** The Mining Rig's tab for what it digs: from which end, whether its zone is marked, and the list of what to take or leave. */
object RigTab {
    private const val CELL = 18
    private const val WIDTH = 116

    fun panel(menu: MiningRigMenu): SidePanel {
        fun send(action: Int, data: Int = 0) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))
        fun text(key: String) = Component.translatable("gui.femtocraft.mining_rig.$key")
        fun researched() = Minecraft.getInstance().player?.let { ResearchBlockItem.canPlace(it, MiningRigState.DEEP_TECHNOLOGY) } == true
        val title = text("title")
        return SidePanel(text("tab"), title, TitledPanel(title, Column(listOf(
            Switch({
                val open = menu.deepest || researched()
                Look(text(if (menu.deepest) "from_bottom" else "from_top"),
                    if (!open) Component.translatable("gui.femtocraft.mining_rig.needs", ResearchBlockItem.name(MiningRigState.DEEP_TECHNOLOGY)) else text(if (menu.deepest) "from_bottom.tip" else "from_top.tip"), open)
            }, ButtonAccents.IO) { send(MiningRigMenu.ACTION_DEEPEST) },
            Switch({ Look(text(if (menu.marked) "zone_on" else "zone_off"), text("zone.tip"), true) }, ButtonAccents.INFO) { send(MiningRigMenu.ACTION_MARK) },
            Switch({
                val mode = if (menu.list.mode == FilterMode.ALLOW) "allow" else "deny"
                Look(text(if (menu.list.isEmpty) "list.all" else "list.$mode"), text("list.$mode.tip"), !menu.list.isEmpty)
            }, ButtonAccents.IO) { send(MiningRigMenu.ACTION_LIST, FilterActions.mode()) },
            Cells(menu) { send(MiningRigMenu.ACTION_LIST, FilterActions.set(it)) },
        ), gap = 3)), icon = ItemStack(Items.IRON_PICKAXE), accent = ButtonAccents.UPGRADE)
    }

    private data class Look(val text: Component, val tip: Component, val active: Boolean)

    /** A button that says what is so, and changes it. */
    private class Switch(private val look: () -> Look, private val accent: String, private val click: () -> Unit) : ScreenComponent(WIDTH, 13) {
        private var button: ThemedButton? = null
        private var shown: Look? = null

        override fun init(host: ComponentHost) {
            shown = null
            button = host.addHostWidget(ThemedButton(x, y, width, height, Component.empty(), { click() }, accent = accent))
        }

        override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
            val now = look()
            if (now == shown) return
            shown = now
            button?.message = now.text
            button?.setTooltip(Tooltip.create(now.tip))
            button?.active = now.active
        }
    }

    /** What is listed; a click sets or clears one. */
    private class Cells(private val menu: MiningRigMenu, private val click: (Int) -> Unit) : ScreenComponent(WIDTH, (MiningList.SIZE + PER_ROW - 1) / PER_ROW * CELL) {
        private val left get() = x + (width - PER_ROW * CELL) / 2

        private fun cellAt(mx: Double, my: Double): Int? {
            if (mx < left || my < y || mx >= left + PER_ROW * CELL) return null
            return (((my - y) / CELL).toInt() * PER_ROW + ((mx - left) / CELL).toInt()).takeIf { it < MiningList.SIZE }
        }

        override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
            menu.list.entries.forEachIndexed { i, stack ->
                val cx = left + i % PER_ROW * CELL + 1
                val cy = y + i / PER_ROW * CELL + 1
                ScreenStyle.slot(graphics, cx, cy)
                if (!stack.isEmpty) graphics.fakeItem(stack, cx, cy)
            }
            val over = cellAt(mouseX.toDouble(), mouseY.toDouble()) ?: return
            val stack = menu.list.entries[over]
            val lines = if (stack.isEmpty) emptyList() else listOf(stack.hoverName.visualOrderText)
            graphics.setTooltipForNextFrame(host.hostFont, lines + host.hostFont.split(Component.translatable("gui.femtocraft.mining_rig.list.cell"), 180), mouseX, mouseY)
        }

        override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
            val cell = cellAt(event.x(), event.y()) ?: return false
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
            click(cell)
            return true
        }
    }

    private const val PER_ROW = 3
}
