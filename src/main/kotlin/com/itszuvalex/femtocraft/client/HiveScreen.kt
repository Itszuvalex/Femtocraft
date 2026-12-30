package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.hive.HiveCoreShellItem
import com.itszuvalex.femtocraft.hive.HiveMenu
import com.itszuvalex.femtocraft.hive.HiveStatus
import com.itszuvalex.femtocraft.hive.HiveSubjects
import com.itszuvalex.femtocraft.host.HostStrains
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.TalentStat
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.Column
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.NodeLook
import com.itszuvalex.itszulib.client.screen.NodeRequirement
import com.itszuvalex.itszulib.client.screen.NodeState
import com.itszuvalex.itszulib.client.screen.NodeTreeModel
import com.itszuvalex.itszulib.client.screen.NodeTreeView
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.SidePanel
import com.itszuvalex.itszulib.client.screen.StatRow
import com.itszuvalex.itszulib.client.screen.TitledPanel
import com.itszuvalex.itszulib.menu.MenuActionPayload
import com.itszuvalex.itszulib.research.TechTree
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/** How talents look and read in the trees of the host screen and the hive screen. */
object TalentTrees {
    /** A talent's description, effects and the talents it excludes, for its tooltip. */
    fun details(talents: Talents, id: Identifier, talent: Talent): List<Component> {
        val lines = ArrayList<Component>()
        lines += talent.displayDescription(id).copy().withStyle(ChatFormatting.GRAY)
        for ((statId, amount) in talent.effects) {
            val stat = TalentStats[statId] ?: continue
            lines += Component.translatable("gui.femtocraft.host.effect", stat.displayName, stat.formatEffect(amount))
                .withStyle(if (stat.scope == TalentStat.Scope.HOST) ChatFormatting.BLUE else ChatFormatting.AQUA)
        }
        val excludes = talent.exclusiveGroup.map { g -> talents.all.filter { (other, t) -> other != id && t.exclusiveGroup.orElse(null) == g } }.orElse(emptyMap())
        if (excludes.isNotEmpty()) {
            lines += Component.translatable("gui.femtocraft.host.excludes").withStyle(ChatFormatting.GOLD)
            for ((other, t) in excludes) lines += Component.literal("  ").append(t.displayName(other)).withStyle(ChatFormatting.GOLD)
        }
        return lines
    }

    /**
     * A hive core's talent with the aspects it needs under it, each lit once there is that much [free]. Never framed as
     * something to click.
     */
    fun hiveLook(talent: Talent, held: Boolean, free: Map<Identifier, Int>, aspects: Aspects): NodeLook = NodeLook(
        talent.iconStack(), if (held) NodeState.DONE else NodeState.LOCKED,
        requirements = talent.aspects.toSortedMap().map { (aspect, n) ->
            NodeRequirement(aspects[aspect]?.iconStack() ?: ItemStack.EMPTY, n.toString(), (free[aspect] ?: 0) >= n, aspects.displayName(aspect))
        },
        badge = if (talent.taught) TAUGHT else null,
        exclusiveGroup = talent.exclusiveGroup.orElse(null),
    )

    /** Marks a talent that a hive learns from a rare subject. */
    const val TAUGHT = "\u2605"

    /**
     * One line under a tree saying what its frames mean. Yellow is always for what a click would choose, so only the host's
     * own tree has it: a hive gains its talents by itself.
     */
    fun key(graphics: GuiGraphicsExtractor, font: Font, x: Int, y: Int, hostTree: Boolean) {
        var at = x
        fun entry(color: Int, name: String) {
            graphics.fill(at, y, at + 7, y + 7, color)
            graphics.fill(at + 1, y + 1, at + 6, y + 6, NodeTreeView.NODE_FILL)
            at += 10
            val text = Component.translatable("gui.femtocraft.talents.key.$name")
            graphics.text(font, text, at, y, ScreenStyle.TEXT, false)
            at += font.width(text) + 8
        }
        entry(NodeTreeView.DONE, "have")
        if (hostTree) {
            entry(NodeTreeView.AVAILABLE, "choose")
            entry(NodeTreeView.LOCKED, "locked")
        } else {
            entry(NodeTreeView.LOCKED, "grows")
            graphics.text(font, Component.literal("$TAUGHT ").append(Component.translatable("gui.femtocraft.talents.key.taught")), at, y, ScreenStyle.TEXT, false)
        }
    }
}

/**
 * A hive's screen: its core and what it is studying, the core's talent tree with what each talent still needs of the
 * team's aspects, and its nanites. An Archive core has no tree of its own; in its place are the archetypes it can become
 * and what they still need. Side panels show the aspects its talents use of the team's, and the hive's stats.
 */
class HiveScreen(menu: HiveMenu, inventory: Inventory, title: Component) : FemtoScreen<HiveMenu>(menu, inventory, title, WIDTH, HEIGHT) {
    private fun talents(): Talents = minecraft.level?.registryAccess()?.let(Talents::of) ?: Talents.EMPTY

    private fun aspects(): Aspects = minecraft.level?.registryAccess()?.let(Aspects.REGISTRY::of) ?: Aspects.REGISTRY.empty

    private fun teamAspects(): Map<Identifier, Int> = minecraft.player?.let(Discoveries::aspects).orEmpty()

    /** The core, once it has an archetype. */
    private fun founded(): HiveCore? = menu.core()?.takeIf { !it.isUnfounded }

    override fun addComponents() {
        addComponent(object : NodeTreeView(WIDTH - 16, TREE_H, ::model) {
            override val visible: Boolean get() = founded() != null
        }, 8, TREE_Y)
        addComponent(button("take", HiveMenu.ACTION_TAKE) { menu.bred.isNotEmpty() }, WIDTH - 8 - BUTTON_W, NANITES_Y)
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.aspects.tab"), Component.translatable("gui.femtocraft.hive.aspects.title"),
            TitledPanel(Component.translatable("gui.femtocraft.hive.aspects.title"), AspectsPanel(::teamAspects, { founded()?.let { talents().aspectsUsed(it.talents) }.orEmpty() }, ::aspects)),
            icon = ItemStack(Items.AMETHYST_SHARD), accent = ButtonAccents.INFO))
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.stats.tab"), Component.translatable("gui.femtocraft.hive.stats.title"),
            TitledPanel(Component.translatable("gui.femtocraft.hive.stats.title"), Column(
                TalentStats.all.filter { it.scope == TalentStat.Scope.HIVE }.map { stat ->
                    StatRow(stat.displayName, { Component.literal(stat.format(talents().stat(stat, menu.core()?.talents.orEmpty()))) }, PANEL_W)
                }, gap = 3)),
            icon = ItemStack(Items.SPYGLASS), accent = ButtonAccents.INFO))
    }

    private fun button(name: String, action: Int, active: () -> Boolean) = ButtonComponent(
        BUTTON_W, 13, { Component.translatable("gui.femtocraft.hive.$name") },
        { ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, 0)) },
        Component.translatable("gui.femtocraft.hive.$name.tip"), ButtonAccents.IO, active,
    )

    private fun model(): NodeTreeModel {
        val core = founded() ?: return NodeTreeModel.EMPTY
        val talents = talents()
        val aspects = aspects()
        val team = teamAspects()
        val used = talents.aspectsUsed(core.talents)
        val free = team.mapValues { (aspect, n) -> n - (used[aspect] ?: 0) }
        val affordable = talents.affordable(core.archetype, core.talents, team).toSet()
        return object : NodeTreeModel {
            override val layout = talents.layout(core.archetype)

            override fun look(id: Identifier): NodeLook? {
                val talent = talents[id] ?: return null
                // What it has needs nothing more.
                if (id in core.talents) return NodeLook(talent.iconStack(), NodeState.DONE, exclusiveGroup = talent.exclusiveGroup.orElse(null))
                return TalentTrees.hiveLook(talent, false, free, aspects)
            }

            override fun tooltip(id: Identifier): List<Component> {
                val talent = talents[id] ?: return emptyList()
                val held = id in core.talents
                val name = talent.displayName(id).copy().withStyle(if (held) ChatFormatting.GREEN else if (id in affordable) ChatFormatting.YELLOW else ChatFormatting.GRAY)
                val state = when {
                    held -> Component.translatable("gui.femtocraft.hive.talent.held").withStyle(ChatFormatting.GREEN)
                    talent.taught -> Component.translatable("gui.femtocraft.host.taught").withStyle(ChatFormatting.LIGHT_PURPLE)
                    id in affordable -> Component.translatable("gui.femtocraft.hive.talent.within_reach").withStyle(ChatFormatting.YELLOW)
                    else -> null
                }
                return listOf(name) + TalentTrees.details(talents, id, talent) + listOfNotNull(state)
            }
        }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val core = menu.core()
        val shell = menu.shell()
        val heading = if (!shell.isEmpty) Component.translatable("gui.femtocraft.hive.shell", HiveCoreShellItem.fill(shell), HiveCoreShellItem.COST)
        else if (core == null) Component.translatable("gui.femtocraft.hive.no_core")
        else Component.translatable("gui.femtocraft.hive.core", core.archetypeName.copy().withColor(core.kind?.color ?: TEXT), core.version)
        line(graphics, heading, 32, 18)
        line(graphics, statusLine(), 32, 28)
        progress(graphics, 8, 40, WIDTH - 16, 3, menu.progress, (core?.kind ?: NaniteArchetypes.ARCHIVE).color or (0xFF shl 24))
        if (core?.isUnfounded == true || !shell.isEmpty) founding(graphics)
        if (founded() != null) {
            TalentTrees.key(graphics, font, leftPos + 8, topPos + TREE_Y + TREE_H + 3, hostTree = false)
            eats(graphics, core!!, mouseX, mouseY)
        } else if (core != null || !menu.shell().isEmpty) feeder(graphics)
        if (founded() != null || menu.bred.isNotEmpty()) bred(graphics, core, mouseX, mouseY)
    }

    /** Whose Archive nanites the core is using, in their colour. */
    private fun feeder(graphics: GuiGraphicsExtractor) {
        val feeder = menu.feeder
        val line = if (feeder.string.isEmpty()) Component.translatable("gui.femtocraft.hive.fed.none").withStyle(ChatFormatting.GRAY)
        else Component.translatable("gui.femtocraft.hive.fed", feeder).withColor(NaniteArchetypes.ARCHIVE.color)
        if (menu.bred.isEmpty()) line(graphics, line, 8, NANITES_Y + 3)
    }

    /** What the hive breeds its nanites from, red while it has none. */
    private fun eats(graphics: GuiGraphicsExtractor, core: HiveCore, mouseX: Int, mouseY: Int) {
        val kind = core.archetype.lowercase()
        val text = if (HiveBlockEntity.drinksPower(core.archetype))
            Component.translatable("gui.femtocraft.hive.power", menu.battery.stored.toInt(), menu.battery.capacity.toInt())
        else Component.translatable(if (menu.hungry) "gui.femtocraft.hive.needs" else "gui.femtocraft.hive.eats", Component.translatable("gui.femtocraft.hive.food.$kind"))
        if (menu.hungry) text.withStyle(ChatFormatting.RED)
        text(graphics, text, EATS_X, NANITES_Y + 3)
        if (mouseX - leftPos !in EATS_X until EATS_X + font.width(text) || mouseY - topPos !in NANITES_Y until NANITES_Y + 13) return
        graphics.setTooltipForNextFrame(font, font.split(Component.translatable("gui.femtocraft.hive.food.$kind.tip"), 180), mouseX, mouseY)
    }

    private fun nanites(archetype: String, amount: Int, capacity: Int): Component = Component.translatable("gui.femtocraft.hive.nanites", kindName(archetype), amount, capacity)

    private fun kindName(archetype: String): Component = NaniteArchetypes.byId(archetype)?.let { it.displayName.copy().withColor(it.color) } ?: Component.literal(archetype)

    /**
     * The bred nanites by the name and in the colour of their kind: what Take moves next, or what the core will breed. Another
     * core's may be left in the hive; the tooltip lists every kind.
     */
    private fun bred(graphics: GuiGraphicsExtractor, core: HiveCore?, mouseX: Int, mouseY: Int) {
        val first = menu.bred.firstOrNull()
        val archetype = first?.archetype ?: core?.takeIf { !it.isUnfounded }?.archetype
        val capacity = HiveBlockEntity.BRED_CAPACITY
        val label = if (archetype == null) Component.translatable("gui.femtocraft.hive.bred", 0, capacity) else nanites(archetype, first?.amount ?: 0, capacity)
        text(graphics, label, BRED_X, NANITES_Y + 3)
        if (mouseX - leftPos !in BRED_X until EATS_X || mouseY - topPos !in NANITES_Y until NANITES_Y + 13) return
        val lines = menu.bred.map { Component.translatable("gui.femtocraft.hive.bred.kind", kindName(it.archetype), it.amount) } +
            Component.translatable("gui.femtocraft.hive.bred.tip").withStyle(ChatFormatting.GRAY)
        graphics.setTooltipForNextFrame(font, lines.map { it.visualOrderText }, mouseX, mouseY)
    }

    private fun statusLine(): Component = when (menu.status) {
        HiveStatus.EMPTY -> Component.translatable("gui.femtocraft.hive.status.empty")
        HiveStatus.UNCLAIMED -> Component.translatable("gui.femtocraft.hive.status.unclaimed")
        HiveStatus.SEARCHING -> Component.translatable("gui.femtocraft.hive.status.searching")
        HiveStatus.STUDYING -> Component.translatable("gui.femtocraft.hive.status.studying", menu.subjectName)
        HiveStatus.FILLING -> Component.translatable("gui.femtocraft.hive.status.filling")
        HiveStatus.NO_HOST -> Component.translatable("gui.femtocraft.hive.status.no_host")
        HiveStatus.NO_NANITES -> Component.translatable("gui.femtocraft.hive.status.no_nanites", menu.core()?.archetypeName ?: "", menu.subjectName)
        HiveStatus.NOTHING_NEW -> Component.translatable("gui.femtocraft.hive.status.nothing")
        HiveStatus.LOCKED -> Component.translatable("gui.femtocraft.hive.status.locked")
    }

    /** What an Archive core can become: the archetypes that some subject founds, and the research a locked one needs. */
    private fun founding(graphics: GuiGraphicsExtractor) {
        val access = minecraft.level?.registryAccess() ?: return
        val player = minecraft.player ?: return
        val technologies = TechTree.of(access)
        val research = TechTree.research(player)
        val founded = HiveSubjects.REGISTRY.of(access).all.values.mapNotNullTo(HashSet()) { it.founds.orElse(null)?.lowercase() }
        var y = TREE_Y + 2
        for (part in font.split(Component.translatable("gui.femtocraft.hive.founding"), WIDTH - 16)) {
            graphics.text(font, part, leftPos + 8, topPos + y, TEXT, false)
            y += 10
        }
        y += 3
        for (kind in NaniteArchetypes.ALL) {
            if (kind.id.lowercase() !in founded || HostStrains.isHostTree(kind.id)) continue
            val open = kind.isUnlocked(technologies, research)
            val needs = kind.unlockedBy
            graphics.fill(leftPos + 12, topPos + y + 1, leftPos + 18, topPos + y + 7, kind.color or (0xFF shl 24))
            val label = if (open || needs == null) Component.translatable("gui.femtocraft.hive.founding.open", kind.displayName)
            else Component.translatable("gui.femtocraft.hive.founding.locked", kind.displayName, technologies[needs]?.displayName(needs) ?: needs.toString())
            graphics.text(font, label, leftPos + 22, topPos + y, if (open) TEXT else ScreenStyle.TEXT_MUTED, false)
            y += 10
        }
    }

    /** [line] cut to the screen's inner width. */
    private fun line(graphics: GuiGraphicsExtractor, line: Component, x: Int, y: Int) {
        val cut = font.split(line, WIDTH - 8 - x).firstOrNull() ?: return
        graphics.text(font, cut, leftPos + x, topPos + y, TEXT, false)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false)
    }

    companion object {
        const val WIDTH = 256
        const val TREE_Y = 47
        const val TREE_H = 74
        const val NANITES_Y = 135
        const val EATS_X = 120
        const val BUTTON_W = 30
        const val BRED_X = 30
        const val HEIGHT = HiveMenu.INVENTORY_Y + 76 + 7
        const val PANEL_W = 130
    }
}

/** The team's aspects, one line each: icon, name, and how much of it the core's talents use. */
class AspectsPanel(private val team: () -> Map<Identifier, Int>, private val used: () -> Map<Identifier, Int>, private val aspects: () -> Aspects) :
    ScreenComponent(HiveScreen.PANEL_W, ROWS * LINE) {
    private var first = 0

    override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
        val font = host.hostFont
        val aspects = aspects()
        val used = used()
        // A core from another team may use aspects this one has none of.
        val total = team().let { t -> (t.keys + used.keys).associateWith { t[it] ?: 0 } }.toSortedMap()
        if (total.isEmpty()) {
            graphics.text(font, Component.translatable("gui.femtocraft.hive.aspects.none"), x, y, ScreenStyle.TEXT_MUTED, false)
            return
        }
        first = first.coerceIn(0, maxOf(0, total.size - ROWS))
        total.entries.drop(first).take(ROWS).forEachIndexed { i, (id, n) ->
            val ly = y + i * LINE
            graphics.fill(x, ly + 1, x + 6, ly + 7, (aspects[id]?.color ?: 0x808080) or (0xFF shl 24))
            graphics.text(font, aspects.displayName(id), x + 9, ly, ScreenStyle.TEXT, false)
            val amount = "${used[id] ?: 0} / $n"
            graphics.text(font, amount, x + width - font.width(amount), ly, if ((used[id] ?: 0) > n) ScreenStyle.TEXT_MUTED else ScreenStyle.TEXT, false)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (!contains(mouseX, mouseY)) return false
        first -= Math.signum(scrollY).toInt()
        return true
    }

    companion object {
        const val ROWS = 12
        const val LINE = 10
    }
}
