package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.FragNaniteTank
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.BreakBehavior
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.pathfinder.PathComputationType
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.BooleanOp
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.EntityCollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.UUID

/** What a basin is doing, for whoever looks into it. */
enum class BasinStatus { IDLE, WORKING, UNKNOWN, FULL, NO_NANITES, UNCLAIMED }

/**
 * A pool of nanites (DECISIONS D30): it takes apart the items and creatures that fall in, one at a time, into
 * [Microstructures] ([Dissolution]), and leaves alone whatever its owner's team has not discovered, players, and anyone's
 * animals ([Dissolutions.isSpared]).
 *
 * One nanite pays for [TICKS_PER_NANITE] ticks of work: one from its own small tank, which a hive can fill, or else an
 * Archive nanite of a host of the team nearby ([NaniteSources]). Without one, or with no room for what is in it, the thing just floats.
 * Every [DECANT_TICKS] ticks it fills the [VesselBlockEntity]s within [VESSEL_RADIUS] blocks.
 */
class NaniteBasinBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.BASIN_BE.get(), pos, state), Owned {
    override val ownership = FragOwner()

    @JvmField
    val nanites = NaniteTank(NANITE_CAPACITY, { markDirty() })

    @JvmField
    val tank = MicrostructureTank(CAPACITY) { markDirtyAndSync() }

    var status = BasinStatus.IDLE
        private set

    /** What is being taken apart, and for how long already. Not saved: it starts over. */
    private var target: UUID? = null
    private var progress = 0

    /** Ticks of work the last nanite still covers. */
    private var paid = 0

    /** The name of something in it that the team does not know, for [onUse]. */
    private var stranger: Component? = null

    /** The network id of what is being taken apart, or -1. Synced. */
    var dissolving = -1
        private set

    init {
        fragList.addInternalFragment(ownership)
        fragList.addFragment(FragNaniteTank(nanites))
        fragList.addFragment(FragMicrostructureTank(tank, BreakBehavior.DISCARD))
        fragList.addInternalFragment(FragData("Basin", FragData.LEVEL_AND_DESCRIPTION, { scope, output ->
            if (scope == NBTSerializationScope.DESCRIPTION) output.putInt("Dissolving", dissolving) else output.putInt("Paid", paid)
        }, { scope, input ->
            if (scope == NBTSerializationScope.DESCRIPTION) dissolving = input.getIntOr("Dissolving", -1) else paid = input.getIntOr("Paid", 0)
        }))
    }

    override fun onPlaced(placer: LivingEntity?, stack: ItemStack) {
        if (placer is Player && isServer) ownership.claim(placer.uuid)
    }

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        work(level)
        if (level.gameTime % DECANT_TICKS == 0L) decant(level)
    }

    /** One tick of taking things apart. */
    fun work(level: ServerLevel) {
        val inside = level.getEntities(null as Entity?, INSIDE.move(blockPos)) { it.isAlive }
        val now = if (inside.isEmpty()) null.also { status = BasinStatus.IDLE } else choose(level, inside)
        if (now?.uuid != target) {
            target = now?.uuid
            progress = 0
        }
        if (now != null && status == BasinStatus.WORKING) step(level, now)
        val id = now?.takeIf { status == BasinStatus.WORKING && it.isAlive }?.id ?: -1
        if (id != dissolving) {
            dissolving = id
            sync()
        }
    }

    /** What to work on of what is [inside]: what was being worked on, else the first that fits. Sets [status]. */
    private fun choose(level: ServerLevel, inside: List<Entity>): Entity? {
        val dissolutions = Dissolutions.REGISTRY.of(level.registryAccess())
        val known = ownership.discovered()
        stranger = null
        var full = false
        var best: Entity? = null
        for (entity in inside) {
            val dissolution = dissolutions.of(entity) ?: continue
            if (!dissolution.isKnown(known)) {
                stranger = (entity as? ItemEntity)?.item?.hoverName ?: entity.type.description
                continue
            }
            if (dissolution.size > tank.room) {
                full = true
                continue
            }
            if (best == null || entity.uuid == target) best = entity
        }
        status = when {
            best != null -> BasinStatus.WORKING
            full -> BasinStatus.FULL
            stranger != null -> if (ownership.owner == null) BasinStatus.UNCLAIMED else BasinStatus.UNKNOWN
            else -> BasinStatus.IDLE
        }
        return best
    }

    private fun step(level: ServerLevel, entity: Entity) {
        val dissolution = Dissolutions.REGISTRY.of(level.registryAccess()).of(entity) ?: return
        if (paid <= 0) {
            if (!takeNanite(level)) {
                status = BasinStatus.NO_NANITES
                return
            }
            paid = TICKS_PER_NANITE
        }
        paid--
        progress++
        markDirty()
        if (entity is ItemEntity) entity.setPickUpDelay(HOLD_TICKS) else entity.makeStuckInBlock(blockState, HELD)
        if (progress < dissolution.ticks) return
        progress = 0
        for ((kind, n) in dissolution.microstructures) tank.fill(kind, n)
        val color = Microstructures.REGISTRY.of(level.registryAccess()).mix(dissolution.microstructures, 0xFFFFFF)
        FemtoParticles.naniteBurst(level, blockPos.center.add(0.0, .4, 0.0), color, 8)
        level.playSound(null, blockPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, .5f, 1.3f + level.random.nextFloat() * .3f)
        if (entity is ItemEntity) {
            // A changed count is only sent to clients with a new stack.
            val rest = entity.item.copy()
            rest.shrink(1)
            if (rest.isEmpty) entity.discard() else entity.item = rest
        } else {
            (entity as? Mob)?.let {
                it.dropPreservedEquipment(level)
                it.dropLeash()
            }
            entity.ejectPassengers()
            entity.discard()
        }
    }

    private fun takeNanite(level: ServerLevel): Boolean {
        nanites.contents().firstOrNull()?.let { return nanites.drain(it.withAmount(1), true).amount > 0 }
        val team = ownership.team() ?: return false
        return NaniteSources.draw(level, blockPos, team, NaniteStack(NaniteArchetypes.ARCHIVE.id, 1)) > 0
    }

    /** Pours what it holds into the vessels nearby: those that hold a kind already first, then those labelled for it, then empty ones, the nearest first. */
    fun decant(level: ServerLevel) {
        if (tank.amount <= 0) return
        val r = VESSEL_RADIUS
        val vessels = BlockPos.betweenClosed(blockPos.offset(-r, -r, -r), blockPos.offset(r, r, r)).mapNotNull { at ->
            if (!level.isLoaded(at) || !level.getBlockState(at).hasBlockEntity()) null else level.getBlockEntity(at) as? VesselBlockEntity
        }.sortedBy { it.blockPos.distSqr(blockPos) }
        for ((kind, _) in tank.contents()) {
            for (vessel in vessels.filter { it.tank.accepts(kind) && it.tank.room > 0 }.sortedBy { if (it.tank.amount > 0) 0 else if (it.tank.label != null) 1 else 2 }) {
                val moved = vessel.tank.fill(kind, tank[kind])
                tank.drain(kind, moved)
                if (moved > 0) FemtoParticles.naniteFlow(level, blockPos.center.add(0.0, .3, 0.0), vessel.blockPos.center, Microstructures.REGISTRY.of(level.registryAccess()).color(kind), 2 + moved / 4)
                if (tank[kind] <= 0) break
            }
        }
    }

    override fun onUse(player: Player): InteractionResult {
        val level = level as? ServerLevel ?: return InteractionResult.SUCCESS
        ownership.claim(player.uuid)
        val held = tank.contents()
        player.sendOverlayMessage(when (status) {
            BasinStatus.UNKNOWN -> Component.translatable("message.femtocraft.basin.unknown", stranger ?: Component.empty())
            BasinStatus.NO_NANITES -> Component.translatable("message.femtocraft.basin.no_nanites")
            BasinStatus.FULL -> Component.translatable("message.femtocraft.basin.full")
            else -> if (held.isEmpty()) Component.translatable("message.femtocraft.basin.empty")
            else Component.translatable("message.femtocraft.basin.holds", Microstructures.REGISTRY.of(level.registryAccess()).describe(held), tank.capacity)
        })
        return InteractionResult.SUCCESS
    }

    override fun clientTick() {
        val level = level ?: return
        val color = Microstructures.REGISTRY.of(level.registryAccess()).mix(tank.contents(), NaniteArchetypes.ARCHIVE.color)
        val random = level.random
        val surface = Vec3(blockPos.x + .2 + random.nextDouble() * .6, blockPos.y + SURFACE, blockPos.z + .2 + random.nextDouble() * .6)
        if (random.nextInt(10) == 0) FemtoParticles.show(level, FemtoParticles.Mote(surface, Vec3(0.0, .01, 0.0)), color)
        val entity = level.getEntity(dissolving) ?: return
        if (random.nextInt(2) == 0) FemtoParticles.show(level, FemtoParticles.orbiting(random, entity.boundingBox), color)
    }

    companion object {
        // AI-DESIGN: arts-numbers
        /** Microstructures a basin holds. */
        const val CAPACITY = 64
        const val NANITE_CAPACITY = 20

        /** Ticks of taking things apart that one nanite pays for. */
        const val TICKS_PER_NANITE = 200
        const val DECANT_TICKS = 20

        /** How far away a vessel may stand to be filled, in every direction. */
        const val VESSEL_RADIUS = 3

        /** The height of the surface things float at. */
        const val SURFACE = .8

        /** For how long an item being taken apart cannot be picked up after the basin stops. */
        private const val HOLD_TICKS = 10
        private val HELD = Vec3(.05, .4, .05)

        @JvmField
        val INSIDE = AABB(.125, .2, .125, .875, 1.05, .875)
    }
}

/** The block of a [NaniteBasinBlockEntity]: a cauldron-like tub that things float in. Whatever comes from above sinks in between its walls. */
class NaniteBasinBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<NaniteBasinBlockEntity>(properties, { ArtsContent.BASIN_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun getInteractionShape(state: BlockState, level: BlockGetter, pos: BlockPos): VoxelShape = SHAPE

    /**
     * Creatures too wide to fit between the walls still fall in: for one above the basin, or in it, only the floor is solid.
     * Players and spared animals ([Dissolutions.isSpared]) meet the walls.
     */
    override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape {
        val entity = (context as? EntityCollisionContext)?.entity as? LivingEntity ?: return SHAPE
        if (Dissolutions.isSpared(entity)) return SHAPE
        val over = entity.x - pos.x in 0.0..1.0 && entity.z - pos.z in 0.0..1.0 && entity.y >= pos.y
        return if (over) FLOOR else SHAPE
    }

    override fun isPathfindable(state: BlockState, type: PathComputationType): Boolean = false

    /** Items float at the surface, and sink while they are taken apart. On both sides, so that they do not jitter. */
    override fun entityInside(state: BlockState, level: Level, pos: BlockPos, entity: Entity, effectApplier: InsideBlockEffectApplier, isPrecise: Boolean) {
        if (entity !is ItemEntity || !NaniteBasinBlockEntity.INSIDE.move(pos).contains(entity.position())) return
        val basin = level.getBlockEntity(pos) as? NaniteBasinBlockEntity ?: return
        val height = pos.y + if (basin.dissolving == entity.id) .4 else NaniteBasinBlockEntity.SURFACE - .1
        val v = entity.deltaMovement
        entity.setDeltaMovement(v.x * .9, ((height - entity.y) * .15).coerceIn(-.1, .1) + entity.gravity, v.z * .9)
    }

    companion object {
        private val FLOOR: VoxelShape = box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0)

        @JvmField
        val SHAPE: VoxelShape = Shapes.join(Shapes.block(), box(2.0, 3.0, 2.0, 14.0, 16.0, 14.0), BooleanOp.ONLY_FIRST)
    }
}
