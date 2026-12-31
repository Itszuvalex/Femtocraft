package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.nanite.FragNaniteAutoIO
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.menu.MenuCore
import com.itszuvalex.itszulib.menu.MenuSync
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import java.util.Optional

/**
 * The hive tab of a machine's menu ([HiveMachine]): its nanites, the hive it is linked to and what that does, and the hives it
 * could link to. Added on both sides, as the last of the menu's syncs or not, but always in the same place.
 */
class MachineHives(menu: MenuCore, private val machine: HiveMachine) {
    /** One hive on the list. */
    data class Source(val pos: BlockPos, val version: String, val used: Int, val capacity: Int) {
        companion object {
            val CODEC: Codec<Source> = RecordCodecBuilder.create { i ->
                i.group(
                    BlockPos.CODEC.fieldOf("pos").forGetter(Source::pos), Codec.STRING.fieldOf("version").forGetter(Source::version),
                    Codec.INT.fieldOf("used").forGetter(Source::used), Codec.INT.fieldOf("capacity").forGetter(Source::capacity),
                ).apply(i, ::Source)
            }
        }
    }

    /** @param speed How fast jobs with nanites run. @param seconds How much of a machine's usual work a nanite is enough for. */
    data class View(
        val archetype: String = "", val nanites: Int = 0, val state: LinkState = LinkState.NONE, val chosen: Boolean = false,
        val hive: Optional<BlockPos> = Optional.empty(), val speed: Double = 1.0, val seconds: Double = 0.0, val sources: List<Source> = emptyList(),
    ) {
        companion object {
            val CODEC: Codec<View> = RecordCodecBuilder.create { i ->
                i.group(
                    Codec.STRING.fieldOf("archetype").forGetter(View::archetype),
                    Codec.INT.fieldOf("nanites").forGetter(View::nanites),
                    Codec.INT.xmap({ LinkState.entries.getOrElse(it) { LinkState.NONE } }, LinkState::ordinal).fieldOf("state").forGetter(View::state),
                    Codec.BOOL.fieldOf("chosen").forGetter(View::chosen),
                    BlockPos.CODEC.optionalFieldOf("hive").forGetter(View::hive),
                    Codec.DOUBLE.fieldOf("speed").forGetter(View::speed),
                    Codec.DOUBLE.fieldOf("seconds").forGetter(View::seconds),
                    Source.CODEC.listOf().fieldOf("sources").forGetter(View::sources),
                ).apply(i, ::View)
            }
        }
    }

    /** Client copy. */
    var view = View()
        private set

    init {
        (menu.player as? ServerPlayer)?.let { machine.hiveLinks()?.claim(it.uuid) }
        menu.addSync(MenuSync(::look, { view = it }, ByteBufCodecs.fromCodecWithRegistries(View.CODEC)))
    }

    private fun look(): View {
        val boost = machine.boost() ?: return View()
        val links = machine.hiveLinks() ?: return View()
        val kind = boost.archetype
        val link = links.pos()?.let { HiveLinks.state.of(it, kind) }
        return View(
            kind, boost.tank.amount, links.resolve(kind).first, link?.chosen == true, Optional.ofNullable(link?.hive?.pos()),
            NaniteBoost.SPEED * links.stat(TalentStats.WORK_SPEED, kind), NaniteBoost.NANITE_TICKS / 20.0 / links.stat(TalentStats.NANITE_COST, kind),
            links.sources(kind).map { Source(it.pos, it.record.core.version, it.used, it.capacity) },
        )
    }

    /** Server side. @return Whether [action] was one of these. */
    fun handle(player: Player, action: Int, data: Int): Boolean {
        val boost = machine.boost() ?: return false
        val links = machine.hiveLinks() ?: return false
        when (action) {
            ACTION_GIVE, ACTION_TAKE -> {
                val own = PlayerNanites.tank(player)
                val moved = if (action == ACTION_GIVE) FragNaniteAutoIO.move(own, boost.tank, MOVED) else FragNaniteAutoIO.move(boost.tank, own, MOVED)
                if (moved > 0) PlayerNanites.save(player, own)
                if (action == ACTION_GIVE) links.look()
            }
            ACTION_CHOOSE -> links.sources(boost.archetype).firstOrNull { key(it.pos) == data }?.let { links.choose(boost.archetype, it.pos) }
            ACTION_AUTOMATIC -> links.automatic(boost.archetype)
            ACTION_NONE -> links.unlink(boost.archetype)
            else -> return false
        }
        return true
    }

    companion object {
        const val ACTION_GIVE = 100
        const val ACTION_TAKE = 101

        /** Link to the hive whose [key] is the action's data. */
        const val ACTION_CHOOSE = 102
        const val ACTION_AUTOMATIC = 103
        const val ACTION_NONE = 104
        const val MOVED = 10

        /** A hive's position as the number a menu action carries. */
        fun key(pos: BlockPos): Int = pos.asLong().hashCode()
    }
}
