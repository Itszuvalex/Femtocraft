package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.itszulib.api.Components
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.core.ContentBlockItem
import net.minecraft.core.BlockPos
import net.minecraft.core.RegistryAccess
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * A small, sealed vessel to carry microstructures in (DECISIONS D40): [CartridgeItem] fills and empties it by hand, and set down it is a store
 * like a vessel, which plates fill, machines draw from and conduits join.
 */
class CartridgeBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.CARTRIDGE_BE.get(), pos, state) {
    @JvmField
    val tank = VesselTank(CAPACITY) { markDirtyAndSync() }

    init {
        fragList.addFragment(FragMicrostructureTank(tank, BreakBehavior.KEEP))
    }

    override fun onUse(player: Player): InteractionResult = VesselTanks.use(tank, level!!, player)

    companion object {
        // AI-DESIGN: microstructure-transport
        const val CAPACITY = 36
    }
}

class CartridgeBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<CartridgeBlockEntity>(properties, { ArtsContent.CARTRIDGE_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    companion object {
        private val SHAPE: VoxelShape = box(3.5, 0.0, 3.5, 12.5, 13.0, 12.5)
    }
}

/**
 * Used on something that holds microstructures, a cartridge pours into it, or fills up from it when empty; it is set down anywhere else, or
 * when sneaking. What it holds is the block's (`itszulib:fragment_data`), so full ones of a kind stack.
 */
class CartridgeItem(block: Block, properties: Properties) : ContentBlockItem(block, properties) {
    override fun onItemUseFirst(stack: ItemStack, context: UseOnContext): InteractionResult {
        val player = context.player ?: return InteractionResult.PASS
        if (player.isShiftKeyDown) return InteractionResult.PASS
        val level = context.level
        val tanks = tanksAt(level, context)
        if (tanks.isEmpty()) return InteractionResult.PASS
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val held = contents(stack)
        val at = context.clickedPos.center
        val hand = player.position().add(0.0, player.eyeHeight * .7, 0.0)
        val names = Microstructures.REGISTRY.of(level.registryAccess())
        if (held != null) {
            val (kind, n) = held
            val moved = MicrostructureAccess.fill(tanks, kind, n)
            if (moved <= 0) return say(player, Component.translatable("message.femtocraft.cartridge.no_room", names.displayName(kind)))
            change(player, context, stack, kind, n - moved)
            FemtoParticles.naniteFlow(level, hand, at, names.color(kind), 2 + moved / 4)
            level.playSound(null, context.clickedPos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1f, 1f)
            return say(player, Component.translatable("message.femtocraft.cartridge.poured", names.displayName(kind), moved))
        }
        // The kind there is most of.
        val kind = tanks.flatMap { it.contents().entries }.groupingBy { it.key }.fold(0) { sum, e -> sum + e.value }.entries
            .sortedWith(compareBy({ -it.value }, { it.key })).firstOrNull()?.key ?: return say(player, Component.translatable("message.femtocraft.cartridge.nothing"))
        val moved = MicrostructureAccess.drain(tanks, kind, CartridgeBlockEntity.CAPACITY)
        change(player, context, stack, kind, moved)
        FemtoParticles.naniteFlow(level, at, hand, names.color(kind), 2 + moved / 4)
        level.playSound(null, context.clickedPos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1f, 1f)
        return say(player, Component.translatable("message.femtocraft.cartridge.filled", names.displayName(kind), moved))
    }

    /** The slot of drawers that was clicked, or else all there is. */
    private fun tanksAt(level: Level, context: UseOnContext): List<MicrostructureTank> {
        val state = level.getBlockState(context.clickedPos)
        (state.block as? DrawersBlock)?.clicked(state, level, context.clickedPos, context.clickedFace, context.clickLocation)?.let { return listOf(it) }
        return MicrostructureAccess.tanks(level, context.clickedPos, context.clickedFace)
    }

    private fun say(player: Player, message: Component): InteractionResult {
        player.sendOverlayMessage(message)
        return InteractionResult.SUCCESS
    }

    /** Makes one of [stack], in the player's hand, hold [n] of [kind]. */
    private fun change(player: Player, context: UseOnContext, stack: ItemStack, kind: Identifier, n: Int) {
        val made = with(stack.copyWithCount(1), kind, n)
        stack.shrink(1)
        if (stack.isEmpty) player.setItemInHand(context.hand, made) else player.inventory.placeItemBackInInventory(made)
    }

    companion object {
        /** What [stack], a cartridge, holds; null for nothing. */
        fun contents(stack: ItemStack): Pair<Identifier, Int>? {
            val data = stack.get(Components.FRAGMENT_DATA.get()) ?: return null
            return unplaced().also { it.applyItemData(data, RegistryAccess.EMPTY) }.tank.contents().entries.firstOrNull()?.let { it.key to it.value }
        }

        /** [stack], a cartridge, holding [n] of [kind] instead of what it held. A label stays. */
        fun with(stack: ItemStack, kind: Identifier, n: Int): ItemStack {
            val be = unplaced()
            stack.get(Components.FRAGMENT_DATA.get())?.let { be.applyItemData(it, RegistryAccess.EMPTY) }
            be.tank.contents().forEach { (had, amount) -> be.tank.drain(had, amount) }
            be.tank.fill(kind, n)
            val data = be.collectComponents().get(Components.FRAGMENT_DATA.get())
            if (data == null) stack.remove(Components.FRAGMENT_DATA.get()) else stack.set(Components.FRAGMENT_DATA.get(), data)
            return stack
        }

        private fun unplaced() = CartridgeBlockEntity(BlockPos.ZERO, ArtsContent.CARTRIDGE.get().defaultBlockState())
    }
}
