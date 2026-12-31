package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.industry.FrameMultiblock
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.IMultiblockState
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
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
import net.minecraft.world.phys.AABB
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
        val stack = slot.get(0).toMinecraft().copy()
        Lattices.letGo(stack)
        if (!stack.isEmpty) Block.popResource(level.toMinecraft(), anchor.offset(1, 1, 1), stack)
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

    /** On the home block, both sides, while the item is open: what there is around the bench to pay with. */
    var available: Materials = Materials.NONE
        private set

    /** On the home block, both sides, while the item is open: how many blocks nearby help to hold it open ([ArtsContent.STEADIES]). */
    var steadied: Int = 0
        private set

    init {
        addFrameMachineFragments("block.femtocraft.integration_bench") { id, inv -> LatticeMenu(id, inv, this) }
        fragList.addInternalFragment(FragData("Shown", setOf(NBTSerializationScope.DESCRIPTION),
            { _, o ->
                if (isHome) {
                    o.store("Item", ItemStack.OPTIONAL_CODEC, state()?.slot?.get(0)?.toMinecraft() ?: ItemStack.EMPTY)
                    if (available != Materials.NONE) o.store("Available", Materials.CODEC, available)
                    if (steadied > 0) o.putInt("Steadied", steadied)
                }
            },
            { _, i ->
                shown = i.read("Item", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY)
                available = i.read("Available", Materials.CODEC).orElse(Materials.NONE)
                steadied = i.getIntOr("Steadied", 0)
            }))
    }

    fun home(): IntegrationBenchBlockEntity? = homeEntity<IntegrationBenchBlockEntity>()

    /** What lies on the bench. Do not change it: [set] a copy. */
    fun stack(): ItemStack = if (level?.isClientSide == true) home()?.shown ?: ItemStack.EMPTY else state()?.slot?.get(0)?.toMinecraft() ?: ItemStack.EMPTY

    /** Puts [stack] on the bench in place of what is there. */
    fun set(stack: ItemStack) {
        state()?.slot?.setSlot(0, IItemStack.of(stack))
        home()?.let {
            it.look()
            it.markDirtyAndSync()
        }
    }

    /** Looks at what is around, on the home block. @return Whether that changed. */
    private fun look(): Boolean {
        val open = Lattices.state(stack()).open
        val now = if (open) supply().available else Materials.NONE
        val steady = if (open) steadying() else 0
        return (now != available || steady != steadied).also {
            available = now
            steadied = steady
        }
    }

    private fun steadying(): Int {
        val level = level!!
        val r = REACH + 1
        val middle = middle()
        return BlockPos.betweenClosed(middle.offset(-r, -r, -r), middle.offset(r, r, r)).count { level.isLoaded(it) && level.getBlockState(it).`is`(ArtsContent.STEADIES) }
    }

    private fun middle(): BlockPos = blockPos.subtract(part.membership?.offset ?: BlockPos.ZERO).offset(1, 0, 1)

    override fun serverTick() {
        if (!isHome) return
        val now = level!!.gameTime
        if (now % Lattice.INFUSE_TICKS == 0L) infuse()
        if (now % Lattice.HOLD_TICKS == 0L) hold()
        if (now % LOOK_TICKS == 0L && look()) markDirtyAndSync()
    }

    /** Motes around an open item, more and hotter with heat that nothing holds. */
    override fun clientTick() {
        val level = level ?: return
        val state = Lattices.state(shown)
        if (!isHome || !state.open) return
        val hot = Lattices.of(shown)?.unheld(state, Strain.HEAT) ?: 0
        val random = level.random
        for (infusion in state.infusing) if (random.nextInt(3) == 0) {
            val kinds = Microstructures.REGISTRY.of(level.registryAccess())
            val unit = Lattices.of(shown)?.nodes?.get(infusion.node)?.cost?.units()?.let { it[random.nextInt(it.size)] } ?: continue
            val color = unit.microstructures.keys.firstOrNull()?.let(kinds::color) ?: unit.nanites.keys.firstOrNull()?.let(NaniteArchetypes::byId)?.color ?: continue
            FemtoParticles.show(level, FemtoParticles.orbiting(random, AABB.ofSize(center(), .5, .5, .5)), color)
        }
        val around = AABB.ofSize(center(), .7, .6, .7)
        if (random.nextInt(12) == 0) FemtoParticles.show(level, FemtoParticles.orbiting(random, around), NaniteHost.ARCHIVE_COLOR)
        if (hot > 0 && random.nextInt(16) < hot) FemtoParticles.show(level, FemtoParticles.orbiting(random, around), Strain.HEAT.color and 0xFFFFFF)
    }

    /** Where the item floats. */
    fun center(): Vec3 = Vec3.atLowerCornerOf(blockPos.subtract(part.membership?.offset ?: BlockPos.ZERO)).add(1.5, FLOATS_AT, 1.5)

    /** Opens the item for [player]. @return Whether it is open now. */
    fun open(player: ServerPlayer): Boolean = work { Lattices.open(player, it, center()) }

    /** What it can use now: what is within [REACH] blocks of its edges. */
    fun supply(): Supply = Supply.near(level!!, middle(), REACH + 1)

    /** Picks the node [id] to be drawn into the item, for [player] and out of what is around the bench. */
    fun add(player: ServerPlayer, id: Identifier): Added = work { Lattices.add(player, it, id, center(), supply()) }

    /** Draws a little more in for the nodes picked. @return Whether anything came. */
    fun infuse(): Boolean {
        val level = level as? ServerLevel ?: return false
        if (Lattices.state(stack()).infusing.isEmpty()) return false
        return work { Lattices.infuse(level, it, center(), supply()) }
    }

    /** Pays for keeping an item that is being worked on open a while longer; if nothing can, it suffers. @return Whether that changed the item. */
    fun hold(): Boolean {
        val level = level as? ServerLevel ?: return false
        if (Lattices.state(stack()).holding == null) return false
        return work { stack -> Lattices.hold(level, stack, center(), steadying()) { supply().hold(level, it, center()) } }
    }

    /** Closes the item. */
    fun close(player: ServerPlayer): Boolean = work { Lattices.close(player, it, center()) }

    /** Hands [player] the item, open or not; one still being worked on heats up. */
    fun take(player: Player) {
        val stack = stack().copy()
        if (stack.isEmpty) return
        Lattices.letGo(stack)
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
        private const val LOOK_TICKS = 20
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
    /** What there is around the bench to pay with. */
    val available: Materials get() = blockEntity?.home()?.available ?: Materials.NONE
    val steadied: Int get() = blockEntity?.home()?.steadied ?: 0

    fun stack(): ItemStack = blockEntity?.stack() ?: ItemStack.EMPTY

    override fun stillValid(player: Player): Boolean = super.stillValid(player) && (player.level().isClientSide || Lattices.state(stack()).open)

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val bench = blockEntity ?: return false
        if (player !is ServerPlayer) return false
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
    }
}
