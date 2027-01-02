package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.core.ResearchBlockItem
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.phys.Vec3
import java.util.function.Consumer

/** What stands on an atmospheric charging base: [coils], then maybe a capacitor, then maybe an arcing horn. */
data class ChargingPole(val base: BlockPos, val coils: Int, val capped: Boolean, val horned: Boolean) {
    val capacitor: BlockPos? get() = if (capped) base.above(coils + 1) else null
    val horn: BlockPos? get() = if (horned) base.above(coils + 2) else null

    /** The block that is out in the weather and takes the lightning: the horn, or else the capacitor. */
    val tip: BlockPos? get() = horn ?: capacitor

    companion object {
        fun scan(level: BlockGetter, base: BlockPos): ChargingPole {
            var coils = 0
            while (coils < AtmosphericChargingBaseBlockEntity.MAX_COILS && level.getBlockState(base.above(coils + 1)).block is AtmosphericChargingCoilBlock) coils++
            val capped = level.getBlockState(base.above(coils + 1)).block is AtmosphericChargingCapacitorBlock
            val horned = capped && level.getBlockState(base.above(coils + 2)).block is AtmosphericArcingHornBlock
            return ChargingPole(base, coils, capped, horned)
        }
    }
}

/**
 * A Jacob's ladder between two charging poles, shared by both while it burns: [starter] (which shows it to clients) and
 * [partner], from [start] (game time) for [Arcing.DURATION] ticks.
 */
class PowerArc(val starter: AtmosphericChargingBaseBlockEntity, val partner: AtmosphericChargingBaseBlockEntity, val start: Long) {
    fun other(be: AtmosphericChargingBaseBlockEntity) = if (be === starter) partner else starter
}

/**
 * The rules for arcs between charging poles (DECISIONS D22): two poles topped with an [AtmosphericArcingHornBlock], close
 * together with nothing between their horns, now and then have an arc climb between them, which multiplies what both
 * generate while it burns. Harmless, like the lightning.
 */
object Arcing {
    /** The technology a player's team needs before they can put up a horn. */
    @JvmField
    val TECHNOLOGY: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "climbing_arcs")

    // AI-DESIGN: power-arcs
    /** How far apart two horns may be, in blocks. */
    const val RANGE = 6

    /** Ticks for the arc to climb from the bases to the horns, where it snaps and starts over. */
    const val CLIMB = 30
    const val CLIMBS = 3
    const val DURATION = CLIMB * CLIMBS

    /** What the arc adds to each pole, in multiples of what the pole generates by itself. */
    const val SURGE = 15.0

    /** Average ticks between the arcs of a pair of poles. */
    const val INTERVAL = 1200
    const val INTERVAL_RAIN = 600
    const val INTERVAL_STORM = 300

    fun interval(exposed: Boolean, thundering: Boolean): Int = when {
        exposed && thundering -> INTERVAL_STORM
        exposed -> INTERVAL_RAIN
        else -> INTERVAL
    }

    /** Whether an arc that began at [start] still burns at [now]. */
    fun burning(start: Long, now: Long): Boolean = now - start in 0 until DURATION

    /** How far up the poles the arc is, 0 to 1, [age] ticks after it began. */
    fun climb(age: Float): Float = (age % CLIMB) / CLIMB

    fun inRange(a: BlockPos, b: BlockPos): Boolean = (a.x != b.x || a.z != b.z) && a.distSqr(b) <= RANGE * RANGE

    /** Whether nothing solid stands between the horns at [a] and [b]; the poles themselves are not in the way. */
    fun clear(level: Level, a: BlockPos, b: BlockPos): Boolean {
        fun tip(pos: BlockPos) = Vec3(pos.x + .5, pos.y + .95, pos.z + .5)
        fun inPole(pos: BlockPos) = (pos.x == a.x && pos.z == a.z) || (pos.x == b.x && pos.z == b.z)
        return BlockGetter.traverseBlocks<Boolean, Unit>(tip(a), tip(b), Unit, { _, pos ->
            if (inPole(pos) || level.getBlockState(pos).getCollisionShape(level, pos).clip(tip(a), tip(b), pos) == null) null else false
        }, { true })
    }
}

/** The arcing horn: stands on the capacitor of a charging pole and lets it arc with another ([Arcing]). */
class AtmosphericArcingHornBlock(properties: BlockBehaviour.Properties) : AtmosphericAddonBlock(properties, box(2.0, 0.0, 2.0, 14.0, 14.0, 14.0)) {
    override fun supports(addon: AtmosphericAddonBlock): Boolean = false
    override fun standsOnBase(): Boolean = false
}

/** Places the horn, once the player's team has researched [Arcing.TECHNOLOGY]. */
class ArcingHornItem(block: Block, properties: Properties) : ResearchBlockItem(block, properties, Arcing.TECHNOLOGY) {
    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        builder.accept(Component.translatable("tooltip.femtocraft.arcing_horn.use", Arcing.RANGE).withStyle(ChatFormatting.GRAY))
        super.appendHoverText(stack, context, display, builder, flag)
    }
}
