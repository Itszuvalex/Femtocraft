package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.frag.InternalBlockEntityFragment
import com.itszuvalex.itszulib.team.Knowledge
import net.minecraft.core.BlockPos
import net.minecraft.core.UUIDUtil
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import java.util.UUID

/** Whose a block is: it works for the team its owner is in now, as a hive does. Server side. */
class FragOwner : InternalBlockEntityFragment() {
    var owner: UUID? = null
        private set

    /** Makes it [player]'s if it is nobody's. */
    fun claim(player: UUID) {
        if (owner != null) return
        owner = player
        markDirty()
    }

    fun team(): UUID? = owner?.let { ItszuLib.TEAMS.state.teamOf(it)?.id }

    fun canAccess(player: Player): Boolean = team()?.let { ItszuLib.TEAMS.state.teamOf(player.uuid)?.id == it } ?: true

    /** The subjects the owner's team has discovered. */
    fun discovered(): Set<Identifier> = team()?.let(ItszuLib.TEAMS.state::team)?.let { Discoveries.subjects(it.get(Knowledge.TYPE)) } ?: emptySet()

    override fun name(): String = "Owner"
    override fun handlesScope(scope: NBTSerializationScope): Boolean = scope == NBTSerializationScope.LEVEL
    override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) {
        owner?.let { output.store("Owner", UUIDUtil.CODEC, it) }
    }

    override fun deserialize(input: ValueInput, scope: NBTSerializationScope) {
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null)
    }
}

/** A block a conversion can hand to the player who made it. */
interface Owned {
    val ownership: FragOwner
}

/** Nanites for the arts: from the hosts of a team near a block, whatever kind they carry, then from [hives] of theirs. */
object NaniteSources {
    // AI-DESIGN: arts-numbers
    /** How near a host has to be, before their reach bonus. */
    const val RADIUS = 8.0

    private fun hosts(level: ServerLevel, pos: BlockPos, team: UUID): List<Player> = level.players().filter {
        !it.isSpectator && NaniteHost.isHost(it) && ItszuLib.TEAMS.state.teamOf(it.uuid)?.id == team &&
            it.distanceToSqr(pos.center) <= (RADIUS + com.itszuvalex.femtocraft.host.HostStats.of(it).reachBonus).let { r -> r * r }
    }.sortedBy { it.distanceToSqr(pos.center) }

    /** How many nanites of [archetype] can be drawn for the block at [pos]. */
    fun available(level: ServerLevel, pos: BlockPos, team: UUID, archetype: String, hives: List<HiveBlockEntity> = emptyList()): Int {
        val wanted = NaniteStack(archetype, 1)
        fun count(stacks: List<NaniteStack>) = stacks.filter(wanted::isSameNanite).sumOf(NaniteStack::amount)
        return hosts(level, pos, team).sumOf { count(PlayerNanites.tank(it).contents()) } + hives.sumOf { count(it.tank.contents()) }
    }

    /** Draws up to [stack] for the block at [pos], shown flowing there. @return How many came. */
    fun draw(level: ServerLevel, pos: BlockPos, team: UUID, stack: NaniteStack, hives: List<HiveBlockEntity> = emptyList()): Int {
        var left = stack.amount
        val color = NaniteArchetypes.byId(stack.archetype)?.color ?: 0xFFFFFF
        for (host in hosts(level, pos, team)) {
            if (left <= 0) break
            val tank = PlayerNanites.tank(host)
            val taken = tank.drain(stack.withAmount(left), true).amount
            if (taken <= 0) continue
            PlayerNanites.save(host, tank)
            left -= taken
            FemtoParticles.naniteSwarm(level, host.boundingBox, color, 4 + 2 * taken)
            FemtoParticles.naniteFlow(level, host.position().add(0.0, host.bbHeight * .6, 0.0), pos.center, color, 4 + 2 * taken)
        }
        for (hive in hives) {
            if (left <= 0) break
            val taken = hive.tank.drain(stack.withAmount(left), true).amount
            left -= taken
            if (taken > 0) FemtoParticles.naniteFlow(level, hive.blockPos.center, pos.center, color, 4 + 2 * taken)
        }
        return stack.amount - left
    }
}
