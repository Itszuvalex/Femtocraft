package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.host.TalentStat
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.IBlockEntityTickable
import com.itszuvalex.itszulib.core.frag.InternalBlockEntityFragment
import com.itszuvalex.itszulib.store.ServerStores
import com.itszuvalex.itszulib.store.StoreFormat
import com.itszuvalex.itszulib.store.StoreManager
import com.mojang.serialization.Codec
import com.mojang.serialization.DynamicOps
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.GlobalPos
import net.minecraft.core.UUIDUtil
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import java.nio.file.Path
import java.util.Optional
import java.util.UUID

/**
 * Which hive programs the [archetype] nanites of the machine at [machine].
 *
 * @param hive Null if players told the machine to use none.
 * @param chosen A player chose it: the machine does not look for another by itself.
 */
data class HiveLink(val machine: GlobalPos, val archetype: String, val hive: GlobalPos?, val chosen: Boolean) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveLink> = RecordCodecBuilder.create { i ->
            i.group(
                GlobalPos.CODEC.fieldOf("machine").forGetter(HiveLink::machine),
                Codec.STRING.fieldOf("archetype").forGetter(HiveLink::archetype),
                GlobalPos.CODEC.optionalFieldOf("hive").forGetter { Optional.ofNullable(it.hive) },
                Codec.BOOL.optionalFieldOf("chosen", false).forGetter(HiveLink::chosen),
            ).apply(i) { machine, archetype, hive, chosen -> HiveLink(machine, archetype, hive.orElse(null), chosen) }
        }
    }
}

/**
 * Every link, at most one per machine and archetype, in the order they were made: when a hive supports fewer machines than
 * are linked to it (its core changed), those that linked first keep it. Immutable and pure.
 */
class LinkBook(links: Collection<HiveLink> = emptyList()) {
    private val byMachine: Map<Pair<GlobalPos, String>, HiveLink> = links.associateBy { it.machine to it.archetype }
    private val byHive: Map<GlobalPos, List<HiveLink>> = byMachine.values.filter { it.hive != null }.groupBy { it.hive!! }

    val links: Collection<HiveLink> get() = byMachine.values

    fun of(machine: GlobalPos, archetype: String): HiveLink? = byMachine[machine to archetype]

    /** The links to [hive], oldest first. */
    fun to(hive: GlobalPos): List<HiveLink> = byHive[hive].orEmpty()

    /** With [link] in place of the machine's link for that archetype. It keeps its place in line if the hive stays the same. */
    fun with(link: HiveLink): LinkBook {
        val old = of(link.machine, link.archetype)
        if (old == link) return this
        if (old != null && old.hive == link.hive) return LinkBook(links.map { if (it === old) link else it })
        return LinkBook(links.filter { it !== old } + link)
    }

    fun withoutMachine(machine: GlobalPos): LinkBook = filtered { it.machine != machine }

    fun without(machine: GlobalPos, archetype: String): LinkBook = filtered { it.machine != machine || it.archetype != archetype }

    fun withoutHive(hive: GlobalPos): LinkBook = if (hive in byHive) filtered { it.hive != hive } else this

    private fun filtered(keep: (HiveLink) -> Boolean): LinkBook = links.filter(keep).let { if (it.size == links.size) this else LinkBook(it) }

    // AI-DESIGN: machine-links
    /** The links to [hive] that it supports: the first [capacity] of those within [range] of it. */
    fun supported(hive: GlobalPos, range: Double, capacity: Int): List<HiveLink> = to(hive).filter { inRange(hive, it.machine, range) }.take(capacity)

    companion object {
        fun inRange(hive: GlobalPos, machine: GlobalPos, range: Double): Boolean =
            hive.dimension() == machine.dimension() && hive.pos().distSqr(machine.pos()) <= range * range
    }
}

/** How a machine's link for one archetype stands. */
enum class LinkState {
    /** It gets the hive's talents. */
    LINKED,

    /** No hive was found yet. */
    NONE,

    /** A player told it to use none. */
    OFF,

    /** The hive supports no more machines. */
    FULL,

    /** The hive's core no longer reaches it. */
    FAR,

    /** The hive has no core of that archetype now, or belongs to another team. */
    NO_CORE,
}

/** A hive a machine could link to, with the machines it supports now and at most. */
data class HiveSource(val record: HiveRecord, val used: Int, val capacity: Int) {
    val pos: BlockPos get() = record.pos.pos()
    val hasRoom: Boolean get() = used < capacity
}

/**
 * The links between machines and hives (DECISIONS D29): a machine has one hive for each kind of nanite it uses, and gets that
 * core's `LINK` talents in full anywhere within [TalentStats.LINK_RANGE] of it. A hive supports [TalentStats.LINK_CAPACITY]
 * machines. Hives are read from [HiveRegistry], so links hold while the hive's chunk is unloaded, and a core that swarmed or
 * was swapped changes its machines at once.
 *
 * Kept in `<world>/data/femtocraft/hive_links.dat` (a crash-safe ItszuLib store), so that machines in unloaded chunks
 * count too.
 */
object HiveLinks : StoreManager<LinkBook>(LinkBook()) {
    @JvmField
    val FILE: Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, "hive_links.dat")

    private val LIST: Codec<List<HiveLink>> = HiveLink.CODEC.listOf()

    @JvmField
    val FORMAT = object : StoreFormat<LinkBook> {
        override val empty: LinkBook get() = LinkBook()

        override fun encode(value: LinkBook, ops: DynamicOps<Tag>): CompoundTag =
            CompoundTag().apply { put("Links", LIST.encodeStart(ops, value.links.toList()).getOrThrow()) }

        override fun decode(tag: CompoundTag, ops: DynamicOps<Tag>, source: Path): LinkBook {
            val list = tag.get("Links") ?: return empty
            return LinkBook(LIST.parse(ops, list).getOrThrow { IllegalStateException("Unreadable hive links in $source: $it") })
        }
    }

    fun init() = ServerStores.register(FILE, this, FORMAT)

    private fun range(core: HiveCore, talents: Talents) = core.stat(TalentStats.LINK_RANGE, talents)

    fun capacity(core: HiveCore, talents: Talents): Int = core.stat(TalentStats.LINK_CAPACITY, talents).toInt()

    /** The links [record]'s hive supports now, oldest first. */
    fun supported(record: HiveRecord, talents: Talents): List<HiveLink> =
        state.supported(record.pos, range(record.core, talents), capacity(record.core, talents))

    private fun belongs(record: HiveRecord, archetype: String, team: UUID?) =
        team != null && record.core.archetype.equals(archetype, ignoreCase = true) && ItszuLib.TEAMS.state.teamOf(record.owner)?.id == team

    /** How [machine]'s link for [archetype] stands, for a machine of [team], and the core it gets talents from if it does. */
    fun resolve(machine: GlobalPos, archetype: String, team: UUID?, talents: Talents): Pair<LinkState, HiveCore?> {
        val link = state.of(machine, archetype) ?: return LinkState.NONE to null
        val hive = link.hive ?: return LinkState.OFF to null
        val record = HiveRegistry.state[hive]?.takeIf { belongs(it, archetype, team) } ?: return LinkState.NO_CORE to null
        if (!LinkBook.inRange(hive, machine, range(record.core, talents))) return LinkState.FAR to null
        return if (link in supported(record, talents)) LinkState.LINKED to record.core else LinkState.FULL to null
    }

    /** The hives of [team] with a core of [archetype] that reach [machine], nearest first. */
    fun sources(machine: GlobalPos, archetype: String, team: UUID?, talents: Talents): List<HiveSource> = HiveRegistry.state.values
        .filter { belongs(it, archetype, team) && LinkBook.inRange(it.pos, machine, range(it.core, talents)) }
        .sortedWith(compareBy({ it.pos.pos().distSqr(machine.pos()) }, { it.pos.pos() }))
        .map { HiveSource(it, supported(it, talents).size, capacity(it.core, talents)) }

    /** Server thread only, as the rest below. */
    fun set(link: HiveLink) {
        change { it.with(link) }
    }

    fun forget(machine: GlobalPos, archetype: String) {
        change { it.without(machine, archetype) }
    }

    /** The machine at [machine] is gone. */
    fun machineGone(machine: GlobalPos) {
        change { it.withoutMachine(machine) }
    }

    /** The hive block at [hive] is gone: its machines are free to find another. Taking only its core out keeps the links. */
    fun hiveGone(hive: GlobalPos) {
        change { it.withoutHive(hive) }
    }
}

/**
 * A machine's side of its [HiveLinks]: one for each archetype it [consumes]. A machine links for the team of whoever placed
 * it or, failing that, first opened its screen ([claim]). While it holds nanites of an archetype ([holds]) and has no working link
 * for it, it looks for the nearest hive with room once a second, unless a player chose for it.
 *
 * @param active False on blocks that leave it to another (all but a multiblock's home block).
 */
class FragHiveLinks(
    val consumes: List<String>,
    private val active: () -> Boolean = { true },
    private val holds: (String) -> Boolean,
) : InternalBlockEntityFragment(), IBlockEntityTickable {
    var owner: UUID? = null
        private set

    private fun level(): ServerLevel? = host?.blockEntity()?.toMinecraft()?.level as? ServerLevel

    /** Where this machine is, or null on the client. */
    fun pos(): GlobalPos? = level()?.let { GlobalPos.of(it.dimension(), host!!.blockEntity().getBlockPos()) }

    fun team(): UUID? = owner?.let { ItszuLib.TEAMS.state.teamOf(it)?.id }

    private fun talents(): Talents = level()?.registryAccess()?.let(Talents::of) ?: Talents.EMPTY

    fun claim(player: UUID) {
        if (owner != null) return
        owner = player
        markDirty()
    }

    /** Server side. */
    fun resolve(archetype: String): Pair<LinkState, HiveCore?> = pos()?.let { HiveLinks.resolve(it, archetype, team(), talents()) } ?: (LinkState.NONE to null)

    /** Where the hive that programs [archetype] nanites here is, if its link works. */
    fun hive(archetype: String): BlockPos? =
        if (resolve(archetype).first != LinkState.LINKED) null else pos()?.let { HiveLinks.state.of(it, archetype)?.hive?.pos() }

    /** [stat] (a [TalentStat.Scope.LINK] one) for what this machine does with [archetype] nanites: its hive's, or the base value. */
    fun stat(stat: TalentStat, archetype: String): Double = resolve(archetype).second?.stat(stat, talents()) ?: stat.base

    fun sources(archetype: String): List<HiveSource> = pos()?.let { HiveLinks.sources(it, archetype, team(), talents()) }.orEmpty()

    /** A player's choice of the hive at [hive]. @return False if it is not one of the [sources], or has no room. */
    fun choose(archetype: String, hive: BlockPos): Boolean {
        val pos = pos() ?: return false
        val source = sources(archetype).firstOrNull { it.pos == hive } ?: return false
        if (HiveLinks.state.of(pos, archetype)?.hive != source.record.pos && !source.hasRoom) return false
        HiveLinks.set(HiveLink(pos, archetype, source.record.pos, true))
        return true
    }

    /** A player's choice of no hive. */
    fun unlink(archetype: String) {
        pos()?.let { HiveLinks.set(HiveLink(it, archetype, null, true)) }
    }

    /** Leaves the choice to the machine again. */
    fun automatic(archetype: String) {
        val pos = pos() ?: return
        val link = HiveLinks.state.of(pos, archetype) ?: return
        if (link.hive == null) HiveLinks.forget(pos, archetype) else HiveLinks.set(link.copy(chosen = false))
        look()
    }

    // AI-DESIGN: machine-links
    /** Links whatever needs a hive to the nearest with room. */
    fun look() {
        val pos = pos() ?: return
        for (archetype in consumes) {
            if (HiveLinks.state.of(pos, archetype)?.chosen == true || !holds(archetype) || resolve(archetype).first == LinkState.LINKED) continue
            val source = sources(archetype).firstOrNull(HiveSource::hasRoom) ?: continue
            HiveLinks.set(HiveLink(pos, archetype, source.record.pos, false))
        }
    }

    override fun tick(level: ILevel, blockPos: BlockPos, blockState: BlockState) {
        if (level.isClientSide() || !active()) return
        if ((level.toMinecraft().gameTime + blockPos.hashCode()) % LOOK_TICKS == 0L) look()
    }

    override fun onRemove(level: ILevel, pos: BlockPos, blockStatePrev: BlockState) {
        (level.toMinecraft() as? ServerLevel)?.let { HiveLinks.machineGone(GlobalPos.of(it.dimension(), pos)) }
    }

    override fun name(): String = "HiveLinks"
    override fun handlesScope(scope: NBTSerializationScope): Boolean = scope == NBTSerializationScope.LEVEL
    override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) {
        owner?.let { output.store("Owner", UUIDUtil.CODEC, it) }
    }

    override fun deserialize(input: ValueInput, scope: NBTSerializationScope) {
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null)
    }

    private companion object {
        const val LOOK_TICKS = 20
    }
}
