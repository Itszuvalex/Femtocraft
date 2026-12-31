package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.archive.ArchiveContent
import com.itszuvalex.femtocraft.archive.ArchiveMenu
import com.itszuvalex.femtocraft.archive.ArchiveRecord
import com.itszuvalex.femtocraft.archive.ArchiveResearch
import com.itszuvalex.femtocraft.archive.CodexMenu
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.ListScroll
import com.itszuvalex.itszulib.client.screen.NodeTreeView
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.TechTreeView
import com.itszuvalex.itszulib.client.screen.ThemedButton
import com.itszuvalex.itszulib.menu.MenuActionPayload
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.research.Technologies
import com.itszuvalex.itszulib.team.Research
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.ComponentRenderUtils
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.client.network.ClientPacketDistributor
import java.util.Optional

/**
 * A screen with Femtocraft's tech tree that edits the team's research queue (click a technology to queue it after its
 * missing prerequisites, right-click to take it off) and shows the team's focus and queue below the tree, where a click
 * on a queued technology drops it and "Clear" drops them all.
 */
abstract class ResearchScreen<M : AbstractContainerMenu>(menu: M, inventory: Inventory, title: Component, height: Int) :
    FemtoScreen<M>(menu, inventory, title, WIDTH, height) {
    override fun addComponents() {
        addComponent(TechTreeView(WIDTH - 16, TREE_HEIGHT, ArchiveContent.TREE, selected = ::focus, onSelect = { send(ArchiveResearch.ACTION_QUEUE, it) }, onAlternate = { send(ArchiveResearch.ACTION_UNQUEUE, it) }), 8, 18)
        addComponent(QueueRow(WIDTH - 16 - CLEAR_W - 4, { ArchiveResearch.queued(technologies(), research()) }, ::focus, { id -> technologies()[id]?.iconStack() ?: ItemStack.EMPTY }, ::queueTooltip) {
            send(ArchiveResearch.ACTION_UNQUEUE, it)
        }, 8, QUEUE_Y)
        addComponent(ButtonComponent(CLEAR_W, 14, { Component.translatable("gui.femtocraft.research.clear") }, { ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, ArchiveResearch.ACTION_CLEAR, 0)) },
            Component.translatable("gui.femtocraft.research.clear.tooltip"), ButtonAccents.DANGER) { ArchiveResearch.queued(technologies(), research()).isNotEmpty() }, WIDTH - 8 - CLEAR_W, QUEUE_Y + 2)
    }

    /** A queued technology's name, that a click drops it, and what goes with it because it needs it. */
    private fun queueTooltip(id: Identifier): List<Component> {
        val research = research()
        val dropped = research.queue - technologies().unqueue(id, research).queue.toSet() - id
        val lines = arrayListOf(name(id), Component.translatable("gui.femtocraft.research.drop").withStyle(ChatFormatting.RED))
        if (dropped.isNotEmpty()) {
            lines += Component.translatable("gui.femtocraft.research.drop.also").withStyle(ChatFormatting.GRAY)
            for (other in dropped) lines += Component.literal("  ").append(name(other)).withStyle(ChatFormatting.GRAY)
        }
        return lines
    }

    private var offer: ThemedButton? = null

    override fun init() {
        super.init()
        offer = addRenderableWidget(ThemedButton(
            leftPos + WIDTH - 8 - OFFER_W, topPos + 4, OFFER_W, 12, Component.translatable("gui.femtocraft.research.offer"),
            { ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, ArchiveResearch.ACTION_DELIVER, 0)) },
            Component.translatable("gui.femtocraft.research.offer.tooltip"), accent = ButtonAccents.UPGRADE,
        ))
    }

    /** The offer button is live while the focus still needs items. */
    override fun containerTick() {
        super.containerTick()
        offer?.active = focus()?.let { f -> technologies().remaining(f, research())?.items?.any { it.second > 0 } } == true
    }

    private fun send(action: Int, technology: Identifier) {
        val access = minecraft.level?.registryAccess() ?: return
        val id = ArchiveResearch.networkId(access, technology)
        if (id < 0) return
        if (ArchiveResearch.changesQueue(technologies(), research(), action, technology)) click()
        ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, id))
    }

    protected fun technologies(): Technologies = minecraft.level?.registryAccess()?.let(TechTree::of) ?: Technologies.EMPTY

    protected fun research(): Research = minecraft.player?.let(TechTree::research) ?: Research.EMPTY

    protected fun focus(): Identifier? = technologies().focus(ArchiveContent.TREE, research())

    protected fun name(id: Identifier): Component = technologies()[id]?.displayName(id) ?: Component.literal(id.toString())

    /** [line] in one row; one too long for the screen ends in "..." and shows whole while the mouse is over it. */
    protected fun line(graphics: GuiGraphicsExtractor, line: Component, x: Int, y: Int, mouseX: Int, mouseY: Int) {
        val width = WIDTH - 8 - x
        if (font.width(line) <= width) {
            graphics.text(font, line, leftPos + x, topPos + y, TEXT, false)
            return
        }
        graphics.text(font, ComponentRenderUtils.clipText(line, font, width), leftPos + x, topPos + y, TEXT, false)
        if (mouseX in leftPos + x until leftPos + x + width && mouseY in topPos + y until topPos + y + font.lineHeight) {
            graphics.setTooltipForNextFrame(font, font.split(line, width), mouseX, mouseY)
        }
    }

    /** [line] in as many rows as it needs. @return The y below. */
    protected fun wrapped(graphics: GuiGraphicsExtractor, line: Component, x: Int, y: Int): Int {
        val rows = font.split(line, WIDTH - 8 - x)
        rows.forEachIndexed { i, row -> graphics.text(font, row, leftPos + x, topPos + y + i * ROW, TEXT, false) }
        return y + rows.size * ROW
    }

    /**
     * The focus with its progress, above the row of what is queued ([QueueRow]). @return The y below the row.
     */
    protected fun focusLine(graphics: GuiGraphicsExtractor, y: Int, mouseX: Int, mouseY: Int): Int {
        val focus = focus()
        val research = research()
        if (focus == null) {
            line(graphics, Component.translatable(if (research.queue.isEmpty()) "gui.femtocraft.research.nothing_queued" else "gui.femtocraft.research.blocked"), 8, y, mouseX, mouseY)
        } else {
            line(graphics, Component.translatable("gui.femtocraft.research.focus", name(focus)), 8, y, mouseX, mouseY)
            val cost = technologies()[focus]?.cost ?: 0L
            if (cost > 0) progress(graphics, 8, y + 12, WIDTH - 16, 3, research.progressOf(focus).toDouble() / cost)
        }
        return y + FOCUS_AND_QUEUE
    }

    /**
     * Up to [rows] of the team's Archives, each with where it is and what it is doing. @return The y below.
     */
    protected fun archives(graphics: GuiGraphicsExtractor, archives: List<ArchiveRecord>, y: Int, rows: Int, mouseX: Int, mouseY: Int): Int {
        line(graphics, Component.translatable("gui.femtocraft.research.archives", archives.size), 8, y, mouseX, mouseY)
        var at = y + 12
        for (record in archives.take(rows)) {
            val pos = record.pos.pos()
            val where = "${record.pos.dimension().identifier().path} ${pos.x}, ${pos.y}, ${pos.z}"
            line(graphics, Component.literal("  $where: ").append(Component.translatable("gui.femtocraft.archive.status.${record.status.name.lowercase()}")), 8, at, mouseX, mouseY)
            at += 11
        }
        if (archives.size > rows) {
            line(graphics, Component.translatable("gui.femtocraft.research.more", archives.size - rows), 8, at, mouseX, mouseY)
            at += 11
        }
        return at
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false)
    }

    companion object {
        const val OFFER_W = 64
        const val WIDTH = 256
        const val TREE_HEIGHT = 128
        const val ROW = 10
        const val BELOW_TREE = 18 + TREE_HEIGHT + 6
        const val CLEAR_W = 40
        const val QUEUE_Y = BELOW_TREE + 18

        /** The focus, its progress and the queue's row. */
        const val FOCUS_AND_QUEUE = 18 + QueueRow.SLOT + 2
    }
}

/**
 * The research queue as a row of icons in order, the [focus] framed in white. A click on one drops it ([drop]); a queue
 * too long for the row scrolls, with how many more follow at its end.
 */
class QueueRow(
    width: Int,
    private val queue: () -> List<Identifier>,
    private val focus: () -> Identifier?,
    private val icon: (Identifier) -> ItemStack,
    private val tooltip: (Identifier) -> List<Component>,
    private val drop: (Identifier) -> Unit,
) : ScreenComponent(width, SLOT) {
    private val slots = (width - MORE_W) / SLOT
    private var first = 0

    private fun shown(): List<Identifier> {
        val all = queue()
        first = ListScroll.clamp(first, all.size, slots)
        return all.drop(first).take(slots)
    }

    private fun at(mouseX: Double, mouseY: Double): Identifier? =
        if (contains(mouseX, mouseY)) shown().getOrNull(((mouseX - x) / SLOT).toInt()) else null

    override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
        val focus = focus()
        val shown = shown()
        val over = at(mouseX.toDouble(), mouseY.toDouble())
        shown.forEachIndexed { i, id ->
            val sx = x + i * SLOT
            graphics.fill(sx, y, sx + SLOT - 1, y + SLOT - 1, if (id == focus) NodeTreeView.SELECTED else NodeTreeView.EDGE)
            graphics.fill(sx + 1, y + 1, sx + SLOT - 2, y + SLOT - 2, NodeTreeView.NODE_FILL)
            graphics.fakeItem(icon(id), sx + 1, y + 1)
            if (id == over) graphics.fill(sx + 1, y + 1, sx + SLOT - 2, y + SLOT - 2, DROPPING)
        }
        val more = queue().size - first - shown.size
        if (more > 0) graphics.text(host.hostFont, "+$more", x + slots * SLOT + 1, y + 5, ScreenStyle.TEXT, false)
        if (over != null) graphics.setTooltipForNextFrame(host.hostFont, tooltip(over), Optional.empty(), mouseX, mouseY)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        if (event.button() != 0) return false
        drop(at(event.x(), event.y()) ?: return false)
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (!contains(mouseX, mouseY)) return false
        first -= Math.signum(scrollY).toInt()
        return true
    }

    companion object {
        /** An icon with its frame, and the gap after it. */
        const val SLOT = 19
        private const val MORE_W = 18
        private const val DROPPING = 0x90CC3333.toInt()
    }
}

/**
 * The Archive: the tech tree and the team's queue, what this Archive is doing, the player's own Archive nanites and the
 * computed points waiting (from Archive Interfaces).
 */
class ArchiveScreen(menu: ArchiveMenu, inventory: Inventory, title: Component) : ResearchScreen<ArchiveMenu>(menu, inventory, title, HEIGHT) {
    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val player = minecraft.player ?: return
        var y = focusLine(graphics, BELOW_TREE, mouseX, mouseY)
        // gui.femtocraft.archive.status.<ArchiveStatus, lower case>
        y = wrapped(graphics, Component.translatable("gui.femtocraft.archive.this", Component.translatable("gui.femtocraft.archive.status.${menu.status.name.lowercase()}")), 8, y)
        val own = if (NaniteHost.isHost(player)) Component.translatable("gui.femtocraft.archive.host", NaniteHost.archiveNanites(player), com.itszuvalex.femtocraft.host.HostStats.of(player).regenCap)
        else Component.translatable("gui.femtocraft.archive.not_host")
        y = wrapped(graphics, own, 8, y)
        wrapped(graphics, Component.translatable("gui.femtocraft.archive.computed", menu.computedPoints), 8, y)
    }

    companion object {
        /** Rows below the queue: this Archive's status and the player's nanites may wrap to two each, then the points. */
        private const val ROWS = 5
        const val HEIGHT = BELOW_TREE + FOCUS_AND_QUEUE + ROWS * ROW + 4
    }
}

/**
 * The Archive Codex: the tech tree and the team's queue, and every Archive of the team.
 */
class CodexScreen(menu: CodexMenu, inventory: Inventory, title: Component) : ResearchScreen<CodexMenu>(menu, inventory, title, HEIGHT) {
    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        archives(graphics, menu.archives, focusLine(graphics, BELOW_TREE, mouseX, mouseY), ROWS, mouseX, mouseY)
    }

    companion object {
        const val ROWS = 3
        const val HEIGHT = BELOW_TREE + FOCUS_AND_QUEUE + 12 + (ROWS + 1) * 11 + 2
    }
}
