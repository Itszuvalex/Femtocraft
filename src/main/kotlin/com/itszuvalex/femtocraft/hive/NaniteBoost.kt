package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.neoforged.neoforge.common.util.ValueIOSerializable
import kotlin.math.ceil

/**
 * Nanites a machine can use to work faster but does not need (DECISIONS D29): a small tank of one archetype. Each job takes
 * the nanites for its length up front, one for every [NANITE_TICKS] ticks of work, and then runs at [SPEED]. The hive the
 * machine is linked to changes both ([TalentStats.NANITE_COST], [TalentStats.WORK_SPEED]). Without enough nanites a job
 * runs as it always did and uses none.
 */
class NaniteBoost(val archetype: String, private val onChanged: Runnable) : ValueIOSerializable {
    @JvmField
    val tank = NaniteTank(CAPACITY, onChanged) { _, stack -> stack.archetype.equals(archetype, ignoreCase = true) }

    /** What is left of the last nanite, from 0 to 1. */
    var credit = 0.0
        private set

    /**
     * Pays for a job of [ticks] ticks with the hive's [cost] (1 is the usual) and [speed].
     *
     * @return How fast the job runs: 1 if it goes without nanites.
     */
    fun start(ticks: Int, cost: Double, speed: Double): Double {
        val needed = cost * ticks / NANITE_TICKS
        // Sums of fractions may fall short of a whole by a hair.
        val nanites = ceil(needed - credit - 1e-9).toInt().coerceAtLeast(0)
        if (tank.amount + credit <= 0 || tank.amount < nanites) return 1.0
        if (nanites > 0) tank.drain(NaniteStack(archetype, nanites), true)
        credit = (credit + nanites - needed).coerceAtLeast(0.0)
        onChanged.run()
        return SPEED * speed
    }

    /** [start] with the stats of the hive [links] has for this archetype, whose nanites are seen coming to [machine]. */
    fun start(ticks: Int, links: FragHiveLinks, level: ServerLevel?, machine: BlockPos): Double {
        val speed = start(ticks, links.stat(TalentStats.NANITE_COST, archetype), links.stat(TalentStats.WORK_SPEED, archetype))
        val hive = if (speed != 1.0) links.hive(archetype) else null
        if (hive != null && level != null) FemtoParticles.naniteFlow(level, hive.center, machine.center, NaniteArchetypes.byId(archetype)?.color ?: 0xFFFFFF, MOTES)
        return speed
    }

    override fun serialize(output: ValueOutput) {
        tank.serialize(output)
        output.putDouble("Credit", credit)
    }

    override fun deserialize(input: ValueInput) {
        tank.deserialize(input)
        credit = input.getDoubleOr("Credit", 0.0)
    }

    companion object {
        // AI-DESIGN: machine-links
        const val CAPACITY = 50

        /** Ticks of a job's usual length that one nanite is enough for: a minute. A first guess. */
        const val NANITE_TICKS = 1200

        /** How fast a job with nanites runs before any talents. A first guess. */
        const val SPEED = 1.25
        private const val MOTES = 4
    }
}

/** A machine whose nanites a hive programs. [boost] and [hiveLinks] are null while it is not whole (a multiblock loading). */
interface HiveMachine {
    fun boost(): NaniteBoost?
    fun hiveLinks(): FragHiveLinks?
}
