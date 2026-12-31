package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.Integration
import com.itszuvalex.femtocraft.arts.IntegrationTableMenu
import com.itszuvalex.femtocraft.arts.Integrations
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.Stability
import com.itszuvalex.femtocraft.arts.TableStatus
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.util.Util
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/** How integrations look on screens. */
object IntegrationLooks {
    /** The items [ingredient] takes, one after the other. */
    fun example(ingredient: Ingredient): ItemStack {
        val items = ingredient.items().toList()
        return if (items.isEmpty()) ItemStack.EMPTY else ItemStack(items[(Util.getMillis() / 1200 % items.size).toInt()])
    }

    /** What [integration] is called: what it makes, or its weave. */
    fun name(integration: Integration, on: ItemStack): Component =
        integration.weave.map { Weaves[it]?.displayName }.orElse(null) ?: integration.make(on).hoverName

    /** The chance to fail and to lose the item, in a warning's colour. */
    fun risk(instability: Int): Component =
        if (instability <= 0) Component.translatable("gui.femtocraft.table.risk.none").withStyle(ChatFormatting.GREEN)
        else Component.translatable("gui.femtocraft.table.risk", instability, Integrations.ruinPercent(instability))
            .withStyle(if (instability < 15) ChatFormatting.YELLOW else if (instability < 35) ChatFormatting.GOLD else ChatFormatting.RED)

    /** Where [stability] comes from, line by line. */
    fun explain(stability: Stability): List<Component> = buildList {
        add(Component.translatable("gui.femtocraft.table.risk.title", stability.instability))
        fun line(name: String, n: Int, vararg more: Any) {
            if (n > 0) add(Component.translatable("gui.femtocraft.table.risk.$name", n, *more).withStyle(if (more.isEmpty()) ChatFormatting.GOLD else ChatFormatting.GREEN))
        }
        line("base", stability.base)
        line("vessels", stability.vessels * Integrations.PER_VESSEL)
        line("catalysts", stability.catalysts * Integrations.PER_CATALYST)
        line("weaves", stability.weaves * Integrations.PER_WEAVE)
        val crystals = minOf(stability.crystals, Integrations.MAX_CRYSTALS)
        val hives = minOf(stability.hives, Integrations.MAX_HIVES)
        line("crystals", crystals * Integrations.PER_CRYSTAL, crystals, Integrations.MAX_CRYSTALS)
        line("hives", hives * Integrations.PER_HIVE, hives, Integrations.MAX_HIVES)
        add(Component.translatable("gui.femtocraft.table.risk.explain").withStyle(ChatFormatting.GRAY))
    }
}

/** An integration table's screen: what it makes of the item, what that takes and how much of it there is, and how likely it is to go wrong. */
class IntegrationTableScreen(menu: IntegrationTableMenu, inventory: Inventory, title: Component) : FemtoScreen<IntegrationTableMenu>(menu, inventory, title, WIDTH, HEIGHT) {
    private fun integration(): Integration? = menu.view.integration.orElse(null)?.let { id -> minecraft.level?.registryAccess()?.let(Integrations.REGISTRY::of)?.get(id) }

    private fun send(action: Int, data: Int = 0) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))

    override fun addComponents() {
        addComponent(ButtonComponent(BUTTON_W, 14, { Component.translatable(if (menu.view.tick >= 0) "gui.femtocraft.table.stop" else "gui.femtocraft.table.start") },
            { send(IntegrationTableMenu.ACTION_START) }, Component.translatable("gui.femtocraft.table.start.tip"), ButtonAccents.IO) { menu.view.tick >= 0 || menu.view.status == TableStatus.READY }, WIDTH - 9 - BUTTON_W, ROW_Y)
        for ((i, by) in listOf(-1, 1).withIndex()) addComponent(ButtonComponent(12, 14, { Component.literal(if (by < 0) "<" else ">") },
            { send(IntegrationTableMenu.ACTION_CYCLE, by) }, Component.translatable("gui.femtocraft.table.next.tip"), ButtonAccents.INFO) { menu.view.options > 1 && menu.view.tick < 0 }, WIDTH - 9 - 25 + 13 * i, 20)
        addPowerGauge(WIDTH - 9 - METER_W, ROWS_Y) { menu.battery }
    }

    private fun status(integration: Integration?): Component {
        val view = menu.view
        if (integration == null || view.tick < 0 || view.status != TableStatus.WORKING) return Component.translatable("gui.femtocraft.table.status.${view.status.name.lowercase()}")
        val phase = integration.phases.getOrNull(integration.phaseAt(view.tick).first) ?: return Component.empty()
        return phase.displayName.copy().append(" ${100 * view.tick / integration.ticks}%")
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val integration = integration()
        val view = menu.view
        fun over(x: Int, y: Int, w: Int, h: Int) = mouseX in leftPos + x until leftPos + x + w && mouseY in topPos + y until topPos + y + h
        text(graphics, status(integration), 9, 40)
        val item = menu.stack()
        if (integration == null || item.isEmpty) return

        text(graphics, Component.literal("\u2192"), 31, 24)
        val made = integration.make(item)
        graphics.item(made, leftPos + 42, topPos + 19)
        graphics.itemDecorations(font, made, leftPos + 42, topPos + 19)
        font.split(IntegrationLooks.name(integration, item), WIDTH - 62 - 38).take(2).let { lines ->
            lines.forEachIndexed { i, line -> graphics.text(font, line, leftPos + 62, topPos + (if (lines.size > 1) 18 else 23) + 9 * i, TEXT, false) }
        }
        if (over(42, 19, 16, 16)) graphics.setTooltipForNextFrame(font, made, mouseX, mouseY)

        progress(graphics, 9, 51, WIDTH - 18, 5, maxOf(0, view.tick).toDouble() / integration.ticks)
        // A slip can happen where a phase ends.
        var end = 0
        for (phase in integration.phases.dropLast(1)) {
            end += phase.ticks
            val x = leftPos + 9 + (WIDTH - 18) * end / integration.ticks
            graphics.fill(x, topPos + 51, x + 1, topPos + 56, TEXT)
        }

        integration.catalysts.forEachIndexed { i, ingredient ->
            val x = 9 + 19 * i
            val there = view.catalysts.getOrElse(i) { false }
            graphics.fill(leftPos + x - 1, topPos + ROW_Y - 1, leftPos + x + 17, topPos + ROW_Y + 17, if (there) HAVE else LACK)
            graphics.fill(leftPos + x, topPos + ROW_Y, leftPos + x + 16, topPos + ROW_Y + 16, ScreenStyle.DARK)
            val stack = IntegrationLooks.example(ingredient)
            graphics.item(stack, leftPos + x, topPos + ROW_Y)
            if (over(x, ROW_Y, 16, 16)) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
        }

        // While it works, what is left to spend.
        val total = integration.ticks
        fun left(cost: Int) = cost - Integrations.due(cost, maxOf(0, view.tick), total)
        var y = ROWS_Y
        fun row(color: Int, name: Component, have: Int, cost: Int) {
            graphics.fill(leftPos + 9, topPos + y + 1, leftPos + 15, topPos + y + 7, color or (0xFF shl 24))
            text(graphics, name, 19, y)
            val amount = Component.literal("$have / ${left(cost)}")
            graphics.text(font, amount, leftPos + WIDTH - 24 - font.width(amount), topPos + y, if (have >= left(cost)) TEXT else LACK, false)
            y += 10
        }
        val microstructures = minecraft.level?.registryAccess()?.let(Microstructures.REGISTRY::of) ?: return
        for ((kind, n) in integration.microstructures.toSortedMap()) row(microstructures.color(kind), microstructures[kind]?.displayName(kind) ?: Component.literal(kind.toString()), view.microstructures[kind] ?: 0, n)
        for ((archetype, n) in integration.nanites) NaniteArchetypes.byId(archetype).let {
            row(it?.color ?: 0xFFFFFF, Component.translatable("gui.femtocraft.table.nanites", it?.displayName ?: Component.literal(archetype)), view.nanites[archetype] ?: 0, n)
        }
        if (integration.power > 0) row(POWER, Component.translatable("gui.femtocraft.table.power"), menu.battery.stored.toInt(), integration.power)

        graphics.text(font, IntegrationLooks.risk(view.stability.instability), leftPos + 9, topPos + RISK_Y, TEXT, false)
        if (over(9, RISK_Y - 1, WIDTH - 18, 11)) graphics.setTooltipForNextFrame(font, IntegrationLooks.explain(view.stability).flatMap { font.split(it, 200) }, mouseX, mouseY)
    }

    companion object {
        const val WIDTH = 210
        const val HEIGHT = 240
        private const val BUTTON_W = 50
        private const val ROW_Y = 60
        private const val ROWS_Y = 80
        private const val RISK_Y = 133
        private const val HAVE = 0xFF55C070.toInt()
        private const val LACK = 0xFFE06050.toInt()
    }
}
