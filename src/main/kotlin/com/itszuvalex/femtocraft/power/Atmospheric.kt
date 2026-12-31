package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.menu.EnergyView
import com.itszuvalex.itszulib.menu.MenuSyncs
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.ScheduledTickAccess
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * What can be stacked on an atmospheric charging base (the 1.7.10 alpha's `IAtmosphericChargingAddon`): coils, the
 * capacitor that caps the pole and the arcing horn on top of that.
 */
abstract class AtmosphericAddonBlock(properties: BlockBehaviour.Properties, private val shape: VoxelShape) : Block(properties) {
    /** Whether [addon] may stand on this one. */
    abstract fun supports(addon: AtmosphericAddonBlock): Boolean

    /** Whether this may stand right on the base. */
    open fun standsOnBase(): Boolean = true

    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape = shape

    /** On the base or an addon that supports more, with air on all four sides (as in the alpha). */
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean {
        val below = level.getBlockState(pos.below()).block
        val supported = (below is AtmosphericChargingBaseBlock && standsOnBase()) || (below is AtmosphericAddonBlock && below.supports(this))
        return supported && HORIZONTAL.all { level.getBlockState(pos.relative(it)).isAir }
    }

    override fun updateShape(
        state: BlockState,
        level: LevelReader,
        ticks: ScheduledTickAccess,
        pos: BlockPos,
        directionToNeighbour: Direction,
        neighbourPos: BlockPos,
        neighbourState: BlockState,
        random: RandomSource,
    ): BlockState {
        if (!state.canSurvive(level, pos)) ticks.scheduleTick(pos, this, 1)
        return super.updateShape(state, level, ticks, pos, directionToNeighbour, neighbourPos, neighbourState, random)
    }

    /** Breaks (dropping itself) once it can no longer stand, as the alpha's did. */
    override fun tick(state: BlockState, level: ServerLevel, pos: BlockPos, random: RandomSource) {
        if (!state.canSurvive(level, pos)) level.destroyBlock(pos, true)
    }

    override fun animateTick(state: BlockState, level: Level, pos: BlockPos, random: RandomSource) {
        val box = shape.bounds()
        level.addParticle(com.itszuvalex.femtocraft.core.FemtoParticles.power(ConduitTier.CRYSTAL.particleColor),
            pos.x + box.minX + random.nextDouble() * box.xsize, pos.y + box.minY + random.nextDouble() * box.ysize, pos.z + box.minZ + random.nextDouble() * box.zsize,
            0.0, 0.0, 0.0)
    }

    companion object {
        val HORIZONTAL = listOf(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST)
    }
}

/**
 * A coil: 0.1 DE a tick (the alpha's value). A pole takes at most [AtmosphericChargingBaseBlockEntity.MAX_COILS] coils;
 * only a capacitor goes above the last.
 */
class AtmosphericChargingCoilBlock(properties: BlockBehaviour.Properties) : AtmosphericAddonBlock(properties, box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0)) {
    override fun supports(addon: AtmosphericAddonBlock): Boolean = addon !is AtmosphericArcingHornBlock

    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean =
        super.canSurvive(state, level, pos) && coilsBelow(level, pos) < AtmosphericChargingBaseBlockEntity.MAX_COILS

    companion object {
        const val POWER_PER_TICK = 0.1

        /** The coils stacked directly under [pos]. */
        fun coilsBelow(level: LevelReader, pos: BlockPos): Int {
            var n = 0
            while (n <= AtmosphericChargingBaseBlockEntity.MAX_COILS && level.getBlockState(pos.below(n + 1)).block is AtmosphericChargingCoilBlock) n++
            return n
        }
    }
}

/**
 * The capacitor that caps the pole: adds a share of the coils' power below it (the alpha's 20%, 40% in rain, 80% in a
 * thunderstorm; rain and storm only count where the capacitor is out in the weather), and in a thunderstorm draws
 * lightning onto itself for a burst ([AtmosphericChargingBaseBlockEntity.STRIKE_POWER]). Only an
 * [AtmosphericArcingHornBlock] stands on it.
 */
class AtmosphericChargingCapacitorBlock(properties: BlockBehaviour.Properties) : AtmosphericAddonBlock(properties, box(2.0, 0.0, 2.0, 14.0, 14.0, 14.0)) {
    override fun supports(addon: AtmosphericAddonBlock): Boolean = addon is AtmosphericArcingHornBlock

    companion object {
        const val MULTIPLIER = 0.2
        const val MULTIPLIER_RAIN = 0.4
        const val MULTIPLIER_STORM = 0.8
    }
}

/**
 * The atmospheric charging base (the 1.7.10 alpha's, micro tier): sums the power of the addons stacked on it (up to
 * [MAX_COILS] coils, and a capacitor on top) into its battery, a producer on the wireless and wired power networks. Two bases may not stand side by
 * side. During a thunderstorm a capped pole out in the weather is struck by lightning now and then (about once every
 * [STRIKE_CHANCE] ticks): the bolt lands on the pole's top, harms nothing and sets no fire, and gives
 * [STRIKE_POWER]. Two poles with arcing horns, close together, have arcs between them ([Arcing]).
 */
class AtmosphericChargingBaseBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PowerContent.ATMOSPHERIC_BASE_BE.get(), pos, state) {
    @JvmField
    val battery = PowerBattery(POWER_STORAGE) { markDirty() }

    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER, rate = { LEAF_TRANSFER_RATE })

    private var fraction = 0.0

    /** Updated every tick, for the screen. */
    var coils = 0
        private set
    var capped = false
        private set
    var powerPerTick = 0.0
        private set
    var strikes = 0
        private set
    var arcs = 0
        private set

    /** Other horned poles this one can arc with, counted once a second for the screen. */
    var partners = 0
        private set

    /** The arc burning between this pole and another; not saved. */
    var arc: PowerArc? = null
        private set

    /** An arc for clients to draw, from this pole to the one on the base at [partner]. */
    data class ShownArc(val partner: BlockPos, val start: Long)

    /** Client side: the arc this pole started. */
    var shownArc: ShownArc? = null
        private set

    init {
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addFragment(FragDerivedColor { parentColor(this, leaf) })
        fragList.addFragment(FragWiredPowerLeafNode({ battery }, PowerStorageNodeType.PRODUCER) { LEAF_TRANSFER_RATE })
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.atmospheric_charging_base"), { id, inv, _ -> AtmosphericChargingBaseMenu(id, inv, this) }))
        fragList.addInternalFragment(FragData("Atmospheric", FragData.LEVEL, { _, o ->
            o.putDouble("Fraction", fraction)
            o.putInt("Strikes", strikes)
            o.putInt("Arcs", arcs)
        }, { _, i ->
            fraction = i.getDoubleOr("Fraction", 0.0)
            strikes = i.getIntOr("Strikes", 0)
            arcs = i.getIntOr("Arcs", 0)
        }))
        fragList.addInternalFragment(FragData("Arc", setOf(NBTSerializationScope.DESCRIPTION), { _, o ->
            arc?.takeIf { it.starter === this }?.let {
                o.putLong("Partner", it.partner.blockPos.asLong())
                o.putLong("Start", it.start)
            }
        }, { _, i ->
            shownArc = i.getLong("Partner").map { ShownArc(BlockPos.of(it), i.getLongOr("Start", 0)) }.orElse(null)
        }))
    }

    /** What stands on the base now. */
    fun pole(): ChargingPole = ChargingPole.scan(level!!, blockPos)

    /** The top of a capped pole: where lightning lands. */
    fun tipPos(): BlockPos? = pole().tip

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        val pole = pole()
        coils = pole.coils
        capped = pole.capped
        val coilPower = coils * AtmosphericChargingCoilBlock.POWER_PER_TICK
        val top = pole.tip
        val exposed = top != null && level.isRainingAt(top.above())
        powerPerTick = coilPower + if (top == null) 0.0 else coilPower * when {
            exposed && level.isThundering -> AtmosphericChargingCapacitorBlock.MULTIPLIER_STORM
            exposed -> AtmosphericChargingCapacitorBlock.MULTIPLIER_RAIN
            else -> AtmosphericChargingCapacitorBlock.MULTIPLIER
        }
        tickArc(level, pole, exposed)
        if (arc != null) powerPerTick *= 1 + Arcing.SURGE
        fraction += powerPerTick
        if (fraction >= 1.0) {
            val whole = kotlin.math.floor(fraction)
            battery.fill(whole)
            fraction -= whole
        }
        if (top != null && exposed && level.isThundering && level.random.nextInt(STRIKE_CHANCE) == 0) strike(level, top)
    }

    /** Ends an arc that is over or lost a pole, or starts one now and then with another horned pole nearby. */
    private fun tickArc(level: ServerLevel, pole: ChargingPole, exposed: Boolean) {
        val burning = arc
        if (burning != null) {
            val other = burning.other(this)
            val age = level.gameTime - burning.start
            when {
                !Arcing.burning(burning.start, level.gameTime) || !pole.horned || other.isRemoved || !other.pole().horned -> {
                    endArc()
                    if (other.arc === burning) other.endArc()
                }
                burning.starter === this && age % Arcing.CLIMB == 0L -> crackle(level, pole)
            }
        }
        if (!pole.horned) {
            partners = 0
            return
        }
        if (level.gameTime % PARTNER_CHECK_TICKS == 0L) partners = findPartners(level, pole).size
        // Either pole of a pair may start its arc, so each tries half as often.
        if (arc == null && level.random.nextInt(2 * Arcing.interval(exposed, level.isThundering)) == 0) {
            val free = findPartners(level, pole).filter { it.arc == null }
            if (free.isNotEmpty()) startArc(level, free[level.random.nextInt(free.size)])
        }
    }

    /** The horned poles in reach of this one, with nothing between the horns. Loads no chunks. */
    fun findPartners(level: ServerLevel, pole: ChargingPole = pole()): List<AtmosphericChargingBaseBlockEntity> {
        val horn = pole.horn ?: return emptyList()
        val chunks = net.minecraft.core.SectionPos.blockToSectionCoord(horn.x - Arcing.RANGE)..net.minecraft.core.SectionPos.blockToSectionCoord(horn.x + Arcing.RANGE)
        val chunksZ = net.minecraft.core.SectionPos.blockToSectionCoord(horn.z - Arcing.RANGE)..net.minecraft.core.SectionPos.blockToSectionCoord(horn.z + Arcing.RANGE)
        return chunks.flatMap { x -> chunksZ.mapNotNull { z -> level.chunkSource.getChunkNow(x, z) } }
            .flatMap { it.blockEntities.values.filterIsInstance<AtmosphericChargingBaseBlockEntity>() }
            .filter { it !== this && !it.isRemoved }
            .filter { other -> other.pole().horn?.let { Arcing.inRange(horn, it) && Arcing.clear(level, horn, it) } == true }
            .sortedBy { it.blockPos }
    }

    /** Strikes an arc between this pole and [partner]'s. */
    fun startArc(level: ServerLevel, partner: AtmosphericChargingBaseBlockEntity) {
        val started = PowerArc(this, partner, level.gameTime)
        for (be in listOf(this, partner)) {
            be.arc = started
            be.arcs++
            be.markDirty()
        }
        sync()
        crackle(level, pole())
    }

    private fun endArc() {
        val ended = arc ?: return
        arc = null
        if (ended.starter === this) sync()
    }

    private fun crackle(level: ServerLevel, pole: ChargingPole) {
        level.playSound(null, pole.tip ?: blockPos, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.BLOCKS, .3f, 1.6f + level.random.nextFloat() * .3f)
    }

    /**
     * Strikes the pole's tip at [top] with a harmless bolt (visual only: no fire, no damage) and stores its power.
     */
    fun strike(level: ServerLevel, top: BlockPos) {
        val bolt = EntityType.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED) ?: return
        bolt.setVisualOnly(true)
        bolt.snapTo(Vec3(top.x + 0.5, top.y + CAPACITOR_HEIGHT, top.z + 0.5))
        level.addFreshEntity(bolt)
        battery.fill(STRIKE_POWER)
        strikes++
        markDirty()
    }

    companion object {
        /**
         * The alpha's base held 250 DE; it holds enough here for a lightning strike.
         */
        const val POWER_STORAGE = 2500.0
        const val LEAF_TRANSFER_RATE = 20.0

        /** The alpha's `maxAddonsSupported`, counting coils: the capacitor may still cap the pole above the last. */
        const val MAX_COILS = 10

        private const val PARTNER_CHECK_TICKS = 20

        // AI-DESIGN: lightning
        const val STRIKE_POWER = 1000.0

        /** One in this many ticks, during a thunderstorm: about once a minute. */
        const val STRIKE_CHANCE = 1200

        /** The capacitor's or horn's top, in blocks above its base. */
        const val CAPACITOR_HEIGHT = 14.0 / 16.0
    }
}

class AtmosphericChargingBaseBlock(properties: BlockBehaviour.Properties) :
    FemtoEntityBlock<AtmosphericChargingBaseBlockEntity>(properties, { PowerContent.ATMOSPHERIC_BASE_BE.get() }) {
    /** Not beside another base (as in the alpha). */
    override fun canSurvive(state: BlockState, level: LevelReader, pos: BlockPos): Boolean =
        AtmosphericAddonBlock.HORIZONTAL.none { level.getBlockState(pos.relative(it)).block is AtmosphericChargingBaseBlock }
}

/**
 * The atmospheric charging base's menu: battery, coils, whether the pole is capped, power per tick, strikes taken, other poles it can arc
 * with and arcs so far.
 */
class AtmosphericChargingBaseMenu(containerId: Int, inventory: Inventory, be: AtmosphericChargingBaseBlockEntity?) :
    FemtoMenu<AtmosphericChargingBaseBlockEntity>(PowerContent.ATMOSPHERIC_BASE_MENU.get(), containerId, inventory, be) {
    @JvmField
    var battery = EnergyView()

    var coils = 0
    var capped = false
    var powerPerTick = 0.0
    var strikes = 0
    var horned = false
    var partners = 0
    var arcs = 0

    init {
        addPlayerInventorySlots(inventory)
        battery = syncEnergy { be?.battery }
        addSync(MenuSyncs.int({ be?.coils ?: 0 }, { coils = it }))
        addSync(MenuSyncs.boolean({ be?.capped ?: false }, { capped = it }))
        addSync(MenuSyncs.double({ be?.powerPerTick ?: 0.0 }, { powerPerTick = it }))
        addSync(MenuSyncs.int({ be?.strikes ?: 0 }, { strikes = it }))
        addSync(MenuSyncs.boolean({ be?.pole()?.horned ?: false }, { horned = it }))
        addSync(MenuSyncs.int({ be?.partners ?: 0 }, { partners = it }))
        addSync(MenuSyncs.int({ be?.arcs ?: 0 }, { arcs = it }))
    }
}
