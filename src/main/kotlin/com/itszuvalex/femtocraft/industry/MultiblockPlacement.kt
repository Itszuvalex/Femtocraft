package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.core.ResearchBlockItem
import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.itszulib.api.utility.DirectionUtil
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.neoforged.neoforge.attachment.AttachmentType
import net.neoforged.neoforge.registries.DeferredHolder
import java.util.function.Consumer

/**
 * Where a multiblock goes and which way it faces when a player places it, from frames ([FrameItem]) or from its packed
 * item ([PackedMultiblockItem]). The items and the preview ([com.itszuvalex.femtocraft.client.Previews]) both ask here,
 * so what the preview shows is what gets placed.
 *
 * A multiblock with a front ([FrameMultiblock.rotatable]) faces the player, as a furnace does, plus the quarter turns the
 * player chose with a key ([turn]). The turns stay until the player changes them, dies or leaves.
 */
object MultiblockPlacement {
    /** The key's name ([com.itszuvalex.femtocraft.client.FemtoKeys.TURN_MULTIBLOCK]). */
    const val KEY = "turn_multiblock"

    /** Quarter turns clockwise, 0 to 3, known to the player's own client. Not saved. */
    @JvmField
    val TURNS: DeferredHolder<AttachmentType<*>, AttachmentType<Int>> = FemtoRegistries.ATTACHMENT_TYPES.register("multiblock_turns") { ->
        AttachmentType.builder<Int> { -> 0 }.sync({ holder, to -> holder === to }, ByteBufCodecs.VAR_INT).build()
    }

    /** Registers the attachment and payload; call during mod construction. */
    fun init() {
        FemtoNetwork.toServer(TurnMultiblockPayload.TYPE, TurnMultiblockPayload.STREAM_CODEC) { payload, context -> setTurns(context.player(), payload.turns) }
    }

    @JvmStatic
    fun setTurns(player: Player, turns: Int) {
        player.setData(TURNS.get(), Math.floorMod(turns, 4))
    }

    /** Where the front of a multiblock [player] places now faces. */
    @JvmStatic
    fun facing(player: Player?): Direction {
        if (player == null) return DirectionUtil.DEFAULT_HORIZONTAL_FACING
        var facing = player.direction.opposite
        repeat(player.getData(TURNS.get())) { facing = facing.clockWise }
        return facing
    }

    /** The anchor (lowest corner) of a multiblock placed by using [face] of the block at [clicked]. */
    @JvmStatic
    fun anchor(level: Level, clicked: BlockPos, face: Direction): BlockPos =
        if (level.getBlockState(clicked).canBeReplaced()) clicked else clicked.relative(face)

    /** The multiblock using [stack] would place, if any. */
    @JvmStatic
    fun multiblockOf(stack: ItemStack): FrameMultiblock? = when (val item = stack.item) {
        is FrameItem -> FrameMultiblocks.get(FrameItem.selection(stack))
        is PackedMultiblockItem -> item.multiblock()
        else -> null
    }

    /** The first of [player]'s hands that would place a multiblock. */
    @JvmStatic
    fun held(player: Player): Pair<ItemStack, FrameMultiblock>? =
        listOf(player.mainHandItem, player.offhandItem).firstNotNullOfOrNull { stack -> multiblockOf(stack)?.let { stack to it } }

    /**
     * Client side: turns the multiblock [player] holds a quarter clockwise and says where it now faces.
     *
     * @return The turns to tell the server, or null if the player holds nothing to turn.
     */
    fun turn(player: Player): Int? {
        val (_, multi) = held(player) ?: return null
        if (!multi.rotatable) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.multiblock.no_front", multi.displayName))
            return null
        }
        val turns = (player.getData(TURNS.get()) + 1) % 4
        setTurns(player, turns)
        player.sendOverlayMessage(Component.translatable("message.femtocraft.multiblock.${facing(player).serializedName}", multi.displayName))
        return turns
    }

    /** Whether [player]'s team has researched what [multiblock] needs; if not, tells them. */
    fun mayPlace(player: Player?, multiblock: FrameMultiblock): Boolean {
        val technology = multiblock.technology ?: return true
        if (player == null || ResearchBlockItem.canPlace(player, technology)) return true
        (player as? ServerPlayer)?.sendOverlayMessage(Component.translatable("message.femtocraft.needs_research", ResearchBlockItem.name(technology)))
        return false
    }

    /** The item tooltip's lines about turning, for a multiblock that has a front, and about what has to be researched. */
    fun describe(multiblock: FrameMultiblock, builder: Consumer<Component>) {
        multiblock.technology?.let { builder.accept(Component.translatable("tooltip.femtocraft.needs_research", ResearchBlockItem.name(it)).withStyle(ChatFormatting.GRAY)) }
        if (multiblock.rotatable) builder.accept(
            Component.translatable("tooltip.femtocraft.multiblock.turn", Component.keybind("key.${Femtocraft.ID}.$KEY")).withStyle(ChatFormatting.GRAY),
        )
    }
}

/** The quarter turns a client chose for the multiblocks it places ([MultiblockPlacement.TURNS]). */
data class TurnMultiblockPayload(val turns: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<TurnMultiblockPayload> = TYPE

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<TurnMultiblockPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath(Femtocraft.ID, "turn_multiblock"))

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, TurnMultiblockPayload> =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, TurnMultiblockPayload::turns, ::TurnMultiblockPayload)
    }
}
