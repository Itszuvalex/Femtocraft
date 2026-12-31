package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.util.Color
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * A core that a swarm pushed out of its hive (DECISIONS D29), as a small hive of its own. It dies at the core's
 * [HiveCore.expiresAt], a game time, so also in a chunk that was unloaded meanwhile. A nanite host catches it with a click;
 * broken, it drops the core, which is as short-lived in an inventory ([HiveCoreItem]). Either way it gives experience
 * ([Swarms.experience]); one that dies gives none.
 */
class SwarmClusterBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(HiveContent.SWARM_CLUSTER_BE.get(), pos, state) {
    private val slot = object : ItemStorageArray(1, { markDirty() }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = stack.toMinecraft().`is`(HiveContent.HIVE_CORE.get())
        override fun maxStackSize(index: Int): Int = 1
    }

    /** The core's archetype, for clients. */
    private var archetype = ""

    /** What catching or breaking it gives. Kept when the core leaves [slot], as a broken block's drops are asked for after that. */
    var experience = 0
        private set

    init {
        fragList.addInternalFragment(FragData("Swarm", FragData.LEVEL_AND_DESCRIPTION, { scope, output ->
            if (scope == NBTSerializationScope.DESCRIPTION) output.putString("Archetype", archetype) else slot.serialize(output.child("Core"))
        }, { scope, input ->
            if (scope == NBTSerializationScope.DESCRIPTION) archetype = input.getStringOr("Archetype", "")
            else {
                slot.deserialize(input.childOrEmpty("Core"))
                archetype = core()?.archetype ?: ""
                experience = core()?.let(Swarms::experience) ?: 0
            }
        }))
        fragList.addInternalFragment(FragDropInventory(slot))
        fragList.addFragment(FragDerivedColor { NaniteArchetypes.byId(archetype)?.let { Color(0xFF.toByte(), (it.color shr 16).toByte(), (it.color shr 8).toByte(), it.color.toByte()) } ?: FragDerivedColor.NONE })
    }

    fun core(): HiveCore? = HiveCore.of(slot.get(0).toMinecraft())

    fun hold(core: HiveCore) {
        slot.setSlot(0, IItemStack.of(HiveCore.stack(core)))
        archetype = core.archetype
        experience = Swarms.experience(core)
        sync()
    }

    /** Takes the core out and the block with it. */
    private fun leave(level: ServerLevel) {
        slot.setSlot(0, IItemStack.Empty)
        level.removeBlock(blockPos, false)
    }

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        if (level.gameTime % CHECK_TICKS == 0L) expire(level)
    }

    /** Ends it if its time has come. */
    fun expire(level: ServerLevel) {
        val core = core()?.takeIf { it.isDead(level.gameTime) } ?: return
        leave(level)
        FemtoParticles.naniteBurst(level, blockPos.center, core.kind?.color ?: 0xFFFFFF, 12)
        level.playSound(null, blockPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, .5f, 1.4f)
    }

    override fun onUse(player: Player): InteractionResult {
        val level = level as? ServerLevel ?: return InteractionResult.SUCCESS
        expire(level)
        val core = core() ?: return InteractionResult.FAIL
        if (!NaniteHost.isHost(player)) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.swarm.not_host"))
            return InteractionResult.FAIL
        }
        leave(level)
        player.inventory.placeItemBackInInventory(HiveCore.stack(core))
        blockState.block.popExperience(level, blockPos, experience)
        val color = core.kind?.color ?: 0xFFFFFF
        FemtoParticles.naniteFlow(level, blockPos.center, player.position().add(0.0, player.bbHeight * .6, 0.0), color, 12)
        level.playSound(null, blockPos, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.BLOCKS, 1f, .8f)
        player.sendOverlayMessage(Component.translatable("message.femtocraft.swarm.caught", core.archetypeName.copy().withColor(color), core.version))
        return InteractionResult.SUCCESS
    }

    override fun clientTick() {
        val level = level ?: return
        val color = NaniteArchetypes.byId(archetype)?.color ?: return
        if (level.random.nextInt(2) == 0) FemtoParticles.show(level, FemtoParticles.orbiting(level.random, SwarmClusterBlock.BODY.move(blockPos)), color)
        if (level.random.nextInt(100) == 0) level.playLocalSound(blockPos, SoundEvents.BEEHIVE_WORK, SoundSource.BLOCKS, .6f, 1.2f, false)
    }

    private companion object {
        const val CHECK_TICKS = 20
    }
}

/** The block of a [SwarmClusterBlockEntity]. It has no item. */
class SwarmClusterBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<SwarmClusterBlockEntity>(properties, { HiveContent.SWARM_CLUSTER_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult =
        (level.getBlockEntity(pos) as? SwarmClusterBlockEntity)?.onUse(player) ?: InteractionResult.PASS

    override fun getExpDrop(state: BlockState, level: LevelAccessor, pos: BlockPos, blockEntity: BlockEntity?, breaker: Entity?, tool: ItemStack): Int =
        (blockEntity as? SwarmClusterBlockEntity)?.experience ?: 0

    companion object {
        // AI-DESIGN: swarm-numbers
        /** How far from its hive a swarm settles. */
        const val RADIUS = 4

        @JvmField
        val BODY = AABB(.25, 0.0, .25, .75, .5, .75)
        private val SHAPE: VoxelShape = box(4.0, 0.0, 4.0, 12.0, 8.0, 12.0)

        /**
         * Puts [core] in the free place nearest to [hive] ([spot]), or drops it above the hive, with its experience, if there is none.
         *
         * @return Where it settled; null if it was dropped.
         */
        fun release(level: ServerLevel, hive: BlockPos, core: HiveCore, radius: Int = RADIUS): BlockPos? {
            val at = spot(level, hive, radius)
            if (at != null && level.setBlockAndUpdate(at, HiveContent.SWARM_CLUSTER.get().defaultBlockState())) {
                (level.getBlockEntity(at) as? SwarmClusterBlockEntity)?.let {
                    it.hold(core)
                    return at
                }
            }
            val drop = hive.above().center
            level.addFreshEntity(ItemEntity(level, drop.x, drop.y, drop.z, HiveCore.stack(core)))
            HiveContent.SWARM_CLUSTER.get().popExperience(level, hive.above(), Swarms.experience(core))
            return null
        }

        /** The nearest place within [radius] with something to stand on; without one, the nearest that is empty at all. */
        private fun spot(level: ServerLevel, hive: BlockPos, radius: Int): BlockPos? {
            val free = BlockPos.betweenClosedStream(hive.offset(-radius, -radius, -radius), hive.offset(radius, radius, radius)).map(BlockPos::immutable)
                .filter { at ->
                    level.isLoaded(at) && level.isInWorldBounds(at) && level.getBlockState(at).let { it.canBeReplaced() && it.fluidState.isEmpty }
                }.sorted(compareBy({ it.distSqr(hive) }, { it.y }, { it.x }, { it.z })).toList()
            return free.firstOrNull { level.getBlockState(it.below()).isFaceSturdy(level, it.below(), Direction.UP) } ?: free.firstOrNull()
        }
    }
}
