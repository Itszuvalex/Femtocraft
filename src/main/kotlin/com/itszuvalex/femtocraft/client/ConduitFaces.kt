package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.logistics.Chips
import com.itszuvalex.femtocraft.logistics.ConduitBlockEntity
import com.itszuvalex.femtocraft.logistics.ConnectionDirection
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/**
 * What a logistics conduit's faces touch, for its screens: read from the client's level and what the conduit syncs
 * ([com.itszuvalex.femtocraft.logistics.LogisticsConduit.reach]).
 */
object ConduitFaces {
    /** Beside a face whose block has something for a chip. */
    const val CONNECTED = 0xFF55DD66.toInt()

    /** Over the slots of the other faces, and around a chip in one. */
    const val SHADE = 0x90101014.toInt()
    const val USELESS = 0xFFDD4444.toInt()

    /** Chips that take from the block they are at and that put into it, here and in the placement preview. */
    const val TAKES = 0xFF3399FF.toInt()
    const val PUTS = 0xFFFF9933.toInt()

    fun directionColor(direction: ConnectionDirection?): Int? = when (direction) {
        ConnectionDirection.INPUT -> TAKES
        ConnectionDirection.OUTPUT -> PUTS
        else -> null
    }

    /** [face] as the player sees it, with its compass letter: "Left (W)". */
    fun side(face: Direction): Component {
        val ahead = Minecraft.getInstance().player?.direction ?: Direction.NORTH
        val key = when (face) {
            Direction.UP, Direction.DOWN -> face.serializedName
            ahead -> "ahead"
            ahead.opposite -> "behind"
            ahead.clockWise -> "right"
            else -> "left"
        }
        return Component.translatable("gui.femtocraft.conduit.side.$key", face.serializedName.substring(0, 1).uppercase())
    }

    private fun state(be: ConduitBlockEntity, face: Direction) = be.level?.getBlockState(be.blockPos.relative(face))

    /** The block on [face], or "Nothing". */
    fun block(be: ConduitBlockEntity, face: Direction): Component =
        state(be, face)?.takeUnless { it.isAir }?.block?.name ?: Component.translatable("gui.femtocraft.conduit.side.nothing")

    fun icon(be: ConduitBlockEntity, face: Direction): ItemStack = state(be, face)?.let { ItemStack(it.block) } ?: ItemStack.EMPTY

    /** The side, its block, and which chips do something there. */
    fun tooltip(be: ConduitBlockEntity, face: Direction): List<Component> {
        val kinds = Chips.KINDS.filter { be.conduit.reaches(it, face) }
        return listOf(
            Component.empty().append(side(face)).append(": ").append(block(be, face)),
            if (kinds.isEmpty()) Component.translatable("gui.femtocraft.conduit.side.none").withColor(0xFF8888)
            else Component.translatable("gui.femtocraft.conduit.side.chips",
                kinds.map { Component.translatable("gui.femtocraft.conduit.side.kind.${it.name}") }.reduce { a, b -> a.append(", ").append(b) }).withColor(0x88FF99),
        )
    }

    /** [text], cut to [width] pixels. */
    fun fit(font: Font, text: Component, width: Int): String {
        val s = text.string
        return if (font.width(s) <= width) s else font.plainSubstrByWidth(s, width - font.width("...")) + "..."
    }
}
