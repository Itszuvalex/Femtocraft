package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.hive.HiveCoreItem
import net.minecraft.ChatFormatting
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent
import net.neoforged.neoforge.client.gui.GuiLayer

/** While the player eats a hive core ([HiveCoreItem]): a warning below the crosshair that this destroys it, and how far along it is. */
object CoreEatingOverlay : GuiLayer {
    private const val BELOW_CROSSHAIR = 16
    private const val LINE = 11
    private const val BAR_WIDTH = 120
    private const val PAD = 4
    private const val RED = 0xFFFF5555.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BACKGROUND = 0xB0000000.toInt()

    fun register(event: RegisterGuiLayersEvent) = event.registerAboveAll(Identifier.fromNamespaceAndPath(Femtocraft.ID, "core_eating"), this)

    override fun render(graphics: GuiGraphicsExtractor, deltaTracker: DeltaTracker) {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        if (!player.isUsingItem || mc.options.hideGui) return
        val core = HiveCore.of(player.useItem) ?: return
        val font = mc.font
        val warning = Component.translatable("hud.femtocraft.hive_core.eating", core.archetypeName, core.version).withStyle(ChatFormatting.BOLD)
        val keep = Component.translatable("hud.femtocraft.hive_core.eating.keep")
        val center = graphics.guiWidth() / 2
        val top = graphics.guiHeight() / 2 + BELOW_CROSSHAIR
        val half = maxOf(font.width(warning), font.width(keep), BAR_WIDTH) / 2 + PAD
        graphics.fill(center - half, top - PAD, center + half, top + 2 * LINE + 3 + PAD, BACKGROUND)
        graphics.centeredText(font, warning, center, top, RED)
        graphics.centeredText(font, keep, center, top + LINE, WHITE)
        val left = center - BAR_WIDTH / 2
        val used = HiveCoreItem.EAT_TICKS - player.useItemRemainingTicks + deltaTracker.getGameTimeDeltaPartialTick(false)
        val filled = (BAR_WIDTH * used / HiveCoreItem.EAT_TICKS).toInt().coerceIn(0, BAR_WIDTH)
        graphics.fill(left, top + 2 * LINE, left + BAR_WIDTH, top + 2 * LINE + 3, 0xFF3A3A3A.toInt())
        graphics.fill(left, top + 2 * LINE, left + filled, top + 2 * LINE + 3, RED)
    }
}
