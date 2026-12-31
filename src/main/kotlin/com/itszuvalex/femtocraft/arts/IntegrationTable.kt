package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveRegistry
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.power.FragPowerStorage
import com.itszuvalex.femtocraft.power.FragWirelessPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.addWirelessLeaf
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.team.Research
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Inventory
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
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import java.util.Optional

/** What an integration table is doing, or what it waits for. */
enum class TableStatus {
    EMPTY,

    /** Nothing can be made of what is on it. */
    USELESS,
    NO_CATALYSTS,
    NO_MICROSTRUCTURES,
    NO_NANITES,
    NO_POWER,

    /** It can start. */
    READY,
    WORKING,
}

/** An integration under way. @param tick How many of its ticks are done. */
data class TableRun(val integration: Identifier, val tick: Int = 0) {
    companion object {
        @JvmField
        val CODEC: Codec<TableRun> = RecordCodecBuilder.create { i ->
            i.group(Identifier.CODEC.fieldOf("integration").forGetter(TableRun::integration), Codec.INT.fieldOf("tick").forGetter(TableRun::tick)).apply(i, ::TableRun)
        }
    }
}

/**
 * What a table's screen shows.
 *
 * @param integration The one under way or chosen.
 * @param options How many can be made of the item.
 * @param tick Of the run; -1 if there is none.
 * @param catalysts For each of the integration's, whether there is one.
 */
data class TableView(
    val status: TableStatus = TableStatus.EMPTY, val integration: Optional<Identifier> = Optional.empty(), val options: Int = 0, val tick: Int = -1,
    val catalysts: List<Boolean> = emptyList(), val microstructures: Map<Identifier, Int> = emptyMap(), val nanites: Map<String, Int> = emptyMap(),
    val stability: Stability = Stability(),
) {
    companion object {
        private val AMOUNTS: Codec<Map<String, Int>> = Codec.unboundedMap(Codec.STRING, Codec.INT)

        @JvmField
        val CODEC: Codec<TableView> = RecordCodecBuilder.create { i ->
            i.group(
                Codec.INT.xmap({ TableStatus.entries.getOrElse(it) { TableStatus.EMPTY } }, { it.ordinal }).fieldOf("status").forGetter(TableView::status),
                Identifier.CODEC.optionalFieldOf("integration").forGetter(TableView::integration),
                Codec.INT.fieldOf("options").forGetter(TableView::options),
                Codec.INT.fieldOf("tick").forGetter(TableView::tick),
                Codec.BOOL.listOf().fieldOf("catalysts").forGetter(TableView::catalysts),
                Codec.unboundedMap(Identifier.CODEC, Codec.INT).fieldOf("microstructures").forGetter(TableView::microstructures),
                AMOUNTS.fieldOf("nanites").forGetter(TableView::nanites),
                Stability.CODEC.fieldOf("stability").forGetter(TableView::stability),
            ).apply(i, ::TableView)
        }
    }
}

/**
 * Where the arts come together (DECISIONS D30): it makes [Integration]s of the item on it, with the catalysts on
 * [CatalystStandBlockEntity]s within [STAND_RADIUS] blocks, microstructures from [MicrostructureStore]s within
 * [VESSEL_RADIUS], power from the wireless network and nanites from hosts and hives of its owner's team nearby
 * ([NaniteSources]). It spends them evenly and waits whenever something runs short; taking the item away ends the run.
 *
 * At the end of each phase it may slip, as [Stability] makes likely: the catalysts are used up for nothing, and if it
 * slips monumentally the item is destroyed as well. A table that is steady enough never slips.
 */
class IntegrationTableBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(ArtsContent.TABLE_BE.get(), pos, state), Owned {
    override val ownership = FragOwner()

    @JvmField
    val slot = object : ItemStorageArray(1, { itemChanged() }) {
        override fun maxStackSize(index: Int): Int = 1
        override fun canInsert(index: Int, stack: IItemStack): Boolean =
            level?.let { Integrations.REGISTRY.of(it.registryAccess()).isInput(stack.toMinecraft()) } != false
    }

    @JvmField
    val battery: IBattery = PowerBattery(BATTERY_SIZE) { markDirty() }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { POWER_RATE })

    var run: TableRun? = null
        private set

    /** The item the run is on. */
    private var runItem: ItemStack = ItemStack.EMPTY

    /** What a player chose to make, while the item allows it. */
    var chosen: Identifier? = null
        private set

    var view = TableView()
        private set
    private var options: List<Identifier> = emptyList()
    private var surroundings = Surroundings()

    /** Where chance comes from: a number from 0 to 1. Tests set it. */
    var roll: () -> Double = { level!!.random.nextDouble() }

    /** What clients see: the item, and while it works, the stands and vessels it uses. */
    var shown: ItemStack = ItemStack.EMPTY
        private set
    var drawsOn: List<BlockPos> = emptyList()
        private set

    private class Surroundings(
        val stands: List<CatalystStandBlockEntity> = emptyList(), val stores: List<MicrostructureStore> = emptyList(),
        val hives: List<HiveBlockEntity> = emptyList(), val crystals: Int = 0,
    ) {
        fun offered(): List<ItemStack> = stands.map { if (it.isRemoved) ItemStack.EMPTY else it.stack() }

        /** Each once, also when two ports reach the same wall. */
        private val slots = stores.flatMap { it.slots }.distinctBy { it.tank }

        fun amount(kind: Identifier): Int = slots.sumOf { if (it.owner.isRemoved) 0 else it.tank[kind] }

        /** The kinds in vessels, which disturb the work if they are not needed; drawers keep theirs shut away. */
        fun loose(): Set<Identifier> = slots.filter { it.owner is VesselBlockEntity && !it.owner.isRemoved && it.tank.amount > 0 }.mapNotNullTo(HashSet()) { it.tank.kind }

        fun drain(kind: Identifier, amount: Int) {
            var left = amount
            for (slot in slots) if (left > 0 && !slot.owner.isRemoved) left -= slot.tank.drain(kind, left)
        }
    }

    init {
        fragList.addInternalFragment(ownership)
        fragList.addInternalFragment(FragData("Table", FragData.LEVEL_AND_DESCRIPTION, ::save, ::load))
        fragList.addInternalFragment(FragDropInventory(slot))
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.integration_table"), { id, inv, _ -> IntegrationTableMenu(id, inv, this) }))
    }

    private fun save(scope: NBTSerializationScope, output: ValueOutput) {
        if (scope == NBTSerializationScope.DESCRIPTION) {
            if (!shown.isEmpty) output.store("Item", ItemStack.CODEC, shown)
            if (drawsOn.isNotEmpty()) output.store("DrawsOn", BlockPos.CODEC.listOf(), drawsOn)
            return
        }
        slot.serialize(output.child("Slot"))
        run?.let { output.store("Run", TableRun.CODEC, it) }
        chosen?.let { output.store("Chosen", Identifier.CODEC, it) }
    }

    private fun load(scope: NBTSerializationScope, input: ValueInput) {
        if (scope == NBTSerializationScope.DESCRIPTION) {
            shown = input.read("Item", ItemStack.CODEC).orElse(ItemStack.EMPTY)
            drawsOn = input.read("DrawsOn", BlockPos.CODEC.listOf()).orElse(emptyList())
            return
        }
        slot.deserialize(input.childOrEmpty("Slot"))
        run = input.read("Run", TableRun.CODEC).orElse(null)
        runItem = stack().copy()
        shown = runItem
        chosen = input.read("Chosen", Identifier.CODEC).orElse(null)
    }

    fun stack(): ItemStack = slot.get(0).toMinecraft()

    private fun itemChanged() {
        if (run != null && !ItemStack.matches(stack(), runItem)) run = null
        if (stack().isEmpty) chosen = null
        shown = stack().copy()
        if (level != null) showUse()
    }

    /** Sends clients the item and what the run draws on now. */
    private fun showUse() {
        drawsOn = usedNow()
        sync()
    }

    /** The stands and vessels that what is being made draws on. */
    private fun usedNow(): List<BlockPos> {
        val integration = integration()?.takeIf { run != null } ?: return emptyList()
        return matched(integration).mapNotNull { i -> i?.let { surroundings.stands[it].blockPos } } +
            surroundings.stores.filter { store -> store.slots.any { it.tank.kind in integration.microstructures.keys && it.tank.amount > 0 } }.map { it.pos }
    }

    override fun onPlaced(placer: LivingEntity?, stack: ItemStack) {
        if (placer is Player && isServer) ownership.claim(placer.uuid)
    }

    private fun rules(): Integrations? = level?.registryAccess()?.let(Integrations.REGISTRY::of)

    /** What is being made, or would be. */
    fun integration(): Integration? = (run?.integration ?: chosen?.takeIf { it in options } ?: options.firstOrNull())?.let { rules()?.get(it) }

    /** For each catalyst, the index of the stand that has it. */
    private fun matched(integration: Integration): List<Int?> =
        Integrations.match(integration.catalysts, surroundings.offered()) { ingredient, item -> !item.isEmpty && ingredient.test(item) }

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        if (level.gameTime % LOOK_TICKS == 0L) look(level)
        step(level)
    }

    /** Looks around for what it can use, and works out what can be made. */
    fun look(level: ServerLevel) {
        if (stack().isEmpty) {
            surroundings = Surroundings()
            options = emptyList()
            view = TableView()
            return
        }
        val stands = ArrayList<CatalystStandBlockEntity>()
        val stores = ArrayList<MicrostructureStore>()
        var crystals = 0
        val r = VESSEL_RADIUS
        for (at in BlockPos.betweenClosed(blockPos.offset(-r, -r, -r), blockPos.offset(r, r, r))) {
            if (!level.isLoaded(at)) continue
            val state = level.getBlockState(at)
            val near = at.distChessboard(blockPos) <= STAND_RADIUS
            if (near && state.`is`(ArtsContent.STEADIES)) crystals++
            MicrostructureStore.at(level, at, state)?.let(stores::add)
            if (near && state.hasBlockEntity()) (level.getBlockEntity(at) as? CatalystStandBlockEntity)?.let(stands::add)
        }
        val team = ownership.team()
        val hives = HiveRegistry.forTeam(team).map { it.pos }
            .filter { it.dimension() == level.dimension() && it.pos().closerThan(blockPos, HIVE_RADIUS) && level.isLoaded(it.pos()) }
            .mapNotNull { level.getBlockEntity(it.pos()) as? HiveBlockEntity }
        surroundings = Surroundings(stands, stores, hives, crystals)
        val research = team?.let(ItszuLib.TEAMS.state::team)?.get(Research.TYPE)
        val tree = TechTree.of(level.registryAccess())
        options = rules()?.options(stack(), surroundings.offered().filter { !it.isEmpty }) { id -> research != null && tree.isResearched(id, research) }.orEmpty()
        show(level)
    }

    /** Brings [view], and what clients see, up to date. */
    private fun show(level: ServerLevel) {
        if (usedNow() != drawsOn) showUse()
        val integration = integration()
        if (integration == null) {
            view = TableView(if (stack().isEmpty) TableStatus.EMPTY else TableStatus.USELESS)
            return
        }
        view = TableView(
            missing(level, integration) ?: if (run != null) TableStatus.WORKING else TableStatus.READY,
            Optional.of(run?.integration ?: chosen?.takeIf { it in options } ?: options.first()), options.size, run?.tick ?: -1,
            matched(integration).map { it != null }, integration.microstructures.mapValues { surroundings.amount(it.key) },
            integration.nanites.mapValues { available(level, it.key) }, stability(integration),
        )
    }

    private fun available(level: ServerLevel, archetype: String): Int =
        ownership.team()?.let { NaniteSources.available(level, blockPos, it, archetype, surroundings.hives) } ?: 0

    fun stability(integration: Integration): Stability = Stability(
        integration.instability,
        surroundings.loose().count { it !in integration.microstructures },
        surroundings.offered().withIndex().count { (i, item) -> !item.isEmpty && i !in matched(integration) },
        Weaves.of(stack()).size, surroundings.crystals, surroundings.hives.count { it.core()?.isUnfounded == false },
    )

    /**
     * What it is short of for the next tick, or before it starts; null for nothing. Power and nanites come as it goes, so
     * those only have to last for the next tick.
     */
    private fun missing(level: ServerLevel, integration: Integration): TableStatus? {
        val tick = run?.tick ?: 0
        val total = integration.ticks
        fun next(cost: Int) = Integrations.due(cost, tick + 1, total) - Integrations.due(cost, tick, total)
        return when {
            matched(integration).any { it == null } -> TableStatus.NO_CATALYSTS
            integration.microstructures.any { (kind, n) -> surroundings.amount(kind) < if (run == null) n else next(n) } -> TableStatus.NO_MICROSTRUCTURES
            battery.storage() < next(integration.power) -> TableStatus.NO_POWER
            integration.nanites.any { (archetype, n) -> next(n).let { it > 0 && available(level, archetype) < it } } -> TableStatus.NO_NANITES
            else -> null
        }
    }

    /** Starts making what is chosen. @return Whether it did. */
    fun start(level: ServerLevel): Boolean {
        if (run != null) return false
        look(level)
        if (view.status != TableStatus.READY) return false
        val id = view.integration.orElse(null) ?: return false
        run = TableRun(id)
        runItem = stack().copy()
        show(level)
        level.playSound(null, blockPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .8f, 1.6f)
        return true
    }

    fun stop() {
        if (run == null) return
        run = null
        (level as? ServerLevel)?.let(::look)
    }

    /** Chooses the next option, or with -1 the one before. */
    fun cycle(by: Int) {
        if (run != null || options.isEmpty()) return
        val now = options.indexOf(chosen?.takeIf { it in options } ?: options.first())
        chosen = options[Math.floorMod(now + by, options.size)]
        markDirty()
        (level as? ServerLevel)?.let(::show)
    }

    /** One tick of the run. */
    fun step(level: ServerLevel) {
        val now = run ?: return
        val integration = rules()?.get(now.integration)?.takeIf { it.takes(stack()) } ?: return stop()
        // Loaded with a run and not looked around yet.
        if (surroundings.stands.isEmpty() && integration.catalysts.isNotEmpty()) look(level)
        val short = missing(level, integration)
        view = view.copy(status = short ?: TableStatus.WORKING, tick = now.tick)
        if (short != null) return
        val total = integration.ticks
        fun next(cost: Int) = Integrations.due(cost, now.tick + 1, total) - Integrations.due(cost, now.tick, total)
        for ((archetype, n) in integration.nanites) if (next(n) > 0) {
            NaniteSources.draw(level, blockPos, ownership.team() ?: return, NaniteStack(archetype, next(n)), surroundings.hives)
        }
        for ((kind, n) in integration.microstructures) if (next(n) > 0) surroundings.drain(kind, next(n))
        battery.setStorage(battery.storage() - next(integration.power))
        run = now.copy(tick = now.tick + 1)
        markDirty()
        if (now.tick + 1 == integration.phaseAt(now.tick).second) endPhase(level, integration, now.tick + 1 >= total)
    }

    private fun endPhase(level: ServerLevel, integration: Integration, last: Boolean) {
        look(level)
        val instability = stability(integration).instability
        when {
            roll() < Integrations.slipChance(instability, integration.phases.size) -> slip(level, integration, roll() < Integrations.ruinShare(instability))
            last -> finish(level, integration)
            else -> level.playSound(null, blockPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, .8f)
        }
    }

    private fun useCatalysts(level: ServerLevel, integration: Integration) {
        for (i in matched(integration)) {
            val stand = surroundings.stands[i ?: continue]
            stand.consume()
            FemtoParticles.naniteFlow(level, stand.blockPos.center.add(0.0, .5, 0.0), blockPos.above().center, COLOR, 10)
        }
    }

    /** Puts [stack] on the table in place of what was there, which ends the run. */
    private fun replace(stack: ItemStack) {
        run = null
        slot.setSlot(0, if (stack.isEmpty) IItemStack.Empty else IItemStack.of(stack))
    }

    private fun finish(level: ServerLevel, integration: Integration) {
        useCatalysts(level, integration)
        val made = integration.make(stack())
        replace(made)
        FemtoParticles.naniteBurst(level, blockPos.above().center, Microstructures.REGISTRY.of(level.registryAccess()).mix(integration.microstructures, COLOR), 40)
        level.playSound(null, blockPos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, .8f, 1.3f)
        tell(level, Component.translatable("message.femtocraft.integration.done", made.hoverName))
        look(level)
    }

    private fun slip(level: ServerLevel, integration: Integration, monumental: Boolean) {
        val name = stack().hoverName
        useCatalysts(level, integration)
        replace(if (monumental) ItemStack.EMPTY else stack())
        val at = blockPos.above().center
        FemtoParticles.naniteBurst(level, at, 0xFF5030, if (monumental) 80 else 30)
        level.sendParticles(if (monumental) ParticleTypes.EXPLOSION else ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, if (monumental) 3 else 12, .2, .2, .2, .02)
        level.playSound(null, blockPos, if (monumental) SoundEvents.GENERIC_EXPLODE.value() else SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1f, if (monumental) 1.3f else .7f)
        tell(level, Component.translatable("message.femtocraft.integration.${if (monumental) "ruined" else "slipped"}", name))
        look(level)
    }

    private fun tell(level: ServerLevel, message: Component) {
        for (player in level.players()) if (ownership.canAccess(player) && player.distanceToSqr(blockPos.center) < TELL_RADIUS * TELL_RADIUS) player.sendOverlayMessage(message)
    }

    /** Motes from what it uses to the item, and a swarm around that. */
    override fun clientTick() {
        val level = level ?: return
        if (drawsOn.isEmpty()) return
        val random = level.random
        val item = blockPos.above().center.subtract(0.0, .2, 0.0)
        // Few enough to leave the item in sight.
        if (random.nextInt(4) == 0) FemtoParticles.show(level, FemtoParticles.orbiting(random, AABB.ofSize(item, .5, .5, .5)), COLOR)
        for (at in drawsOn) if (random.nextInt(4) == 0) {
            val be = level.getBlockEntity(at)
            val color = (be as? VesselBlockEntity)?.tank?.kind?.let { Microstructures.REGISTRY.of(level.registryAccess()).color(it) } ?: COLOR
            FemtoParticles.show(level, FemtoParticles.flowing(random, at.center.add(0.0, if (be is VesselBlockEntity) .2 else .5, 0.0), item), color)
        }
        if (random.nextInt(40) == 0) level.playLocalSound(blockPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, .7f, 1.5f, false)
    }

    companion object {
        val COLOR = NaniteArchetypes.ARCHIVE.color

        // AI-DESIGN: arts-numbers
        const val STAND_RADIUS = 3
        const val VESSEL_RADIUS = 4
        const val HIVE_RADIUS = 16.0
        const val BATTERY_SIZE = 10_000.0
        const val POWER_RATE = 50.0
        private const val LOOK_TICKS = 20
        private const val TELL_RADIUS = 16.0
    }
}

class IntegrationTableBlock(properties: BlockBehaviour.Properties) : FemtoEntityBlock<IntegrationTableBlockEntity>(properties, { ArtsContent.TABLE_BE.get() }) {
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = SHAPE

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        // The touch that makes a table: a button still held must not open its screen.
        if (player.isShiftKeyDown) return InteractionResult.PASS
        val be = level.getBlockEntity(pos) as? IntegrationTableBlockEntity ?: return InteractionResult.PASS
        if (!level.isClientSide) {
            if (!be.ownership.canAccess(player)) {
                player.sendOverlayMessage(Component.translatable("message.femtocraft.table.not_yours"))
                return InteractionResult.FAIL
            }
            be.ownership.claim(player.uuid)
        }
        return super.useWithoutItem(state, level, pos, player, hitResult)
    }

    companion object {
        private val SHAPE: VoxelShape = net.minecraft.world.phys.shapes.Shapes.or(box(1.0, 0.0, 1.0, 15.0, 4.0, 15.0), box(4.0, 4.0, 4.0, 12.0, 10.0, 12.0), box(0.0, 10.0, 0.0, 16.0, 14.0, 16.0))
    }
}

/** The table's menu: its item, what it makes of it and what that takes. */
class IntegrationTableMenu(containerId: Int, inventory: Inventory, be: IntegrationTableBlockEntity?) :
    FemtoMenu<IntegrationTableBlockEntity>(ArtsContent.TABLE_MENU.get(), containerId, inventory, be) {
    /** Client copy. */
    var view = TableView()
        private set

    @JvmField
    val battery = syncEnergy { be?.battery }

    init {
        addStorageSlots(be?.slot ?: IItemStorage.Empty, SLOT_X, SLOT_Y)
        addPlayerInventorySlots(inventory, INVENTORY_X, INVENTORY_Y)
        addSync(MenuSync({ be?.view ?: TableView() }, { view = it }, ByteBufCodecs.fromCodecWithRegistries(TableView.CODEC)))
    }

    /** What is in the slot now. */
    fun stack(): ItemStack = blockEntity?.stack() ?: ItemStack.EMPTY

    override fun stillValid(player: Player): Boolean =
        super.stillValid(player) && (player.level().isClientSide || blockEntity?.ownership?.canAccess(player) != false)

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val be = blockEntity ?: return false
        val level = player.level() as? ServerLevel ?: return false
        when (action) {
            ACTION_START -> if (be.run == null) be.start(level) else be.stop()
            ACTION_CYCLE -> be.cycle(if (data < 0) -1 else 1)
            else -> return false
        }
        return true
    }

    companion object {
        /** Starts, or stops what is under way. */
        const val ACTION_START = 0
        const val ACTION_CYCLE = 1
        const val SLOT_X = 9
        const val SLOT_Y = 19
        const val INVENTORY_X = 24
        const val INVENTORY_Y = 158
    }
}
