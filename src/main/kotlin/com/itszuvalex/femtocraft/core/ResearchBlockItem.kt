package com.itszuvalex.femtocraft.core

import com.itszuvalex.itszulib.research.TechTree
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.block.Block
import java.util.function.Consumer

/** A block that a player can only put down once their team has researched [technology]. What stands already keeps working. */
open class ResearchBlockItem(block: Block, properties: Properties, private val technology: Identifier) : BlockItem(block, properties) {
    override fun place(context: BlockPlaceContext): InteractionResult {
        val player = context.player
        if (player != null && !canPlace(player, technology)) {
            (player as? ServerPlayer)?.sendOverlayMessage(Component.translatable("message.femtocraft.needs_research", name()))
            return InteractionResult.FAIL
        }
        return super.place(context)
    }

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, context, display, builder, flag)
        builder.accept(Component.translatable("tooltip.femtocraft.needs_research", name()).withStyle(ChatFormatting.GRAY))
    }

    private fun name() = name(technology)

    companion object {
        fun name(technology: Identifier): Component = Component.translatable("technology.${technology.namespace}.${technology.path}")

        /** A technology that does not exist (a datapack took it out) locks nothing. */
        fun canPlace(player: Player, technology: Identifier): Boolean =
            player.abilities.instabuild || TechTree.of(player.level().registryAccess())[technology] == null || TechTree.isResearched(player, technology)
    }
}
