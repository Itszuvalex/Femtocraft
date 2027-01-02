package com.itszuvalex.femtocraft.client

import net.minecraft.world.item.Items
import net.minecraft.world.item.ItemStack
import com.itszuvalex.itszulib.client.screen.Column
import com.itszuvalex.itszulib.client.screen.TitledPanel
import com.itszuvalex.itszulib.client.screen.SidePanel
import com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity
import com.itszuvalex.femtocraft.industry.Autocrafter
import com.itszuvalex.femtocraft.industry.AutocrafterMenu
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.menu.MenuActionPayload
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import com.itszuvalex.femtocraft.industry.FocusingChamberMenu
import com.itszuvalex.femtocraft.industry.FrameMenu
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameSelectionMenu
import com.itszuvalex.femtocraft.industry.FrameState
import com.itszuvalex.femtocraft.industry.GerminationChamberMenu
import com.itszuvalex.femtocraft.industry.GerminationState
import com.itszuvalex.femtocraft.industry.MachineMenu
import com.itszuvalex.femtocraft.industry.FieldTenderMenu
import com.itszuvalex.femtocraft.industry.MiningRigMenu
import com.itszuvalex.itszulib.client.ScreenHelpers
import net.minecraft.client.gui.GuiGraphicsExtractor
import com.itszuvalex.itszulib.client.screen.SelectorEntry
import com.itszuvalex.itszulib.client.screen.SelectorList
import com.itszuvalex.itszulib.client.screen.ThemedButton
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory

class MachineScreen(menu: MachineMenu, inventory: Inventory, title: Component) : FemtoScreen<MachineMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        progress(graphics, 79, 40, 24, 6, menu.progress)
        menu.water?.let { waterTank(graphics, it, CrystallizerBlockEntity.TANK_SIZE, mouseX, mouseY) }
        waiting(graphics, menu.waiting, 22, 60, mouseX, mouseY)
    }
}

/** A mining rig: its head, how far it is with an ore, where it looks and what came up. */
class MiningRigScreen(menu: MiningRigMenu, inventory: Inventory, title: Component) : FemtoScreen<MiningRigMenu>(menu, inventory, title) {
    /** Ores only or strip mining. */
    private var mode: ThemedButton? = null

    /** What [mode] shows: strip mining or not, and whether that may be changed. */
    private var shown: Pair<Boolean, Boolean>? = null

    override fun init() {
        super.init()
        shown = null
        mode = addRenderableWidget(ThemedButton(leftPos + 29, topPos + 38, 75, 13, Component.translatable("gui.femtocraft.mining_rig.ores"),
            { ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, MiningRigMenu.ACTION_STRIP, 0)) }))
    }

    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun defaultPanels() = super.defaultPanels() + RigTab.panel(menu)

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (shown != menu.strip to menu.stripAllowed) {
            shown = menu.strip to menu.stripAllowed
            val key = "gui.femtocraft.mining_rig." + if (menu.strip && menu.stripAllowed) "strip" else "ores"
            mode?.message = Component.translatable(key)
            mode?.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable(if (menu.stripAllowed) "$key.tip" else "gui.femtocraft.mining_rig.not_allowed")))
            mode?.active = menu.stripAllowed
            mode?.accent = if (menu.strip && menu.stripAllowed) ButtonAccents.DANGER else ButtonAccents.IO
        }
        progress(graphics, 54, 18, 50, 6, menu.progress)
        menu.taking.firstOrNull()?.let { ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + 54, topPos + 18, 50, 18, listOf(Component.translatable("gui.femtocraft.mining_rig.taking", it))) }
        text(graphics, Component.translatable("gui.femtocraft.mining_rig.depth", menu.depth), 54, 27)
        text(graphics, Component.translatable("gui.femtocraft.mining_rig.mined", menu.mined), 30, 53)
        waiting(graphics, menu.waiting, 30, 63, mouseX, mouseY)
    }
}

/** The field's seeds laid out as a map of it, the harvest, and a tab for the field itself. */
class FieldTenderScreen(menu: FieldTenderMenu, inventory: Inventory, title: Component) : FemtoScreen<FieldTenderMenu>(menu, inventory, title, height = FieldTenderMenu.HEIGHT) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun defaultPanels() = super.defaultPanels() + field()

    private fun field(): SidePanel {
        fun send(action: Int) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, 0))
        fun text(key: String, vararg args: Any) = Component.translatable("gui.femtocraft.field_tender.$key", *args)
        return SidePanel(text("tab"), text("title"), TitledPanel(text("title"), Column(listOf(
            RigTab.Switch({ RigTab.Look(text("size", menu.size, menu.size), text("size.tip"), true) }, ButtonAccents.IO) { send(FieldTenderMenu.ACTION_SIZE) },
            RigTab.Switch({ RigTab.Look(text(if (menu.tends) "tends_on" else "tends_off"), text("tends.tip"), true) }, ButtonAccents.IO) { send(FieldTenderMenu.ACTION_TEND) },
            RigTab.Switch({ RigTab.Look(text(if (menu.marked) "zone_on" else "zone_off"), text("zone.tip"), true) }, ButtonAccents.INFO) { send(FieldTenderMenu.ACTION_MARK) },
        ), gap = 3)), icon = ItemStack(Items.WHEAT), accent = ButtonAccents.UPGRADE)
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        // North is up on the map of seeds.
        text(graphics, Component.translatable("gui.femtocraft.field_tender.north"), 24, 18)
        ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + 22, topPos + 16, 10, 12, listOf(Component.translatable("gui.femtocraft.field_tender.map")))
        progress(graphics, 92, 42, 16, 5, menu.progress)
        ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + 92, topPos + 40, 16, 9, listOf(Component.translatable("gui.femtocraft.field_tender.harvested", menu.harvested)))
        waiting(graphics, menu.waiting, 34, 75, mouseX, mouseY)
    }
}

class GerminationChamberScreen(menu: GerminationChamberMenu, inventory: Inventory, title: Component) : FemtoScreen<GerminationChamberMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        progress(graphics, 66, 40, 24, 6, menu.progress)
        waterTank(graphics, menu.water, GerminationState.TANK_SIZE, mouseX, mouseY)
    }
}

class FocusingChamberScreen(menu: FocusingChamberMenu, inventory: Inventory, title: Component) : FemtoScreen<FocusingChamberMenu>(menu, inventory, title)

/**
 * A frame structure, titled with the multiblock it builds: what that needs, one slot each with the item's name beside
 * it (ItszuLib's requirement slots: the wanted item faded with how many are still needed in red, then the full amount
 * in green; nothing comes back out), or its build progress.
 */
class FrameScreen(menu: FrameMenu, inventory: Inventory, title: Component) : FemtoScreen<FrameMenu>(menu, inventory, title) {
    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (menu.building) {
            text(graphics, Component.translatable("gui.femtocraft.constructing"), 8, 22)
            progress(graphics, 8, 34, 160, 4, menu.progress.toDouble() / FrameState.BUILD_TIME)
            return
        }
        if (menu.needs.isEmpty()) {
            text(graphics, Component.translatable("gui.femtocraft.frame.needs_nothing"), 8, 22)
            return
        }
        val nameWidth = FrameMenu.COLUMN_WIDTH - 22
        menu.needs.forEachIndexed { i, need ->
            val slot = menu.slots.getOrNull(i) ?: return@forEachIndexed
            val name = need.hoverName.string
            val shown = if (font.width(name) <= nameWidth) name else font.plainSubstrByWidth(name, nameWidth - font.width("...")) + "..."
            graphics.text(font, shown, leftPos + slot.x + 20, topPos + slot.y + 4, TEXT, false)
            if (shown != name) ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + slot.x + 20, topPos + slot.y, nameWidth, 16, listOf(need.hoverName))
        }
    }
}

/**
 * The multiblocks a frame can build (v3's `GuiMultiblockSelection`), in a scrolling list: a button each, with a small view
 * of the machine, its size and how many frames it takes. The chosen one is
 * tinted.
 */
class FrameSelectionScreen(menu: FrameSelectionMenu, inventory: Inventory, title: Component) : FemtoScreen<FrameSelectionMenu>(menu, inventory, title, width = 204) {
    override fun addComponents() {
        addComponent(SelectorList(imageWidth - 16, ROW_HEIGHT, ROWS, menu.options.map(::entry), { menu.selected }, ::select), 8, 20)
    }

    private fun entry(multi: FrameMultiblock): SelectorEntry {
        val needs = listOf(Component.translatable("tooltip.femtocraft.frame.needs"), Component.translatable("tooltip.femtocraft.frame.needs.frames", multi.numFrames)) +
            multi.required().map { Component.translatable("tooltip.femtocraft.frame.needs.item", it.count, it.hoverName) }
        val (x, y, z) = multi.size
        return SelectorEntry(
            multi.displayName, Component.translatable("gui.femtocraft.multiblock_selection.size", x, y, z, multi.numFrames),
            needs.reduce { a, b -> a.copy().append("\n").append(b) }, MultiblockPicture(multi)::draw,
        )
    }

    private fun select(index: Int) {
        // On this side too, so the list shows it at once: the held frame is not synced while this menu is open.
        menu.clickMenuButton(minecraft!!.player!!, index)
        minecraft!!.gameMode!!.handleInventoryButtonClick(menu.containerId, index)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false)
    }

    companion object {
        private const val ROWS = 4
        private const val ROW_HEIGHT = 34
    }
}

/**
 * The autocrafter (DECISIONS D31): the grid (what each slot wants shown faded), the result, FLOPS towards the next
 * craft, the template slot, the output, and the Set recipe and Clear recipe buttons.
 */
class AutocrafterScreen(menu: AutocrafterMenu, inventory: Inventory, title: Component) :
    FemtoScreen<AutocrafterMenu>(menu, inventory, title, height = AutocrafterMenu.HEIGHT) {
    override fun init() {
        super.init()
        addRenderableWidget(ThemedButton(
            leftPos + AutocrafterMenu.GRID_X, topPos + 74, 54, 14, Component.translatable("gui.femtocraft.autocrafter.set"),
            { send(AutocrafterMenu.ACTION_SET) }, Component.translatable("gui.femtocraft.autocrafter.set.tooltip"), accent = ButtonAccents.IO,
        ))
        addRenderableWidget(ThemedButton(
            leftPos + AutocrafterMenu.OUTPUT_X, topPos + 74, 54, 14, Component.translatable("gui.femtocraft.autocrafter.clear"),
            { send(AutocrafterMenu.ACTION_CLEAR) }, Component.translatable("gui.femtocraft.autocrafter.clear.tooltip"), accent = ButtonAccents.DANGER,
        ))
    }

    private fun send(action: Int) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, 0))

    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val x = AutocrafterMenu.RESULT_X
        val y = AutocrafterMenu.RESULT_Y
        inset(graphics, x - 1, y - 1, 18, 18)
        if (!menu.result.isEmpty) {
            graphics.item(menu.result, leftPos + x, topPos + y)
            if (menu.result.count > 1) {
                val count = menu.result.count.toString()
                graphics.text(font, count, leftPos + x + 17 - font.width(count), topPos + y + 9, 0xFFFFFFFF.toInt(), true)
            }
            if (mouseX in leftPos + x until leftPos + x + 16 && mouseY in topPos + y until topPos + y + 16) {
                val lines = net.minecraft.client.gui.screens.Screen.getTooltipFromItem(net.minecraft.client.Minecraft.getInstance(), menu.result)
                graphics.setTooltipForNextFrame(font, lines, menu.result.tooltipImage, menu.result, mouseX, mouseY)
            }
        }
        progress(graphics, x - 3, y + 21, 22, 4, menu.flops / Autocrafter.FLOPS_PER_CRAFT)
        ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + x - 3, topPos + y + 21, 22, 4, listOf(
            Component.translatable("gui.femtocraft.autocrafter.flops", fmt(menu.flops), fmt(Autocrafter.FLOPS_PER_CRAFT)),
        ))
    }
}
