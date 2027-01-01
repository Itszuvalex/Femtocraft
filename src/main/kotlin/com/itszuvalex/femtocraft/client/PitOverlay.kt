package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.resources.Identifier
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent
import net.neoforged.neoforge.client.gui.GuiLayer

/** What a host looks at in a lattice pit, beside the crosshair ([WorldPit.onScreen]). */
object PitOverlay : GuiLayer {
    private const val LINE = 10
    private const val PAD = 4
    private const val AWAY = 12

    fun register(event: RegisterGuiLayersEvent) = event.registerAboveAll(Identifier.fromNamespaceAndPath(Femtocraft.ID, "lattice_pit"), this)

    override fun render(graphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker) {
        val mc = Minecraft.getInstance()
        val lines = WorldPit.onScreen()
        if (lines.isEmpty() || mc.options.hideGui || mc.screen != null) return
        val width = lines.maxOf(mc.font::width) + 2 * PAD
        val height = lines.size * LINE + 2 * PAD - 1
        val x = minOf(graphics.guiWidth() / 2 + AWAY, graphics.guiWidth() - width)
        val y = graphics.guiHeight() / 2 - height / 2
        graphics.fill(x, y, x + width, y + height, 0xD0101418.toInt())
        graphics.fill(x, y, x + 1, y + height, 0xFF9FE8FF.toInt())
        lines.forEachIndexed { i, line -> graphics.text(mc.font, line, x + PAD, y + PAD + i * LINE, -1, true) }
    }
}
