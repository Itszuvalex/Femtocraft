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
import com.itszuvalex.femtocraft.nanite.NaniteRegistry
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.NaniteTank
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.femtocraft.nanite.SidedNaniteStorageConfiguration
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.adapters.ILevel
import com.itszuvalex.itszulib.api.storage.IItemStorage
import com.itszuvalex.itszulib.api.storage.ItemStorageArray
import com.itszuvalex.itszulib.api.utility.AreaSweep
import com.itszuvalex.itszulib.api.utility.NBTSerializationScope
import com.itszuvalex.itszulib.core.frag.FragDropInventory
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.core.frag.FragSidedConfiguration
import com.itszuvalex.itszulib.core.frag.InternalBlockEntityFragment
import com.itszuvalex.itszulib.core.frag.addTickableFragment
import com.itszuvalex.itszulib.menu.MenuSync
import com.itszuvalex.itszulib.menu.MenuSyncs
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
    SEARCHING,
    STUDYING,

    /** A study waits for an Archive nanite. */
    NO_FUEL,

    /** The last look around found nothing worth a study now; it keeps looking. */
    NOTHING_NEW,

    /** As [NOTHING_NEW], for an Archive core that found only subjects of archetypes its team has not unlocked. */
    LOCKED,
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

/** A hive's nanites as others see them: Archive nanites go in as [fuel] and stay, [bred] nanites only come out. */
class HiveTank(val fuel: NaniteTank, val bred: NaniteTank) : INaniteTank {
    override val capacity: Int get() = fuel.capacity + bred.capacity
    override val amount: Int get() = fuel.amount + bred.amount
    override fun contents(): List<NaniteStack> = fuel.contents() + bred.contents()
    override fun canFill(stack: NaniteStack): Boolean = fuel.canFill(stack)
    override fun canDrain(stack: NaniteStack): Boolean = bred.canDrain(stack)
    override fun fill(stack: NaniteStack, doFill: Boolean): NaniteStack = fuel.fill(stack, doFill)
    override fun drain(stack: NaniteStack, doDrain: Boolean): NaniteStack = bred.drain(stack, doDrain)
    override fun serialize(output: ValueOutput) {
        fuel.serialize(output.child("Fuel"))
        bred.serialize(output.child("Bred"))
    }

    override fun deserialize(input: ValueInput) {
        fuel.deserialize(input.childOrEmpty("Fuel"))
        bred.deserialize(input.childOrEmpty("Bred"))
    }
}

/**
 * The body of a nanite hive (DECISIONS D29): it holds a [HiveCore] and lets it work. Claimed by the first player to use it,
 * like an Archive; it works for that player's team, whichever that is now.
 *
 * Every [STEP_TICKS] ticks, with a core:
 * - It looks at the blocks around it a few at a time ([AreaSweep], as far as [TalentStats.STUDY_RADIUS]) and, at the end of
 *   each pass, at the animals, for the subject that would give it most ([Hives.interest]), the nearest first.
 * - It studies that for the subject's time ([TalentStats.STUDY_SPEED]), using an Archive nanite every
 *   [TICKS_PER_NANITE] ticks of study: its own [HiveTank.fuel], or, for something new, a host's of the team within
 *   [HOST_RADIUS] blocks. What the team already knows is only studied on the hive's own fuel, so a hive with nothing left
 *   to find does not eat its host. A subject that goes away ends the study.
 * - A finished study is the core's ([Hives.studied]): it may found an Archive core or teach a talent. The first of a
 *   subject in the team is a discovery ([Discoveries]).
 * - A core that has its archetype breeds nanites of it, one every [BREED_TICKS] ticks ([TalentStats.BREED_RATE]).
 *
 * Its core is reported to [HiveRegistry]. Gaining talents from aspects (swarming) is plan milestone M3.
 */
class HiveBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(HiveContent.HIVE_BE.get(), pos, state) {
    @JvmField
    val slot: ItemStorageArray = CoreSlot { markDirty() }

    @JvmField
    val tank = HiveTank(
        NaniteTank(FUEL_CAPACITY, { markDirty() }) { _, stack -> stack.isSameNanite(NaniteRegistry.archive(1)) },
        NaniteTank(BRED_CAPACITY, { markDirty() }),
    )

    var owner: UUID? = null
        private set
    var study: HiveStudy? = null
        private set
    var status = HiveStatus.EMPTY
        private set

    /** The name of the thing being studied. Not saved: found again each step. */
    var subjectName: Component = Component.empty()
        private set

    private var breeding = 0.0
    private val sweep = AreaSweep(TalentStats.STUDY_RADIUS.base.toInt(), AreaSweep.Shape.SPHERE)

    private class Candidate(val subject: Identifier, val target: HiveTarget, val interest: Interest, val distance: Double)

    private var best: Candidate? = null
    private var sawLocked = false

    /** Ticks for which the studied entity has not been found: entities load after block entities do. */
    private var missing = 0
    private var reported: HiveRecord? = null

    /** What clients see: the core's archetype and the thing being studied (an entity by its network id). */
    data class View(val archetype: String = "", val target: Optional<BlockPos> = Optional.empty(), val entity: Int = -1) {
        companion object {
            @JvmField
            val CODEC: Codec<View> = RecordCodecBuilder.create { i ->
                i.group(
                    Codec.STRING.optionalFieldOf("archetype", "").forGetter(View::archetype),
                    BlockPos.CODEC.optionalFieldOf("target").forGetter(View::target),
                    Codec.INT.optionalFieldOf("entity", -1).forGetter(View::entity),
                ).apply(i, ::View)
            }
        }
    }

    var view = View()
        private set

    init {
        fragList.addInternalFragment(FragData("Hive", FragData.LEVEL_AND_DESCRIPTION, ::save, ::load))
        // Not an item capability: cores are put in and taken out by hand.
        fragList.addInternalFragment(FragDropInventory(slot))
        fragList.addInternalFragment(object : InternalBlockEntityFragment() {
            override fun name(): String = "HiveRecord"
            override fun handlesScope(scope: NBTSerializationScope): Boolean = false
            override fun serializeTo(scope: NBTSerializationScope, output: ValueOutput) {}
            override fun deserialize(input: ValueInput, scope: NBTSerializationScope) {}
            override fun onRemove(level: ILevel, pos: BlockPos, blockStatePrev: BlockState) {
                (level.toMinecraft() as? ServerLevel)?.let { HiveRegistry.remove(GlobalPos.of(it.dimension(), pos)) }
            }
        })
        fragList.addFragment(FragSidedConfiguration(
            "NaniteConfig",
            SidedNaniteStorageConfiguration({ TANK }, mapOf(NONE to INaniteTank.EMPTY, TANK to tank)) { Direction.NORTH },
            NaniteModules.NANITE_STORAGE_CONFIGURABLE,
        ))
        fragList.addFragment(FragNaniteTank(tank))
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
        output.putDouble("Breeding", breeding)
    }

    private fun load(scope: NBTSerializationScope, input: ValueInput) {
        if (scope == NBTSerializationScope.DESCRIPTION) {
            view = input.read("View", View.CODEC).orElse(View())
            return
        }
        owner = input.read("Owner", UUIDUtil.CODEC).orElse(null)
        slot.deserialize(input.childOrEmpty("Core"))
        study = input.read("Study", HiveStudy.CODEC).orElse(null)
        breeding = input.getDoubleOr("Breeding", 0.0)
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

    /** Puts one core of [stack] in, if there is room for it. @return Whether it went in. */
    fun seat(stack: ItemStack): Boolean {
        if (!slot.get(0).isEmpty() || !stack.`is`(HiveContent.HIVE_CORE.get())) return false
        slot.setSlot(0, IItemStack.of(stack.split(1)))
        return true
    }

    /** How far the study is, from 0 to 1. */
    fun progress(): Double {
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
        val core = core()
        if (core == null || study?.core != core.id) endStudy()
        val team = team()?.let(ItszuLib.TEAMS.state::team)
        when {
            core == null -> status = HiveStatus.EMPTY
            team == null -> status = HiveStatus.UNCLAIMED
            else -> {
                val talents = Talents.of(level.registryAccess())
                val technologies = TechTree.of(level.registryAccess())
                val research = team.get(Research.TYPE)
                val known = Discoveries.subjects(team.get(Knowledge.TYPE))
                val view = HiveTeam(known) { a -> NaniteArchetypes.byId(a)?.isUnlocked(technologies, research) == true }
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
        val now = View(core()?.archetype ?: "", Optional.ofNullable(target?.pos), target?.entity?.map { level.getEntity(it)?.id ?: -1 }?.orElse(-1) ?: -1)
        if (now == view) return
        view = now
        sync()
    }

    private enum class Presence { HERE, UNKNOWN, GONE }

    /** One step with a core and a team. */
    private inner class Work(val level: ServerLevel, val core: HiveCore, val team: UUID, val known: HiveTeam, val subjects: HiveSubjects, val talents: Talents) {
        private val radius = core.stat(TalentStats.STUDY_RADIUS, talents).toInt().coerceIn(1, AreaSweep.MAX_RADIUS)

        fun run() {
            breed()
            if (study == null) search() else study()
        }

        private fun interest(id: Identifier) = Hives.interest(id, core, known, subjects, talents)

        private fun breed() {
            val kind = core.kind ?: return
            if (core.isUnfounded || tank.bred.room <= 0) return
            breeding += STEP_TICKS * core.stat(TalentStats.BREED_RATE, talents) / BREED_TICKS
            val whole = breeding.toInt()
            if (whole <= 0) return
            breeding -= whole
            tank.bred.fill(NaniteStack(kind.id, whole), true)
        }

        private fun search() {
            if (status != HiveStatus.NOTHING_NEW && status != HiveStatus.LOCKED) status = HiveStatus.SEARCHING
            sweep.radius = radius
            val side = 2 * radius + 1
            val done = sweep.next(ILevel.of(level), blockPos, maxOf(MIN_SWEEP, side * side * side / PASS_STEPS)) { at ->
                if (at != blockPos) subjects.index.forBlock(level.getBlockState(at))?.let { consider(it.id, HiveTarget(at.immutable()), at.center) }
            }
            if (!done) return
            for (entity in level.getEntities(null as Entity?, AABB(blockPos).inflate(radius.toDouble())) { it.isAlive }) {
                subjects.index.forEntity(entity.type)?.let { consider(it.id, HiveTarget(entity.blockPosition(), Optional.of(entity.uuid)), entity.position()) }
            }
            val found = best
            status = if (sawLocked) HiveStatus.LOCKED else HiveStatus.NOTHING_NEW
            best = null
            sawLocked = false
            // What is not new waits for fuel of the hive's own.
            if (found == null || (found.interest != Interest.NEW && tank.fuel.amount == 0)) return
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
            val distance = at.distanceToSqr(blockPos.center)
            val best = best
            if (best == null || interest < best.interest || (interest == best.interest && distance < best.distance)) this@HiveBlockEntity.best = Candidate(id, target, interest, distance)
        }

        private fun study() {
            val study = study ?: return
            val subject = subjects[study.subject]
            val interest = interest(study.subject)
            // The data, the team or what it has unlocked may have changed since the study started.
            if (subject == null || interest == null || interest == Interest.LOCKED) return drop()
            when (find(study)) {
                Presence.GONE -> return drop()
                Presence.UNKNOWN -> return
                Presence.HERE -> {}
            }
            var paid = study.paid
            if (paid <= 0.0) {
                if (!takeNanite(interest)) {
                    if (interest != Interest.NEW) return drop()
                    status = HiveStatus.NO_FUEL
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

        private fun takeNanite(interest: Interest): Boolean {
            if (tank.fuel.drain(NaniteRegistry.archive(1), true).amount > 0) return true
            if (interest != Interest.NEW) return false
            val host = NaniteHost.nearbyHosts(level, blockPos, HOST_RADIUS).firstOrNull { ItszuLib.TEAMS.state.teamOf(it.uuid)?.id == team } ?: return false
            return NaniteHost.drawTo(host, 1, level, blockPos.center) > 0
        }

        private fun finish(study: HiveStudy, subject: HiveSubject) {
            val name = subjectName
            val at = study.target.entity.map { level.getEntity(it)?.boundingBox?.center }.orElse(null) ?: study.target.pos.center
            val next = Hives.studied(study.subject, core, subjects, talents)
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
     * it, wherever it goes.
     */
    override fun clientTick() {
        val level = level ?: return
        val color = NaniteArchetypes.byId(view.archetype)?.color ?: return
        val random = level.random
        val hive = blockPos.center
        if (random.nextInt(12) == 0) orbit(level, AABB(blockPos), color)
        val subject = when {
            view.entity >= 0 -> level.getEntity(view.entity)?.boundingBox
            view.target.isPresent -> view.target.get().let { at -> level.getBlockState(at).getShape(level, at).let { if (it.isEmpty) AABB(at) else it.bounds().move(at) } }
            else -> null
        } ?: return
        if (random.nextInt(2) == 0) orbit(level, subject, color)
        if (random.nextInt(4) == 0) {
            val to = subject.center.subtract(hive).scale(1.0 - FemtoParticles.NANITE_FRICTION)
            fun jitter() = (random.nextDouble() - .5) * .6
            level.addParticle(FemtoParticles.nanite(color), hive.x + jitter(), hive.y + jitter(), hive.z + jitter(), to.x, to.y, to.z)
        }
    }

    /** One mote somewhere around [box], setting off around it. */
    private fun orbit(level: Level, box: AABB, color: Int) {
        val random = level.random
        val angle = random.nextDouble() * Math.PI * 2
        val radius = maxOf(box.xsize, box.zsize) / 2 + .15 + random.nextDouble() * .25
        val x = Math.cos(angle)
        val z = Math.sin(angle)
        level.addParticle(
            FemtoParticles.nanite(color),
            box.center.x + x * radius, box.minY + random.nextDouble() * (box.ysize + .3), box.center.z + z * radius,
            -z * ORBIT_SPEED * radius, (random.nextDouble() - .4) * .01, x * ORBIT_SPEED * radius,
        )
    }

    companion object {
        const val STEP_TICKS = 5

        /** Ticks of study one Archive nanite pays for. */
        const val TICKS_PER_NANITE = 100

        /** Ticks to breed a nanite at the base rate. */
        const val BREED_TICKS = 200
        const val FUEL_CAPACITY = 50
        const val BRED_CAPACITY = 100

        /** How near a host has to be to feed a study, before their reach bonus. */
        const val HOST_RADIUS = 8.0

        /** Steps a pass over the surroundings takes, at most about: ten seconds. */
        private const val PASS_STEPS = 40
        private const val MIN_SWEEP = 64

        private const val MISSING_TICKS = 200
        private const val ENTITY_LEEWAY = 4.0
        private const val BURST = 16
        private const val ORBIT_SPEED = .05
        private const val TANK = "Tank"
        private const val NONE = "None"
    }
}

/** The slot a hive's core sits in. */
private class CoreSlot(onChanged: Runnable) : ItemStorageArray(1, onChanged) {
    override fun canInsert(index: Int, stack: IItemStack): Boolean = stack.toMinecraft().`is`(HiveContent.HIVE_CORE.get())
    override fun maxStackSize(index: Int): Int = 1
}

/**
 * The hive's block. Using it with a core puts the core in; otherwise it opens the hive's screen. Either claims an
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
        if (!stack.`is`(HiveContent.HIVE_CORE.get())) return super.useItemOn(stack, state, level, pos, player, hand, hit)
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
 * The hive's menu: the core's slot, what the hive is doing, and its nanites. [ACTION_FEED] gives it up to [MOVED] of the
 * player's Archive nanites, [ACTION_TAKE] takes up to as many of the nanites it has bred. The core's talents come with its
 * stack, and the team's aspects are synced to its members already.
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
    var fuel = 0
        private set
    var bred: List<NaniteStack> = emptyList()
        private set

    init {
        addStorageSlots(slot, SLOT_X, SLOT_Y)
        addPlayerInventorySlots(inventory, INVENTORY_X, INVENTORY_Y)
        addSync(MenuSyncs.int({ (be?.status ?: HiveStatus.EMPTY).ordinal }, { status = HiveStatus.entries.getOrElse(it) { HiveStatus.EMPTY } }))
        addSync(MenuSync({ be?.subjectName ?: Component.empty() }, { subjectName = it }, ComponentSerialization.STREAM_CODEC))
        addSync(MenuSyncs.double({ be?.progress() ?: 0.0 }, { progress = it }))
        addSync(MenuSyncs.int({ be?.tank?.fuel?.amount ?: 0 }, { fuel = it }))
        addSync(MenuSync({ be?.tank?.bred?.contents() ?: emptyList() }, { bred = it }, NaniteMachineMenu.LIST))
    }

    /** The core in the slot. */
    fun core(): HiveCore? = if (slot.size() == 0) null else HiveCore.of(slot.get(0).toMinecraft())

    override fun stillValid(player: Player): Boolean =
        super.stillValid(player) && (player.level().isClientSide || blockEntity?.canAccess(player) != false)

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        val be = blockEntity ?: return false
        val tank = be.tank
        val own = PlayerNanites.tank(player)
        val before = tank.bred.contents()
        val moved = when (action) {
            ACTION_FEED -> FragNaniteAutoIO.move(own, tank, MOVED)
            ACTION_TAKE -> FragNaniteAutoIO.move(tank, own, MOVED)
            else -> return false
        }
        if (moved > 0) PlayerNanites.save(player, own)
        if (action == ACTION_TAKE) showTaken(be, player, before)
        return true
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
        const val ACTION_FEED = 0
        const val ACTION_TAKE = 1
        const val MOVED = 10
        const val SLOT_X = 9
        const val SLOT_Y = 19
        const val INVENTORY_X = 47
        const val INVENTORY_Y = 153
    }
}
