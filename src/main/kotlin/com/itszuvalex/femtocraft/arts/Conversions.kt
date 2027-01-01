package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.itszulib.api.data.DataRegistry
import com.itszuvalex.itszulib.api.match.Matcher
import com.itszuvalex.itszulib.api.match.MatcherIndex
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.research.Technologies
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket
import net.minecraft.world.level.ChunkPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.server.ServerStoppedEvent
import net.neoforged.neoforge.event.tick.LevelTickEvent
import java.util.Optional
import java.util.UUID

/**
 * Something a nanite host turns into something else by sneaking and touching it (DECISIONS D30): a block with a bare hand,
 * or an item by using it. A synced datapack entry, `data/<ns>/femtocraft/conversion/<path>.json`.
 *
 * @param from Blocks, or items, not both.
 * @param above For a block: what has to stand on it. It is used up.
 * @param to What it becomes; for a block, a block's item.
 * @param nanites Archive nanites it takes from the host. A host carries few: more than [NaniteHost.REGEN_CAP] is out of reach.
 * @param ticks How long a block takes; an item is done at once.
 * @param technology Must be researched by the host's team.
 */
data class Conversion(val from: Matcher, val above: Optional<Matcher>, val to: Item, val nanites: Int, val ticks: Int, val technology: Optional<Identifier>) {
    val isOfBlocks: Boolean = from.blocks.isNotEmpty() || from.blockTags.isNotEmpty()

    companion object {
        // AI-DESIGN: arts-numbers
        const val DEFAULT_TICKS = 60

        @JvmField
        val CODEC: Codec<Conversion> = RecordCodecBuilder.create { i ->
            i.group(
                Matcher.CODEC.fieldOf("from").forGetter(Conversion::from),
                Matcher.CODEC.optionalFieldOf("above").forGetter(Conversion::above),
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("to").forGetter(Conversion::to),
                ExtraCodecs.POSITIVE_INT.fieldOf("nanites").forGetter(Conversion::nanites),
                ExtraCodecs.POSITIVE_INT.optionalFieldOf("ticks", DEFAULT_TICKS).forGetter(Conversion::ticks),
                Identifier.CODEC.optionalFieldOf("technology").forGetter(Conversion::technology),
            ).apply(i, ::Conversion)
        }
    }
}

/** Every [Conversion]. */
class Conversions(val all: Map<Identifier, Conversion>) {
    private val index = MatcherIndex(all, Conversion::from)
    private val above = MatcherIndex(all.filterValues { it.above.isPresent }) { it.above.get() }

    private val aboveOf = all.values.filter { it.above.isPresent }.associateWith { c -> MatcherIndex(mapOf(ID to c.above.get())) { it } }

    /** Whether [state] is something that goes on top of a block to convert. */
    fun goesAbove(state: BlockState): Boolean = above.forBlock(state) != null

    fun forItem(stack: ItemStack): Conversion? = index.forItem(stack)?.entry?.takeIf { !it.isOfBlocks }

    /** What [state] with [over] on top of it can become. */
    fun forBlock(state: BlockState, over: BlockState): Conversion? = index.forBlock(state)?.entry?.takeIf { it.isOfBlocks && isAbove(it, over) }

    private fun isAbove(conversion: Conversion, over: BlockState): Boolean = aboveOf[conversion]?.let { it.forBlock(over) != null } ?: true

    fun problems(technologies: Technologies): List<String> = all.toSortedMap().flatMap { (id, c) ->
        buildList {
            addAll(c.from.problems())
            c.above.ifPresent { addAll(it.problems()) }
            if (c.from.entities.isNotEmpty() || c.from.entityTags.isNotEmpty()) add("entities cannot be converted")
            if (c.isOfBlocks && (c.from.items.isNotEmpty() || c.from.itemTags.isNotEmpty())) add("matches both blocks and items")
            if (c.isOfBlocks && c.to !is BlockItem) add("a block can only become a block")
            c.technology.ifPresent { if (technologies[it] == null) add("unknown technology $it") }
        }.map { "$id: $it" }
    } + index.ties()

    /** A block being converted. */
    private class Running(
        val level: ServerLevel, val pos: BlockPos, val player: UUID, val conversion: Conversion, val state: BlockState, val over: BlockState,
    ) {
        var tick = 0
        var paid = 0

        /** @return Whether it goes on. */
        fun step(): Boolean {
            val host = level.getPlayerByUUID(player) ?: return false
            if (!host.isAlive || host.distanceToSqr(pos.center) > REACH * REACH || !level.isLoaded(pos)) return false
            if (level.getBlockState(pos) != state || conversion.above.isPresent && level.getBlockState(pos.above()) != over) return false
            val due = Integrations.due(conversion.nanites, tick + 1, conversion.ticks)
            // Out of nanites: it waits for the host to have more.
            if (due > paid) {
                if (NaniteHost.drawTo(host, 1, level, pos.center) <= 0) return true
                paid++
                if (due > paid) return true
            }
            tick++
            if (tick % 3 == 0) FemtoParticles.naniteSwarm(level, AABB(pos), NaniteHost.ARCHIVE_COLOR, 1 + 4 * tick / conversion.ticks)
            if (tick % 20 == 0) level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .8f, .6f + tick.toFloat() / conversion.ticks)
            if (tick < conversion.ticks) return true
            finish(host)
            return false
        }

        private fun finish(host: Player) {
            val block = (conversion.to as? BlockItem)?.block ?: return
            if (conversion.above.isPresent) level.removeBlock(pos.above(), false)
            level.setBlockAndUpdate(pos, block.defaultBlockState())
            val made = level.getBlockEntity(pos)
            (made as? Owned)?.ownership?.claim(host.uuid)
            // Clients hear of a changed block a tick later. A click in between would open its screen before they have the block.
            for (watcher in level.chunkSource.chunkMap.getPlayers(ChunkPos.containing(pos), false)) {
                watcher.connection.send(ClientboundBlockUpdatePacket(level, pos))
                made?.updatePacket?.let(watcher.connection::send)
            }
            FemtoParticles.naniteBurst(level, pos.center, NaniteHost.ARCHIVE_COLOR, 40)
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .8f, 1.5f)
        }
    }

    companion object {
        // AI-DESIGN: arts-numbers
        /** How far a host may go from the block they are converting. */
        const val REACH = 8.0
        private val ID = Identifier.fromNamespaceAndPath(Femtocraft.ID, "above")

        @JvmField
        val KEY: ResourceKey<Registry<Conversion>> = ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(Femtocraft.ID, "conversion"))

        @JvmField
        val REGISTRY = DataRegistry(KEY, Conversion.CODEC, rules = ::Conversions, problems = { rules, access -> rules.problems(TechTree.of(access)) })

        private val running = ArrayList<Running>()

        fun init() {
            NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickBlock ->
                val player = event.entity
                if (event.hand != InteractionHand.MAIN_HAND || !event.itemStack.isEmpty || !player.isShiftKeyDown) return@addListener
                touch(player, event.level, event.pos)?.let {
                    event.isCanceled = true
                    event.cancellationResult = it
                }
            }
            NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickItem ->
                if (event.hand != InteractionHand.MAIN_HAND || !event.entity.isShiftKeyDown) return@addListener
                convertHeld(event.entity, event.level, event.itemStack)?.let {
                    event.isCanceled = true
                    event.cancellationResult = it
                }
            }
            NeoForge.EVENT_BUS.addListener { event: LevelTickEvent.Post -> (event.level as? ServerLevel)?.let(::tick) }
            NeoForge.EVENT_BUS.addListener { _: ServerStoppedEvent -> running.clear() }
        }

        /** Advances the conversions in [level] by a tick. */
        fun tick(level: ServerLevel) {
            if (running.isNotEmpty()) running.removeIf { it.level === level && !it.step() }
        }

        fun isConverting(level: Level, pos: BlockPos): Boolean = running.any { it.level === level && it.pos == pos }

        /** Whether [player] may do [conversion] now; tells them why not. */
        private fun allows(player: Player, conversion: Conversion): Boolean {
            val problem = when {
                conversion.technology.map { !TechTree.isResearched(player, it) }.orElse(false) -> Component.translatable("message.femtocraft.conversion.unknown")
                NaniteHost.archiveNanites(player) < conversion.nanites ->
                    Component.translatable("message.femtocraft.conversion.nanites", conversion.nanites, NaniteHost.archiveNanites(player))
                else -> return true
            }
            if (!player.level().isClientSide) player.sendOverlayMessage(problem)
            return false
        }

        /**
         * [player] touches the block at [clicked], or what stands on top of it.
         *
         * @return What came of it, or null if it is nothing to convert: then the touch is an ordinary one.
         */
        fun touch(player: Player, level: Level, clicked: BlockPos): InteractionResult? {
            if (!NaniteHost.isHost(player) || player.isSpectator) return null
            val conversions = REGISTRY.of(level.registryAccess())
            val pos = if (conversions.goesAbove(level.getBlockState(clicked))) clicked.below() else clicked
            val state = level.getBlockState(pos)
            val over = level.getBlockState(pos.above())
            val conversion = conversions.forBlock(state, over) ?: return null
            if (!player.mayBuild() || !level.mayInteract(player, pos)) return null
            if (!allows(player, conversion)) return InteractionResult.FAIL
            if (level is ServerLevel && !isConverting(level, pos)) {
                running += Running(level, pos.immutable(), player.uuid, conversion, state, over)
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, .7f)
            }
            return InteractionResult.SUCCESS
        }

        /** [player] uses the item [stack] in their main hand: one of it is converted. @return As [touch]. */
        fun convertHeld(player: Player, level: Level, stack: ItemStack): InteractionResult? {
            if (!NaniteHost.isHost(player) || player.isSpectator) return null
            val conversion = REGISTRY.of(level.registryAccess()).forItem(stack) ?: return null
            // A bottle over water still fills.
            val aimed = player.pick(player.blockInteractionRange(), 1f, true)
            if (aimed is BlockHitResult && !level.getFluidState(aimed.blockPos).isEmpty) return null
            if (!allows(player, conversion)) return InteractionResult.FAIL
            if (level !is ServerLevel) return InteractionResult.SUCCESS
            if (NaniteHost.draw(player, conversion.nanites) < conversion.nanites) return InteractionResult.FAIL
            stack.consume(1, player)
            player.inventory.placeItemBackInInventory(ItemStack(conversion.to))
            FemtoParticles.naniteSwarm(level, player.boundingBox, NaniteHost.ARCHIVE_COLOR, 12)
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.2f)
            return InteractionResult.SUCCESS
        }
    }
}
