package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.itszulib.menu.MenuCore
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.research.TechTreeLayout.Point
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.ItemTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import net.neoforged.neoforge.event.level.block.BreakBlockEvent

/** Digs faster by [bonus] (.5 is half as fast again); several add up. */
class SwiftEdgeWeave(id: Identifier, val bonus: Float) : Weave(id, EquipmentSlot.MAINHAND)

/**
 * The items that can be opened, and opening them: a nanite host whose team knows Nanite Arts sneaks and uses a pickaxe.
 * A first draft with one hand-placed tree, to find out whether the puzzle is any good.
 */
object Lattices {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
    private fun mc(path: String) = Identifier.withDefaultNamespace(path)
    private val TECHNOLOGY = id("nanite_arts")

    // AI-DESIGN: arts-lattice
    @JvmField val SWIFT_EDGE = Weaves.register(SwiftEdgeWeave(id("swift_edge"), .5f))
    @JvmField val KEEN_EDGE = Weaves.register(SwiftEdgeWeave(id("keen_edge"), 1f))

    /** Archive nanites to add a node. */
    const val NANITES = 1

    /** The chance to burn, for each block dug and point of unheld heat. */
    const val BURN_CHANCE = .04f

    /** Seconds on fire. */
    const val BURN_SECONDS = 2f

    /** The chance to wear once more, for each block dug and point of unheld tension. */
    const val WEAR_CHANCE = .2f

    /** The share of its durability an item loses for each point of tension it is closed with. */
    const val CLOSING_DAMAGE = .08f

    /**
     * Either ability alone is easy, both together take six nodes and no mistakes, a keen edge the whole room, and everything never fits.
     */
    @JvmField
    val PICKAXE = run {
        val heat = Strain.HEAT
        val tension = Strain.TENSION
        Lattice(listOf(
            LatticeNode(id("copper_veins"), mc("copper_ingot"), emptyList(), emptyMap(), mapOf(heat to 2), position = Point(0f, .5f)),
            LatticeNode(id("aligned_grain"), mc("iron_ingot"), emptyList(), emptyMap(), mapOf(tension to 2), position = Point(0f, 2.5f)),
            LatticeNode(id("swift_edge"), mc("golden_pickaxe"), listOf(id("copper_veins")), mapOf(heat to 3, tension to 1), emptyMap(), SWIFT_EDGE.id, Point(1f, 0f)),
            LatticeNode(id("cooling_fins"), mc("packed_ice"), listOf(id("copper_veins")), mapOf(tension to 1), mapOf(heat to 3), position = Point(1f, 1f)),
            LatticeNode(id("braced_lattice"), mc("iron_bars"), listOf(id("aligned_grain")), mapOf(heat to 1), mapOf(tension to 3), position = Point(1f, 2f)),
            LatticeNode(id("self_mending"), mc("slime_ball"), listOf(id("aligned_grain")), mapOf(heat to 1, tension to 3), emptyMap(), SelfMendingWeave.id, Point(1f, 3f)),
            LatticeNode(id("keen_edge"), mc("diamond_pickaxe"), listOf(id("swift_edge")), mapOf(heat to 4, tension to 2), emptyMap(), KEEN_EDGE.id, Point(2f, 0f)),
            LatticeNode(id("phase_core"), mc("amethyst_shard"), listOf(id("cooling_fins"), id("braced_lattice")), emptyMap(), mapOf(heat to 3, tension to 3), position = Point(2f, 1.5f)),
        ), room = 7)
    }

    /** The lattice of [stack], always the same for the same item; null if it cannot be opened. */
    fun of(stack: ItemStack): Lattice? = if (stack.`is`(ItemTags.PICKAXES)) PICKAXE else null

    fun state(stack: ItemStack): LatticeState = stack.getOrDefault(LatticeState.COMPONENT.get(), LatticeState.EMPTY)

    /** How much of [kind] the closed item [stack] does not hold. */
    fun flaw(stack: ItemStack, kind: Strain): Int = state(stack).let { if (it.open) 0 else of(stack)?.unheld(it, kind) ?: 0 }

    /** Whether [player] may open items; tells them why not. */
    private fun mayOpen(player: Player): Boolean {
        val why = when {
            !NaniteHost.isHost(player) -> return false
            !TechTree.isResearched(player, TECHNOLOGY) -> "message.femtocraft.lattice.unknown"
            else -> return true
        }
        if (!player.level().isClientSide) player.sendOverlayMessage(Component.translatable(why))
        return false
    }

    /** Opens the item in [player]'s main hand, if it can be. */
    fun open(player: ServerPlayer): Boolean {
        val stack = player.mainHandItem
        if (of(stack) == null || !mayOpen(player)) return false
        val state = state(stack)
        if (!state.open) {
            stack.set(LatticeState.COMPONENT.get(), state.copy(open = true))
            sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, .7f)
        }
        sync(player)
        return true
    }

    fun openScreen(player: ServerPlayer) {
        player.openMenu(SimpleMenuProvider({ n, inventory, _ -> LatticeMenu(n, inventory) }, Component.translatable("gui.femtocraft.lattice.title")))
    }

    /** Adds the node [id] to the open item in [player]'s hand, for [NANITES] of their Archive nanites. */
    fun add(player: ServerPlayer, id: Identifier): Added {
        val stack = player.mainHandItem
        val lattice = of(stack) ?: return Added.NOT_POSSIBLE
        val now = player.level().gameTime
        val (result, next) = lattice.add(state(stack), id, now)
        if (result == Added.NOT_POSSIBLE || NaniteHost.archiveNanites(player) < NANITES) return Added.NOT_POSSIBLE
        NaniteHost.drawTo(player, NANITES, player.level(), player.eyePosition.add(player.lookAngle.scale(.8)))
        if (result == Added.SHATTERED) {
            player.sendSystemMessage(Component.translatable("message.femtocraft.lattice.shattered", stack.hoverName).withStyle(ChatFormatting.RED))
            stack.shrink(1)
            sound(player, SoundEvents.ITEM_BREAK.value(), .8f)
        } else {
            stack.set(LatticeState.COMPONENT.get(), next)
            if (result == Added.RUSHED) sound(player, SoundEvents.FIRE_EXTINGUISH, 1.4f)
            else sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, .8f + .1f * next.nodes.size)
        }
        sync(player)
        return result
    }

    /** Closes the item in [player]'s hand, as it is: it has its abilities now, and whatever flaws its lattice leaves. */
    fun close(player: ServerPlayer): Boolean {
        val stack = player.mainHandItem
        val lattice = of(stack) ?: return false
        val state = state(stack)
        if (!state.open) return false
        val closed = lattice.close(state, player.level().gameTime)
        if (closed.nodes.isEmpty()) stack.remove(LatticeState.COMPONENT.get()) else stack.set(LatticeState.COMPONENT.get(), closed)
        val weaves = Weaves.of(stack) + (lattice.weaves(closed) - Weaves.of(stack).toSet())
        if (weaves.isNotEmpty()) stack.set(Weaves.COMPONENT.get(), weaves)
        val worse = closed.paid - state.paid
        // Damaged, never broken by it.
        if (worse > 0) stack.damageValue = minOf(stack.maxDamage - 1, stack.damageValue + (stack.maxDamage * CLOSING_DAMAGE * worse).toInt())
        sound(player, if (lattice.isSound(closed)) SoundEvents.ANVIL_USE else SoundEvents.ANVIL_LAND, 1.3f)
        sync(player)
        return true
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

    /** While a menu is open, the server only looks for changes to that menu's slots. */
    private fun sync(player: ServerPlayer) = player.inventoryMenu.broadcastChanges()

    private fun sound(player: ServerPlayer, sound: SoundEvent, pitch: Float) = (player.level() as ServerLevel).playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, .7f, pitch)

    fun init() {
        LatticeState.COMPONENT
        NeoForge.EVENT_BUS.addListener { event: PlayerInteractEvent.RightClickItem ->
            val player = event.entity
            if (event.hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown || of(event.itemStack) == null || !NaniteHost.isHost(player)) return@addListener
            if (player is ServerPlayer && open(player)) openScreen(player)
            event.isCanceled = true
            event.cancellationResult = InteractionResult.SUCCESS
        }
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
            for (kind in Strain.entries) if (flaw(stack, kind) > 0) event.toolTip.add(kind.flaw.copy().withStyle(ChatFormatting.RED))
        }
    }
}

/** The screen of an open item: its owner's main hand says all there is to know. Leaving it leaves the item open. */
class LatticeMenu(containerId: Int, inventory: Inventory) : MenuCore(ArtsContent.LATTICE_MENU.get(), containerId, inventory.player) {
    override fun stillValid(player: Player): Boolean = player.level().isClientSide || Lattices.state(player.mainHandItem).open

    override fun handleAction(player: Player, action: Int, data: Int): Boolean {
        if (player !is ServerPlayer) return false
        return when (action) {
            ACTION_ADD -> Lattices.of(player.mainHandItem)?.nodes?.keys?.elementAtOrNull(data)?.let { Lattices.add(player, it) != Added.NOT_POSSIBLE } == true
            ACTION_CLOSE -> Lattices.close(player)
            else -> false
        }
    }

    companion object {
        /** Adds the node with the index in the data, in the lattice's order. */
        const val ACTION_ADD = 0

        /** Closes the item; the server then closes the screen. */
        const val ACTION_CLOSE = 1
    }
}
