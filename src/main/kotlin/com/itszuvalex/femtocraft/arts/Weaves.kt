package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.resources.Identifier
import net.minecraft.tags.BlockTags
import net.minecraft.world.effect.MobEffectInstance
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.Tool
import net.minecraft.world.level.block.Blocks
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.tick.PlayerTickEvent
import net.neoforged.neoforge.registries.DeferredHolder

/**
 * Something integrations add to an item without changing what it is (DECISIONS D30): `weave` in an [Integration]. An item
 * keeps the ids of its weaves in [Weaves.COMPONENT]. Named by the translation `weave.<ns>.<path>`, described by `...desc`.
 *
 * @param slot Where the item has to be worn or held to work; null for anywhere in the inventory.
 */
open class Weave(val id: Identifier, val slot: EquipmentSlot?) {
    val displayName: Component get() = Component.translatable("weave.${id.namespace}.${id.path}")
    val description: Component get() = Component.translatable("weave.${id.namespace}.${id.path}.desc")

    /** Whether it would give [stack] something it does not have yet. */
    open fun isNewTo(stack: ItemStack): Boolean = !Weaves.has(stack, id)

    /** Changes [stack] as it gets this, for what an item can do by itself. */
    open fun weaveInto(stack: ItemStack) {}

    /** Every tick on both sides, for [stack] that [player] carries (in [slot], if it has one). */
    open fun tick(player: Player, stack: ItemStack) {}
}

object Weaves {
    private val all = LinkedHashMap<Identifier, Weave>()

    /** The weaves an item has. */
    @JvmField
    val COMPONENT: DeferredHolder<DataComponentType<*>, DataComponentType<List<Identifier>>> =
        FemtoRegistries.DATA_COMPONENTS.registerComponentType("weaves") { b ->
            b.persistent(Identifier.CODEC.listOf()).networkSynchronized(Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()))
        }

    /** Adds a weave; call during mod construction. */
    fun <T : Weave> register(weave: T): T {
        require(all.put(weave.id, weave) == null) { "Weave ${weave.id} is registered twice" }
        return weave
    }

    operator fun get(id: Identifier): Weave? = all[id]

    fun ids(): Set<Identifier> = all.keys

    fun of(stack: ItemStack): List<Identifier> = stack.getOrDefault(COMPONENT.get(), emptyList())

    fun has(stack: ItemStack, id: Identifier): Boolean = id in of(stack)

    /** A copy of [stack] with the weave [id]. */
    fun added(stack: ItemStack, id: Identifier): ItemStack =
        stack.copy().also {
            if (has(it, id)) return@also
            it.set(COMPONENT.get(), of(it) + id)
            get(id)?.weaveInto(it)
        }

    /** A copy of [stack] without the weave [id], and with what an item can do by itself as the other weaves make it. */
    fun removed(stack: ItemStack, id: Identifier): ItemStack {
        if (!has(stack, id)) return stack.copy()
        val bare = stack.copy()
        for (type in listOf(DataComponents.MAX_DAMAGE, DataComponents.TOOL)) reset(bare, type)
        bare.remove(COMPONENT.get())
        return of(stack).filter { it != id }.fold(bare, ::added).also { if (it.isDamageableItem) it.damageValue = minOf(it.damageValue, it.maxDamage - 1) }
    }

    private fun <T : Any> reset(stack: ItemStack, type: DataComponentType<T>) {
        stack.set(type, stack.item.components().get(type))
    }

    // AI-DESIGN: arts-items
    @JvmField val SELF_MENDING = register(SelfMendingWeave)
    @JvmField val WALL_GRIP = register(WallGripWeave)
    @JvmField val LUMINOUS_EYES = register(LuminousEyesWeave)

    // AI-DESIGN: arts-grid
    @JvmField val SWIFT_EDGE = register(SwiftEdgeWeave(femtoWeave("swift_edge"), .5f))
    @JvmField val SUPPLE_EDGE = register(SuppleEdgeWeave)
    @JvmField val CRYSTALLINE_EDGE = register(CrystallineEdgeWeave)

    fun init() {
        NeoForge.EVENT_BUS.addListener { event: PlayerTickEvent.Post -> tick(event.entity) }
        NeoForge.EVENT_BUS.addListener { event: PlayerEvent.BreakSpeed ->
            val speed = digSpeed(event.entity.mainHandItem)
            if (speed != 1f) event.newSpeed *= speed
        }
        NeoForge.EVENT_BUS.addListener { event: ItemTooltipEvent ->
            for (id in of(event.itemStack)) {
                val weave = get(id) ?: continue
                event.toolTip.add(weave.displayName.copy().withStyle(ChatFormatting.AQUA))
                event.toolTip.add(Component.literal(" ").append(weave.description).withStyle(ChatFormatting.DARK_AQUA))
            }
        }
    }

    /** How many times faster the weaves on [stack] let it dig. */
    fun digSpeed(stack: ItemStack): Float = 1f + of(stack).sumOf { ((get(it) as? SwiftEdgeWeave)?.bonus ?: 0f).toDouble() }.toFloat()

    /** Lets the weaves on everything [player] carries work for a tick. */
    fun tick(player: Player) {
        if (player.isSpectator) return
        val inventory = player.inventory
        for (i in 0 until inventory.containerSize) {
            val stack = inventory.getItem(i)
            if (stack.isEmpty) continue
            val ids = of(stack)
            for (id in ids) {
                val weave = get(id) ?: continue
                if (weave.slot == null || player.getItemBySlot(weave.slot) === stack) weave.tick(player, stack)
            }
        }
    }

}

/** Digs faster by [bonus] (.5 is half as fast again); several add up. */
class SwiftEdgeWeave(id: Identifier, val bonus: Float) : Weave(id, EquipmentSlot.MAINHAND)

/** Slowly repairs whatever it is on, while someone carries it. */
object SelfMendingWeave : Weave(femtoWeave("self_mending"), null) {
    // AI-DESIGN: arts-items
    /** Ticks to mend one point of damage. */
    const val TICKS = 200

    override fun tick(player: Player, stack: ItemStack) {
        if (player.level().isClientSide || player.tickCount % TICKS != 0 || !stack.isDamaged) return
        // A change to the tool in hand would restart its swing.
        if (player.swinging && player.mainHandItem === stack) return
        stack.damageValue -= 1
    }
}

/** Makes a tool last longer. */
object SuppleEdgeWeave : Weave(femtoWeave("supple_edge"), EquipmentSlot.MAINHAND) {
    // AI-DESIGN: arts-items
    /** How many times as long. */
    const val LASTS = 2

    override fun isNewTo(stack: ItemStack) = super.isNewTo(stack) && stack.isDamageableItem

    override fun weaveInto(stack: ItemStack) {
        if (stack.isDamageableItem) stack.set(DataComponents.MAX_DAMAGE, stack.maxDamage * LASTS)
    }
}

/** Lets a tool mine whatever diamond ones do, at its own speed. */
object CrystallineEdgeWeave : Weave(femtoWeave("crystalline_edge"), EquipmentSlot.MAINHAND) {
    override fun isNewTo(stack: ItemStack) = super.isNewTo(stack) && !stack.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState())

    override fun weaveInto(stack: ItemStack) {
        val tool = stack.get(DataComponents.TOOL) ?: return
        val rules = tool.rules.filter { it.correctForDrops.orElse(true) }
        val cannot = Tool.Rule.deniesDrops(BuiltInRegistries.BLOCK.getOrThrow(BlockTags.INCORRECT_FOR_DIAMOND_TOOL))
        stack.set(DataComponents.TOOL, Tool(listOf(cannot) + rules, tool.defaultMiningSpeed, tool.damagePerBlock, tool.canDestroyBlocksInCreative))
    }
}

/** Boots that hold on to walls: pushing against one climbs it, sneaking beside one hangs on. */
object WallGripWeave : Weave(femtoWeave("wall_grip"), EquipmentSlot.FEET) {
    // AI-DESIGN: arts-items
    /** Blocks a tick. */
    const val CLIMB_SPEED = .12

    /** How near a wall has to be to hang on to it. */
    private const val REACH = .06

    /**
     * The upward speed of someone moving at [vertical], or null if they are not on the wall.
     *
     * @param pushing Whether they walk against a wall; [beside] whether there is one to hold.
     */
    fun grip(vertical: Double, onGround: Boolean, pushing: Boolean, beside: Boolean, sneaking: Boolean): Double? = when {
        sneaking && beside && !onGround && vertical <= 0.0 -> 0.0
        pushing && !sneaking -> maxOf(vertical, CLIMB_SPEED)
        else -> null
    }

    override fun tick(player: Player, stack: ItemStack) {
        if (player.abilities.flying || player.isFallFlying || player.isPassenger || player.isInWater || player.onClimbable()) return
        val beside = player.isShiftKeyDown && !player.level().noCollision(player, player.boundingBox.inflate(REACH, 0.0, REACH))
        val motion = player.deltaMovement
        val up = grip(motion.y, player.onGround(), player.horizontalCollision, beside, player.isShiftKeyDown) ?: return
        // A player moves themselves, on their client; the server only spares them the fall.
        if (player.level().isClientSide) player.setDeltaMovement(motion.x, up, motion.z)
        player.resetFallDistance()
    }
}

/** A helmet that lets its wearer see where it is dark. */
object LuminousEyesWeave : Weave(femtoWeave("luminous_eyes"), EquipmentSlot.HEAD) {
    // AI-DESIGN: arts-items
    /** It works at this light level and below. */
    const val DARK = 7
    private const val EVERY = 20

    /** Night vision flickers in its last 200 ticks. */
    private const val LASTS = 260

    override fun tick(player: Player, stack: ItemStack) {
        val level = player.level()
        if (level.isClientSide || player.tickCount % EVERY != 0) return
        if (level.getMaxLocalRawBrightness(BlockPos.containing(player.eyePosition)) > DARK) return
        player.addEffect(MobEffectInstance(MobEffects.NIGHT_VISION, LASTS, 0, true, false, false))
    }
}

private fun femtoWeave(path: String): Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
