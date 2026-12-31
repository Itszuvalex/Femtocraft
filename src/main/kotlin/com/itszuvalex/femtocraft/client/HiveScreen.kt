package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.hive.Aspects
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.hive.HiveCoreItem
import com.itszuvalex.femtocraft.hive.HiveCoreShellItem
import com.itszuvalex.femtocraft.hive.HiveLinks
import com.itszuvalex.femtocraft.hive.HiveMenu
import com.itszuvalex.femtocraft.hive.HiveStatus
import com.itszuvalex.femtocraft.hive.HiveSubjects
import com.itszuvalex.femtocraft.hive.Swarms
import com.itszuvalex.femtocraft.host.HostStrains
import com.itszuvalex.femtocraft.host.NaniteArchetype
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.Talent
import com.itszuvalex.femtocraft.host.TalentStat
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.itszulib.client.screen.ButtonAccents
import com.itszuvalex.itszulib.client.screen.ButtonComponent
import com.itszuvalex.itszulib.client.screen.Column
import com.itszuvalex.itszulib.client.screen.ComponentHost
import com.itszuvalex.itszulib.client.screen.NodeLook
import com.itszuvalex.itszulib.client.screen.NodeRequirement
import com.itszuvalex.itszulib.client.screen.NodeState
import com.itszuvalex.itszulib.client.screen.NodeTreeModel
import com.itszuvalex.itszulib.client.screen.NodeTreeView
import com.itszuvalex.itszulib.client.screen.Pulse
import com.itszuvalex.itszulib.client.screen.ScreenComponent
import com.itszuvalex.itszulib.client.screen.ScreenStyle
import com.itszuvalex.itszulib.client.screen.SidePanel
import com.itszuvalex.itszulib.client.screen.StatRow
import com.itszuvalex.itszulib.client.screen.TitledPanel
import com.itszuvalex.itszulib.menu.MenuActionPayload
import com.itszuvalex.itszulib.research.TechTree
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.client.renderer.Rect2i
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents
import net.minecraft.util.Util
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
     * something to click, unless it is [choosable] for the coming swarm.
     */
    fun hiveLook(talent: Talent, held: Boolean, free: Map<Identifier, Int>, aspects: Aspects, choosable: Boolean = false, glow: Int? = null): NodeLook = NodeLook(
        talent.iconStack(), if (held) NodeState.DONE else if (choosable) NodeState.AVAILABLE else NodeState.LOCKED,
        requirements = talent.aspects.toSortedMap().map { (aspect, n) ->
            NodeRequirement(aspects[aspect]?.iconStack() ?: ItemStack.EMPTY, n.toString(), (free[aspect] ?: 0) >= n, aspects.displayName(aspect))
        },
        badge = if (talent.taught) TAUGHT else null,
        exclusiveGroup = talent.exclusiveGroup.orElse(null),
        glow = glow,
    )

    /** What pulses around a restless hive's tree and what its swarm could bring: the colour of the word "restless". */
    const val SWARM = 0xFF55FF

    /** Marks a talent that a hive learns from a rare subject. */
    const val TAUGHT = "\u2605"

    /**
     * One line under a tree saying what its frames mean. Yellow is always for what a click would choose: in the host's own
     * tree, and in a hive's while a swarm's talent can be chosen ([choosable]). Otherwise a hive gains its talents by itself.
     *
     * @param restless Whether the hive will swarm soon: what it could gain then pulses.
     */
    fun key(graphics: GuiGraphicsExtractor, font: Font, x: Int, y: Int, hostTree: Boolean, restless: Boolean = false, choosable: Boolean = false) {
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
            if (restless) entry(Pulse.color(SWARM, Pulse.at(Util.getMillis())), "swarm") else entry(NodeTreeView.LOCKED, "grows")
            if (choosable) entry(NodeTreeView.AVAILABLE, "choose")
            // No room for both.
            else graphics.text(font, Component.literal("$TAUGHT ").append(Component.translatable("gui.femtocraft.talents.key.taught")), at, y, ScreenStyle.TEXT, false)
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
        addComponent(object : NodeTreeView(WIDTH - 16, TREE_H, ::model, { menu.chosen }, ::choose, expandable = true) {
            override val visible: Boolean get() = founded() != null
        }, 8, TREE_Y)
        addComponent(button("take", HiveMenu.ACTION_TAKE) { menu.bred.isNotEmpty() }, WIDTH - 8 - BUTTON_W, NANITES_Y)
        addComponent(button("skip", HiveMenu.ACTION_SKIP, data = { menu.subject?.let(HiveMenu::key) ?: 0 }) { menu.subject != null }, WIDTH - 8 - BUTTON_W, 22)
        addComponent(toggle("studies", HiveMenu.ACTION_STUDIES) { menu.studies }, WIDTH - 8 - 2 * TOGGLE_W - 3, 5)
        addComponent(toggle("feeds", HiveMenu.ACTION_FEEDS) { menu.feeds }, WIDTH - 8 - TOGGLE_W, 5)
        addComponent(FoundingList(), 8, TREE_Y + 1)
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.aspects.tab"), Component.translatable("gui.femtocraft.hive.aspects.title"),
            TitledPanel(Component.translatable("gui.femtocraft.hive.aspects.title"), AspectsPanel(::teamAspects, { founded()?.let { talents().aspectsUsed(it.talents) }.orEmpty() }, ::aspects)),
            icon = ItemStack(Items.AMETHYST_SHARD), accent = ButtonAccents.INFO))
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.skipped.tab"), Component.translatable("gui.femtocraft.hive.skipped.title"),
            TitledPanel(Component.translatable("gui.femtocraft.hive.skipped.title"), SkippedPanel({ menu.skipped }) { send(HiveMenu.ACTION_UNSKIP, HiveMenu.key(it)) }),
            icon = ItemStack(Items.BARRIER), accent = ButtonAccents.INFO))
        val machines = Component.translatable("gui.femtocraft.hive.machines.title")
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.machines.tab"), machines, TitledPanel(machines, Column(listOf(
            StatRow(Component.translatable("gui.femtocraft.hive.machines.supported"), {
                val capacity = founded()?.let { HiveLinks.capacity(it, talents()) } ?: 0
                Component.literal("${menu.machines.count { it.supported }} / $capacity")
            }, PANEL_W),
            MachinesPanel { menu.machines },
        ), gap = 4)), icon = ItemStack(IndustryContent.NANO_FURNACE.get()), accent = ButtonAccents.INFO))
        addPanel(SidePanel(Component.translatable("gui.femtocraft.hive.stats.tab"), Component.translatable("gui.femtocraft.hive.stats.title"),
            TitledPanel(Component.translatable("gui.femtocraft.hive.stats.title"), Column(
                (listOf(TalentStats.WORK_SPEED, TalentStats.NANITE_COST) + TalentStats.all.filter { it.scope == TalentStat.Scope.HIVE }).map { stat ->
                    StatRow(stat.displayName, { Component.literal(stat.format(talents().stat(stat, menu.core()?.talents.orEmpty()))) }, PANEL_W)
                }, gap = 3)),
            icon = ItemStack(Items.SPYGLASS), accent = ButtonAccents.INFO))
    }

    /** The tree expands down to the line that explains its frames. */
    override fun expandedArea(): Rect2i = super.expandedArea().let { Rect2i(it.x, it.y, it.width, KEY_Y - 4 - it.y) }

    /** Whether a click chooses what the coming swarm brings. */
    private fun choosable(): Boolean = menu.restless && minecraft.player?.let { TechTree.isResearched(it, Swarms.GUIDED) } == true

    private fun choose(talent: Identifier) {
        val core = founded()?.takeIf { choosable() } ?: return
        if (talent !in Swarms.choices(core, teamAspects(), talents())) return
        click()
        send(HiveMenu.ACTION_CHOOSE, HiveMenu.key(talent))
    }

    private fun send(action: Int, data: Int) = ClientPacketDistributor.sendToServer(MenuActionPayload(menu.containerId, action, data))

    private fun toggle(name: String, action: Int, on: () -> Boolean) = ButtonComponent(
        TOGGLE_W, 13, { Component.translatable("gui.femtocraft.hive.$name.${if (on()) "on" else "off"}").withStyle(if (on()) ChatFormatting.WHITE else ChatFormatting.GOLD) },
        { send(action, 0) }, Component.translatable("gui.femtocraft.hive.$name.tip"), ButtonAccents.IO,
    )

    private fun button(name: String, action: Int, data: () -> Int = { 0 }, active: () -> Boolean) = ButtonComponent(
        BUTTON_W, 13, { Component.translatable("gui.femtocraft.hive.$name") },
        { send(action, data()) },
        Component.translatable("gui.femtocraft.hive.$name.tip"), ButtonAccents.IO, active,
    )

    private fun model(): NodeTreeModel {
        val core = founded() ?: return NodeTreeModel.EMPTY
        val talents = talents()
        val aspects = aspects()
        val team = teamAspects()
        val used = talents.aspectsUsed(core.talents)
        val free = team.mapValues { (aspect, n) -> n - (used[aspect] ?: 0) }
        val affordable = Swarms.choices(core, team, talents).toSet()
        val restless = menu.restless
        val choosable = choosable()
        val chosen = menu.chosen
        return object : NodeTreeModel {
            override val layout = talents.layout(core.archetype)

            override val rimGlow: Int? = if (restless) TalentTrees.SWARM else null

            override fun look(id: Identifier): NodeLook? {
                val talent = talents[id] ?: return null
                // What it has needs nothing more.
                if (id in core.talents) return NodeLook(talent.iconStack(), NodeState.DONE, exclusiveGroup = talent.exclusiveGroup.orElse(null))
                val coming = restless && id in affordable
                // Once one is chosen, only that one is coming.
                return TalentTrees.hiveLook(talent, false, free, aspects, choosable && coming, if (coming && (chosen == null || chosen == id)) TalentTrees.SWARM else null)
            }

            override fun tooltip(id: Identifier): List<Component> {
                val talent = talents[id] ?: return emptyList()
                val held = id in core.talents
                val name = talent.displayName(id).copy().withStyle(if (held) ChatFormatting.GREEN else if (id in affordable) ChatFormatting.YELLOW else ChatFormatting.GRAY)
                val state = when {
                    held -> Component.translatable("gui.femtocraft.hive.talent.held").withStyle(ChatFormatting.GREEN)
                    talent.taught -> Component.translatable("gui.femtocraft.host.taught").withStyle(ChatFormatting.LIGHT_PURPLE)
                    restless && id in affordable -> Component.translatable("gui.femtocraft.hive.talent.${if (id == chosen) "chosen" else if (choosable) "choose" else "coming"}").withStyle(ChatFormatting.LIGHT_PURPLE)
                    id in affordable -> Component.translatable("gui.femtocraft.hive.talent.within_reach").withStyle(ChatFormatting.YELLOW)
                    else -> null
                }
                return listOf(name) + TalentTrees.details(talents, id, talent) + listOfNotNull(state)
            }
        }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (expanded != null) return treeKey(graphics, KEY_Y)
        val core = menu.core()
        val shell = menu.shell()
        val heading = if (!shell.isEmpty) Component.translatable("gui.femtocraft.hive.shell", HiveCoreShellItem.fill(shell), HiveCoreShellItem.COST)
        else if (core == null) Component.translatable("gui.femtocraft.hive.no_core")
        else Component.translatable("gui.femtocraft.hive.core", core.archetypeName.copy().withColor(core.kind?.color ?: TEXT), core.version)
        val swarm = when {
            menu.looseSeconds >= 0 -> Component.translatable("gui.femtocraft.hive.loose", HiveCoreItem.time(menu.looseSeconds)).withStyle(ChatFormatting.AQUA)
            menu.restless -> Component.translatable("gui.femtocraft.hive.restless").withStyle(ChatFormatting.LIGHT_PURPLE)
            else -> null
        }
        line(graphics, if (swarm == null) heading else heading.append(", ").append(swarm), 32, 18, BUTTON_W + 4)
        if (swarm != null) swarmTip(graphics, core, mouseX, mouseY)
        line(graphics, statusLine(), 32, 28, BUTTON_W + 4)
        progress(graphics, 8, 40, WIDTH - 16, 3, menu.progress, (core?.kind ?: NaniteArchetypes.ARCHIVE).color or (0xFF shl 24))
        if (founded() != null) {
            treeKey(graphics, TREE_Y + TREE_H + 3)
            eats(graphics, core!!, mouseX, mouseY)
        } else if (core != null || !menu.shell().isEmpty) feeder(graphics)
        if (founded() != null || menu.bred.isNotEmpty()) bred(graphics, core, mouseX, mouseY)
    }

    private fun treeKey(graphics: GuiGraphicsExtractor, y: Int) =
        TalentTrees.key(graphics, font, leftPos + 8, topPos + y, hostTree = false, restless = menu.restless, choosable = choosable())

    /** What the swarm in the heading means, and what the next one may bring. */
    private fun swarmTip(graphics: GuiGraphicsExtractor, core: HiveCore?, mouseX: Int, mouseY: Int) {
        if (mouseX - leftPos !in 32 until WIDTH - 8 - BUTTON_W || mouseY - topPos !in 18 until 27) return
        val loose = menu.looseSeconds >= 0
        val lines = font.split(Component.translatable(if (loose) "gui.femtocraft.hive.loose.tip" else "gui.femtocraft.hive.restless.tip"), 200).toMutableList()
        val talents = talents()
        if (!loose && core != null) for (id in Swarms.choices(core, teamAspects(), talents)) {
            lines += Component.literal("  ").append(talents[id]?.displayName(id) ?: Component.literal(id.toString())).withStyle(ChatFormatting.AQUA).visualOrderText
        }
        graphics.setTooltipForNextFrame(font, lines, mouseX, mouseY)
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
        else if (!menu.feeds) Component.translatable("gui.femtocraft.hive.not_feeding").withStyle(ChatFormatting.GOLD)
        else Component.translatable(if (menu.hungry) "gui.femtocraft.hive.needs" else "gui.femtocraft.hive.eats", Component.translatable("gui.femtocraft.hive.food.$kind"))
        if (menu.hungry) text.withStyle(ChatFormatting.RED)
        text(graphics, text, EATS_X, NANITES_Y + 1)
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
        text(graphics, label, BRED_X, NANITES_Y + 1)
        // The next nanite on its way, in its colour.
        val breeds = core?.kind?.takeIf { !core.isUnfounded }
        if (breeds != null) progress(graphics, BRED_X, NANITES_Y + 12, EATS_X - BRED_X - 6, 2, menu.breeding, breeds.color or (0xFF shl 24))
        if (mouseX - leftPos !in BRED_X until EATS_X || mouseY - topPos !in NANITES_Y until NANITES_Y + 15) return
        val lines = menu.bred.map { Component.translatable("gui.femtocraft.hive.bred.kind", kindName(it.archetype), it.amount) } +
            listOfNotNull(breeds?.let { Component.translatable("gui.femtocraft.hive.next_nanite", (menu.breeding * 100).toInt()) }) +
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
        HiveStatus.ALL_STUDIED -> Component.translatable("gui.femtocraft.hive.status.all_studied")
        HiveStatus.SAVING -> Component.translatable("gui.femtocraft.hive.status.saving",
            menu.bred.filter { it.archetype == menu.core()?.archetype }.sumOf { it.amount }, HiveBlockEntity.KNOWN_RESERVE)
        HiveStatus.LOCKED -> Component.translatable("gui.femtocraft.hive.status.locked")
        HiveStatus.BLOCKED -> Component.translatable("gui.femtocraft.hive.status.blocked")
        HiveStatus.STUDY_OFF -> Component.translatable("gui.femtocraft.hive.status.study_off")
        HiveStatus.FEED_OFF -> Component.translatable("gui.femtocraft.hive.status.feed_off")
    }

    /**
     * What an Archive core can become: the archetypes that some subject founds, and the research a locked one needs. A click
     * on one blocks it for this hive, or allows it again.
     */
    private inner class FoundingList : ScreenComponent(WIDTH - 16, NANITES_Y - TREE_Y - 3) {
        override val visible: Boolean get() = menu.core()?.isUnfounded == true || !menu.shell().isEmpty

        private var rows: List<NaniteArchetype> = emptyList()
        private var top = 0

        private fun rowAt(mx: Double, my: Double): NaniteArchetype? =
            if (contains(mx, my) && my >= top) rows.getOrNull(((my - top) / LINE).toInt()) else null

        override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
            val access = minecraft.level?.registryAccess() ?: return
            val player = minecraft.player ?: return
            val technologies = TechTree.of(access)
            val research = TechTree.research(player)
            val founded = HiveSubjects.REGISTRY.of(access).all.values.mapNotNullTo(HashSet()) { it.founds.orElse(null)?.lowercase() }
            rows = NaniteArchetypes.ALL.filter { it.id.lowercase() in founded && !HostStrains.isHostTree(it.id) }
            var ly = y
            for (part in font.split(Component.translatable("gui.femtocraft.hive.founding"), width)) {
                graphics.text(font, part, x, ly, TEXT, false)
                ly += 10
            }
            top = ly + 2
            val hovered = rowAt(mouseX.toDouble(), mouseY.toDouble())
            rows.forEachIndexed { i, kind ->
                val ry = top + i * LINE
                val open = kind.isUnlocked(technologies, research)
                val blocked = kind.id in menu.blockedKinds
                val needs = kind.unlockedBy
                if (kind == hovered) graphics.fill(x, ry, x + width, ry + LINE, HOVER)
                graphics.fill(x + 3, ry + 1, x + 11, ry + 9, kind.color or (0xFF shl 24))
                if (blocked) {
                    graphics.fill(x + 4, ry + 2, x + 10, ry + 8, NodeTreeView.NODE_FILL)
                    graphics.text(font, "x", x + 5, ry, BLOCKED, false)
                }
                val label = when {
                    blocked -> Component.translatable("gui.femtocraft.hive.founding.blocked", kind.displayName)
                    open || needs == null -> Component.translatable("gui.femtocraft.hive.founding.open", kind.displayName)
                    else -> Component.translatable("gui.femtocraft.hive.founding.locked", kind.displayName, technologies[needs]?.displayName(needs) ?: needs.toString())
                }
                graphics.text(font, label, x + 15, ry + 1, if (blocked) BLOCKED else if (open) TEXT else ScreenStyle.TEXT_MUTED, false)
            }
            if (hovered != null) graphics.setTooltipForNextFrame(font,
                Component.translatable("gui.femtocraft.hive.founding.${if (hovered.id in menu.blockedKinds) "allow" else "block"}", hovered.displayName), mouseX, mouseY)
        }

        override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
            val kind = rowAt(event.x(), event.y()) ?: return false
            click()
            send(HiveMenu.ACTION_KIND, NaniteArchetypes.ALL.indexOf(kind))
            return true
        }
    }

    /** [line] cut to the screen's inner width. */
    private fun line(graphics: GuiGraphicsExtractor, line: Component, x: Int, y: Int, right: Int = 0) {
        val cut = font.split(line, WIDTH - 8 - x - right).firstOrNull() ?: return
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
        const val TOGGLE_W = 52
        const val BRED_X = 30
        const val HEIGHT = HiveMenu.INVENTORY_Y + 76 + 7
        const val PANEL_W = 130

        /** The tree's key while the tree is expanded. */
        const val KEY_Y = HEIGHT - 15
    }
}

private const val LINE = 10
private const val BLOCKED = 0xFFFF6B5E.toInt()
private const val HOVER = 0x30FFFFFF

/** The sound of a pressed button, for things clicked that are not buttons. */
internal fun click() = Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f))

/** What a hive was told to leave alone, one line each; a click allows it again ([allow]). */
class SkippedPanel(private val skipped: () -> Map<Identifier, Component>, private val allow: (Identifier) -> Unit) : ScreenComponent(HiveScreen.PANEL_W, ROWS * LINE) {
    private var first = 0

    private fun shown() = skipped().entries.sortedBy { it.key }.let { all ->
        first = first.coerceIn(0, maxOf(0, all.size - ROWS))
        all.drop(first).take(ROWS)
    }

    private fun rowAt(mx: Double, my: Double) = if (contains(mx, my)) shown().getOrNull(((my - y) / LINE).toInt()) else null

    override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
        val font = host.hostFont
        val shown = shown()
        if (shown.isEmpty()) {
            font.split(Component.translatable("gui.femtocraft.hive.skipped.none"), width).forEachIndexed { i, part ->
                graphics.text(font, part, x, y + i * LINE, ScreenStyle.TEXT_MUTED, false)
            }
            return
        }
        val hovered = rowAt(mouseX.toDouble(), mouseY.toDouble())
        shown.forEachIndexed { i, entry ->
            val ly = y + i * LINE
            if (entry.key == hovered?.key) graphics.fill(x, ly, x + width, ly + LINE, HOVER)
            graphics.text(font, "x", x + 1, ly, BLOCKED, false)
            font.split(entry.value, width - 10).firstOrNull()?.let { graphics.text(font, it, x + 9, ly + 1, ScreenStyle.TEXT, false) }
        }
        if (hovered != null) graphics.setTooltipForNextFrame(font, Component.translatable("gui.femtocraft.hive.skipped.allow", hovered.value), mouseX, mouseY)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val row = rowAt(event.x(), event.y()) ?: return false
        click()
        allow(row.key)
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (!contains(mouseX, mouseY)) return false
        first -= Math.signum(scrollY).toInt()
        return true
    }

    private companion object {
        const val ROWS = 12
    }
}

/** The machines linked to a hive, oldest link first, in muted text those it does not support now. */
class MachinesPanel(private val machines: () -> List<HiveMenu.LinkedMachine>) : ScreenComponent(HiveScreen.PANEL_W, ROWS * 2 * LINE) {
    private var first = 0

    override fun extract(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, host: ComponentHost) {
        val font = host.hostFont
        val all = machines()
        if (all.isEmpty()) {
            font.split(Component.translatable("gui.femtocraft.hive.machines.empty"), width).forEachIndexed { i, part ->
                graphics.text(font, part, x, y + i * LINE, ScreenStyle.TEXT_MUTED, false)
            }
            return
        }
        first = first.coerceIn(0, maxOf(0, all.size - ROWS))
        all.drop(first).take(ROWS).forEachIndexed { i, machine ->
            val ly = y + i * 2 * LINE
            graphics.text(font, machine.name, x, ly, if (machine.supported) ScreenStyle.TEXT else ScreenStyle.TEXT_MUTED, false)
            graphics.text(font, machine.pos.toShortString(), x + 6, ly + LINE - 1, ScreenStyle.TEXT_MUTED, false)
            if (!machine.supported && contains(mouseX.toDouble(), mouseY.toDouble()) && mouseY in ly until ly + 2 * LINE)
                graphics.setTooltipForNextFrame(font, font.split(Component.translatable("gui.femtocraft.hive.machines.unsupported"), 180), mouseX, mouseY)
        }
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (!contains(mouseX, mouseY)) return false
        first -= Math.signum(scrollY).toInt()
        return true
    }

    private companion object {
        const val ROWS = 6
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
