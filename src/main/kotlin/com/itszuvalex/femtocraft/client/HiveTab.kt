package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.LinkState
import com.itszuvalex.femtocraft.hive.MachineHives
import com.itszuvalex.femtocraft.hive.NaniteBoost
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.Column
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.Label
import com.itszuvalex.itszulib.client.screen.Row
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.SidePanel
import com.itszuvalex.itszulib.client.screen.StatRow
import com.itszuvalex.itszulib.client.screen.TitledPanel
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/**
 * The hive tab of a machine that can use a hive's nanites ([MachineHives]): the nanites it holds, with buttons to move some to
 * or from the player; what they do for it; and the hives in range, of which a click picks one.
 */
object HiveTab {
    const val WIDTH = 150
    private const val LINE = 11
    private const val ROWS = 6

    fun panel(menu: AbstractContainerMenu, hives: MachineHives): SidePanel {
        fun send(action: Int, data: Int = 0) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))
        fun view() = hives.view
        fun kind(): Component = NaniteArchetypes.byId(view().archetype)?.let { it.displayName.copy().withColor(it.color) } ?: Component.literal(view().archetype)
        fun carried() = Minecraft.getInstance().player?.let { p ->
            p.getData(PlayerNanites.ATTACHMENT.get()).filter { it.archetype.equals(view().archetype, ignoreCase = true) }.sumOf { it.amount }
        } ?: 0
        fun button(name: String, action: Int, active: () -> Boolean) = ButtonComponent(
            (WIDTH - 4) / 2, 13, { Component.translatable("gui.femtocraft.machine_hive.$name") }, { send(action) },
            Component.translatable("gui.femtocraft.machine_hive.$name.tip", MachineHives.MOVED), ButtonAccents.IO, active,
        )
        fun row(name: String, value: () -> Component) = StatRow(Component.translatable("gui.femtocraft.machine_hive.$name"), value, WIDTH)
        val title = Component.translatable("gui.femtocraft.machine_hive.title")
        return SidePanel(Component.translatable("gui.femtocraft.machine_hive.tab"), title, TitledPanel(title, Column(listOf(
            Label({ Component.translatable("gui.femtocraft.machine_hive.nanites", kind(), view().nanites, NaniteBoost.CAPACITY) }, color = null, fixedWidth = WIDTH),
            Row(listOf(button("give", MachineHives.ACTION_GIVE) { carried() > 0 && view().nanites < NaniteBoost.CAPACITY }, button("take", MachineHives.ACTION_TAKE) { view().nanites > 0 }), gap = 4),
            row("carried") { Component.literal(carried().toString()) },
            row("speed") { Component.literal("${Math.round(view().speed * 100)}%") },
            row("lasts") { Component.translatable("gui.femtocraft.machine_hive.seconds", Math.round(view().seconds)) },
            Label({ status(view()) }, color = null, fixedWidth = WIDTH),
            Hives(::view, ::send),
        ), gap = 3)), icon = ItemStack(HiveContent.HIVE_ITEM.get()), accent = ButtonAccents.INFO)
    }

    private fun status(view: MachineHives.View): Component = Component.translatable("gui.femtocraft.machine_hive.state.${view.state.name.lowercase()}")

    /** Automatic, no hive, then each hive in range, nearest first. The current choice has a dot. */
    private class Hives(private val view: () -> MachineHives.View, private val send: (Int, Int) -> Unit) : ScreenComponent(WIDTH, ROWS * LINE) {
        private var first = 0

        private inner class Line(val label: Component, val value: String, val on: Boolean, val open: Boolean, val tip: Component, val click: () -> Unit)

        private fun lines(): List<Line> {
            val view = view()
            val fixed = listOf(
                Line(Component.translatable("gui.femtocraft.machine_hive.automatic"), "", !view.chosen, true, Component.translatable("gui.femtocraft.machine_hive.automatic.tip")) { send(MachineHives.ACTION_AUTOMATIC, 0) },
                Line(Component.translatable("gui.femtocraft.machine_hive.none"), "", view.state == LinkState.OFF, true, Component.translatable("gui.femtocraft.machine_hive.none.tip")) { send(MachineHives.ACTION_NONE, 0) },
            )
            return fixed + view.sources.map { s ->
                val linked = view.hive.orElse(null) == s.pos
                val open = linked || s.used < s.capacity
                Line(Component.literal("${s.version} (${s.pos.toShortString()})"), "${s.used}/${s.capacity}", linked, open,
                    Component.translatable("gui.femtocraft.machine_hive.source.${if (open) "tip" else "full"}", s.used, s.capacity)) { if (open) send(MachineHives.ACTION_CHOOSE, MachineHives.key(s.pos)) }
            }
        }

        private fun shown(): List<Line> = lines().let { all ->
            first = first.coerceIn(0, maxOf(0, all.size - ROWS))
            all.drop(first).take(ROWS)
        }

        private fun lineAt(mx: Double, my: Double) = if (contains(mx, my)) shown().getOrNull(((my - y) / LINE).toInt()) else null

        override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
            val font = host.hostFont
            val over = if (contains(mouseX.toDouble(), mouseY.toDouble())) (mouseY - y) / LINE else -1
            val color = (NaniteArchetypes.byId(view().archetype)?.color ?: 0xFFFFFF) or (0xFF shl 24)
            shown().forEachIndexed { i, line ->
                val ly = y + i * LINE
                if (i == over) {
                    if (line.open) graphics.fill(x, ly, x + width, ly + LINE, 0x30FFFFFF)
                    graphics.setTooltipForNextFrame(font, font.split(line.tip, 180), mouseX, mouseY)
                }
                if (line.on) graphics.fill(x + 1, ly + 3, x + 6, ly + 8, color)
                val text = if (line.open) ScreenStyle.TEXT else ScreenStyle.TEXT_MUTED
                font.split(line.label, width - 12 - font.width(line.value)).firstOrNull()?.let { graphics.text(font, it, x + 9, ly + 2, text, false) }
                graphics.text(font, line.value, x + width - font.width(line.value), ly + 2, text, false)
            }
        }

        override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
            val line = lineAt(event.x(), event.y())?.takeIf { it.open } ?: return false
            Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))
            line.click()
            return true
        }

        override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
            if (!contains(mouseX, mouseY)) return false
            first -= Math.signum(scrollY).toInt()
            return true
        }
    }
}
