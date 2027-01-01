package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.femtocraft.core.FragData
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape

/** A tank for one kind of microstructure: the [label]'s, or else the first that is put in. */
class VesselTank(capacity: Int, private val onChanged: Runnable = Runnable {}) : MicrostructureTank(capacity, onChanged) {
    var label: Identifier? = null
        private set

    /** What it holds, or is meant for. */
    val kind: Identifier? get() = contents().keys.firstOrNull() ?: label

    override val isBlank: Boolean get() = super.isBlank && label == null

    override fun accepts(kind: Identifier): Boolean = this.kind.let { it == null || it == kind }

    /** Sets what an empty vessel is for; null for anything. @return Whether it was empty. */
    fun label(kind: Identifier?): Boolean {
        if (amount > 0) return false
        label = kind
        onChanged.run()
        return true
    }

    override fun serialize(output: ValueOutput) {
        super.serialize(output)
        label?.let { output.store("Label", Identifier.CODEC, it) }
    }

    override fun deserialize(input: ValueInput) {
        super.deserialize(input)
        label = input.read("Label", Identifier.CODEC).orElse(null)
    }
}

/** What clicks do to a [VesselTank], in a vessel or a drawer. */
object VesselTanks {
    /** Labels an empty [tank] for what [stack] mostly dissolves into; one that holds something says what. */
    fun label(tank: VesselTank, level: Level, player: Player, stack: ItemStack): InteractionResult {
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val kind = Dissolutions.REGISTRY.of(level.registryAccess()).index.forItem(stack)?.entry?.microstructures?.entries
            ?.sortedWith(compareBy({ -it.value }, { it.key }))?.firstOrNull()?.key ?: return InteractionResult.PASS
        if (!tank.label(kind)) return use(tank, level, player)
        player.sendOverlayMessage(Component.translatable("message.femtocraft.vessel.labelled", Microstructures.REGISTRY.of(level.registryAccess()).displayName(kind)))
        return InteractionResult.SUCCESS
    }

    /** Says what [tank] holds or is for; sneaking clears an empty one's label. */
    fun use(tank: VesselTank, level: Level, player: Player): InteractionResult {
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val microstructures = Microstructures.REGISTRY.of(level.registryAccess())
        val label = tank.label
        player.sendOverlayMessage(when {
            tank.amount > 0 -> Component.translatable("message.femtocraft.vessel.holds", microstructures.displayName(tank.kind!!), tank.amount, tank.capacity)
            player.isShiftKeyDown && label != null -> Component.translatable("message.femtocraft.vessel.cleared").also { tank.label(null) }
            label != null -> Component.translatable("message.femtocraft.vessel.for", microstructures.displayName(label))
            else -> Component.translatable("message.femtocraft.vessel.empty")
        })
        return InteractionResult.SUCCESS
    }
}

/**
 * A glass jar for one kind of microstructure (DECISIONS D30), which basins fill and integration tables drink from. It keeps
 * what it holds when it is broken. A click with something that dissolves labels an empty one for what that mostly leaves.
 */
class VesselBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.VESSEL_BE.get(), pos, state) {
    @JvmField
    val tank = VesselTank(CAPACITY) { markDirtyAndSync() }

    init {
        fragList.addFragment(FragMicrostructureTank(tank, BreakBehavior.KEEP))
    }

    fun label(player: Player, stack: ItemStack): InteractionResult = VesselTanks.label(tank, level!!, player, stack)

    override fun onUse(player: Player): InteractionResult = VesselTanks.use(tank, level!!, player)

    override fun clientTick() {
        val level = level ?: return
        if (tank.amount <= 0 || level.random.nextInt(30) != 0) return
        val color = Microstructures.REGISTRY.of(level.registryAccess()).color(tank.kind ?: return)
        FemtoParticles.show(level, FemtoParticles.Mote(blockPos.center.add((level.random.nextDouble() - .5) * .3, -.1, (level.random.nextDouble() - .5) * .3), Vec3(0.0, .005, 0.0)), color)
    }

    companion object {
        // AI-DESIGN: arts-numbers
        const val CAPACITY = 64
    }
}

class VesselBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<VesselBlockEntity>(properties, { ArtsContent.VESSEL_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult {
        if (stack.isEmpty || Dissolutions.REGISTRY.of(level.registryAccess()).index.forItem(stack) == null) return super.useItemOn(stack, state, level, pos, player, hand, hit)
        return (level.getBlockEntity(pos) as? VesselBlockEntity)?.label(player, stack) ?: InteractionResult.PASS
    }

    companion object {
        /** The jar's inside, for the cloud in it. */
        @JvmField
        val INSIDE = AABB(4.5 / 16, 1.0 / 16, 4.5 / 16, 11.5 / 16, 11.0 / 16, 11.5 / 16)
        private val SHAPE: VoxelShape = box(4.0, 0.0, 4.0, 12.0, 14.0, 12.0)
    }
}

/** Holds one item up for an integration table nearby to use as a catalyst (DECISIONS D30). A click puts one in or takes it out; pipes can too. */
class CatalystStandBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.STAND_BE.get(), pos, state) {
    @JvmField
    val slot = object : ItemStorageArray(1, { markDirtyAndSync() }) {
        override fun maxStackSize(index: Int): Int = 1
    }

    init {
        fragList.addItemStorage(FragItemStorage(slot))
        // Clients see it.
        fragList.addInternalFragment(FragData("Shown", setOf(NBTSerializationScope.DESCRIPTION), { _, output ->
            if (!stack().isEmpty) output.store("Item", ItemStack.CODEC, stack())
        }, { _, input -> slot.setSlotQuietly(0, input.read("Item", ItemStack.CODEC).map(IItemStack::of).orElse(IItemStack.Empty)) }))
    }

    fun stack(): ItemStack = slot.get(0).toMinecraft()

    /** Uses up what is on it, which leaves what crafting with it would (an empty bucket). */
    fun consume() {
        val rest = stack().craftingRemainder?.create() ?: ItemStack.EMPTY
        slot.setSlot(0, if (rest.isEmpty) IItemStack.Empty else IItemStack.of(rest))
    }

    /** Takes what is on it, or else puts one of [held] on it. */
    fun swap(player: Player, held: ItemStack): InteractionResult {
        val level = level as? ServerLevel ?: return InteractionResult.SUCCESS
        val had = stack()
        if (had.isEmpty && held.isEmpty) return InteractionResult.PASS
        if (had.isEmpty) slot.setSlot(0, IItemStack.of(held.consumeAndReturn(1, player)))
        else {
            slot.setSlot(0, IItemStack.Empty)
            player.inventory.placeItemBackInInventory(had)
        }
        level.playSound(null, blockPos, if (had.isEmpty) SoundEvents.ITEM_FRAME_ADD_ITEM else SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f)
        return InteractionResult.SUCCESS
    }
}

class CatalystStandBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<CatalystStandBlockEntity>(properties, { ArtsContent.STAND_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun useItemOn(stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult): InteractionResult {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS
        return (level.getBlockEntity(pos) as? CatalystStandBlockEntity)?.swap(player, stack) ?: InteractionResult.PASS
    }

    companion object {
        private val SHAPE: VoxelShape = net.minecraft.world.phys.shapes.Shapes.or(box(4.0, 0.0, 4.0, 12.0, 2.0, 12.0), box(6.0, 2.0, 6.0, 10.0, 10.0, 10.0), box(4.0, 10.0, 4.0, 12.0, 12.0, 12.0))
    }
}
