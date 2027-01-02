package com.itszuvalex.femtocraft.dev

import net.minecraft.client.Minecraft
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.common.NeoForge

/**
 * Client half of [DevShowcase]: hides the HUD until the player has nanites (the last view, which shows the nanite
 * gauge), and opens the first side panel (the side configuration panel) of a screen the showcase opens. Only
 * referenced on a client.
 */
object DevShowcaseClient {
    private var panelOpenedFor: Any? = null
    private var shotFor = -1
    private var arcShot = -1
    private var asked = false
    private var scrolled = false
    private var cancelled = false
    private var expanded = false
    private var picked = false

    /**
     * From view 22, a screenshot (`run/screenshots/showcase_view_<n>.png`) a few seconds into each view, once the menu is
     * open and the chunks have loaded, for looking at the new rendering; the delete confirmation (view 28) is asked for
     * first.
     */
    private fun shoot(mc: Minecraft) {
        val view = DevShowcase.currentView
        // The side configuration view (10) too: its 3D scene draws a lit machine (D32).
        if (view < 22 && view != 10) return
        if (view == 28 && DevShowcase.viewTicks >= 60 && !asked) {
            asked = true
            val screen = mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>
            (screen?.openPanel?.component as? com.itszuvalex.itszulib.client.screen.ChannelPanel)?.askDeleteFirst()
        }
        if (view == 29 && DevShowcase.viewTicks >= 5 && !cancelled) {
            cancelled = true
            val screen = mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>
            (screen?.openPanel?.component as? com.itszuvalex.itszulib.client.screen.ChannelPanel)?.cancelAsk()
        }
        if (view == 30 && DevShowcase.viewTicks >= 60 && !scrolled) {
            scrolled = true
            val screen = mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>
            (screen?.openPanel?.component as? com.itszuvalex.itszulib.client.screen.ChannelPanel)?.scrollTo(7)
        }
        // A notch of the wheel, then the scrollbar dragged to its end, then a click on the last button.
        if (view == DevShowcase.SELECTION_VIEW + 1 && DevShowcase.viewTicks >= 60 && !picked) (mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>)?.let { screen ->
            val list = screen.activeComponents().filterIsInstance<com.itszuvalex.itszulib.client.screen.SelectorList>().firstOrNull() ?: return@let
            picked = true
            fun at(x: Double, y: Double) = net.minecraft.client.input.MouseButtonEvent(x, y, net.minecraft.client.input.MouseButtonInfo(0, 0))
            val middle = list.x + list.width / 2.0
            screen.mouseScrolled(middle, list.y + 5.0, 0.0, -1.0)
            val wheel = list.scroll
            val bar = list.x + list.width - 2.0
            screen.mouseClicked(at(bar, list.y + list.height / 2.0), false)
            screen.mouseDragged(at(bar, list.y + list.height * 2.0), 0.0, list.height * 1.5)
            screen.mouseReleased(at(bar, list.y + list.height * 2.0))
            com.itszuvalex.femtocraft.Femtocraft.LOGGER.info("SHOWCASE selector: scrolled to {} by the wheel, {} by the scrollbar", wheel, list.scroll)
            screen.mouseClicked(at(middle, list.y + list.height - 10.0), false)
        }
        // Clicks the tree's expand button.
        if (view == DevShowcase.CHOOSING_VIEW + 2 && DevShowcase.viewTicks >= 60 && !expanded) (mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>)?.let { screen ->
            expanded = true
            val tree = screen.activeComponents().filterIsInstance<com.itszuvalex.itszulib.client.screen.NodeTreeView>().firstOrNull() ?: return@let
            val corner = com.itszuvalex.itszulib.client.screen.NodeTreeView.EXPAND_INSET + 5.0
            screen.mouseClicked(net.minecraft.client.input.MouseButtonEvent(tree.x + tree.width - corner, tree.y + corner, net.minecraft.client.input.MouseButtonInfo(0, 0)), false)
        }
        // The arc: several moments of a climb.
        if (view == DevShowcase.ARCS_VIEW && DevShowcase.viewTicks in 150..210 && DevShowcase.viewTicks != arcShot) {
            arcShot = DevShowcase.viewTicks
            if (arcShot % 6 == 0) net.minecraft.client.Screenshot.grab(mc.gameDirectory, "showcase_arc_$arcShot.png", mc.mainRenderTarget, 1) { }
        }
        if (DevShowcase.viewTicks >= 200 && shotFor != view) {
            shotFor = view
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "showcase_view_$view.png", mc.mainRenderTarget, 1) { }
        }
    }

    fun register() {
        if (!DevShowcase.enabled) return
        NeoForge.EVENT_BUS.addListener { _: ClientTickEvent.Post ->
            val mc = Minecraft.getInstance()
            val nanites = mc.player?.let { com.itszuvalex.femtocraft.nanite.PlayerNanites.tank(it).contents().isNotEmpty() } ?: false
            mc.options.hideGui = !nanites && DevShowcase.currentView != 23 && DevShowcase.currentView != DevShowcase.CHIP_VIEW
            shoot(mc)
            // Eating a core: the picture is taken while the key is held.
            if (DevShowcase.currentView == DevShowcase.EATING_VIEW) mc.options.keyUse.setDown(DevShowcase.viewTicks in 165..205)
            val screen = mc.screen as? com.itszuvalex.itszulib.client.screen.ComponentScreen<*>
            if (screen != null && screen !== panelOpenedFor && screen.openPanel == null && DevShowcase.currentView < DevShowcase.AUTOCRAFTER_VIEW) {
                panelOpenedFor = screen
                screen.panels().firstOrNull()?.let(screen::togglePanel)
            }
            // The hive tree views switch the host screen to a hive archetype's tree.
            if (DevShowcase.currentView >= DevShowcase.HIVE_TREE_VIEW) (mc.screen as? com.itszuvalex.femtocraft.client.HostScreen)?.show(
                if (DevShowcase.currentView == DevShowcase.HIVE_TREE_VIEW) com.itszuvalex.femtocraft.host.NaniteArchetypes.GROWTH else com.itszuvalex.femtocraft.host.NaniteArchetypes.FAUNA,
            )
            mc.options.setCameraType(if (DevShowcase.currentView == DevShowcase.HIVES_VIEW + 4) net.minecraft.client.CameraType.THIRD_PERSON_BACK else net.minecraft.client.CameraType.FIRST_PERSON)
            // The Growth hive's screen shows its aspects tab.
            if (screen != null && screen !== panelOpenedFor && DevShowcase.currentView == DevShowcase.HIVES_VIEW + 2) {
                panelOpenedFor = screen
                screen.panels().firstOrNull()?.let(screen::togglePanel)
            }
            if (screen != null && screen !== panelOpenedFor && DevShowcase.currentView == DevShowcase.HIVES_VIEW + 7) {
                panelOpenedFor = screen
                screen.panels().getOrNull(1)?.let(screen::togglePanel)
            }
            // The swarmed hive's screen shows its stats tab.
            if (screen != null && screen !== panelOpenedFor && DevShowcase.currentView == DevShowcase.HIVES_VIEW + 12) {
                panelOpenedFor = screen
                screen.panels().getOrNull(3)?.let(screen::togglePanel)
            }
            // The linked furnace's screen shows its hive tab, and the hive's screen its machines.
            if (screen != null && screen !== panelOpenedFor && DevShowcase.currentView in DevShowcase.LINKS_VIEW until DevShowcase.CUBES_VIEW) {
                panelOpenedFor = screen
                val title = if (DevShowcase.currentView == DevShowcase.LINKS_VIEW) "gui.femtocraft.machine_hive.title" else "gui.femtocraft.hive.machines.title"
                screen.panels().firstOrNull { it.title == net.minecraft.network.chat.Component.translatable(title) }?.let(screen::togglePanel)
            }
            if (screen != null && screen !== panelOpenedFor && DevShowcase.currentView == DevShowcase.CHIP_VIEW + 2) {
                panelOpenedFor = screen
                screen.panels().firstOrNull { it.title == net.minecraft.network.chat.Component.translatable("gui.femtocraft.conduit.chips.title") }?.let(screen::togglePanel)
            }
            // The lights view opens the colour tab.
            if (screen != null && screen !== panelOpenedFor && (DevShowcase.currentView == DevShowcase.LIGHTS_VIEW || DevShowcase.currentView > DevShowcase.CUBES_VIEW)) {
                panelOpenedFor = screen
                screen.panels().firstOrNull { it.component is com.itszuvalex.itszulib.client.screen.ColorEffectPanel }?.let(screen::togglePanel)
            }
        }
    }
}
