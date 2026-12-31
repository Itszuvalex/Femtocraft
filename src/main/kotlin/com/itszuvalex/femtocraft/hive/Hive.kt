package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.FragData
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.TalentStats
import com.itszuvalex.femtocraft.host.Talents
import com.itszuvalex.femtocraft.nanite.FragNaniteAutoIO
import com.itszuvalex.femtocraft.nanite.FragNaniteTank
import com.itszuvalex.femtocraft.nanite.INaniteTank
import com.itszuvalex.femtocraft.nanite.NaniteMachineMenu
import com.itszuvalex.femtocraft.nanite.NaniteModules
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.femtocraft.nanite.SidedNaniteStorageConfiguration
import com.itszuvalex.femtocraft.power.FragPowerStorage
import com.itszuvalex.femtocraft.power.FragWirelessPowerLeafNode
import com.itszuvalex.femtocraft.power.PowerStorageNodeType
import com.itszuvalex.femtocraft.power.addWirelessLeaf
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.api.utility.AreaSweep
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.api.wrappers.WrapperContainerIItemStorage
import com.itszuvalex.itszulib.core.SidedItemStorageConfiguration
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragItemAutoIO
import com.itszuvalex.itszulib.core.frag.FragItemStorage
import com.itszuvalex.itszulib.core.frag.addItemStorage
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.InternalBlockEntityFragment
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.itszulib.menu.MenuSyncs
import com.itszuvalex.itszulib.menu.StorageSlot
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.team.Knowledge
import com.itszuvalex.itszulib.team.Research
import com.itszuvalex.itszulib.team.TeamKnowledge
import com.itszuvalex.itszulib.util.Color
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.GlobalPos
import net.minecraft.core.UUIDUtil
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentSerialization
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import java.util.Optional
import java.util.UUID

/** What a hive is doing, for its screen. */
enum class HiveStatus {
    /** No core. */
    EMPTY,

    /** It has a core, but nobody has used the hive yet. */
    UNCLAIMED,

    /** It is filling a core shell with a host's Archive nanites. */
    FILLING,

    /** A core shell or an Archive core needs Archive nanites, and no host of the team who has any is near. */
    NO_HOST,
    SEARCHING,
    STUDYING,

    /** A study waits for a nanite of the hive's own. */
    NO_NANITES,

    /** The last look around found nothing its kind studies; it keeps looking. */
    NOTHING_NEW,

    /** As [NOTHING_NEW], for an Archive core that found only subjects of archetypes its team has not unlocked. */
    LOCKED,

    /** As [NOTHING_NEW], when players blocked all that it found ([HiveBlockEntity.skipped], [HiveBlockEntity.blockedKinds]). */
    BLOCKED,

    /** Players turned studying off ([HiveBlockEntity.studies]). */
    STUDY_OFF,

    /** It needs a host's Archive nanites, but players turned feeding off ([HiveBlockEntity.feeds]). */
    FEED_OFF,

    /** As [NOTHING_NEW], when its core has studied all that it found. */
    ALL_STUDIED,

    /** It found something its team knows, which waits until the hive holds [HiveBlockEntity.KNOWN_RESERVE] nanites. */
    SAVING,
}

/** The thing being studied: the block at [pos], or the entity [entity] last seen there. */
data class HiveTarget(val pos: BlockPos, val entity: Optional<UUID> = Optional.empty()) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveTarget> = RecordCodecBuilder.create { i ->
            i.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(HiveTarget::pos),
                UUIDUtil.CODEC.optionalFieldOf("entity").forGetter(HiveTarget::entity),
            ).apply(i, ::HiveTarget)
        }
    }
}

/**
 * A study under way.
 *
 * @param core The [HiveCore.id] that is studying: another core in its place starts afresh.
 * @param progress Ticks of study done, of the subject's [HiveSubject.studyTime].
 * @param paid Ticks of study the last nanite still covers.
 */
data class HiveStudy(val subject: Identifier, val target: HiveTarget, val core: UUID, val progress: Double = 0.0, val paid: Double = 0.0) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveStudy> = RecordCodecBuilder.create { i ->
            i.group(
                Identifier.CODEC.fieldOf("subject").forGetter(HiveStudy::subject),
                HiveTarget.CODEC.fieldOf("target").forGetter(HiveStudy::target),
                UUIDUtil.CODEC.fieldOf("core").forGetter(HiveStudy::core),
                Codec.DOUBLE.optionalFieldOf("progress", 0.0).forGetter(HiveStudy::progress),
                Codec.DOUBLE.optionalFieldOf("paid", 0.0).forGetter(HiveStudy::paid),
            ).apply(i, ::HiveStudy)
        }
    }
}

/** The hive's core [core] can swarm, and will at game time [at]. It will bring [chosen], if players chose a talent ([HiveBlockEntity.choose]). */
data class HiveSwarm(val core: UUID, val at: Long, val chosen: Identifier? = null) {
    companion object {
        @JvmField
        val CODEC: Codec<HiveSwarm> = RecordCodecBuilder.create { i ->
            i.group(
                UUIDUtil.CODEC.fieldOf("core").forGetter(HiveSwarm::core),
                Codec.LONG.fieldOf("at").forGetter(HiveSwarm::at),
                Identifier.CODEC.optionalFieldOf("chosen").forGetter { Optional.ofNullable(it.chosen) },
            ).apply(i) { core, at, chosen -> HiveSwarm(core, at, chosen.orElse(null)) }
        }
    }
}

/** The core [core] that the hive's last swarm pushed out, waiting in a [SwarmClusterBlockEntity] at [pos] until it dies. */
data class LooseCore(val core: UUID, val pos: BlockPos, val expiresAt: Long) {
    companion object {
        @JvmField
        val CODEC: Codec<LooseCore> = RecordCodecBuilder.create { i ->
            i.group(
                UUIDUtil.CODEC.fieldOf("core").forGetter(LooseCore::core),
                BlockPos.CODEC.fieldOf("pos").forGetter(LooseCore::pos),
                Codec.LONG.fieldOf("expires_at").forGetter(LooseCore::expiresAt),
            ).apply(i, ::LooseCore)
        }
    }
}

/** A hive's nanites as others see them: the [bred] nanites come out, and nothing goes in. */
class HiveTank(val bred: NaniteTank) : INaniteTank {
    override val capacity: Int get() = bred.capacity
    override val amount: Int get() = bred.amount
    override fun contents(): List<NaniteStack> = bred.contents()
    override fun canFill(stack: NaniteStack): Boolean = false
    override fun canDrain(stack: NaniteStack): Boolean = bred.canDrain(stack)
    override fun fill(stack: NaniteStack, doFill: Boolean): NaniteStack = stack
    override fun drain(stack: NaniteStack, doDrain: Boolean): NaniteStack = bred.drain(stack, doDrain)
    override fun serialize(output: ValueOutput) = bred.serialize(output.child("Bred"))
    override fun deserialize(input: ValueInput) = bred.deserialize(input.childOrEmpty("Bred"))
}

/**
 * The body of a nanite hive (DECISIONS D29): it holds a [HiveCore] and lets it work. Claimed by the first player to use it,
 * like an Archive; it works for that player's team, whichever that is now.
 *
 * A core starts on the Archive nanites of a host of the team within [HOST_RADIUS] blocks, drawn as it needs them: a core
 * shell takes one every [SHELL_TICKS] ticks until it is a core, and the study that founds an Archive core one every
 * [TICKS_PER_NANITE]. Nobody puts them in by hand, and a founded hive never takes them again.
 *
 * Every [STEP_TICKS] ticks, with a core:
 * - It looks at the blocks around it a few at a time ([AreaSweep], as far as [TalentStats.STUDY_RADIUS]) and, at the end of
 *   each pass, at the animals, for the subject that would give it most ([Hives.interest]), of those the nearest. A core never studies a subject
 *   again that it gets nothing more from.
 *   It leaves alone what players told it to: [skipped] subjects, and archetypes an Archive core must not become ([blockedKinds]).
 *   With studying turned off ([studies]) it does not look at all, and a study under way waits.
 * - It studies that for the subject's time ([TalentStats.STUDY_SPEED]), using one of the nanites it has bred every
 *   [TICKS_PER_NANITE] ticks of study. What the team already knows it only studies while it holds [KNOWN_RESERVE], so there
 *   are nanites to take. A subject that goes away ends the study.
 * - A finished study is the core's ([Hives.studied]): it may found an Archive core or teach a talent. The first of a
 *   subject in the team is a discovery ([Discoveries]).
 * - A core that has its archetype breeds nanites of it, one every [BREED_TICKS] ticks ([TalentStats.BREED_RATE]), out of
 *   what its kind eats ([HiveFoods]; an Energy hive, power). With feeding turned off ([feeds]) it takes nothing, from a host or from its food.
 *
 * - Once the team's aspects afford its core another talent it grows restless, and after a while it swarms ([Swarms]): a copy
 *   of the core gains one of those talents, one of the two keeps the hive and the other is pushed out ([SwarmClusterBlock]) to
 *   be caught before it dies. One swarm at a time: it does not get ready for the next while that core is still out there.
 *
 * Its core is reported to [HiveRegistry].
 */
class HiveBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(HiveContent.HIVE_BE.get(), pos, state) {
    @JvmField
    val slot: ItemStorageArray = CoreSlot { markDirty() }

    @JvmField
    val tank = HiveTank(
        NaniteTank(BRED_CAPACITY, { markDirty() }),
    )

    /** What the hive breeds its nanites from ([HiveFoods]). */
    @JvmField
    val food: ItemStorageArray = object : ItemStorageArray(1, { markDirty() }) {
        override fun canInsert(index: Int, stack: IItemStack): Boolean = eats(stack.toMinecraft()) > 0
    }

    /** An Energy hive's food. */
    @JvmField
    val battery: IBattery = PowerBattery(BATTERY_SIZE) { markDirty() }

    /** Takes part only for an Energy core. Asks [view], which both sides have. */
    @JvmField
    val leaf = FragWirelessPowerLeafNode({ battery }, PowerStorageNodeType.CONSUMER, rate = { POWER_RATE }, active = { view.feeds && drinksPower(view.archetype) })

    /** Nanites that what was eaten last still makes, for a core of [mealKind]. */
    private var meal = 0
    private var mealKind = ""

    /** It would breed, but has nothing to breed from. */
    var hungry = false
        private set

    /** The host whose Archive nanites the core is using now. */
    private var feeder: UUID? = null
    private var shellTicks = 0

    /** Who gave a shell its last nanite, between draws. */
    private var lastFeeder: UUID? = null

    var owner: UUID? = null
        private set
    var study: HiveStudy? = null
        private set
    var status = HiveStatus.EMPTY
        private set

    /** The name of the thing being studied. Not saved: found again each step. */
    var subjectName: Component = Component.empty()
        private set

    /** The subjects players told this hive to leave alone, by the name of the thing it was studying then ([skip]). */
    var skipped: Map<Identifier, Component> = emptyMap()
        private set

    /** The archetypes ([NaniteArchetypes] ids) an Archive core in this hive must not become ([toggleKind]). */
    var blockedKinds: Set<String> = emptySet()
        private set

    /** Whether it may look for things to study, and study them. */
    var studies = true
        private set

    /** Whether it may take anything: a host's Archive nanites, or what it breeds from. */
    var feeds = true
        private set

    /** How far along the next nanite is, 0 to 1: it waits there while the hive is hungry, full or told not to feed. */
    var breeding = 0.0
        private set
    private val sweep = AreaSweep(TalentStats.STUDY_RADIUS.base.toInt(), AreaSweep.Shape.SPHERE)

    private class Candidate(val subject: Identifier, val target: HiveTarget, val interest: Interest, val distance: Double) {
        fun beats(other: Candidate): Boolean = compareValuesBy(this, other, Candidate::interest, Candidate::distance) < 0
    }

    /** When the core will swarm; null while it cannot gain a talent, or its last swarm is still loose. */
    var swarm: HiveSwarm? = null
        private set

    /** The core its last swarm pushed out, while it may still be caught. */
    var loose: LooseCore? = null
        private set

    /** How many of each subject the last look around found, and what this one has so far: swarms lean on it. */
    private var around: Map<Identifier, Int> = emptyMap()
    private val seen = HashMap<Identifier, Int>()

    private var best: Candidate? = null
    private var sawLocked = false
    private var sawBlocked = false
    private var sawStudied = false

    /** Ticks for which the studied entity has not been found: entities load after block entities do. */
    private var missing = 0
    private var reported: HiveRecord? = null

    /** What clients see: the core's archetype, the thing being studied (an entity by its network id), the [host] feeding it, and whether it is about to swarm. */
    data class View(
        val archetype: String = "", val target: Optional<BlockPos> = Optional.empty(), val entity: Int = -1, val host: Int = -1, val feeds: Boolean = true,
        val restless: Boolean = false,
    ) {
        companion object {
            @JvmField
            val CODEC: Codec<View> = RecordCodecBuilder.create { i ->
                i.group(
                    Codec.STRING.optionalFieldOf("archetype", "").forGetter(View::archetype),
                    BlockPos.CODEC.optionalFieldOf("target").forGetter(View::target),
                    Codec.INT.optionalFieldOf("entity", -1).forGetter(View::entity),
                    Codec.INT.optionalFieldOf("host", -1).forGetter(View::host),
                    Codec.BOOL.optionalFieldOf("feeds", true).forGetter(View::feeds),
                    Codec.BOOL.optionalFieldOf("restless", false).forGetter(View::restless),
                ).apply(i, ::View)
            }
        }
    }

    var view = View()
        private set

    init {
        fragList.addInternalFragment(FragData("Hive", FragData.LEVEL_AND_DESCRIPTION, ::save, ::load))
        // The core is not in the item capability: it is put in and taken out by hand.
        fragList.addInternalFragment(FragDropInventory(slot))
        fragList.addInternalFragment(object : InternalBlockEntityFragment() {
            override fun name(): String = "HiveRecord"
            override fun handlesScope(scope: NBTSerializationScope): Boolean = false
            override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) {}
            override fun deserialize(input: ValueInput, scope: NBTSerializationScope) {}
            override fun onRemove(level: ILevel, pos: BlockPos, blockStatePrev: BlockState) {
                val at = (level.toMinecraft() as? ServerLevel)?.let { GlobalPos.of(it.dimension(), pos) } ?: return
                HiveRegistry.remove(at)
                HiveLinks.hiveGone(at)
            }
        })
        fragList.addFragment(FragSidedConfiguration(
            "NaniteConfig",
            SidedNaniteStorageConfiguration({ TANK }, mapOf(NONE to INaniteTank.EMPTY, TANK to tank)) { Direction.NORTH },
            NaniteModules.NANITE_STORAGE_CONFIGURABLE,
        ))
        fragList.addFragment(FragNaniteTank(tank))
        fragList.addFragment(FragSidedConfiguration(
            "ItemConfig",
            SidedItemStorageConfiguration({ FOOD }, mapOf(NONE to IItemStorage.Empty, FOOD to food)) { Direction.NORTH },
            Modules.ITEM_STORAGE_CONFIGURABLE,
        ))
        fragList.addItemStorage(FragItemStorage(food))
        fragList.addTickableFragment(FragItemAutoIO())
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addWirelessLeaf(leaf)
        fragList.addTickableFragment(FragNaniteAutoIO())
        fragList.addFragment(FragDerivedColor { NaniteArchetypes.byId(view.archetype)?.let { Color(0xFF.toByte(), (it.color shr 16).toByte(), (it.color shr 8).toByte(), it.color.toByte()) } ?: FragDerivedColor.NONE })
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.hive"), { id, inv, _ -> HiveMenu(id, inv, this) }))
    }

    private fun save(scope: NBTSerializationScope, output: ValueOutput) {
        if (scope == NBTSerializationScope.DESCRIPTION) {
            output.store("View", View.CODEC, view)
            return
        }
        owner?.let { output.store("Owner", UUIDUtil.CODEC, it) }
        slot.serialize(output.child("Core"))
        study?.let { output.store("Study", HiveStudy.CODEC, it) }
        swarm?.let { output.store("Swarm", HiveSwarm.CODEC, it) }
        loose?.let { output.store("Loose", LooseCore.CODEC, it) }
        if (around.isNotEmpty()) output.store("Around", AROUND, around)
        output.putDouble("Breeding", breeding)
        output.putInt("Meal", meal)
        output.putString("MealKind", mealKind)
        output.putBoolean("Studies", studies)
        output.putBoolean("Feeds", feeds)
        if (skipped.isNotEmpty()) output.store("Skipped", SKIPPED, skipped)
        if (blockedKinds.isNotEmpty()) output.store("BlockedKinds", KINDS, blockedKinds.sorted())
    }

    private fun load(scope: NBTSerializationScope, input: ValueInput) {
        if (scope == NBTSerializationScope.DESCRIPTION) {
            view = input.read("View", View.CODEC).orElse(View())
            return
        }
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null)
        slot.deserialize(input.childOrEmpty("Core"))
        study = input.read("Study", HiveStudy.CODEC).orElse(null)
        swarm = input.read("Swarm", HiveSwarm.CODEC).orElse(null)
        loose = input.read("Loose", LooseCore.CODEC).orElse(null)
        around = input.read("Around", AROUND).orElse(emptyMap())
        breeding = input.getDoubleOr("Breeding", 0.0)
        meal = input.getIntOr("Meal", 0)
        mealKind = input.getStringOr("MealKind", "")
        studies = input.getBooleanOr("Studies", true)
        feeds = input.getBooleanOr("Feeds", true)
        skipped = input.read("Skipped", SKIPPED).orElse(emptyMap())
        blockedKinds = input.read("BlockedKinds", KINDS).orElse(emptyList()).toSet()
    }

    fun core(): HiveCore? = HiveCore.of(slot.get(0).toMinecraft())

    private fun setCore(core: HiveCore) = slot.setSlot(0, IItemStack.of(HiveCore.stack(core)))

    /** The team this hive works for: its owner's current team. */
    fun team(): UUID? = owner?.let { ItszuLib.TEAMS.state.teamOf(it)?.id }

    /** Whether [player] may use this hive: it is unclaimed, or claimed by someone in their team. Server side. */
    fun canAccess(player: Player): Boolean {
        val team = team() ?: return true
        return ItszuLib.TEAMS.state.teamOf(player.uuid)?.id == team
    }

    /** Claims an unclaimed hive for [player]. */
    fun claim(player: UUID) {
        if (owner != null) return
        owner = player
        markDirty()
    }

    /** Leaves alone what is being studied, if that is [subject], from now on: the hive looks for something else. */
    fun skip(subject: Identifier) {
        if (study?.subject != subject) return
        skipped = skipped + (subject to subjectName.takeIf { it.string.isNotBlank() }.let { it ?: Component.literal(subject.path) })
        endStudy()
        lookAgain()
    }

    /** Lets the hive study [subject] again. */
    fun unskip(subject: Identifier) {
        if (subject !in skipped) return
        skipped = skipped - subject
        lookAgain()
    }

    /** Stops an Archive core in this hive from becoming [archetype], or allows it again. */
    fun toggleKind(archetype: String) {
        blockedKinds = if (archetype in blockedKinds) blockedKinds - archetype else blockedKinds + archetype
        lookAgain()
    }

    /** Turns studying on or off. */
    fun toggleStudies() {
        studies = !studies
        lookAgain()
    }

    /** Turns feeding on or off. */
    fun toggleFeeds() {
        feeds = !feeds
        markDirty()
    }

    /** What may be studied has changed: [Work] drops a study that no longer may, and the search forgets what it had found. */
    private fun lookAgain() {
        best = null
        if (study == null && (status in WAITING || status == HiveStatus.STUDYING || status == HiveStatus.NO_NANITES)) status = HiveStatus.SEARCHING
        markDirty()
    }

    /** The core shell in the slot, or an empty stack. */
    fun shell(): ItemStack = slot.get(0).toMinecraft().takeIf { it.`is`(HiveContent.HIVE_CORE_SHELL.get()) } ?: ItemStack.EMPTY

    /** How many nanites this hive makes of one of [stack]; 0 if it does not eat it. */
    private fun eats(stack: ItemStack): Int {
        val core = core()?.takeIf { !it.isUnfounded } ?: return 0
        return level?.registryAccess()?.let(HiveFoods.REGISTRY::of)?.nanites(core.archetype, stack) ?: 0
    }

    /** The name of the host whose nanites the core is using, or nothing. Server side. */
    fun feederName(): Component = feeder?.let { level?.getPlayerByUUID(it) }?.displayName ?: Component.empty()

    /** Puts one core or core shell of [stack] in, if there is room for it. @return Whether it went in. */
    fun seat(stack: ItemStack): Boolean {
        if (!slot.get(0).isEmpty() || !seats(stack)) return false
        slot.setSlot(0, IItemStack.of(stack.split(1)))
        return true
    }

    /** How far the study, or the filling of a shell, is, from 0 to 1. */
    fun progress(): Double {
        if (!shell().isEmpty) return HiveCoreShellItem.fill(shell()).toDouble() / HiveCoreShellItem.COST
        val study = study ?: return 0.0
        val time = subjects()?.get(study.subject)?.studyTime ?: return 0.0
        return study.progress / time
    }

    private fun subjects(): HiveSubjects? = level?.registryAccess()?.let(HiveSubjects.REGISTRY::of)

    override fun serverTick() {
        val level = level as? ServerLevel ?: return
        if (level.gameTime % STEP_TICKS == 0L) step(level)
    }

    /** One step ([STEP_TICKS] ticks) of the hive's work. */
    fun step(level: ServerLevel) {
        // A core from the creative tab starts here.
        if (core() == null && slot.get(0).toMinecraft().`is`(HiveContent.HIVE_CORE.get())) setCore(HiveCore.fresh())
        settle(level)
        val core = core()
        if (core == null || study?.core != core.id) endStudy()
        if (core == null || swarm?.core != core.id) calm()
        val team = team()?.let(ItszuLib.TEAMS.state::team)
        hungry = false
        if (core == null || !core.isUnfounded || study == null) feeder = null
        when {
            core == null && shell().isEmpty -> status = HiveStatus.EMPTY
            team == null -> status = HiveStatus.UNCLAIMED
            core == null -> fillShell(level, team.id)
            else -> {
                val talents = Talents.of(level.registryAccess())
                val technologies = TechTree.of(level.registryAccess())
                val research = team.get(Research.TYPE)
                val known = Discoveries.subjects(team.get(Knowledge.TYPE))
                val view = HiveTeam(known, HiveBlocks(skipped.keys, blockedKinds)) { a -> NaniteArchetypes.byId(a)?.isUnlocked(technologies, research) == true }
                Work(level, core, team.id, view, HiveSubjects.REGISTRY.of(level.registryAccess()), talents).run()
            }
        }
        report(level)
        showView(level)
    }

    private fun endStudy() {
        if (study != null) {
            study = null
            markDirty()
        }
        subjectName = Component.empty()
        missing = 0
    }

    /** A core caught from a swarm lives on in a hive, unless it had died already: then only its shell is left. */
    private fun settle(level: ServerLevel) {
        val core = core()?.takeIf { it.expiresAt != null } ?: return
        if (core.isDead(level.gameTime)) slot.setSlot(0, IItemStack.of(ItemStack(HiveContent.HIVE_CORE_SHELL.get()))) else setCore(core.copy(expiresAt = null))
    }

    private fun calm() {
        if (swarm == null) return
        swarm = null
        markDirty()
    }

    /** What the coming swarm could bring; nothing while the hive is not restless. Server side. */
    private fun swarmChoices(): List<Identifier> {
        val core = core()?.takeIf { swarm?.core == it.id } ?: return emptyList()
        val access = level?.registryAccess() ?: return emptyList()
        val team = team()?.let(ItszuLib.TEAMS.state::team) ?: return emptyList()
        return Swarms.choices(core, Discoveries.aspects(team.get(Knowledge.TYPE), HiveSubjects.REGISTRY.of(access)), Talents.of(access))
    }

    /**
     * Makes the coming swarm bring [talent] rather than one by chance, or leaves it to chance again if that was chosen
     * already. Only what the swarm could bring anyway, and only once the hive's team has researched [Swarms.GUIDED].
     *
     * @return Whether it was accepted.
     */
    fun choose(talent: Identifier): Boolean {
        val ready = swarm ?: return false
        val access = level?.registryAccess() ?: return false
        val research = team()?.let(ItszuLib.TEAMS.state::team)?.get(Research.TYPE) ?: return false
        if (!TechTree.of(access).isResearched(Swarms.GUIDED, research) || talent !in swarmChoices()) return false
        swarm = ready.copy(chosen = talent.takeIf { it != ready.chosen })
        markDirty()
        return true
    }

    /** Makes a restless hive swarm on its next step rather than when it would. @return Whether it is restless. */
    fun hastenSwarm(level: ServerLevel): Boolean {
        swarm = swarm?.copy(at = level.gameTime) ?: return false
        markDirty()
        return true
    }

    /** Ticks for which the core pushed out last can still be caught, or null if there is none. */
    fun looseTicks(): Int? = level?.let { level -> loose?.let { (it.expiresAt - level.gameTime).toInt().coerceAtLeast(0) } }

    /** Draws one Archive nanite from the nearest host of [team] who has any. @return Whether there was one. */
    private fun drawFromHost(level: ServerLevel, team: UUID): Boolean {
        val host = NaniteHost.nearbyHosts(level, blockPos, HOST_RADIUS).firstOrNull { ItszuLib.TEAMS.state.teamOf(it.uuid)?.id == team }
        feeder = host?.uuid
        // Clients see them come from the host for as long as the core uses them ([clientTick]).
        return host != null && NaniteHost.draw(host, 1) > 0
    }

    private fun fillShell(level: ServerLevel, team: UUID) {
        if (!feeds) {
            feeder = null
            lastFeeder = null
            status = HiveStatus.FEED_OFF
            return
        }
        status = HiveStatus.FILLING
        shellTicks += STEP_TICKS
        if (shellTicks < SHELL_TICKS) {
            feeder = lastFeeder
            return
        }
        shellTicks = 0
        if (!drawFromHost(level, team)) {
            lastFeeder = null
            status = HiveStatus.NO_HOST
            // Look again on the next step.
            shellTicks = SHELL_TICKS
            return
        }
        lastFeeder = feeder
        slot.setSlot(0, IItemStack.of(HiveCoreShellItem.filled(shell())))
        if (core() == null) return
        lastFeeder = null
        FemtoParticles.naniteBurst(level, blockPos.center, NaniteArchetypes.ARCHIVE.color, 2 * BURST)
        level.playSound(null, blockPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .7f, 1.4f)
    }

    private fun report(level: ServerLevel) {
        val pos = GlobalPos.of(level.dimension(), blockPos)
        val owner = owner
        val core = core()
        if (owner == null || core == null) {
            HiveRegistry.remove(pos)
            reported = null
            return
        }
        val record = HiveRecord(pos, owner, core)
        if (record == reported) return
        HiveRegistry.report(record)
        reported = record
    }

    private fun showView(level: ServerLevel) {
        val target = study?.takeIf { status == HiveStatus.STUDYING }?.target
        val archetype = core()?.archetype ?: if (shell().isEmpty) "" else NaniteArchetypes.ARCHIVE.id
        val now = View(
            archetype, Optional.ofNullable(target?.pos), target?.entity?.map { level.getEntity(it)?.id ?: -1 }?.orElse(-1) ?: -1,
            feeder?.let { level.getPlayerByUUID(it)?.id } ?: -1, feeds, swarm != null,
        )
        if (now == view) return
        view = now
        leaf.refreshRegistration()
        sync()
    }

    private enum class Presence { HERE, UNKNOWN, GONE }

    /** One step with a core and a team. */
    private inner class Work(val level: ServerLevel, val core: HiveCore, val team: UUID, val known: HiveTeam, val subjects: HiveSubjects, val talents: Talents) {
        private val radius = core.stat(TalentStats.STUDY_RADIUS, talents).toInt().coerceIn(1, AreaSweep.MAX_RADIUS)

        fun run() {
            if (feeds) breed() else feeder = null
            if (!studies) {
                feeder = null
                status = HiveStatus.STUDY_OFF
            } else if (study == null) search() else study()
            swarm()
        }

        /** Gets ready to swarm, waits, and swarms. Last in a step: the core may be another one after it. */
        private fun swarm() {
            val core = core() ?: return
            if (loose?.let { gone(it) } == true) {
                loose = null
                markDirty()
            }
            val choices = if (loose == null) Swarms.choices(core, subjects.aspects(known.known), talents) else emptyList()
            if (choices.isEmpty()) return calm()
            val ready = swarm?.takeIf { it.core == core.id }
            if (ready == null) {
                swarm = HiveSwarm(core.id, level.gameTime + Swarms.wait(core, talents, level.random))
                markDirty()
                tell(Component.translatable("message.femtocraft.hive.restless", kindOf(core), blockPos.toShortString()))
            } else if (level.gameTime >= ready.at) release(core, choices, ready.chosen?.takeIf { it in choices })
        }

        /** Whether the core pushed out last is dead or caught. */
        private fun gone(loose: LooseCore): Boolean = level.gameTime >= loose.expiresAt ||
            (level.isLoaded(loose.pos) && (level.getBlockEntity(loose.pos) as? SwarmClusterBlockEntity)?.core()?.id != loose.core)

        private fun release(core: HiveCore, choices: List<Identifier>, chosen: Identifier?) {
            val random = level.random
            val shares = Swarms.shares(around.filterKeys { it !in skipped && subjects[it]?.isStudiedBy(core.archetype) == true }.mapValues { it.value.toDouble() }, subjects)
            val talent = chosen ?: Swarms.pick(Swarms.weights(core, choices, shares, subjects, talents), random) ?: return
            val copy = Swarms.copy(core, talent, random)
            val takesOver = random.nextDouble() < Swarms.takeover(core, copy, shares, talents)
            if (takesOver) {
                setCore(copy)
                // It carries on with what the old core was studying.
                study = study?.copy(core = copy.id)
            }
            val out = (if (takesOver) core else copy).copy(expiresAt = level.gameTime + Swarms.LOOSE_TICKS)
            calm()
            val at = SwarmClusterBlock.release(level, blockPos, out)
            loose = at?.let { LooseCore(out.id, it, out.expiresAt!!) }
            markDirty()

            val color = core.kind?.color ?: 0xFFFFFF
            FemtoParticles.naniteBurst(level, blockPos.center, color, 3 * BURST)
            FemtoParticles.naniteFlow(level, blockPos.center, (at ?: blockPos.above()).center, color, 2 * BURST)
            level.playSound(null, blockPos, SoundEvents.BEEHIVE_EXIT, SoundSource.BLOCKS, 1.5f, .7f)
            level.playSound(null, blockPos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, .7f, 1.2f)
            tell(Component.translatable("message.femtocraft.hive.swarmed.${if (takesOver) "new_stays" else "old_stays"}", kindOf(core), blockPos.toShortString(),
                talents[talent]?.displayName(talent)?.copy()?.withColor(color) ?: talent.toString(), (at ?: blockPos).toShortString(), Swarms.LOOSE_TICKS / (60 * 20)))
        }

        private fun kindOf(core: HiveCore): Component = core.archetypeName.copy().withColor(core.kind?.color ?: 0xFFFFFF)

        private fun interest(id: Identifier) = Hives.interest(id, core, known, subjects, talents)

        private fun breed() {
            val kind = core.kind ?: return
            if (core.isUnfounded || tank.bred.room <= 0) return
            if (mealKind != kind.id) {
                mealKind = kind.id
                meal = 0
            }
            if (!canFeed(kind.id)) {
                hungry = true
                return
            }
            breeding += STEP_TICKS * core.stat(TalentStats.BREED_RATE, talents) / BREED_TICKS
            markDirty()
            while (breeding >= 1.0 && tank.bred.room > 0 && feed(kind.id)) {
                breeding -= 1.0
                tank.bred.fill(NaniteStack(kind.id, 1), true)
            }
            // What it could not feed does not pile up.
            breeding = breeding.coerceAtMost(1.0)
        }

        private fun canFeed(archetype: String): Boolean =
            if (drinksPower(archetype)) battery.storage() >= POWER_PER_NANITE else meal > 0 || eats(food.get(0).toMinecraft()) > 0

        /** Uses up what one nanite is made of. */
        private fun feed(archetype: String): Boolean {
            if (!canFeed(archetype)) return false
            if (drinksPower(archetype)) {
                battery.setStorage(battery.storage() - POWER_PER_NANITE)
                return true
            }
            if (meal <= 0) meal = eats(food.split(0, 1).toMinecraft())
            meal--
            return true
        }

        private fun search() {
            if (status !in WAITING) status = HiveStatus.SEARCHING
            sweep.radius = radius
            val side = 2 * radius + 1
            val done = sweep.next(ILevel.of(level), blockPos, maxOf(MIN_SWEEP, side * side * side / PASS_STEPS)) { at ->
                if (at != blockPos) subjects.index.forBlock(level.getBlockState(at))?.let {
                    seen.merge(it.id, 1, Int::plus)
                    consider(it.id, HiveTarget(at.immutable()), at.center)
                }
            }
            if (!done) return
            for (entity in level.getEntities(null as Entity?, AABB(blockPos).inflate(radius.toDouble())) { it.isAlive }) {
                subjects.index.forEntity(entity.type)?.let {
                    seen.merge(it.id, 1, Int::plus)
                    consider(it.id, HiveTarget(entity.blockPosition(), Optional.of(entity.uuid)), entity.position())
                }
            }
            if (around != seen) {
                around = seen.toMap()
                markDirty()
            }
            seen.clear()
            val found = best
            status = when {
                found == null && sawBlocked -> HiveStatus.BLOCKED
                found != null -> HiveStatus.SAVING
                sawLocked -> HiveStatus.LOCKED
                sawStudied -> HiveStatus.ALL_STUDIED
                else -> HiveStatus.NOTHING_NEW
            }
            best = null
            sawLocked = false
            sawBlocked = false
            sawStudied = false
            // What is not new waits until there are nanites to spare.
            if (found == null || (found.interest != Interest.NEW && own() < KNOWN_RESERVE)) return
            study = HiveStudy(found.subject, found.target, core.id)
            status = HiveStatus.STUDYING
            missing = 0
            markDirty()
        }

        private fun consider(id: Identifier, target: HiveTarget, at: Vec3) {
            val interest = interest(id) ?: return
            if (interest == Interest.LOCKED) {
                sawLocked = true
                return
            }
            if (interest == Interest.BLOCKED) {
                sawBlocked = true
                return
            }
            if (interest == Interest.STUDIED) {
                sawStudied = true
                return
            }
            val candidate = Candidate(id, target, interest, at.distanceToSqr(blockPos.center))
            if (best?.let(candidate::beats) != false) best = candidate
        }

        private fun study() {
            val study = study ?: return
            val subject = subjects[study.subject]
            val interest = interest(study.subject)
            // The data, the team or what it has unlocked may have changed since the study started.
            if (subject == null || interest == null || interest >= Interest.STUDIED) return drop()
            when (find(study)) {
                Presence.GONE -> return drop()
                Presence.UNKNOWN -> return
                Presence.HERE -> {}
            }
            var paid = study.paid
            if (paid <= 0.0) {
                if (!takeNanite()) {
                    if (interest != Interest.NEW) return drop()
                    status = if (core.isUnfounded) (if (feeds) HiveStatus.NO_HOST else HiveStatus.FEED_OFF) else HiveStatus.NO_NANITES
                    return
                }
                paid += TICKS_PER_NANITE
            }
            status = HiveStatus.STUDYING
            val step = STEP_TICKS * core.stat(TalentStats.STUDY_SPEED, talents)
            val now = this@HiveBlockEntity.study!!.copy(progress = study.progress + step, paid = paid - step)
            this@HiveBlockEntity.study = now
            markDirty()
            if (now.progress >= subject.studyTime) finish(now, subject)
        }

        private fun drop() {
            endStudy()
            status = HiveStatus.SEARCHING
        }

        /** Looks for what is being studied: a moving entity's place is noted. */
        private fun find(study: HiveStudy): Presence {
            val uuid = study.target.entity.orElse(null)
            if (uuid == null) {
                if (!level.isLoaded(study.target.pos)) return Presence.UNKNOWN
                val state = level.getBlockState(study.target.pos)
                if (subjects.index.forBlock(state)?.id != study.subject || !reaches(study.target.pos.center, 0.0)) return Presence.GONE
                subjectName = state.block.name
                return Presence.HERE
            }
            val entity = level.getEntity(uuid)
            if (entity == null) {
                missing += STEP_TICKS
                return if (missing > MISSING_TICKS) Presence.GONE else Presence.UNKNOWN
            }
            missing = 0
            if (!entity.isAlive || subjects.index.forEntity(entity.type)?.id != study.subject || !reaches(entity.position(), ENTITY_LEEWAY)) return Presence.GONE
            subjectName = entity.type.description
            if (entity.blockPosition() != study.target.pos) {
                this@HiveBlockEntity.study = study.copy(target = study.target.copy(pos = entity.blockPosition()))
            }
            return Presence.HERE
        }

        /** An entity may be found in the corners of the searched box, and wander a little. */
        private fun reaches(at: Vec3, leeway: Double): Boolean {
            val box = AABB(blockPos).inflate(radius + leeway)
            return box.contains(at)
        }

        /** Bred nanites of the core's own kind. */
        private fun own(): Int = tank.bred.contents().filter { it.archetype == core.kind?.id }.sumOf { it.amount }

        /** A nanite to study with: a host's while the core is an Archive core, then the hive's own. */
        private fun takeNanite(): Boolean =
            if (core.isUnfounded) feeds && drawFromHost(level, team) else tank.bred.drain(NaniteStack(core.archetype, 1), true).amount > 0

        private fun finish(study: HiveStudy, subject: HiveSubject) {
            val name = subjectName
            val at = study.target.entity.map { level.getEntity(it)?.boundingBox?.center }.orElse(null) ?: study.target.pos.center
            val studied = Hives.studied(study.subject, core, subjects, talents)
            val next = if (!core.isUnfounded || studied.isUnfounded) studied
            else studied.copy(temperament = Swarms.temperament(Swarms.aspectsOf(studied.archetype, talents), level.random))
            setCore(next)
            endStudy()
            status = HiveStatus.SEARCHING

            TeamKnowledge.count(team, Discoveries.CATEGORY, study.subject)
            if (TeamKnowledge.learn(level.server, team, Discoveries.CATEGORY, study.subject)) {
                val aspects = Aspects.REGISTRY.of(level.registryAccess())
                val gained = Component.empty()
                subject.aspects.toSortedMap().entries.forEachIndexed { i, (aspect, n) ->
                    if (i > 0) gained.append(", ")
                    gained.append(aspects.displayName(aspect).copy().append(" $n").withColor(aspects[aspect]?.color ?: 0xFFFFFF))
                    FemtoParticles.naniteBurst(level, at, aspects[aspect]?.color ?: 0xFFFFFF, BURST)
                }
                level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.5f, .8f)
                tell(Component.translatable("message.femtocraft.hive.discovered", name, gained))
            }
            val color = next.kind?.color ?: 0xFFFFFF
            if (core.isUnfounded && !next.isUnfounded) {
                FemtoParticles.naniteBurst(level, blockPos.center, color, 2 * BURST)
                level.playSound(null, blockPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1f, 1.2f)
                tell(Component.translatable("message.femtocraft.hive.founded", next.archetypeName.copy().withColor(color)))
            }
            for (talent in next.talents - core.talents.toSet()) {
                FemtoParticles.naniteBurst(level, blockPos.center, color, 2 * BURST)
                level.playSound(null, blockPos, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, .7f, 1.2f)
                tell(Component.translatable("message.femtocraft.hive.learned", talents[talent]?.displayName(talent)?.copy()?.withColor(color) ?: talent.toString()))
            }
        }

        private fun tell(message: Component) {
            val members = ItszuLib.TEAMS.state.team(team)?.members?.keys ?: return
            for (player in level.server.playerList.players) if (player.uuid in members) player.sendSystemMessage(message)
        }
    }

    /**
     * Motes in the core's colour: a few about the hive, and while it studies a stream to the subject and a swarm circling
     * it, wherever it goes. While it uses a host's nanites, the same around the host and from them to the hive.
     */
    override fun clientTick() {
        val level = level ?: return
        val color = NaniteArchetypes.byId(view.archetype)?.color ?: return
        val hive = blockPos.center
        if (view.restless) {
            repeat(2) { FemtoParticles.show(level, FemtoParticles.orbiting(level.random, AABB(blockPos).inflate(level.random.nextDouble() * .4)), color) }
            if (level.random.nextInt(60) == 0) level.playLocalSound(blockPos, SoundEvents.BEEHIVE_WORK, SoundSource.BLOCKS, 1f, .6f, false)
        } else if (level.random.nextInt(12) == 0) FemtoParticles.show(level, FemtoParticles.orbiting(level.random, AABB(blockPos)), color)
        if (view.host >= 0) level.getEntity(view.host)?.boundingBox?.let { FemtoParticles.swarmTick(level, it, it.center, hive, NaniteHost.ARCHIVE_COLOR) }
        val subject = when {
            view.entity >= 0 -> level.getEntity(view.entity)?.boundingBox
            view.target.isPresent -> view.target.get().let { at -> level.getBlockState(at).getShape(level, at).let { if (it.isEmpty) AABB(at) else it.bounds().move(at) } }
            else -> null
        } ?: return
        FemtoParticles.swarmTick(level, subject, hive, subject.center, color)
    }

    companion object {
        // AI-DESIGN: hive-numbers
        const val STEP_TICKS = 5

        /** Ticks of study one Archive nanite pays for. */
        const val TICKS_PER_NANITE = 100

        /** Ticks to breed a nanite at the base rate. */
        const val BREED_TICKS = 200
        const val BRED_CAPACITY = 100

        /** Ticks to draw one of a shell's nanites from a host. */
        const val SHELL_TICKS = 20

        /** Bred nanites a hive keeps rather than study what its team knows already. */
        const val KNOWN_RESERVE = 50

        /** Power an Energy hive makes a nanite of. */
        const val POWER_PER_NANITE = 200.0
        const val BATTERY_SIZE = 2000.0
        private const val POWER_RATE = 10.0

        /** Whether hives of [archetype] live on power rather than items. */
        fun drinksPower(archetype: String): Boolean = archetype.equals(NaniteArchetypes.ENERGY.id, ignoreCase = true)

        /** Whether [stack] goes in a hive's core slot. */
        fun seats(stack: ItemStack): Boolean = stack.`is`(HiveContent.HIVE_CORE.get()) || stack.`is`(HiveContent.HIVE_CORE_SHELL.get())

        /** How near a host has to be to feed a shell or an Archive core, before their reach bonus. */
        const val HOST_RADIUS = 8.0

        /** Steps a pass over the surroundings takes, at most about: ten seconds. */
        private const val PASS_STEPS = 40
        private const val MIN_SWEEP = 64

        /** The last look around found nothing to do. */
        private val WAITING = setOf(HiveStatus.NOTHING_NEW, HiveStatus.LOCKED, HiveStatus.BLOCKED, HiveStatus.ALL_STUDIED, HiveStatus.SAVING)

        @JvmField
        val SKIPPED: Codec<Map<Identifier, Component>> = Codec.unboundedMap(Identifier.CODEC, ComponentSerialization.CODEC)
        private val KINDS: Codec<List<String>> = Codec.STRING.listOf()
        private val AROUND: Codec<Map<Identifier, Int>> = Codec.unboundedMap(Identifier.CODEC, Codec.INT)

        private const val MISSING_TICKS = 200
        private const val ENTITY_LEEWAY = 4.0
        private const val BURST = 16
        private const val TANK = "Tank"
        private const val FOOD = "Food"
        private const val NONE = "None"
    }
}

/** The slot a hive's core sits in. */
/** Takes a core or a shell only while it is empty: a click with another one must not swap them, on the screen either. */
private class CoreSlot(onChanged: Runnable) : ItemStorageArray(1, onChanged) {
    override fun canInsert(index: Int, stack: IItemStack): Boolean = get(index).isEmpty() && HiveBlockEntity.seats(stack.toMinecraft())
    override fun maxStackSize(index: Int): Int = 1
}

/**
 * The hive's block. Using it with a core or a core shell puts it in if the hive is empty; otherwise it opens the hive's screen. Either claims an
 * unclaimed hive ([HiveBlockEntity.claim]); another team's hive does neither.
 */
class HiveBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<HiveBlockEntity>(p, { HiveContent.HIVE_BE.get() }) {
    /** @return Whether [player] may go on. Server side. */
    private fun access(level: Level, pos: BlockPos, player: Player): Boolean {
        val be = level.getBlockEntity(pos) as? HiveBlockEntity ?: return false
        if (!be.canAccess(player)) {
            player.sendOverlayMessage(Component.translatable("message.femtocraft.hive.not_yours"))
            return false
        }
        be.claim(player.uuid)
        return true
    }

    override fun useItemOn(
        stack: ItemStack, state: BlockState, level: Level, pos: BlockPos, player: Player, hand: InteractionHand, hit: BlockHitResult,
    ): InteractionResult {
        if (!HiveBlockEntity.seats(stack)) return super.useItemOn(stack, state, level, pos, player, hand, hit)
        if (level.isClientSide) return InteractionResult.SUCCESS
        if (!access(level, pos, player)) return InteractionResult.FAIL
        val be = level.getBlockEntity(pos) as? HiveBlockEntity ?: return InteractionResult.FAIL
        if (!be.seat(stack)) return useWithoutItem(state, level, pos, player, hit)
        level.playSound(null, pos, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.BLOCKS, 1f, .8f)
        return InteractionResult.SUCCESS
    }

    override fun useWithoutItem(state: BlockState, level: Level, pos: BlockPos, player: Player, hitResult: BlockHitResult): InteractionResult {
        if (!level.isClientSide && !access(level, pos, player)) return InteractionResult.FAIL
        return super.useWithoutItem(state, level, pos, player, hitResult)
    }
}

/**
 * The hive's menu: the core's slot, what the hive is doing, what it eats, and its nanites. [ACTION_TAKE] takes up to [MOVED]
 * of the nanites it has bred; [ACTION_SKIP], [ACTION_UNSKIP] and [ACTION_KIND] choose what it leaves alone,
 * [ACTION_CHOOSE] what its next swarm brings, [ACTION_STUDIES] and [ACTION_FEEDS] whether it studies and feeds at all. The core's talents come with its stack, and the team's aspects are synced to its members already.
 */
class HiveMenu(containerId: Int, inventory: Inventory, be: HiveBlockEntity?) :
    FemtoMenu<HiveBlockEntity>(HiveContent.HIVE_MENU.get(), containerId, inventory, be) {
    private val slot: IItemStorage = be?.slot ?: IItemStorage.Empty

    /** Client copies. */
    var status = HiveStatus.EMPTY
        private set
    var subjectName: Component = Component.empty()
        private set
    var progress = 0.0
        private set
    var hungry = false
        private set

    var studies = true
        private set
    var feeds = true
        private set

    /** It will swarm soon. */
    var restless = false
        private set

    /** The talent players chose for the coming swarm, or null for one by chance. */
    var chosen: Identifier? = null
        private set

    /** Seconds for which the core pushed out last can still be caught; -1 if there is none. */
    var looseSeconds = -1
        private set

    /** How far along the next nanite is, 0 to 1. */
    var breeding = 0.0
        private set

    /** The host whose Archive nanites the core is using; empty for none. */
    var feeder: Component = Component.empty()
        private set
    var bred: List<NaniteStack> = emptyList()
        private set

    /** The subject being studied, or null. */
    var subject: Identifier? = null
        private set
    var skipped: Map<Identifier, Component> = emptyMap()
        private set
    var blockedKinds: Set<String> = emptySet()
        private set

    init {
        addStorageSlots(slot, SLOT_X, SLOT_Y)
        if (be != null) addBlockSlot(FoodSlot(be.food))
        addPlayerInventorySlots(inventory, INVENTORY_X, INVENTORY_Y)
        addSync(MenuSyncs.int({ (be?.status ?: HiveStatus.EMPTY).ordinal }, { status = HiveStatus.entries.getOrElse(it) { HiveStatus.EMPTY } }))
        addSync(MenuSync({ be?.subjectName ?: Component.empty() }, { subjectName = it }, ComponentSerialization.STREAM_CODEC))
        addSync(MenuSyncs.double({ be?.progress() ?: 0.0 }, { progress = it }))
        addSync(MenuSyncs.double({ be?.breeding ?: 0.0 }, { breeding = it }))
        addSync(MenuSyncs.int({ if (be?.hungry == true) 1 else 0 }, { hungry = it != 0 }))
        addSync(MenuSyncs.int({ if (be?.studies != false) 1 else 0 }, { studies = it != 0 }))
        addSync(MenuSyncs.int({ if (be?.feeds != false) 1 else 0 }, { feeds = it != 0 }))
        addSync(MenuSyncs.int({ if (be?.swarm != null) 1 else 0 }, { restless = it != 0 }))
        addSync(MenuSync({ Optional.ofNullable(be?.swarm?.chosen) }, { chosen = it.orElse(null) }, ByteBufCodecs.optional(Identifier.STREAM_CODEC).cast()))
        addSync(MenuSyncs.int({ be?.looseTicks()?.let { it / 20 } ?: -1 }, { looseSeconds = it }))
        addSync(MenuSync({ be?.feederName() ?: Component.empty() }, { feeder = it }, ComponentSerialization.STREAM_CODEC))
        addSync(MenuSync({ be?.tank?.bred?.contents() ?: emptyList() }, { bred = it }, NaniteMachineMenu.LIST))
        addSync(MenuSync({ Optional.ofNullable(be?.study?.subject) }, { subject = it.orElse(null) }, ByteBufCodecs.optional(Identifier.STREAM_CODEC).cast()))
        addSync(MenuSync({ be?.let(::linkedMachines).orEmpty() }, { machines = it }, ByteBufCodecs.fromCodecWithRegistries(LinkedMachine.CODEC.listOf())))
        addSync(MenuSync({ be?.skipped ?: emptyMap() }, { skipped = it }, ByteBufCodecs.fromCodecWithRegistries(HiveBlockEntity.SKIPPED)))
        addSync(MenuSync({ be?.blockedKinds?.sorted() ?: emptyList() }, { blockedKinds = it.toSet() }, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()).cast()))
    }

    /** The machines linked to the hive, oldest link first. */
    var machines: List<LinkedMachine> = emptyList()
        private set

    /** A machine linked to the hive. @param supported Whether it gets the hive's talents: not if the hive has too many, or it is out of range. */
    data class LinkedMachine(val pos: BlockPos, val name: Component, val supported: Boolean) {
        companion object {
            val CODEC: Codec<LinkedMachine> = RecordCodecBuilder.create { i ->
                i.group(
                    BlockPos.CODEC.fieldOf("pos").forGetter(LinkedMachine::pos), ComponentSerialization.CODEC.fieldOf("name").forGetter(LinkedMachine::name),
                    Codec.BOOL.fieldOf("supported").forGetter(LinkedMachine::supported),
                ).apply(i, ::LinkedMachine)
            }
        }
    }

    private fun linkedMachines(be: HiveBlockEntity): List<LinkedMachine> {
        val level = be.level as? ServerLevel ?: return emptyList()
        val pos = GlobalPos.of(level.dimension(), be.blockPos)
        val supported = HiveRegistry.state[pos]?.let { HiveLinks.supported(it, Talents.of(level.registryAccess())) }.orEmpty().toSet()
        return HiveLinks.state.to(pos).map {
            val at = it.machine.pos()
            val near = it.machine.dimension() == level.dimension() && level.isLoaded(at)
            LinkedMachine(at, if (near) level.getBlockState(at).block.name else Component.translatable("gui.femtocraft.hive.machines.unloaded"), it in supported)
        }
    }

    /** The core in the slot. */
    fun core(): HiveCore? = if (slot.size() == 0) null else HiveCore.of(slot.get(0).toMinecraft())

    /** The core shell in the slot, or an empty stack. */
    fun shell(): ItemStack = blockEntity?.shell() ?: ItemStack.EMPTY

    /** An Energy core's power. */
    @JvmField
    val battery = syncEnergy { be?.battery }

    /** What the hive eats: hidden until it has a core that eats. */
    private inner class FoodSlot(food: IItemStorage) : StorageSlot(food, WrapperContainerIItemStorage(food), 0, SLOT_X, FOOD_Y) {
        override fun isActive(): Boolean = hasItem() || core()?.let { !it.isUnfounded && !HiveBlockEntity.drinksPower(it.archetype) } == true
    }

    override fun stillValid(player: Player): Boolean =
        super.stillValid(player) && (player.level().isClientSide || blockEntity?.canAccess(player) != false)

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val be = blockEntity ?: return false
        when (action) {
            ACTION_TAKE -> take(be, player)
            ACTION_SKIP -> be.study?.subject?.takeIf { key(it) == data }?.let(be::skip)
            ACTION_UNSKIP -> be.skipped.keys.firstOrNull { key(it) == data }?.let(be::unskip)
            ACTION_KIND -> NaniteArchetypes.ALL.getOrNull(data)?.let { be.toggleKind(it.id) }
            ACTION_STUDIES -> be.toggleStudies()
            ACTION_FEEDS -> be.toggleFeeds()
            ACTION_CHOOSE -> be.core()?.let { core -> Talents.of(player.level().registryAccess()).inArchetype(core.archetype).keys.firstOrNull { key(it) == data } }?.let(be::choose)
            else -> return false
        }
        return true
    }

    private fun take(be: HiveBlockEntity, player: Player) {
        val tank = be.tank
        val own = PlayerNanites.tank(player)
        val before = tank.bred.contents()
        if (FragNaniteAutoIO.move(tank, own, MOVED) > 0) PlayerNanites.save(player, own)
        showTaken(be, player, before)
    }

    /** What was taken flows from the hive to [player] in its own colour, and is named above their hotbar. */
    private fun showTaken(be: HiveBlockEntity, player: Player, before: List<NaniteStack>) {
        val level = player.level() as? ServerLevel ?: return
        val left = be.tank.bred.contents().associate { it.archetype to it.amount }
        val taken = before.map { it.withAmount(it.amount - (left[it.archetype] ?: 0)) }.filter { it.amount > 0 }
        if (taken.isEmpty()) return
        val message = Component.empty()
        for ((i, stack) in taken.withIndex()) {
            val kind = NaniteArchetypes.byId(stack.archetype)
            val color = kind?.color ?: 0xFFFFFF
            FemtoParticles.naniteFlow(level, be.blockPos.center, player.position().add(0.0, player.bbHeight * .6, 0.0), color, 4 + 2 * stack.amount)
            if (i > 0) message.append(", ")
            message.append(Component.translatable("message.femtocraft.hive.taken", stack.amount, kind?.displayName ?: stack.archetype).withColor(color))
        }
        player.sendOverlayMessage(message)
    }

    companion object {
        const val ACTION_TAKE = 0

        /** Leave alone what is being studied, if its [key] is still the action's data. */
        const val ACTION_SKIP = 1

        /** Allow the skipped subject with the [key] in the action's data again. */
        const val ACTION_UNSKIP = 2

        /** Block or allow the archetype at the data's index of [NaniteArchetypes.ALL]. */
        const val ACTION_KIND = 3
        const val ACTION_STUDIES = 4
        const val ACTION_FEEDS = 5

        /** Choose the talent with the [key] in the action's data for the coming swarm ([HiveBlockEntity.choose]). */
        const val ACTION_CHOOSE = 6

        /** A subject or talent as the number a menu action carries. */
        fun key(subject: Identifier): Int = subject.toString().hashCode()
        const val MOVED = 10
        const val SLOT_X = 9
        const val SLOT_Y = 19
        const val FOOD_Y = 134
        const val INVENTORY_X = 47
        const val INVENTORY_Y = 153
    }
}
