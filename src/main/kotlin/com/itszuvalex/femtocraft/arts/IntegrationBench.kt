package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.IMultiblockState
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.menu.MenuSync
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape

/** What an integration bench holds: the one item being worked on. */
class BenchState(onChanged: Runnable) : IMultiblockState {
    @JvmField
    val slot = object : ItemStorageArray(1, onChanged) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = stack.isEmpty() || Lattices.of(stack.toMinecraft()) != null
        override fun maxStackSize(index: Int): Int = 1
    }

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) {
        val stack = slot.get(0).toMinecraft()
        if (!stack.isEmpty) Block.popResource(level.toMinecraft(), anchor.offset(1, 1, 1), stack.copy())
    }

    override fun serialize(output: ValueOutput) = slot.serialize(output.child("Item"))

    override fun deserialize(input: ValueInput) {
        input.child("Item").ifPresent(slot::deserialize)
    }
}

/**
 * A block of the integration bench (3x3x1, built from frames): where a nanite host opens an item, works on what is inside
 * and closes it ([Lattices]). The home block tells clients what lies on it.
 */
class IntegrationBenchBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<BenchState>(ArtsContent.BENCH_BE.get(), pos, state, { FrameMultiblocks.INTEGRATION_BENCH }) {
    /** Client side, on the home block: the item as last synced. */
    var shown: ItemStack = ItemStack.EMPTY
        private set

    init {
        addFrameMachineFragments("block.femtocraft.integration_bench") { id, inv -> LatticeMenu(id, inv, this) }
        fragList.addInternalFragment(FragData("Shown", setOf(NBTSerializationScope.DESCRIPTION),
            { _, o -> if (isHome) o.store("Item", ItemStack.OPTIONAL_CODEC, state()?.slot?.get(0)?.toMinecraft() ?: ItemStack.EMPTY) },
            { _, i -> shown = i.read("Item", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY) }))
    }

    private fun home(): IntegrationBenchBlockEntity? = homeEntity<IntegrationBenchBlockEntity>()

    /** What lies on the bench. Do not change it: [set] a copy. */
    fun stack(): ItemStack = if (level?.isClientSide == true) home()?.shown ?: ItemStack.EMPTY else state()?.slot?.get(0)?.toMinecraft() ?: ItemStack.EMPTY

    /** Puts [stack] on the bench in place of what is there. */
    fun set(stack: ItemStack) {
        state()?.slot?.setSlot(0, IItemStack.of(stack))
        home()?.markDirtyAndSync()
    }

    /** Where the item floats. */
    fun center(): Vec3 = Vec3.atLowerCornerOf(blockPos.subtract(part.membership?.offset ?: BlockPos.ZERO)).add(1.5, FLOATS_AT, 1.5)

    /** Opens the item for [player]. @return Whether it is open now. */
    fun open(player: ServerPlayer): Boolean = work { Lattices.open(player, it, center()) }

    /** What it can use now: what is within [REACH] blocks of its edges. */
    fun supply(): Supply = Supply.near(level!!, blockPos.subtract(part.membership?.offset ?: BlockPos.ZERO).offset(1, 0, 1), REACH + 1)

    /** Adds the node [id] to the item, paid for by [player] and what is around the bench. */
    fun add(player: ServerPlayer, id: Identifier): Added = work { Lattices.add(player, it, id, center(), supply()) }

    /** Closes the item. */
    fun close(player: ServerPlayer): Boolean = work { Lattices.close(player, it, center()) }

    /** Hands [player] the item, open or not. */
    fun take(player: Player) {
        val stack = stack().copy()
        if (stack.isEmpty) return
        set(ItemStack.EMPTY)
        if (player.mainHandItem.isEmpty) player.setItemInHand(InteractionHand.MAIN_HAND, stack) else player.inventory.placeItemBackInInventory(stack)
        level?.playSound(null, blockPos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, .8f)
    }

    private fun <T> work(change: (ItemStack) -> T): T {
        val stack = stack().copy()
        val result = change(stack)
        if (!ItemStack.matches(stack, stack())) set(stack)
        return result
    }

    companion object {
        /** The item's height over the bench's bottom. */
        const val FLOATS_AT = 1.5

        // AI-DESIGN: arts-lattice
        /** How far from its edges ports and vessels may be, in blocks. */
        const val REACH = 4
    }
}

/**
 * Use it with something that can be opened to lay that on it, with anything else to open what lies there, and sneak with an
 * empty hand to take it back, open or not.
 */
class IntegrationBenchBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<IntegrationBenchBlockEntity>(properties, { ArtsContent.BENCH_BE.get() }) {
    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FrameMultiblock.COLUMN)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun useItemOn(itemStack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hitResult: BlockHitResult): InteractionResult {
        val be = level.getBlockEntity(pos) as? IntegrationBenchBlockEntity ?: return InteractionResult.PASS
        if (Lattices.of(itemStack) == null || !be.part.isFormed || !be.stack().isEmpty) return InteractionResult.TRY_WITH_EMPTY_HAND
        if (!level.isClientSide) {
            be.set(itemStack.split(1))
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, .8f)
        }
        return InteractionResult.SUCCESS
    }

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        val be = level.getBlockEntity(pos) as? IntegrationBenchBlockEntity ?: return InteractionResult.PASS
        if (player !is ServerPlayer) return InteractionResult.SUCCESS
        val stack = be.stack()
        if (stack.isEmpty) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.bench.empty"))
            return InteractionResult.SUCCESS
        }
        if (player.isShiftKeyDown) {
            if (!player.mainHandItem.isEmpty) return InteractionResult.PASS
            be.take(player)
            return InteractionResult.SUCCESS
        }
        return if (be.open(player)) super.useWithoutItem(state, level, pos, player, hitResult) else InteractionResult.SUCCESS
    }

    companion object {
        private val SHAPE: VoxelShape = box(0.0, 0.0, 0.0, 16.0, 14.0, 16.0)
    }
}

/** The screen of the item on a bench. Leaving it leaves the item open. */
class LatticeMenu(containerId: Int, inventory: Inventory, be: IntegrationBenchBlockEntity?) :
    FemtoMenu<IntegrationBenchBlockEntity>(ArtsContent.LATTICE_MENU.get(), containerId, inventory, be) {
    /** What there is around the bench to pay with; looked up once a second, and after each change. */
    var available = Materials.NONE
        private set
    private var lookAt = 0L

    init {
        addSync(MenuSync({ look() }, { available = it }, ByteBufCodecs.fromCodecWithRegistries(Materials.CODEC)))
    }

    private fun look(): Materials {
        val now = blockEntity?.level?.gameTime ?: return Materials.NONE
        if (now >= lookAt) {
            lookAt = now + LOOK_TICKS
            available = blockEntity.supply().available
        }
        return available
    }

    fun stack(): ItemStack = blockEntity?.stack() ?: ItemStack.EMPTY

    override fun stillValid(player: Player): Boolean = super.stillValid(player) && (player.level().isClientSide || Lattices.state(stack()).open)

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val bench = blockEntity ?: return false
        if (player !is ServerPlayer) return false
        lookAt = 0
        return when (action) {
            ACTION_ADD -> Lattices.of(stack())?.nodes?.keys?.elementAtOrNull(data)?.let { bench.add(player, it) != Added.NOT_POSSIBLE } == true
            ACTION_CLOSE -> bench.close(player).also { if (it) bench.take(player) }
            ACTION_TAKE -> true.also { bench.take(player) }
            else -> super.handleAction(player, action, data)
        }
    }

    companion object {
        /** Adds the node with the index in the data, in the lattice's order. */
        const val ACTION_ADD = 0

        /** Closes the item and hands it to the player; the server then closes the screen. */
        const val ACTION_CLOSE = 1

        /** Hands the item to the player as it is, open. */
        const val ACTION_TAKE = 2
        private const val LOOK_TICKS = 20
    }
}
