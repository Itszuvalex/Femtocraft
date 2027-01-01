package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.IMultiblockState
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.mojang.serialization.Codec
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.registries.DeferredHolder
import java.util.function.Consumer

/** What a part turned out like: how many nodes are [awake] in it. */
data class PartMake(val awake: Int) {
    companion object {
        @JvmField
        val CODEC: Codec<PartMake> = ExtraCodecs.NON_NEGATIVE_INT.xmap(::PartMake, PartMake::awake)

        @JvmField
        val COMPONENT: DeferredHolder<DataComponentType<*>, DataComponentType<PartMake>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("part_make") { b -> b.persistent(CODEC).networkSynchronized(ByteBufCodecs.fromCodec(CODEC)) }
    }
}

/** A part built in a pit, to be put into something larger later. */
class PartItem(properties: Properties) : Item(properties) {
    @Deprecated("Vanilla's")
    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        val make = stack.get(PartMake.COMPONENT.get()) ?: return
        builder.accept(Component.translatable("tooltip.femtocraft.part.awake", make.awake).withStyle(ChatFormatting.AQUA))
    }
}

/** A piece that was thrown out of a pit: push it back in. */
class LoosePieceItem(properties: Properties) : Item(properties) {
    override fun getName(stack: ItemStack): Component = stack.get(KIND.get())?.let { Component.translatable("item.femtocraft.loose_piece.of", it.displayName) } ?: super.getName(stack)

    @Deprecated("Vanilla's")
    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        builder.accept(Component.translatable("tooltip.femtocraft.loose_piece").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        @JvmField
        val KIND: DeferredHolder<DataComponentType<*>, DataComponentType<PieceKind>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("piece_kind") { b -> b.persistent(PieceKind.CODEC).networkSynchronized(ByteBufCodecs.fromCodec(PieceKind.CODEC)) }

        fun of(kind: PieceKind): ItemStack = ItemStack(ArtsContent.LOOSE_PIECE.get()).also { it.set(KIND.get(), kind) }
    }
}

/** What a pit holds: the grid being built in. */
class PitState(private val onChanged: Runnable) : IMultiblockState {
    private var held: GridState? = null
    var grid: GridState?
        get() = held
        set(value) {
            held = value
            onChanged.run()
        }

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) {
        if (grid != null) Block.popResource(level.toMinecraft(), anchor.offset(2, 1, 2), ItemStack(LatticePitBlockEntity.STARTS_WITH))
    }

    override fun serialize(output: ValueOutput) {
        grid?.let { output.store("Grid", GridState.CODEC, it) }
    }

    override fun deserialize(input: ValueInput) {
        held = input.read("Grid", GridState.CODEC).orElse(null)
    }
}

/**
 * A block of the lattice pit (5x5x1, built from frames; DECISIONS D30): a low rim around a floor three blocks wide, on which the
 * grid of a part lies. Hosts add, slide and remove pieces by looking and clicking (`client/WorldPit`); nothing in it is a real block.
 * The home block runs it and tells clients.
 */
class LatticePitBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<PitState>(ArtsContent.PIT_BE.get(), pos, state, { FrameMultiblocks.LATTICE_PIT }) {
    /** Client side, on the home block: the grid as last synced. */
    var shown: GridState? = null
        private set

    /** On the home block, both sides, while there is a grid: what there is around the pit to build with. */
    var available: Map<Identifier, Int> = emptyMap()
        private set

    init {
        fragList.addFragment(part)
        fragList.addInternalFragment(FragData("Shown", setOf(NBTSerializationScope.DESCRIPTION),
            { _, o ->
                if (isHome) {
                    state()?.grid?.let { o.store("Grid", GridState.CODEC, it) }
                    if (available.isNotEmpty()) o.store("Available", Microstructures.AMOUNTS_CODEC, available)
                }
            },
            { _, i ->
                shown = i.read("Grid", GridState.CODEC).orElse(null)
                available = i.read("Available", Microstructures.AMOUNTS_CODEC).orElse(emptyMap())
            }))
    }

    fun home(): LatticePitBlockEntity? = homeEntity<LatticePitBlockEntity>()

    fun grid(): GridState? = if (level?.isClientSide == true) home()?.shown else state()?.grid

    private fun anchor(): BlockPos = blockPos.subtract(part.membership?.offset ?: BlockPos.ZERO)

    /** The middle of the floor. */
    fun center(): Vec3 = Vec3.atLowerCornerOf(anchor()).add(2.5, FLOOR, 2.5)

    /** The middle of [spot] on the floor. */
    fun place(grid: Grid, spot: Int): Vec3 {
        val (x, z) = offset(grid, spot)
        return Vec3.atLowerCornerOf(anchor()).add(x, FLOOR, z)
    }

    private fun supply(): Supply = Supply.near(level!!, anchor().offset(2, 0, 2), REACH + 2)

    private fun look(): Boolean {
        val kinds = PieceKind.entries.map { it.microstructure }
        val now = if (state()?.grid == null) emptyMap() else supply().available.microstructures.filter { (kind, n) -> kind in kinds && n > 0 }
        return (now != available).also { available = now }
    }

    private fun set(grid: GridState?) {
        state()?.grid = grid
        home()?.let {
            it.look()
            it.markDirtyAndSync()
        }
    }

    /** Lays out [grid] for somebody who may. @return Whether it lies there now. */
    fun start(player: ServerPlayer, grid: Grid): Boolean {
        if (!part.isFormed || state()?.grid != null || !Lattices.mayOpen(player)) return false
        set(GridState(grid.id))
        sound(center(), SoundEvents.PISTON_EXTEND, .5f, .7f)
        return true
    }

    /** Has a piece of [kind] built at [spot], or puts back a loose one from the player's hand. */
    fun add(player: Player, spot: Int, kind: PieceKind): Boolean {
        val held = player.mainHandItem
        val loose = held.get(LoosePieceItem.KIND.get())
        return change { grid, state ->
            grid.add(state, spot, loose ?: kind, player.abilities.instabuild, built = loose != null)?.also {
                if (loose != null) {
                    held.consume(1, player)
                    sound(place(grid, spot), SoundEvents.PISTON_EXTEND, 1.4f, .4f)
                }
            }
        }
    }

    /** Slides the piece at [from] to [to], over empty spots. */
    fun slide(from: Int, to: Int): Boolean = change { grid, state -> grid.slide(state, from, to)?.also { sound(place(grid, to), SoundEvents.PISTON_EXTEND, 1.7f, .35f) } }

    /** Sinks the piece at [spot]; what it was made of is gone. */
    fun remove(spot: Int): Boolean = change { grid, state -> grid.remove(state, spot)?.also { sound(place(grid, spot), SoundEvents.PISTON_CONTRACT, 1.4f, .4f) } }

    /** Calms a piece that is about to go wrong, or shuts one that has burst. */
    fun press(spot: Int): Boolean = change { grid, state -> grid.press(state, spot)?.also { sound(place(grid, spot), SoundEvents.PISTON_CONTRACT, 1.9f, .4f) } }

    /** Starts the run. */
    fun run(): Boolean = change { grid, state -> grid.start(state)?.also { sound(center(), SoundEvents.BEACON_ACTIVATE, 1.5f, .6f) } }

    private fun change(by: (Grid, GridState) -> GridState?): Boolean {
        val state = state()?.grid ?: return false
        val next = by(Grids[state.grid] ?: return false, state) ?: return false
        set(next)
        return true
    }

    /** Gives up: everything in the grid is lost, but for the iron it started from. */
    fun clear(player: Player): Boolean {
        if (level !is ServerLevel || state()?.grid == null) return false
        set(null)
        sound(center(), SoundEvents.PISTON_CONTRACT, .5f, .7f)
        player.inventory.placeItemBackInInventory(ItemStack(STARTS_WITH))
        return true
    }

    /** One beat of the run; the last one leaves the part on the pit. [roll] is its luck. */
    fun beat(roll: (Int) -> Int = { level!!.random.nextInt(it) }) {
        val level = level as? ServerLevel ?: return
        val state = state()?.grid ?: return
        val grid = Grids[state.grid] ?: return
        val run = state.run ?: return
        val supply = supply()
        val next = grid.beat(state, roll, { kind, at ->
            val unit = Materials(mapOf(kind.microstructure to 1))
            val piece = state.pieces[at]
            if (piece?.free == true) true.also { supply.show(level, unit, place(grid, at)) } else supply.take(level, unit, place(grid, at))
        }) { tell(level, grid, it) }
        // A spark jumps now and then from what is about to go wrong, or has.
        for (at in next.pieces.filterValues { it.burst }.keys + listOfNotNull(next.run?.trouble)) next.pieces[at]?.let { warn(level, place(grid, at), it.kind) }
        if (next.run?.left(next.pieces) != null) return set(next)
        set(null)
        val out = center().add(0.0, .6, 0.0)
        sound(out, SoundEvents.PISTON_CONTRACT, .5f, .7f)
        sound(out, SoundEvents.BEACON_POWER_SELECT, 1.6f, .7f)
        FemtoParticles.naniteBurst(level, out, 0x9FE8FF, 60)
        drop(level, out, ItemStack(ArtsContent.CUTTING_EDGE.get()).also { it.set(PartMake.COMPONENT.get(), PartMake(run.awake)) }, Vec3.ZERO)
    }

    private fun warn(level: ServerLevel, at: Vec3, kind: PieceKind) {
        val particle = when (kind) {
            PieceKind.FILAMENTS -> ParticleTypes.ELECTRIC_SPARK
            PieceKind.GEL -> ParticleTypes.ITEM_SLIME
            PieceKind.CAPILLARIES -> ParticleTypes.DAMAGE_INDICATOR
            else -> ParticleTypes.CRIT
        }
        level.sendParticles(particle, at.x, at.y + .35, at.z, 5, .08, .05, .08, .05)
        sound(at, voice(kind), 1.7f, .5f)
    }

    /** What a piece sounds like when it is about to go wrong. */
    private fun voice(kind: PieceKind): SoundEvent = when (kind) {
        PieceKind.FILAMENTS -> SoundEvents.REDSTONE_TORCH_BURNOUT
        PieceKind.GEL -> SoundEvents.SLIME_BLOCK_STEP
        PieceKind.CAPILLARIES -> SoundEvents.BUBBLE_COLUMN_BUBBLE_POP
        else -> SoundEvents.AMETHYST_BLOCK_CHIME
    }

    private fun tell(level: ServerLevel, grid: Grid, event: RunEvent) {
        when (event) {
            is RunEvent.Warned -> Unit
            is RunEvent.Crept -> sound(place(grid, event.to), SoundEvents.SLIME_BLOCK_PLACE, .8f, .8f)
            is RunEvent.Burst -> sound(place(grid, event.at), SoundEvents.HONEY_BLOCK_BREAK, 1.3f, 1f)
            is RunEvent.Popped -> {
                val at = place(grid, event.out)
                sound(at, if (event.by == event.out || grid.neighbours(event.by).isEmpty()) SoundEvents.ITEM_BREAK.value() else SoundEvents.FIREWORK_ROCKET_BLAST, 1.3f, .7f)
                // Over the rim, away from the middle.
                val away = at.subtract(center()).let { if (it.horizontalDistanceSqr() < .01) Vec3(0.0, 0.0, 1.0) else it.normalize() }
                drop(level, at.add(0.0, .5, 0.0), LoosePieceItem.of(event.kind), away.scale(.16).add(0.0, .3, 0.0))
            }
            is RunEvent.Fused -> sound(place(grid, event.at), SoundEvents.PISTON_CONTRACT, 1.1f, .35f)
            is RunEvent.Stalled -> sound(place(grid, event.at), SoundEvents.DISPENSER_FAIL, .8f, .5f)
        }
    }

    private fun drop(level: ServerLevel, at: Vec3, stack: ItemStack, speed: Vec3) {
        level.addFreshEntity(ItemEntity(level, at.x, at.y, at.z, stack, speed.x, speed.y, speed.z).also { it.setPickUpDelay(10) })
    }

    /** Brings one more unit to every piece that lacks some. @return Whether any came. */
    fun build(): Boolean {
        val level = level as? ServerLevel ?: return false
        val state = state()?.grid ?: return false
        val grid = Grids[state.grid] ?: return false
        if (state.pieces.values.all { it.isBuilt }) return false
        val supply = supply()
        val pieces = state.pieces.mapValues { (spot, piece) ->
            val unit = Materials(mapOf(piece.kind.microstructure to 1))
            val at = place(grid, spot)
            if (piece.isBuilt || !(if (piece.free) true.also { supply.show(level, unit, at) } else supply.take(level, unit, at))) piece
            else piece.copy(got = piece.got + 1).also { if (it.isBuilt) sound(at, SoundEvents.PISTON_EXTEND, 1.4f, .4f) }
        }
        if (pieces == state.pieces) return false
        set(state.copy(pieces = pieces))
        return true
    }

    override fun serverTick() {
        if (!isHome) return
        val now = level!!.gameTime
        if (now % Piece.BUILD_TICKS == 0L) build()
        if (now % Run.BEAT_TICKS == 0L) beat()
        if (now % LOOK_TICKS == 0L && look()) markDirtyAndSync()
    }

    private fun sound(at: Vec3, sound: SoundEvent, pitch: Float, volume: Float) {
        level?.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch)
    }

    companion object {
        /** What a grid starts from. */
        @JvmField val STARTS_WITH: Item = Items.IRON_INGOT

        /** The floor's height over the pit's bottom, and its width, in blocks. */
        const val FLOOR = 3.0 / 16
        const val WIDTH = 3.0

        // AI-DESIGN: arts-grid
        /** How far from its edges ports and vessels may be, in blocks. */
        const val REACH = 4
        private const val LOOK_TICKS = 20

        /** The middle of [spot] from the pit's lowest corner. */
        fun offset(grid: Grid, spot: Int): Pair<Double, Double> {
            val step = WIDTH / grid.size
            return 1 + (spot % grid.size + .5) * step to 1 + (spot / grid.size + .5) * step
        }
    }
}

/** Use it with an iron ingot to lay out a cutting edge. */
class LatticePitBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<LatticePitBlockEntity>(properties, { ArtsContent.PIT_BE.get() }) {
    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FLOOR)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = if (state.getValue(FLOOR)) LOW else RIM

    override fun useItemOn(itemStack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hitResult: BlockHitResult): InteractionResult {
        val be = level.getBlockEntity(pos) as? LatticePitBlockEntity ?: return InteractionResult.PASS
        if (!itemStack.`is`(LatticePitBlockEntity.STARTS_WITH) || be.grid() != null) return InteractionResult.TRY_WITH_EMPTY_HAND
        if (player is ServerPlayer && be.start(player, Grids.CUTTING_EDGE)) itemStack.consume(1, player)
        return InteractionResult.SUCCESS
    }

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        val be = level.getBlockEntity(pos) as? LatticePitBlockEntity ?: return InteractionResult.PASS
        if (player is ServerPlayer) player.sendOverlayMessage(Component.translatable(if (be.grid() == null) "message.femtocraft.pit.empty" else "message.femtocraft.pit.look"))
        return InteractionResult.SUCCESS
    }

    companion object {
        /** On the nine blocks in the middle. */
        @JvmField val FLOOR: BooleanProperty = BooleanProperty.create("floor")
        private val LOW: VoxelShape = box(0.0, 0.0, 0.0, 16.0, 16 * LatticePitBlockEntity.FLOOR, 16.0)
        private val RIM: VoxelShape = box(0.0, 0.0, 0.0, 16.0, 12.0, 16.0)
    }
}

/** What a host does to a pit by looking at it in the world and clicking. */
enum class PitAction { ADD, SLIDE, REMOVE, PRESS, RUN, CLEAR }

/** Works on pits for players who click in them (`client/WorldPit`); the server checks everything again. */
object PitHands {
    fun init() = FemtoNetwork.toServer(PitPayload.TYPE, PitPayload.STREAM_CODEC) { payload, context ->
        (context.player() as? ServerPlayer)?.let { act(it, payload.pos, payload.action, payload.spot, payload.other) }
    }

    /** [other] is the kind of piece to add, or the spot to slide to. @return Whether anything came of it. */
    fun act(player: ServerPlayer, pos: BlockPos, action: PitAction, spot: Int, other: Int): Boolean {
        val level = player.level()
        if (player.isSpectator || !level.isLoaded(pos) || !level.mayInteract(player, pos)) return false
        val pit = level.getBlockEntity(pos) as? LatticePitBlockEntity ?: return false
        if (pit.grid() == null || player.eyePosition.distanceToSqr(pit.center()) > BenchHands.REACH * BenchHands.REACH || !Lattices.mayOpen(player)) return false
        return when (action) {
            PitAction.ADD -> PieceKind.entries.getOrNull(other)?.let { pit.add(player, spot, it) } ?: false
            PitAction.SLIDE -> pit.slide(spot, other)
            PitAction.REMOVE -> pit.remove(spot)
            PitAction.PRESS -> pit.press(spot)
            PitAction.RUN -> pit.run()
            PitAction.CLEAR -> pit.clear(player)
        }
    }
}

data class PitPayload(val pos: BlockPos, val action: PitAction, val spot: Int, val other: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<PitPayload> = TYPE

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<PitPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath(Femtocraft.ID, "pit"))

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, PitPayload> = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PitPayload::pos,
            ByteBufCodecs.idMapper({ PitAction.entries.getOrElse(it) { PitAction.ADD } }, PitAction::ordinal), PitPayload::action,
            ByteBufCodecs.VAR_INT, PitPayload::spot, ByteBufCodecs.VAR_INT, PitPayload::other, ::PitPayload)
    }
}
