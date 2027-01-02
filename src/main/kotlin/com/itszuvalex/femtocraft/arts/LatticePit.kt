package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.industry.FrameMachineBlockEntity
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.multiblock.IMultiblockState
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.mojang.serialization.Codec
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.particles.DustParticleOptions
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
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.neoforged.neoforge.registries.DeferredHolder
import java.util.function.Consumer

/** An empty piece of a lattice, put into a pit by hand. */
class PieceItem(val kind: PieceKind, properties: Properties) : Item(properties) {
    @Deprecated("Vanilla's")
    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        builder.accept(Component.translatable("tooltip.femtocraft.lattice_piece", kind.need, Component.translatable("microstructure.femtocraft.${kind.microstructure.path}")).withStyle(ChatFormatting.AQUA))
        builder.accept(kind.about.copy().withStyle(ChatFormatting.GRAY))
    }

    companion object {
        fun kind(stack: ItemStack): PieceKind? = (stack.item as? PieceItem)?.kind
    }
}

/** What a pit holds: the [base], the item worked on, and the grid being built into it. */
class PitState(private val onChanged: Runnable) : IMultiblockState {
    private var held: GridState? = null
    var grid: GridState?
        get() = held
        set(value) {
            held = value
            onChanged.run()
        }
    var base: ItemStack = ItemStack.EMPTY

    override fun onBreak(level: ILevel, anchor: BlockPos, brokenAt: BlockPos) {
        contents().forEach { Block.popResource(level.toMinecraft(), anchor.offset(2, 1, 2), it) }
    }

    /** What is got back without finishing: the base, the catalysts not used yet, and every piece that is not fused. */
    fun contents(): List<ItemStack> = grid?.let { g ->
        listOf(base.copy()) + catalysts(g) + g.pieces.values.filter { !it.fused }.groupingBy { it.kind }.eachCount().map { (kind, n) -> kind.stack(n) }
    }.orEmpty()

    private fun catalysts(g: GridState): List<ItemStack> =
        g.catalysts.filter { g.run?.done?.contains(it) != true }.mapNotNull { at -> Grids[g.grid]?.nodes?.get(at)?.catalystItem?.let(::ItemStack) }

    override fun serialize(output: ValueOutput) {
        grid?.let { output.store("Grid", GridState.CODEC, it) }
        if (grid != null && !base.isEmpty) output.store("Base", ItemStack.CODEC, base)
    }

    override fun deserialize(input: ValueInput) {
        held = input.read("Grid", GridState.CODEC).orElse(null)
        // Pits started on an ingot, before they took pickaxes.
        base = input.read("Base", ItemStack.CODEC).orElseGet { if (held == null) ItemStack.EMPTY else ItemStack(Items.IRON_PICKAXE) }
    }
}

/**
 * A block of the lattice pit (5x5x1, built from frames; DECISIONS D30): a low rim around a floor three blocks wide, on which the
 * grid of a part lies. Hosts put pieces in from their hand and take them out by looking and clicking (`client/WorldPit`); nothing in it is a real block.
 * The home block runs it and tells clients.
 */
class LatticePitBlockEntity(pos: BlockPos, state: BlockState) :
    FrameMachineBlockEntity<PitState>(ArtsContent.PIT_BE.get(), pos, state, { FrameMultiblocks.LATTICE_PIT }) {
    /** Client side, on the home block: the grid as last synced. */
    var shown: GridState? = null
        private set

    /** Client side, on the home block: what is worked on. */
    var shownBase: ItemStack = ItemStack.EMPTY
        private set

    /** On the home block, both sides, while there is a grid: what there is around the pit to fuse with. */
    var available: Materials = Materials.NONE
        private set

    init {
        fragList.addFragment(part)
        fragList.addInternalFragment(FragData("Shown", setOf(NBTSerializationScope.DESCRIPTION),
            { _, o ->
                if (isHome) {
                    state()?.let { s ->
                        s.grid?.let { o.store("Grid", GridState.CODEC, it) }
                        if (s.grid != null && !s.base.isEmpty) o.store("Base", ItemStack.CODEC, s.base)
                    }
                    if (available != Materials.NONE) o.store("Available", Materials.CODEC, available)
                }
            },
            { _, i ->
                shown = i.read("Grid", GridState.CODEC).orElse(null)
                shownBase = i.read("Base", ItemStack.CODEC).orElse(ItemStack.EMPTY)
                available = i.read("Available", Materials.CODEC).orElse(Materials.NONE)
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

    /** The head over the middle with what is stacked on it, on both sides; null while there is none. */
    fun heads(): List<PitHead> = level?.let { PitHead.find(it, anchor()) }.orEmpty()

    private fun supply(): Supply = Supply.near(level!!, anchor().offset(2, 0, 2), REACH + 2)

    private fun look(): Boolean {
        val now = if (state()?.grid == null) Materials.NONE else supply().available
        return (now != available).also { available = now }
    }

    private fun set(grid: GridState?) {
        state()?.grid = grid
        home()?.let {
            it.look()
            it.markDirtyAndSync()
        }
    }

    /** What is worked on, on both sides. */
    fun base(): ItemStack = (if (level?.isClientSide == true) home()?.shownBase else state()?.base) ?: ItemStack.EMPTY

    /** Lays out what can be built into [stack], one of which goes into the pit, for somebody who may. @return Whether it lies there now. */
    fun start(player: ServerPlayer, stack: ItemStack): Boolean {
        val grid = Grids.of(stack) ?: return false
        val state = state() ?: return false
        if (!part.isFormed || state.grid != null || !Lattices.mayOpen(player)) return false
        if (grid.nodes.values.none { isNew(it, stack) }) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.pit.complete", stack.hoverName))
            return false
        }
        state.base = stack.copyWithCount(1)
        set(GridState(grid.id))
        sound(center(), SoundEvents.PISTON_EXTEND, .5f, .7f)
        return true
    }

    /** Puts a piece of [kind] at [spot]. */
    fun put(spot: Int, kind: PieceKind): Boolean =
        change { grid, state -> grid.add(state, spot, kind)?.also { sound(place(grid, spot), SoundEvents.PISTON_EXTEND, 1.4f, .4f) } }

    /** Puts the catalyst into the slot at [spot], or takes it out. */
    fun fill(spot: Int, isIn: Boolean = true): Boolean =
        change { grid, state -> grid.fill(state, spot, isIn)?.also { sound(place(grid, spot), if (isIn) SoundEvents.PISTON_EXTEND else SoundEvents.PISTON_CONTRACT, 1f, .4f) } }

    private fun catalyst(spot: Int): Item? = state()?.grid?.let { Grids[it.grid] }?.nodes?.get(spot)?.catalystItem

    /** Puts the piece, or the catalyst, in the player's hand at [spot]. */
    fun put(player: Player, spot: Int): Boolean {
        val held = player.mainHandItem
        catalyst(spot)?.let { item -> return (held.`is`(item) && fill(spot)).also { if (it) held.consume(1, player) } }
        return put(spot, PieceItem.kind(held) ?: return false).also { if (it) held.consume(1, player) }
    }

    /** Takes the piece or catalyst at [spot] back out. */
    fun take(player: Player, spot: Int): Boolean {
        catalyst(spot)?.let { item -> return fill(spot, false).also { if (it && !player.abilities.instabuild) player.inventory.placeItemBackInInventory(ItemStack(item)) } }
        val piece = state()?.grid?.pieces?.get(spot) ?: return false
        if (!change { grid, state -> grid.remove(state, spot)?.also { sound(place(grid, spot), SoundEvents.PISTON_CONTRACT, 1.4f, .4f) } }) return false
        if (!player.abilities.instabuild) player.inventory.placeItemBackInInventory(piece.kind.stack())
        return true
    }

    /** Calms a piece that is about to go wrong, or shuts one that has burst. */
    fun press(spot: Int): Boolean = change { grid, state -> grid.press(state, spot)?.also { sound(place(grid, spot), SoundEvents.PISTON_CONTRACT, 1.9f, .4f) } }

    /** Starts the run, [free] of cost in creative mode. It takes a head to send things down, and something new to give. */
    fun run(free: Boolean): Boolean = heads().isNotEmpty() && grid()?.let { state -> Grids[state.grid]?.let { grid -> grid.awake(state).any { isNew(grid.nodes.getValue(it), base()) } } } == true && change { grid, state -> grid.start(state, free)?.also { sound(center(), SoundEvents.BEACON_ACTIVATE, 1.5f, .6f) } }

    private fun change(by: (Grid, GridState) -> GridState?): Boolean {
        val state = state()?.grid ?: return false
        val next = by(Grids[state.grid] ?: return false, state) ?: return false
        set(next)
        return true
    }

    /** Gives up: what is fused is lost, the rest and the base come back. */
    fun clear(player: Player): Boolean {
        val back = state()?.contents().orEmpty().filterNot(ItemStack::isEmpty)
        if (level !is ServerLevel || back.isEmpty()) return false
        set(null)
        sound(center(), SoundEvents.PISTON_CONTRACT, .5f, .7f)
        back.forEach { player.inventory.placeItemBackInInventory(it) }
        return true
    }

    /** One beat of the run, which stands still without a head; the last one leaves what the base became on the pit. [roll] is its luck. */
    fun beat(roll: (Int) -> Int = { level!!.random.nextInt(it) }) {
        val level = level as? ServerLevel ?: return
        val state = state()?.grid ?: return
        val grid = Grids[state.grid] ?: return
        val run = state.run ?: return
        val heads = heads().ifEmpty { return }
        val supply = supply()
        // All of it goes to the head that fills that spot, which sends it down.
        fun to(spot: Int) = (heads.getOrNull(run.heads.indexOf(spot)) ?: heads.first()).middle
        val next = grid.beat(state, roll, { unit, at ->
            if (run.free) true.also { supply.show(level, unit, to(at)) } else supply.take(level, unit, to(at))
        }, { tell(level, grid, it) }, heads.map { it.speed })
        // A spark jumps now and then from what is about to go wrong, or has.
        for (at in next.pieces.filterValues { it.burst }.keys + listOfNotNull(next.run?.trouble)) next.pieces[at]?.let { warn(level, place(grid, at), it.kind) }
        if (next.run?.left(next.pieces) != null) return set(next)
        // An item of its own, which keeps the name, the enchantments and the wear of what it was.
        val made = run.nodes.mapNotNull { grid.nodes.getValue(it).weave }.fold(base().transmuteCopy(ArtsContent.CUTTING_EDGE.get())) { stack, weave -> if (Weaves[weave]?.isNewTo(stack) == true) Weaves.added(stack, weave) else stack }
        set(null)
        val out = center().add(0.0, .6, 0.0)
        sound(out, SoundEvents.PISTON_CONTRACT, .5f, .7f)
        sound(out, SoundEvents.BEACON_POWER_SELECT, 1.6f, .7f)
        FemtoParticles.naniteBurst(level, out, 0x9FE8FF, 60)
        drop(level, out, made, Vec3.ZERO)
    }

    private fun warn(level: ServerLevel, at: Vec3, kind: PieceKind) {
        val particle = when (kind) {
            PieceKind.LINK -> ParticleTypes.ELECTRIC_SPARK
            PieceKind.CELL -> ParticleTypes.ITEM_SLIME
            PieceKind.CHANNEL -> ParticleTypes.DAMAGE_INDICATOR
            else -> ParticleTypes.CRIT
        }
        level.sendParticles(particle, at.x, at.y + .35, at.z, 5, .08, .05, .08, .05)
        sound(at, voice(kind), 1.7f, .5f)
    }

    /** What a piece sounds like when it is about to go wrong. */
    private fun voice(kind: PieceKind): SoundEvent = when (kind) {
        PieceKind.LINK -> SoundEvents.REDSTONE_TORCH_BURNOUT
        PieceKind.CELL -> SoundEvents.SLIME_BLOCK_STEP
        PieceKind.CHANNEL -> SoundEvents.BUBBLE_COLUMN_BUBBLE_POP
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
                drop(level, at.add(0.0, .5, 0.0), event.kind.stack(), away.scale(.16).add(0.0, .3, 0.0))
            }
            is RunEvent.Fused -> sound(place(grid, event.at), SoundEvents.PISTON_CONTRACT, 1.1f, .35f)
            is RunEvent.Stalled -> sound(place(grid, event.at), SoundEvents.DISPENSER_FAIL, .8f, .5f)
        }
    }

    private fun drop(level: ServerLevel, at: Vec3, stack: ItemStack, speed: Vec3) {
        level.addFreshEntity(ItemEntity(level, at.x, at.y, at.z, stack, speed.x, speed.y, speed.z).also { it.setPickUpDelay(10) })
    }

    override fun serverTick() {
        if (!isHome) return
        val now = level!!.gameTime
        if (now % Run.BEAT_TICKS == 0L) beat()
        if (now % LOOK_TICKS == 0L && look()) markDirtyAndSync()
    }

    /** Pressure escaping from links that leak, and nanites gathering around a node that takes them. */
    override fun clientTick() {
        if (!isHome) return
        val level = level ?: return
        val state = shown ?: return
        val grid = Grids[state.grid] ?: return
        val random = level.random
        val step = WIDTH / grid.size
        for ((at, _) in grid.pressure(state)) {
            val lost = grid.leak(state, at)
            if (lost == 0 || state.pieces[at]?.fused != false || random.nextInt(WISP_TICKS) >= lost) continue
            val sides = grid.neighbours(at).filter { it in grid.cracks || grid.canAdd(state, it) }
            if (sides.isEmpty()) continue
            val from = place(grid, at)
            val way = place(grid, sides[random.nextInt(sides.size)]).subtract(from).normalize()
            val out = from.add(way.scale(step * .55))
            level.addParticle(WISP, out.x, out.y + .08 + random.nextDouble() * .12, out.z, way.x * .6, .15, way.z * .6)
        }
        val run = state.run ?: return
        val heads = heads()
        for ((head, next) in run.next(state.pieces)) if (next.kind == null) {
            val archetype = grid.nodes[next.at]?.nanites?.keys?.firstOrNull() ?: continue
            FemtoParticles.flowTick(level, (heads.getOrNull(head) ?: continue).nozzle, place(grid, next.at), NaniteArchetypes.byId(archetype)?.color ?: 0xFFFFFF)
            // More of them the fuller it gets.
            if (random.nextInt(4) <= (run.filled[next.at] ?: 0)) FemtoParticles.show(level, FemtoParticles.orbiting(random, AABB.ofSize(place(grid, next.at).add(0.0, .1, 0.0), step * .6, .2, step * .6)), NaniteArchetypes.byId(archetype)?.color ?: 0xFFFFFF)
        }
    }

    private fun sound(at: Vec3, sound: SoundEvent, pitch: Float, volume: Float) {
        level?.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch)
    }

    companion object {
        /** How many blocks wide the pit is, rim included. */
        const val SIDE = 5

        /** Whether [node] would give [base] something it does not have yet. */
        fun isNew(node: Node, base: ItemStack): Boolean = node.weave?.let(Weaves::get)?.isNewTo(base) == true

        /** The floor's height over the pit's bottom, and its width, in blocks. */
        const val FLOOR = 3.0 / 16
        const val WIDTH = 3.0

        // AI-DESIGN: arts-grid
        /** How far from its edges ports and vessels may be, in blocks. */
        const val REACH = 4
        private const val LOOK_TICKS = 20

        /** What escapes from a link, on average once in this many ticks for each pressure it loses. */
        private val WISP = DustParticleOptions(0xE8D890, .45f)
        private const val WISP_TICKS = 16

        /** The middle of [spot] from the pit's lowest corner. */
        fun offset(grid: Grid, spot: Int): Pair<Double, Double> {
            val step = WIDTH / grid.size
            return 1 + (spot % grid.size + .5) * step to 1 + (spot / grid.size + .5) * step
        }
    }
}

/** A head hanging over a pit at [at]: it fills one piece at a time, sending down [speed] units a beat from its [nozzle]. */
data class PitHead(val at: BlockPos, val speed: Int) {
    val middle: Vec3 get() = at.center
    val nozzle: Vec3 get() = Vec3.atBottomCenterOf(at)

    companion object {
        /** How far over the pit's bottom a head may be. Used on a pit it goes to [PLACED_AT]. */
        private val HEIGHTS = 2..4
        const val PLACED_AT = 3

        // AI-DESIGN: arts-pit-head
        /** How many heads over a pit work, and how many pumps stacked on one. */
        const val MOST = 4
        const val PUMPS = 3

        /** The heads over the pit whose lowest corner is [anchor], always in the same order. */
        fun find(level: Level, anchor: BlockPos): List<PitHead> {
            val found = ArrayList<PitHead>()
            for (z in 0 until LatticePitBlockEntity.SIDE) for (x in 0 until LatticePitBlockEntity.SIDE) for (y in HEIGHTS) {
                val at = anchor.offset(x, y, z)
                if (!level.getBlockState(at).`is`(ArtsContent.PIT_HEAD.get())) continue
                found += PitHead(at, 1 + (1..PUMPS).takeWhile { level.getBlockState(at.above(it)).`is`(ArtsContent.PIT_PUMP.get()) }.size)
                if (found.size == MOST) return found
            }
            return found
        }
    }
}

/** Use it with an iron pickaxe to make a cutting edge of it, or with a head to hang that over the block it is used on. */
class LatticePitBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<LatticePitBlockEntity>(properties, { ArtsContent.PIT_BE.get() }) {
    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FLOOR)
    }

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = if (state.getValue(FLOOR)) LOW else RIM

    override fun useItemOn(itemStack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hitResult: BlockHitResult): InteractionResult {
        val be = level.getBlockEntity(pos) as? LatticePitBlockEntity ?: return InteractionResult.PASS
        if (itemStack.`is`(ArtsContent.PIT_HEAD_ITEM.get())) {
            val at = pos.above(PitHead.PLACED_AT)
            if (be.heads().size >= PitHead.MOST) {
                if (player is ServerPlayer) player.sendOverlayMessage(Component.translatable("message.femtocraft.pit.heads", PitHead.MOST))
                return InteractionResult.FAIL
            }
            if (!level.getBlockState(at).canBeReplaced() || !level.mayInteract(player, at)) return InteractionResult.FAIL
            if (!level.isClientSide) {
                level.setBlockAndUpdate(at, ArtsContent.PIT_HEAD.get().defaultBlockState())
                level.playSound(null, at, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, .6f, .9f)
                itemStack.consume(1, player)
            }
            return InteractionResult.SUCCESS
        }
        if (Grids.of(itemStack) == null || be.grid() != null) return InteractionResult.TRY_WITH_EMPTY_HAND
        if (player is ServerPlayer && be.start(player, itemStack)) itemStack.consume(1, player)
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
enum class PitAction { PUT, TAKE, PRESS, RUN, CLEAR }

/** Works on pits for players who click in them (`client/WorldPit`); the server checks everything again. */
object PitHands {
    fun init() = FemtoNetwork.toServer(PitPayload.TYPE, PitPayload.STREAM_CODEC) { payload, context ->
        (context.player() as? ServerPlayer)?.let { act(it, payload.pos, payload.action, payload.spot) }
    }

    /** @return Whether anything came of it. */
    fun act(player: ServerPlayer, pos: BlockPos, action: PitAction, spot: Int): Boolean {
        val level = player.level()
        if (player.isSpectator || !level.isLoaded(pos) || !level.mayInteract(player, pos)) return false
        val pit = level.getBlockEntity(pos) as? LatticePitBlockEntity ?: return false
        if (pit.grid() == null || player.eyePosition.distanceToSqr(pit.center()) > BenchHands.REACH * BenchHands.REACH || !Lattices.mayOpen(player)) return false
        return when (action) {
            PitAction.PUT -> pit.put(player, spot)
            PitAction.TAKE -> pit.take(player, spot)
            PitAction.PRESS -> pit.press(spot)
            PitAction.RUN -> pit.run(player.abilities.instabuild)
            PitAction.CLEAR -> pit.clear(player)
        }
    }
}

data class PitPayload(val pos: BlockPos, val action: PitAction, val spot: Int) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<PitPayload> = TYPE

    companion object {
        @JvmField
        val TYPE: CustomPacketPayload.Type<PitPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath(Femtocraft.ID, "pit"))

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, PitPayload> = StreamCodec.composite(
            BlockPos.STREAM_CODEC, PitPayload::pos,
            ByteBufCodecs.idMapper({ PitAction.entries.getOrElse(it) { PitAction.PUT } }, PitAction::ordinal), PitPayload::action,
            ByteBufCodecs.VAR_INT, PitPayload::spot, ::PitPayload)
    }
}
