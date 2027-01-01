package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.research.TechTreeLayout.Point
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.level.block.BreakBlockEvent

/** Digs faster by [bonus] (.5 is half as fast again); several add up. */
class SwiftEdgeWeave(id: Identifier, val bonus: Float) : Weave(id, EquipmentSlot.MAINHAND)

/**
 * The items that can be opened, and opening them: a nanite host whose team knows Nanite Arts lays a pickaxe on an
 * integration bench ([IntegrationBenchBlockEntity]) and uses that.
 * A first draft with one hand-placed tree, to find out whether the puzzle is any good.
 */
object Lattices {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
    private fun mc(path: String) = Identifier.withDefaultNamespace(path)
    private val TECHNOLOGY = id("nanite_arts")

    // AI-DESIGN: arts-lattice
    @JvmField val SWIFT_EDGE = Weaves.register(SwiftEdgeWeave(id("swift_edge"), .5f))
    @JvmField val KEEN_EDGE = Weaves.register(SwiftEdgeWeave(id("keen_edge"), 1f))

    /** Archive nanites of the player's own to add a node, besides its cost. */
    const val NANITES = 1

    /** The chance to burn, for each block dug and point of unheld heat. */
    const val BURN_CHANCE = .04f

    /** Seconds on fire. */
    const val BURN_SECONDS = 2f

    /** The chance to wear once more, for each block dug and point of unheld tension. */
    const val WEAR_CHANCE = .2f

    /** The share of its durability an item loses for each point of tension it is closed with. */
    const val CLOSING_DAMAGE = .08f

    /** So many [nanites] of an archetype, and so much of each of [microstructures]. */
    private fun cost(nanites: Pair<String, Int>, vararg microstructures: Pair<String, Int>) = Materials(microstructures.associate { (kind, n) -> id(kind) to n }, mapOf(nanites))

    /**
     * Either ability alone is easy, both together take six nodes and no mistakes, a keen edge the whole room, and everything never fits.
     */
    @JvmField
    val PICKAXE = run {
        val heat = Strain.HEAT
        val tension = Strain.TENSION
        Lattice(listOf(
            LatticeNode(id("copper_veins"), mc("copper_ingot"), emptyList(), emptyMap(), mapOf(heat to 2), position = Point(0f, .5f), cost = cost("Industry" to 2, "conductive_filaments" to 4)),
            LatticeNode(id("aligned_grain"), mc("iron_ingot"), emptyList(), emptyMap(), mapOf(tension to 2), position = Point(0f, 2.5f), cost = cost("Industry" to 2, "mineral_mesh" to 8)),
            LatticeNode(id("swift_edge"), mc("golden_pickaxe"), listOf(id("copper_veins")), mapOf(heat to 3, tension to 1), emptyMap(), SWIFT_EDGE.id, Point(1f, 0f), cost = cost("Industry" to 4, "conductive_filaments" to 8, "crystal_grains" to 4)),
            LatticeNode(id("cooling_fins"), mc("packed_ice"), listOf(id("copper_veins")), mapOf(tension to 1), mapOf(heat to 3), position = Point(1f, 1f), cost = cost("Industry" to 2, "capillaries" to 6, "gel_matrix" to 4)),
            LatticeNode(id("braced_lattice"), mc("iron_bars"), listOf(id("aligned_grain")), mapOf(heat to 1), mapOf(tension to 3), position = Point(1f, 2f), cost = cost("Industry" to 2, "mineral_mesh" to 8, "fibre_scaffold" to 8)),
            LatticeNode(id("self_mending"), mc("slime_ball"), listOf(id("aligned_grain")), mapOf(heat to 1, tension to 3), emptyMap(), SelfMendingWeave.id, Point(1f, 3f), cost = cost("Growth" to 4, "protein_strands" to 12, "gel_matrix" to 8)),
            LatticeNode(id("keen_edge"), mc("diamond_pickaxe"), listOf(id("swift_edge")), mapOf(heat to 4, tension to 2), emptyMap(), KEEN_EDGE.id, Point(2f, 0f), cost = cost("Industry" to 8, "crystal_grains" to 16, "mineral_mesh" to 8)),
            LatticeNode(id("phase_core"), mc("amethyst_shard"), listOf(id("cooling_fins"), id("braced_lattice")), emptyMap(), mapOf(heat to 3, tension to 3), position = Point(2f, 1.5f), cost = cost("Energy" to 4, "crystal_grains" to 12, "luminous_cells" to 8)),
        ), room = 7)
    }

    /** The lattice of [stack], always the same for the same item; null if it cannot be opened. */
    fun of(stack: ItemStack): Lattice? = if (stack.`is`(ItemTags.PICKAXES)) PICKAXE else null

    fun state(stack: ItemStack): LatticeState = stack.getOrDefault(LatticeState.COMPONENT.get(), LatticeState.EMPTY)

    /** How much of [kind] the closed item [stack] does not hold. */
    fun flaw(stack: ItemStack, kind: Strain): Int = state(stack).let { if (it.open) 0 else of(stack)?.unheld(it, kind) ?: 0 }

    /** Whether [player] may open items; tells them why not. */
    internal fun mayOpen(player: Player): Boolean {
        val why = when {
            !NaniteHost.isHost(player) -> "message.femtocraft.lattice.not_host"
            !TechTree.isResearched(player, TECHNOLOGY) -> "message.femtocraft.lattice.unknown"
            else -> return true
        }
        player.sendOverlayMessage(Component.translatable(why))
        return false
    }

    /** Opens [stack], if [player] may. @return Whether it is open now. */
    fun open(player: ServerPlayer, stack: ItemStack, at: Vec3): Boolean {
        if (of(stack) == null || !mayOpen(player)) return false
        val state = state(stack)
        if (!state.open) {
            stack.set(LatticeState.COMPONENT.get(), state.copy(open = true))
            sound(player, at, SoundEvents.AMETHYST_BLOCK_CHIME, .7f)
            FemtoParticles.naniteBurst(player.level(), at, NaniteHost.ARCHIVE_COLOR, 30)
        }
        return true
    }

    /**
     * Picks the node [id] to be drawn into the open [stack], which floats [at], for [NANITES] of [player]'s Archive nanites. Its cost, free
     * in creative mode, must be in [supply] but comes bit by bit ([infuse]). A shattered stack is empty.
     */
    fun add(player: ServerPlayer, stack: ItemStack, id: Identifier, at: Vec3, supply: Supply): Added {
        val lattice = of(stack) ?: return Added.NOT_POSSIBLE
        val (result, next) = lattice.add(state(stack), id, player.abilities.instabuild)
        if (result == Added.NOT_POSSIBLE || NaniteHost.archiveNanites(player) < NANITES) return Added.NOT_POSSIBLE
        if (!player.abilities.instabuild && !supply.available.covers(lattice.nodes.getValue(id).cost)) return Added.NOT_POSSIBLE
        NaniteHost.drawTo(player, NANITES, player.level(), at)
        if (result == Added.SHATTERED) {
            player.sendSystemMessage(Component.translatable("message.femtocraft.lattice.shattered", stack.hoverName).withStyle(ChatFormatting.RED))
            stack.count = 0
            sound(player, at, SoundEvents.ITEM_BREAK.value(), .8f)
            FemtoParticles.naniteBurst(player.level(), at, 0xFF5030, 60)
        } else {
            stack.set(LatticeState.COMPONENT.get(), next)
            if (result == Added.RUSHED) sound(player, at, SoundEvents.FIRE_EXTINGUISH, 1.4f)
            else sound(player, at, SoundEvents.BEACON_ACTIVATE, 1.8f)
        }
        return result
    }

    /** Draws a little more out of [supply] into what is on its way into [stack], which floats [at]. @return Whether anything changed. */
    fun infuse(level: ServerLevel, stack: ItemStack, at: Vec3, supply: Supply): Boolean {
        val lattice = of(stack) ?: return false
        val state = state(stack)
        if (!state.open || state.infusing.isEmpty()) return false
        val next = lattice.infuse(state, supply.available) { unit, free -> if (free) true.also { supply.show(level, unit, at) } else supply.take(level, unit, at) }
        if (next == state) return false
        stack.set(LatticeState.COMPONENT.get(), next)
        val locked = next.nodes.drop(state.nodes.size)
        for (id in locked) {
            sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, .8f + .1f * next.nodes.size)
            sound(level, at, SoundEvents.IRON_TRAPDOOR_CLOSE, 1.6f, .4f)
            FemtoParticles.naniteBurst(level, at, lattice.nodes[id]?.strain?.maxByOrNull { it.value }?.key?.color?.and(0xFFFFFF) ?: NaniteHost.ARCHIVE_COLOR, 24)
        }
        // Rises as it fills.
        if (locked.isEmpty()) next.infusing.maxOf { it.progress(lattice.nodes.getValue(it.node).cost) }.let { sound(level, at, SoundEvents.AMETHYST_BLOCK_HIT, .6f + it, .35f) }
        return true
    }

    /**
     * Keeps [stack], which floats [at], open for another [Lattice.HOLD_TICKS] with what [pay] gets for the amount it costs. Without that it
     * heats up and in the end closes itself. @return Whether anything changed.
     */
    fun hold(level: ServerLevel, stack: ItemStack, at: Vec3, steadied: Int, pay: (Int) -> Boolean): Boolean {
        val lattice = of(stack) ?: return false
        val state = state(stack)
        if (!state.open || state.holding == null) return false
        val upkeep = lattice.upkeep(state, steadied)
        val next = lattice.hold(state, upkeep == 0 || pay(upkeep))
        if (next == state) return false
        if (!next.open) finish(level, stack, lattice, state, next, at) else stack.set(LatticeState.COMPONENT.get(), next)
        if (next.rushed > state.rushed) {
            sound(level, at, SoundEvents.FIRE_EXTINGUISH, .8f)
            FemtoParticles.naniteBurst(level, at, Strain.HEAT.color and 0xFFFFFF, if (next.open) 16 else 50)
        }
        return true
    }

    /** What becomes of [stack] when it leaves its bench: one that is still being worked on heats up. */
    fun letGo(stack: ItemStack) {
        val state = state(stack)
        val next = of(stack)?.letGo(state) ?: return
        if (next != state) stack.set(LatticeState.COMPONENT.get(), next)
    }

    /** Closes [stack] as it is: it has its abilities now, and whatever flaws its lattice leaves. */
    fun close(player: ServerPlayer, stack: ItemStack, at: Vec3): Boolean {
        val lattice = of(stack) ?: return false
        val state = state(stack)
        if (!state.open) return false
        finish(player.level(), stack, lattice, state, lattice.close(state), at)
        return true
    }

    /** Makes the open [stack], so far in [state], the [closed] item. */
    private fun finish(level: ServerLevel, stack: ItemStack, lattice: Lattice, state: LatticeState, closed: LatticeState, at: Vec3) {
        if (closed.nodes.isEmpty()) stack.remove(LatticeState.COMPONENT.get()) else stack.set(LatticeState.COMPONENT.get(), closed)
        val weaves = Weaves.of(stack) + (lattice.weaves(closed) - Weaves.of(stack).toSet())
        if (weaves.isNotEmpty()) stack.set(Weaves.COMPONENT.get(), weaves)
        val worse = closed.paid - state.paid
        // Damaged, never broken by it.
        if (worse > 0) stack.damageValue = minOf(stack.maxDamage - 1, stack.damageValue + (stack.maxDamage * CLOSING_DAMAGE * worse).toInt())
        sound(level, at, if (lattice.isSound(closed)) SoundEvents.ANVIL_USE else SoundEvents.ANVIL_LAND, 1.3f)
    }

    /** What digging one block with [stack] does to [player], by its flaws. */
    fun dug(player: ServerPlayer, stack: ItemStack) {
        val level = player.level()
        if (player.abilities.instabuild) return
        if (level.random.nextFloat() < BURN_CHANCE * flaw(stack, Strain.HEAT)) player.igniteForSeconds(BURN_SECONDS)
        if (level.random.nextFloat() < WEAR_CHANCE * flaw(stack, Strain.TENSION)) stack.hurtAndBreak(1, player, EquipmentSlot.MAINHAND)
    }

    /** How many times faster [stack] digs; 0 while it is open. */
    fun digSpeed(stack: ItemStack): Float =
        if (state(stack).open) 0f else 1f + Weaves.of(stack).sumOf { ((Weaves[it] as? SwiftEdgeWeave)?.bonus ?: 0f).toDouble() }.toFloat()

    private fun sound(player: ServerPlayer, at: Vec3, sound: SoundEvent, pitch: Float) = sound(player.level(), at, sound, pitch)

    private fun sound(level: ServerLevel, at: Vec3, sound: SoundEvent, pitch: Float, volume: Float = .7f) =
        level.playSound(null, BlockPos.containing(at), sound, SoundSource.BLOCKS, volume, pitch)

    fun init() {
        LatticeState.COMPONENT
        NeoForge.EVENT_BUS.addListener { event: PlayerEvent.BreakSpeed ->
            val speed = digSpeed(event.entity.mainHandItem)
            if (speed != 1f) event.newSpeed *= speed
        }
        NeoForge.EVENT_BUS.addListener { event: BreakBlockEvent -> (event.player as? ServerPlayer)?.let { dug(it, it.mainHandItem) } }
        NeoForge.EVENT_BUS.addListener { event: ItemTooltipEvent ->
            val stack = event.itemStack
            if (state(stack).open) event.toolTip.add(Component.translatable("lattice.femtocraft.open").withStyle(ChatFormatting.YELLOW))
            else if (of(stack) != null && event.entity?.let { NaniteHost.isHost(it) && TechTree.isResearched(it, TECHNOLOGY) } == true)
                event.toolTip.add(Component.translatable("lattice.femtocraft.hint").withStyle(ChatFormatting.DARK_AQUA))
            if (Grids.of(stack) != null && event.entity?.let { NaniteHost.isHost(it) && TechTree.isResearched(it, TECHNOLOGY) } == true)
                event.toolTip.add(Component.translatable("pit.femtocraft.hint").withStyle(ChatFormatting.DARK_AQUA))
            for (kind in Strain.entries) if (flaw(stack, kind) > 0) event.toolTip.add(kind.flaw.copy().withStyle(ChatFormatting.RED))
        }
    }
}
