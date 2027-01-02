package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.FragNaniteTank
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.DynamicIItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.api.wrappers.WrapperResourceHandlerIItemStorage
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import java.util.UUID
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Leashable
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.InsideBlockEffectApplier
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.pathfinder.PathComputationType
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.capabilities.Capabilities

/** What a plate is doing, for whoever asks it. */
enum class PlateStatus { IDLE, WORKING, UNKNOWN, FULL, NO_NANITES, UNCLAIMED }

/**
 * A plate nanites work from (DECISIONS D30, D38): they take apart what is put on it, by hand ([put]), dropped there or through a pipe, and the
 * creatures that step on it or are led to it, one at a time, into [Microstructures] ([Dissolution]). They leave alone whatever its
 * owner's team has not discovered, players, and anyone's animals ([Dissolutions.isSpared]).
 *
 * One nanite pays for [TICKS_PER_NANITE] ticks of work: one from its own small tank, which a hive can fill, or else an
 * Archive nanite of a host of the team nearby ([NaniteSources]). Without one, or with no room for what is in it, the thing just stays on it.
 * Every [DECANT_TICKS] ticks it fills the [MicrostructureStore]s within [VESSEL_RADIUS] blocks.
 */
class DismantlingPlateBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.PLATE_BE.get(), pos, state), Owned {
    override val ownership = FragOwner()

    /** For clients: the ticks since the thing on it arrived, whether it is being worked on, and for how many ticks. */
    var age = 0
        private set
    var working = false
        private set
    var worked = 0
        private set

    @JvmField
    val nanites = NaniteTank(NANITE_CAPACITY, { markDirty() })

    @JvmField
    val tank = MicrostructureTank(CAPACITY, givesOnly = true) { markDirtyAndSync() }

    /** What was put on it: a single thing, and only what the team knows how to take apart. */
    @JvmField
    val slot = object : ItemStorageArray(1, { markDirtyAndSync() }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = dissolution(stack.toMinecraft())?.isKnown(ownership.discovered()) == true
        override fun maxStackSize(index: Int): Int = 1
    }

    /** What pipes see of [slot]: a place to put things on, with nothing to take back. */
    private val intake = WrapperResourceHandlerIItemStorage.of(object : DynamicIItemStorage({ slot }) {
        override fun get(index: Int): IItemStack = IItemStack.Empty
        override fun canInsert(index: Int, stack: IItemStack): Boolean = held().isEmpty && slot.canInsert(index, stack)
    })

    var status = PlateStatus.IDLE
        private set

    /** What is being taken apart (a creature's id, or an item), and for how long already. Not saved: it starts over. */
    private var target: Any? = null
    private var progress = 0

    /** Ticks of work the last nanite still covers. */
    private var paid = 0

    /** The name of a creature in it that the team does not know, for [onUse]. */
    private var stranger: Component? = null

    /** The network id of the creature being taken apart, or -1. Synced. */
    var dissolving = -1
        private set

    init {
        fragList.addInternalFragment(ownership)
        fragList.addFragment(FragNaniteTank(nanites))
        fragList.addFragment(FragMicrostructureTank(tank, BreakBehavior.DISCARD))
        fragList.addFragment(FragItemStorage(slot))
        fragList.addCapability(Capabilities.Item.BLOCK) { intake }
        fragList.addInternalFragment(FragData("Plate", FragData.LEVEL_AND_DESCRIPTION, { scope, output ->
            if (scope == NBTSerializationScope.DESCRIPTION) {
                output.putInt("Dissolving", dissolving)
                // Clients draw it, not how many there are, and count the ticks on their own.
                if (!held().isEmpty) output.store("Item", ItemStack.CODEC, held().copyWithCount(1))
                output.putBoolean("Working", working)
                output.putInt("Worked", progress)
            } else output.putInt("Paid", paid)
        }, { scope, input ->
            if (scope == NBTSerializationScope.DESCRIPTION) {
                dissolving = input.getIntOr("Dissolving", -1)
                val item = input.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY)
                val now = input.getIntOr("Worked", 0)
                if (item.item != held().item || now < worked - LAG) age = 0
                slot.setSlotQuietly(0, if (item.isEmpty) IItemStack.Empty else IItemStack.of(item))
                working = input.getBooleanOr("Working", false)
                worked = now
            } else paid = input.getIntOr("Paid", 0)
        }))
    }

    fun held(): ItemStack = slot.get(0).toMinecraft()

    private fun dissolution(stack: ItemStack): Dissolution? =
        if (stack.isEmpty) null else level?.let { Dissolutions.REGISTRY.of(it.registryAccess()).index.forItem(stack)?.entry }

    override fun onPlaced(placer: LivingEntity?, stack: ItemStack) {
        if (placer is Player && isServer) ownership.claim(placer.uuid)
    }

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        work(level)
        if (level.gameTime % DECANT_TICKS == 0L) decant(level)
    }

    /** What the nanites have begun on is gone with the plate; anything else drops. */
    override fun preRemoveSideEffects(pos: BlockPos, state: BlockState) {
        if (target is Item && progress > 0) slot.setSlotQuietly(0, IItemStack.Empty)
        super.preRemoveSideEffects(pos, state)
    }

    /** One tick of taking things apart: what it has begun on, else a creature, since that would leave. */
    fun work(level: ServerLevel) {
        status = PlateStatus.IDLE
        val creature = creature(level).takeUnless { target is Item && progress > 0 }
        val item = if (creature == null) held() else ItemStack.EMPTY
        val dissolution = if (creature != null) Dissolutions.REGISTRY.of(level.registryAccess()).of(creature) else dissolution(item)
        val now: Any? = creature?.uuid ?: item.item.takeIf { dissolution != null }
        if (now != target) {
            target = now
            progress = 0
        }
        if (dissolution != null) {
            status = if (dissolution.size > tank.room) PlateStatus.FULL else PlateStatus.WORKING
            if (status == PlateStatus.WORKING) step(level, creature, dissolution)
        }
        val id = creature?.takeIf { status == PlateStatus.WORKING && it.isAlive }?.id ?: -1
        val onItem = creature == null && status == PlateStatus.WORKING && !held().isEmpty
        if (id != dissolving || onItem != working) {
            dissolving = id
            working = onItem
            sync()
        }
    }

    /** The creature in it to work on: the one it was working on, else the first the team knows. */
    private fun creature(level: ServerLevel): LivingEntity? {
        stranger = null
        val inside = level.getEntitiesOfClass(LivingEntity::class.java, INSIDE.move(blockPos)) { it.isAlive }
        if (inside.isEmpty()) return null
        val dissolutions = Dissolutions.REGISTRY.of(level.registryAccess())
        val known = ownership.discovered()
        val (ours, strange) = inside.filter { dissolutions.of(it) != null }.partition { dissolutions.of(it)!!.isKnown(known) }
        if (strange.isNotEmpty()) {
            stranger = strange.first().type.description
            status = if (ownership.owner == null) PlateStatus.UNCLAIMED else PlateStatus.UNKNOWN
        }
        return ours.firstOrNull { it.uuid == target } ?: ours.firstOrNull()
    }

    /** Works on [creature], or else on what is in the [slot]. */
    private fun step(level: ServerLevel, creature: LivingEntity?, dissolution: Dissolution) {
        if (paid <= 0) {
            if (!takeNanite(level)) {
                status = PlateStatus.NO_NANITES
                return
            }
            paid = TICKS_PER_NANITE
        }
        paid--
        progress++
        markDirty()
        creature?.makeStuckInBlock(blockState, HELD)
        if (progress < dissolution.ticks) return
        progress = 0
        for ((kind, n) in dissolution.microstructures) tank.fill(kind, n)
        val color = Microstructures.REGISTRY.of(level.registryAccess()).mix(dissolution.microstructures, 0xFFFFFF)
        FemtoParticles.naniteBurst(level, blockPos.center.add(0.0, .4, 0.0), color, 8)
        level.playSound(null, blockPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, .5f, 1.3f + level.random.nextFloat() * .3f)
        if (creature == null) {
            slot.setSlot(0, held().let { IItemStack.of(it.copyWithCount(it.count - 1)) })
            return
        }
        (creature as? Mob)?.let {
            it.dropPreservedEquipment(level)
            it.dropLeash()
        }
        creature.ejectPassengers()
        creature.discard()
    }

    private fun takeNanite(level: ServerLevel): Boolean {
        nanites.contents().firstOrNull()?.let { return nanites.drain(it.withAmount(1), true).amount > 0 }
        val team = ownership.team() ?: return false
        return NaniteSources.draw(level, blockPos, team, NaniteStack(NaniteArchetypes.ARCHIVE.id, 1)) > 0
    }

    /** Pours what it holds into the stores nearby ([NearbyStores.put]). */
    fun decant(level: ServerLevel) {
        if (tank.amount <= 0) return
        val stores = MicrostructureStore.near(level, blockPos, VESSEL_RADIUS)
        for ((kind, n) in tank.contents()) tank.drain(kind, NearbyStores.put(level, blockPos.center.add(0.0, -.2, 0.0), stores, kind, n))
    }

    /** Puts one of [stack] on it, if there is nothing on it yet. */
    fun put(player: Player, stack: ItemStack, hand: InteractionHand): InteractionResult {
        val level = level as? ServerLevel ?: return InteractionResult.SUCCESS
        ownership.claim(player.uuid)
        val inside = held()
        if (!slot.canInsert(0, IItemStack.of(stack))) player.sendOverlayMessage(Component.translatable("message.femtocraft.plate.unknown", stack.hoverName))
        else if (!inside.isEmpty) player.sendOverlayMessage(Component.translatable("message.femtocraft.plate.busy", inside.hoverName))
        else {
            val rest = slot.insert(0, IItemStack.of(stack.copy())).toMinecraft()
            if (!player.hasInfiniteMaterials()) player.setItemInHand(hand, rest)
            level.playSound(null, blockPos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, .5f, 1.4f)
        }
        return InteractionResult.SUCCESS
    }

    /** Takes in one of what was dropped on it, if the team knows it. What there is no place for slides off, so nothing waits its turn here. */
    fun take(entity: ItemEntity) {
        if (entity.isRemoved || !slot.canInsert(0, IItemStack.of(entity.item))) return
        if (held().isEmpty) {
            val rest = slot.insert(0, IItemStack.of(entity.item.copy())).toMinecraft()
            if (rest.isEmpty) return entity.discard()
            entity.item = rest
        }
        val out = entity.position().subtract(blockPos.center).multiply(1.0, 0.0, 1.0)
        val push = (if (out.lengthSqr() < 1e-4) Vec3(1.0, 0.0, 0.0) else out.normalize()).scale(SLIDE)
        entity.setDeltaMovement(push.x, entity.deltaMovement.y, push.z)
        entity.hurtMarked = true
    }

    /** Lets the nanites have a creature [player] leads here, if they know its kind. */
    private fun take(level: ServerLevel, player: Player): Boolean {
        val dissolutions = Dissolutions.REGISTRY.of(level.registryAccess())
        val known = ownership.discovered()
        val led = Leashable.leashableLeashedTo(player).filterIsInstance<Mob>().filter { dissolutions.of(it) != null }
        val creature = led.firstOrNull { dissolutions.of(it)!!.isKnown(known) }
        if (creature == null) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.plate.unknown", (led.firstOrNull() ?: return false).type.description))
            return true
        }
        creature.dropLeash()
        creature.teleportTo(blockPos.x + .5, blockPos.y + SURFACE, blockPos.z + .5)
        level.playSound(null, blockPos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, .7f, 1f)
        return true
    }

    /** Takes in a creature on a lead, and says how it goes. What is on it stays there. */
    override fun onUse(player: Player): InteractionResult {
        val level = level as? ServerLevel ?: return InteractionResult.SUCCESS
        ownership.claim(player.uuid)
        if (take(level, player)) return InteractionResult.SUCCESS
        val contents = tank.contents()
        player.sendOverlayMessage(when (status) {
            PlateStatus.UNKNOWN -> Component.translatable("message.femtocraft.plate.unknown", stranger ?: Component.empty())
            PlateStatus.NO_NANITES -> Component.translatable("message.femtocraft.plate.no_nanites")
            PlateStatus.FULL -> Component.translatable("message.femtocraft.plate.full")
            else -> if (!held().isEmpty) Component.translatable("message.femtocraft.plate.busy", held().hoverName)
            else if (contents.isEmpty()) Component.translatable("message.femtocraft.plate.empty")
            else Component.translatable("message.femtocraft.plate.holds", Microstructures.REGISTRY.of(level.registryAccess()).describe(contents), tank.capacity)
        })
        return InteractionResult.SUCCESS
    }

    override fun clientTick() {
        val level = level ?: return
        age++
        if (working) worked++
        val creature = level.getEntity(dissolving)
        val random = level.random
        if (random.nextInt(if (creature != null) 2 else 30) != 0) return
        val color = Microstructures.REGISTRY.of(level.registryAccess()).mix(tank.contents(), NaniteArchetypes.ARCHIVE.color)
        val surface = Vec3(blockPos.x + .2 + random.nextDouble() * .6, blockPos.y + SURFACE, blockPos.z + .2 + random.nextDouble() * .6)
        FemtoParticles.show(level, if (creature != null) FemtoParticles.orbiting(random, creature.boundingBox) else FemtoParticles.Mote(surface, Vec3(0.0, .01, 0.0)), color)
    }

    companion object {
        // AI-DESIGN: arts-numbers
        /** Microstructures a plate holds. */
        const val CAPACITY = 64
        const val NANITE_CAPACITY = 20

        /** Ticks of taking things apart that one nanite pays for. */
        const val TICKS_PER_NANITE = 200
        const val DECANT_TICKS = 20

        /** How far away a vessel may stand to be filled, in every direction. */
        const val VESSEL_RADIUS = 3

        /** By how many ticks a client may be ahead of the server before it is about the next thing. */
        private const val LAG = 5

        /** How fast things slide off, in blocks a tick. */
        private const val SLIDE = .12

        /** The height of the plate's top. */
        const val SURFACE = .25
        private val HELD = Vec3(.05, .4, .05)

        @JvmField
        val INSIDE = AABB(.125, .2, .125, .875, .6, .875)
    }
}

/** The block of a [DismantlingPlateBlockEntity]: low enough to step on. */
class DismantlingPlateBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<DismantlingPlateBlockEntity>(properties, { ArtsContent.PLATE_BE.get() }) {
    /** What hovers over it can be clicked too. */
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape =
        if ((level.getBlockEntity(pos) as? DismantlingPlateBlockEntity)?.held()?.isEmpty == false) LADEN else SHAPE

    override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun entityInside(state: BlockState, level: Level, pos: BlockPos, entity: Entity, effectApplier: InsideBlockEffectApplier, isPrecise: Boolean) {
        if (entity is ItemEntity && level is ServerLevel) (level.getBlockEntity(pos) as? DismantlingPlateBlockEntity)?.take(entity)
    }

    override fun isPathfindable(state: BlockState, type: PathComputationType): Boolean = false

    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult {
        if (stack.isEmpty || Dissolutions.REGISTRY.of(level.registryAccess()).index.forItem(stack) == null) return super.useItemOn(stack, state, level, pos, player, hand, hit)
        return (level.getBlockEntity(pos) as? DismantlingPlateBlockEntity)?.put(player, stack, hand) ?: InteractionResult.PASS
    }

    companion object {
        @JvmField
        val SHAPE: VoxelShape = Shapes.or(box(0.0, 0.0, 0.0, 16.0, 3.0, 16.0), box(2.0, 3.0, 2.0, 14.0, 4.0, 14.0))
        private val LADEN: VoxelShape = Shapes.or(SHAPE, box(3.0, 6.0, 3.0, 13.0, 16.0, 13.0))
    }
}
