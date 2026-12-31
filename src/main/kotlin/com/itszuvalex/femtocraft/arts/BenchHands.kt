package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoNetwork
import net.minecraft.core.BlockPos
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer

/** What a host does to the item on a bench by looking at it in the world and clicking, without a screen. */
enum class BenchAction { OPEN, ADD, CLOSE, TAKE }

/** Works on benches for players who see the item's inside in the world (`client/WorldLattice`); the server checks everything again. */
object BenchHands {
    /** How far a player may be from the item, in blocks. */
    const val REACH = 6.5

    fun init() = FemtoNetwork.toServer(BenchPayload.TYPE, BenchPayload.STREAM_CODEC) { payload, context ->
        (context.player() as? ServerPlayer)?.let { act(it, payload.pos, payload.action, payload.node) }
    }

    /** Does [action] to the bench with a block at [pos]; [node] is what to add. @return Whether anything came of it. */
    fun act(player: ServerPlayer, pos: BlockPos, action: BenchAction, node: Identifier): Boolean {
        val level = player.level()
        if (player.isSpectator || !NaniteHost.isHost(player) || !level.isLoaded(pos) || !level.mayInteract(player, pos)) return false
        val bench = level.getBlockEntity(pos) as? IntegrationBenchBlockEntity ?: return false
        if (bench.stack().isEmpty || player.eyePosition.distanceToSqr(bench.center()) > REACH * REACH) return false
        return when (action) {
            BenchAction.OPEN -> bench.open(player)
            BenchAction.ADD -> bench.add(player, node) != Added.NOT_POSSIBLE
            BenchAction.CLOSE -> bench.close(player).also { if (it) bench.take(player) }
            BenchAction.TAKE -> true.also { bench.take(player) }
        }
    }
}

data class BenchPayload(val pos: BlockPos, val action: BenchAction, val node: Identifier) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<BenchPayload> = TYPE

    companion object {
        /** For actions that need no node. */
        @JvmField val NO_NODE: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "none")

        @JvmField
        val TYPE: CustomPacketPayload.Type<BenchPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath(Femtocraft.ID, "bench"))

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, BenchPayload> = StreamCodec.composite(
            BlockPos.STREAM_CODEC, BenchPayload::pos,
            ByteBufCodecs.idMapper({ BenchAction.entries.getOrElse(it) { BenchAction.OPEN } }, BenchAction::ordinal), BenchPayload::action,
            Identifier.STREAM_CODEC, BenchPayload::node, ::BenchPayload)
    }
}
