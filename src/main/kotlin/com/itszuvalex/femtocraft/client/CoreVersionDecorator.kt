package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCore
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.client.IItemDecorator
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent

/** A hive core's version ([HiveCore.version]) on its icon in any slot, where a stack's count would be: cores do not stack. */
object CoreVersionDecorator : IItemDecorator {
    private const val WIDTH = 17

    fun register(event: RegisterItemDecorationsEvent) = event.register(HiveContent.HIVE_CORE.get(), this)

    override fun render(graphics: GuiGraphicsExtractor, font: Font, stack: ItemStack, x: Int, y: Int): Boolean {
        val version = HiveCore.of(stack)?.version ?: return false
        // Long ones shrink towards the corner rather than run over the slot beside it.
        val scale = minOf(1f, WIDTH.toFloat() / font.width(version))
        val pose = graphics.pose()
        pose.pushMatrix()
        pose.translate(x + 17f, y + 17f)
        pose.scale(scale, scale)
        graphics.text(font, version, -font.width(version), -8, -1, true)
        pose.popMatrix()
        return false
    }
}
