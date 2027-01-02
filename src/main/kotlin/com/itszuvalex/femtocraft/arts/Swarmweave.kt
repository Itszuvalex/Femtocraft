package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.core.FemtoNetwork
import com.itszuvalex.femtocraft.core.FemtoParticles
import net.minecraft.ChatFormatting
import net.minecraft.core.Holder
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.Registries
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.DamageTypeTags
import net.minecraft.tags.FluidTags
import net.minecraft.tags.TagKey
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.EquipmentSlotGroup
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemAttributeModifiers
import net.minecraft.world.item.equipment.ArmorMaterial
import net.minecraft.world.item.equipment.ArmorMaterials
import net.minecraft.world.item.equipment.ArmorType
import net.minecraft.world.item.equipment.EquipmentAssets
import net.minecraft.world.phys.AABB
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent
import net.neoforged.neoforge.registries.DeferredItem
import java.util.function.UnaryOperator

/**
 * Armor for a nanite host (DECISIONS D44): a lattice pit makes each piece of an iron one, as good as that, and each node that was awake is a [Weave] on it. What a
 * weave does by acting takes Archive nanites from the wearer's own body ([spend]), which breeds them back out of food ([NaniteHost.regenerate]).
 */
object Swarmweave {
    internal fun id(path: String): Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    // AI-DESIGN: swarmweave
    /** As iron, in its own look. */
    private val MATERIAL: ArmorMaterial = ArmorMaterials.IRON.let {
        ArmorMaterial(it.durability, it.defense, it.enchantmentValue, it.equipSound, it.toughness, it.knockbackResistance, it.repairIngredient, ResourceKey.create(EquipmentAssets.ROOT_ID, id("swarmweave")))
    }

    /** A piece of the suit: its [item], and the tag of what a pit makes it of, with itself as it may lack something still. */
    class Part(val type: ArmorType, path: String) {
        val item: DeferredItem<Item> = FemtoRegistries.ITEMS.registerItem(path, ::Item, UnaryOperator { it.humanoidArmor(MATERIAL, type) })
        val takes: TagKey<Item> = TagKey.create(Registries.ITEM, id("takes_$path"))
        val grid: Grid get() = Grids[id(item.id.path)]!!
    }

    @JvmField val HOOD = Part(ArmorType.HELMET, "swarmweave_hood")
    @JvmField val VEST = Part(ArmorType.CHESTPLATE, "swarmweave_vest")
    @JvmField val LEGGINGS = Part(ArmorType.LEGGINGS, "swarmweave_leggings")
    @JvmField val BOOTS = Part(ArmorType.BOOTS, "swarmweave_boots")
    @JvmField val PARTS = listOf(HOOD, VEST, LEGGINGS, BOOTS)

    fun gridOf(stack: ItemStack): Grid? = PARTS.firstOrNull { stack.`is`(it.takes) }?.grid

    @JvmField val RECYCLED_BREATH = Weaves.register(RecycledBreathWeave)
    @JvmField val SUNLEAF = Weaves.register(SunleafWeave)
    @JvmField val MENDING_SWARM = Weaves.register(MendingSwarmWeave)
    @JvmField val HARDENING = Weaves.register(Weave(id("hardening"), EquipmentSlot.CHEST))
    @JvmField val LAST_STAND = Weaves.register(Weave(id("last_stand"), EquipmentSlot.CHEST))
    @JvmField val SOFT_LANDING = Weaves.register(Weave(id("soft_landing"), EquipmentSlot.FEET))
    @JvmField val AIR_STEP = Weaves.register(Weave(id("air_step"), EquipmentSlot.FEET))

    // AI-DESIGN: swarmweave
    /** Walks up whole blocks, and faster. */
    @JvmField val LONG_STRIDE = Weaves.register(AttributeWeave(id("long_stride"), EquipmentSlot.LEGS,
        Triple(Attributes.STEP_HEIGHT, .45, AttributeModifier.Operation.ADD_VALUE), Triple(Attributes.MOVEMENT_SPEED, .15, AttributeModifier.Operation.ADD_MULTIPLIED_BASE)))

    /** Moves through water nearly as on land. */
    @JvmField val SLIPSTREAM = Weaves.register(AttributeWeave(id("slipstream"), EquipmentSlot.LEGS, Triple(Attributes.WATER_MOVEMENT_EFFICIENCY, .8, AttributeModifier.Operation.ADD_VALUE)))

    /** Jumps two blocks high, and lands that much better. */
    @JvmField val COILED_SPRING = Weaves.register(AttributeWeave(id("coiled_spring"), EquipmentSlot.LEGS,
        Triple(Attributes.JUMP_STRENGTH, .14, AttributeModifier.Operation.ADD_VALUE), Triple(Attributes.SAFE_FALL_DISTANCE, 1.0, AttributeModifier.Operation.ADD_VALUE)))

    // AI-DESIGN: swarmweave
    /** Nanites that save a life, which everything else leaves alone. */
    const val LAST_NANITES = 5

    /** The health that leaves. */
    const val LAST_HEALTH = 6f

    /** Damage a nanite takes, of a fall and of other hits; those are only halved, and below [HARDENS_FROM] not at all. */
    const val FALL_PER_NANITE = 4f
    const val HIT_PER_NANITE = 3f
    const val HARDENS_FROM = 3f

    /** Upward speed of a step on air, in blocks a tick. */
    const val STEP_SPEED = .5

    fun isWorn(player: Player, weave: Weave): Boolean = weave.slot != null && Weaves.has(player.getItemBySlot(weave.slot), weave.id)

    /** The Archive nanites in [player]'s body that weaves may use, on both sides. */
    fun spare(player: Player): Int = maxOf(0, NaniteHost.archiveNanites(player) - if (isWorn(player, LAST_STAND)) LAST_NANITES else 0)

    /** Takes up to [amount] of the [spare] nanites, and shows them at work. @return How many. */
    fun spend(player: Player, amount: Int): Int {
        val level = player.level() as? ServerLevel ?: return 0
        return NaniteHost.draw(player, minOf(amount, spare(player))).also { if (it > 0) FemtoParticles.naniteSwarm(level, player.boundingBox, NaniteHost.ARCHIVE_COLOR, 2 + 2 * it) }
    }

    /** How many nanites [damage] takes at [each] a nanite, with [spare] of them, and what gets through. */
    fun absorb(damage: Float, each: Float, spare: Int): Pair<Int, Float> {
        val used = minOf(spare, kotlin.math.ceil(damage / each).toInt())
        return used to maxOf(0f, damage - used * each)
    }

    /** What is left of [damage] once the nanites have taken theirs. */
    fun soften(player: Player, damage: Float, isFall: Boolean): Float {
        val (weave, each, part) = when {
            isFall -> Triple(SOFT_LANDING, FALL_PER_NANITE, 1f)
            damage >= HARDENS_FROM -> Triple(HARDENING, HIT_PER_NANITE, .5f)
            else -> return damage
        }
        if (damage <= 0 || !isWorn(player, weave)) return damage
        val (used, left) = absorb(damage * part, each, spare(player))
        if (used == 0) return damage
        spend(player, used)
        sound(player, if (isFall) SoundEvents.HONEY_BLOCK_FALL else SoundEvents.SHIELD_BLOCK.value(), 1.4f)
        return damage * (1 - part) + left
    }

    /** Spends what is kept for it to keep [player] alive. @return Whether there was enough. */
    fun lastStand(player: Player): Boolean {
        val level = player.level() as? ServerLevel ?: return false
        if (!isWorn(player, LAST_STAND) || NaniteHost.archiveNanites(player) < LAST_NANITES) return false
        NaniteHost.draw(player, LAST_NANITES)
        player.health = LAST_HEALTH
        player.clearFire()
        FemtoParticles.naniteBurst(level, player.boundingBox.center, NaniteHost.ARCHIVE_COLOR, 50)
        sound(player, SoundEvents.BEACON_ACTIVATE, 1.6f)
        (player as? ServerPlayer)?.sendOverlayMessage(Component.translatable("message.femtocraft.last_stand").withStyle(ChatFormatting.AQUA))
        return true
    }

    /** Whether [player] can push off the air now, on both sides. */
    fun canStep(player: Player): Boolean =
        !player.onGround() && !player.isSpectator && !player.abilities.flying && !player.isPassenger && !player.isFallFlying && !player.isInWater && !player.isInLava && !player.onClimbable() &&
            isWorn(player, AIR_STEP) && spare(player) > 0

    /** The server's side of a step on air: the client moves its player. @return Whether it was one. */
    fun step(player: Player): Boolean {
        val level = player.level() as? ServerLevel ?: return false
        if (!canStep(player) || NaniteHost.draw(player, 1) == 0) return false
        player.resetFallDistance()
        FemtoParticles.naniteSwarm(level, AABB.ofSize(player.position(), .8, .1, .8), NaniteHost.ARCHIVE_COLOR, 10)
        sound(player, SoundEvents.AMETHYST_BLOCK_STEP, 1.3f)
        return true
    }

    internal fun sound(player: Player, sound: SoundEvent, pitch: Float) = player.level().playSound(null, player.x, player.y, player.z, sound, SoundSource.PLAYERS, .6f, pitch)

    fun init() {
        FemtoNetwork.toServer(AirStepPayload.TYPE, AirStepPayload.STREAM_CODEC) { _, context -> step(context.player()) }
        NeoForge.EVENT_BUS.addListener { event: LivingDamageEvent.Pre ->
            val player = event.entity as? Player ?: return@addListener
            if (player.level().isClientSide || event.source.`is`(DamageTypeTags.BYPASSES_INVULNERABILITY)) return@addListener
            event.newDamage = soften(player, event.newDamage, event.source.`is`(DamageTypeTags.IS_FALL))
        }
        NeoForge.EVENT_BUS.addListener { event: LivingDeathEvent ->
            val player = event.entity as? Player ?: return@addListener
            if (!event.source.`is`(DamageTypeTags.BYPASSES_INVULNERABILITY) && lastStand(player)) event.isCanceled = true
        }
    }
}

/** Changes the wearer's attributes, for as long as the item is worn in [slot]. */
class AttributeWeave(id: Identifier, slot: EquipmentSlot, private vararg val changes: Triple<Holder<Attribute>, Double, AttributeModifier.Operation>) : Weave(id, slot) {
    override fun weaveInto(stack: ItemStack) {
        val before = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, changes.fold(before) { all, (attribute, amount, how) -> all.withModifierAdded(attribute, AttributeModifier(id, amount, how), EquipmentSlotGroup.bySlot(slot!!)) })
    }
}

/** A hood whose nanites split water for its wearer to breathe. */
object RecycledBreathWeave : Weave(Swarmweave.id("recycled_breath"), EquipmentSlot.HEAD) {
    // AI-DESIGN: swarmweave
    /** Ticks of air that a nanite gives, once there are fewer than [LOW] left. */
    const val AIR = 200
    const val LOW = 60

    override fun tick(player: Player, stack: ItemStack) {
        if (player.level().isClientSide || player.airSupply >= LOW || !player.isEyeInFluid(FluidTags.WATER)) return
        if (Swarmweave.spend(player, 1) > 0) player.airSupply += AIR
    }
}

/** A hood that feeds its wearer in the sun. */
object SunleafWeave : Weave(Swarmweave.id("sunleaf"), EquipmentSlot.HEAD) {
    // AI-DESIGN: swarmweave
    /** Ticks for half a drumstick. */
    const val TICKS = 600

    override fun tick(player: Player, stack: ItemStack) {
        if (player.tickCount % TICKS == 0) feed(player)
    }

    /** @return Whether there was sun, and need of it. */
    fun feed(player: Player): Boolean {
        val level = player.level() as? ServerLevel ?: return false
        if (!player.foodData.needsFood() || !level.isBrightOutside || level.isRaining || !level.canSeeSky(net.minecraft.core.BlockPos.containing(player.eyePosition))) return false
        player.foodData.eat(1, .5f)
        return true
    }
}

/** A vest whose nanites close wounds. */
object MendingSwarmWeave : Weave(Swarmweave.id("mending_swarm"), EquipmentSlot.CHEST) {
    // AI-DESIGN: swarmweave
    /** How often a nanite does, and what it heals: never less, so that none is wasted. */
    const val TICKS = 60
    const val HEALS = 2f

    override fun tick(player: Player, stack: ItemStack) {
        if (player.tickCount % TICKS == 0) mend(player)
    }

    fun mend(player: Player): Boolean {
        if (player.level().isClientSide || !player.isAlive || player.maxHealth - player.health < HEALS || Swarmweave.spend(player, 1) == 0) return false
        player.heal(HEALS)
        return true
    }
}

/** A player pushed off the air. */
data object AirStepPayload : CustomPacketPayload {
    @JvmField val TYPE: CustomPacketPayload.Type<AirStepPayload> = CustomPacketPayload.Type(Swarmweave.id("air_step"))
    @JvmField val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, AirStepPayload> = StreamCodec.unit(AirStepPayload)
    override fun type(): CustomPacketPayload.Type<AirStepPayload> = TYPE
}
