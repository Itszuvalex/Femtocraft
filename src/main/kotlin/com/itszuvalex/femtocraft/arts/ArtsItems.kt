package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.FemtoRegistries
import com.mojang.serialization.MapCodec
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.component.DataComponentType
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.LanternBlock
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.fluids.FluidStack
import net.neoforged.neoforge.fluids.FluidType
import net.neoforged.neoforge.fluids.SimpleFluidContent
import net.neoforged.neoforge.registries.DeferredHolder
import net.neoforged.neoforge.transfer.access.ItemAccess
import net.neoforged.neoforge.transfer.fluid.FluidUtil
import java.util.function.Consumer

/** A bucket veined with capillaries (DECISIONS D30): it holds [CAPACITY] of one fluid, and fills and pours like a bucket. */
class CapillaryBucketItem(properties: Properties) : Item(properties) {
    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)
        val held = fluid(stack)
        // Sneaking pours into a fluid rather than taking it up.
        val taking = held.amount + FluidType.BUCKET_VOLUME <= CAPACITY && !player.isShiftKeyDown
        val source = if (taking) getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY) else null
        if (source != null && source.type == HitResult.Type.BLOCK && level.mayInteract(player, source.blockPos) && player.mayUseItemAt(source.blockPos, source.direction, stack)) {
            val there = level.getFluidState(source.blockPos)
            if (there.isSource && (held.isEmpty || held.fluid === there.type)) {
                if (level.isClientSide) return InteractionResult.SUCCESS
                val taken = FluidUtil.tryPickupFluid(handler(player, hand), player, level, source.blockPos, source.direction)
                if (!taken.isEmpty) return InteractionResult.SUCCESS
            }
        }
        if (held.amount < FluidType.BUCKET_VOLUME) return InteractionResult.PASS
        val hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.NONE)
        if (hit.type != HitResult.Type.BLOCK) return InteractionResult.PASS
        // Into the block itself if it can take it (a slab, tall grass), else beside it.
        for (at in listOf(hit.blockPos, hit.blockPos.relative(hit.direction))) {
            if (!level.mayInteract(player, at) || !player.mayUseItemAt(at, hit.direction, stack)) return InteractionResult.FAIL
            if (level.isClientSide) return InteractionResult.SUCCESS
            if (!FluidUtil.tryPlaceFluid(handler(player, hand), player, level, hand, at).isEmpty) return InteractionResult.SUCCESS
        }
        return InteractionResult.FAIL
    }

    private fun handler(player: Player, hand: InteractionHand) = ItemAccess.forPlayerInteraction(player, hand).getCapability(Capabilities.Fluid.ITEM)

    override fun isBarVisible(stack: ItemStack): Boolean = !fluid(stack).isEmpty

    override fun getBarWidth(stack: ItemStack): Int = Math.round(13f * fluid(stack).amount / CAPACITY).coerceIn(1, 13)

    override fun getBarColor(stack: ItemStack): Int = 0x3F76E4

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        val held = fluid(stack)
        builder.accept(
            (if (held.isEmpty) Component.translatable("tooltip.femtocraft.capillary_bucket.empty", CAPACITY / FluidType.BUCKET_VOLUME)
            else Component.translatable("tooltip.femtocraft.capillary_bucket.holds", held.hoverName, held.amount / FluidType.BUCKET_VOLUME, CAPACITY / FluidType.BUCKET_VOLUME)).withStyle(ChatFormatting.GRAY),
        )
        builder.accept(Component.translatable("tooltip.femtocraft.capillary_bucket.use").withStyle(ChatFormatting.DARK_GRAY))
    }

    companion object {
        // AI-DESIGN: arts-items
        const val CAPACITY = 16 * FluidType.BUCKET_VOLUME

        @JvmField
        val FLUID: DeferredHolder<DataComponentType<*>, DataComponentType<SimpleFluidContent>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("bucket_fluid") { b -> b.persistent(SimpleFluidContent.CODEC).networkSynchronized(SimpleFluidContent.STREAM_CODEC) }

        fun fluid(stack: ItemStack): FluidStack = stack.getOrDefault(FLUID.get(), SimpleFluidContent.EMPTY).copy()
    }
}

/**
 * A lantern that watches for monsters (DECISIONS D30): while one is within [RADIUS] blocks it burns blue and gives a
 * redstone signal.
 */
class WaryLanternBlock(properties: BlockBehaviour.Properties) : LanternBlock(properties) {
    init {
        registerDefaultState(defaultBlockState().setValue(ALARMED, false))
    }

    override fun codec(): MapCodec<out LanternBlock> = CODEC

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(ALARMED)
    }

    override fun onPlace(state: BlockState, level: Level, pos: BlockPos, oldState: BlockState, movedByPiston: Boolean) {
        super.onPlace(state, level, pos, oldState, movedByPiston)
        if (!oldState.`is`(this)) level.scheduleTick(pos, this, 1)
    }

    override fun tick(state: BlockState, level: ServerLevel, pos: BlockPos, random: RandomSource) {
        level.scheduleTick(pos, this, LOOK_TICKS)
        val alarmed = level.getEntities(null as Entity?, AABB(pos).inflate(RADIUS)) { it is Enemy && it.isAlive }.isNotEmpty()
        if (alarmed == state.getValue(ALARMED)) return
        level.setBlockAndUpdate(pos, state.setValue(ALARMED, alarmed))
        if (alarmed) level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, .6f)
    }

    override fun isSignalSource(state: BlockState): Boolean = true

    override fun getSignal(state: BlockState, level: BlockGetter, pos: BlockPos, direction: Direction): Int = if (state.getValue(ALARMED)) 15 else 0

    companion object {
        // AI-DESIGN: arts-items
        const val RADIUS = 12.0
        const val LOOK_TICKS = 20

        @JvmField
        val ALARMED: BooleanProperty = BlockStateProperties.LIT

        @JvmField
        val CODEC: MapCodec<WaryLanternBlock> = simpleCodec(::WaryLanternBlock)
    }
}
