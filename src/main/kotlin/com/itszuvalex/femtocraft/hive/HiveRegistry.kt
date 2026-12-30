package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.store.ServerStores
import com.itszuvalex.itszulib.store.StoreFormat
import com.itszuvalex.itszulib.store.StoreManager
import com.mojang.serialization.Codec
import com.mojang.serialization.DynamicOps
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.GlobalPos
import net.minecraft.core.UUIDUtil
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.Identifier
import java.nio.file.Path
import java.util.UUID

/** A claimed hive with a core in it: where it is, who claimed it, and the core as it is now. */
data class HiveRecord(val pos: GlobalPos, val owner: UUID, val core: HiveCore) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveRecord> = RecordCodecBuilder.create { i ->
            i.group(
                GlobalPos.CODEC.fieldOf("pos").forGetter(HiveRecord::pos),
                UUIDUtil.CODEC.fieldOf("owner").forGetter(HiveRecord::owner),
                HiveCore.CODEC.fieldOf("core").forGetter(HiveRecord::core),
            ).apply(i, ::HiveRecord)
        }
    }
}

/**
 * Every claimed hive that has a core, by position (`<world>/data/femtocraft/hives.dat`, a crash-safe ItszuLib store), kept
 * while its chunk is unloaded. A hive reports itself when its core changes and leaves when the core or the block goes
 * ([HiveBlockEntity]). A team's hives are those whose owner is in the team now, so they follow their owner between
 * teams. Machines linked to hives will read it (plan milestone L1), as will the Codex (M4).
 */
object HiveRegistry : StoreManager<Map<GlobalPos, HiveRecord>>(emptyMap()) {
    @JvmField
    val FILE: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "hives.dat")

    private val LIST: Codec<List<HiveRecord>> = HiveRecord.CODEC.listOf()

    @JvmField
    val FORMAT = object : StoreFormat<Map<GlobalPos, HiveRecord>> {
        override val empty: Map<GlobalPos, HiveRecord> get() = emptyMap()

        override fun encode(value: Map<GlobalPos, HiveRecord>, ops: DynamicOps<Tag>): CompoundTag =
            CompoundTag().apply { put("Hives", LIST.encodeStart(ops, value.values.toList()).getOrThrow()) }

        override fun decode(tag: CompoundTag, ops: DynamicOps<Tag>, source: Path): Map<GlobalPos, HiveRecord> {
            val list = tag.get("Hives") ?: return emptyMap()
            return LIST.parse(ops, list).getOrThrow { IllegalStateException("Unreadable hive list in $source: $it") }.associateBy(HiveRecord::pos)
        }
    }

    fun init() {
        ServerStores.register(FILE, this, FORMAT)
    }

    /** Adds or replaces [record]; nothing changes (or saves) if it is already there. Server thread only. */
    fun report(record: HiveRecord) {
        if (state[record.pos] == record) return
        change { it + (record.pos to record) }
    }

    /** Server thread only. */
    fun remove(pos: GlobalPos) {
        if (pos !in state) return
        change { it - pos }
    }

    /** The hives of [team] (owners currently in it), in a stable order. */
    fun forTeam(team: UUID?): List<HiveRecord> {
        if (team == null) return emptyList()
        val teams = ItszuLib.TEAMS.state
        return state.values.filter { teams.teamOf(it.owner)?.id == team }
            .sortedWith(compareBy({ it.pos.dimension().identifier().toString() }, { it.pos.pos().x }, { it.pos.pos().y }, { it.pos.pos().z }))
    }
}
