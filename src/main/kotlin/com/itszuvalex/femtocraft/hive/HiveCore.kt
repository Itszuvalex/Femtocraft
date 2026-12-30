package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.FemtoRegistries
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.host.NaniteArchetype
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.femtocraft.host.TalentStat
import com.itszuvalex.femtocraft.host.Talents
import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.ChatFormatting
import net.minecraft.core.UUIDUtil
import net.minecraft.core.component.DataComponentType
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.ExtraCodecs
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.component.TooltipDisplay
import net.minecraft.world.level.Level
import net.neoforged.neoforge.registries.DeferredHolder
import java.util.UUID
import java.util.function.Consumer

/**
 * A hive core, the strain itself (DECISIONS D29): what a hive is and can do moves with it from body to body. Immutable;
 * the [HiveCoreItem]'s component.
 *
 * @param id This core, whatever body it is in.
 * @param archetype [NaniteArchetypes] id: Archive until its first study founds it ([found]).
 * @param talents Sorted, without duplicates.
 * @param generation 0 at founding; swarms (plan milestone M3) count up from there.
 * @param studied How many times this core has studied each subject.
 */
data class HiveCore @JvmOverloads constructor(
    val id: UUID,
    val archetype: String = NaniteArchetypes.ARCHIVE.id,
    val talents: List<Identifier> = emptyList(),
    val generation: Int = 0,
    val studied: Map<Identifier, Int> = emptyMap(),
) {
    val kind: NaniteArchetype? get() = NaniteArchetypes.byId(archetype)

    /** An Archive core: it has not taken an archetype of its own yet. */
    val isUnfounded: Boolean get() = archetype.equals(NaniteArchetypes.ARCHIVE.id, ignoreCase = true)

    /** The archetype's name, or its id if there is no such archetype (any more). */
    val archetypeName: Component get() = kind?.displayName ?: Component.literal(archetype)

    /** Its version as players see it (D5's `major.minor`): generation and number of talents. */
    val version: String get() = "$generation.${talents.size}"

    /** Having finished one more study of [subject]. */
    fun withStudy(subject: Identifier): HiveCore = copy(studied = studied + (subject to (studied[subject] ?: 0) + 1))

    /** This core as a fresh one of [archetype]: no talents, first generation. What it studied stays with it. */
    fun found(archetype: String): HiveCore = copy(archetype = archetype, talents = emptyList(), generation = 0)

    /** [stat] with this core's talents. */
    fun stat(stat: TalentStat, all: Talents): Double = all.stat(stat, talents)

    companion object {
        @JvmField
        val CODEC: Codec<HiveCore> = RecordCodecBuilder.create { i ->
            i.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(HiveCore::id),
                Codec.STRING.fieldOf("archetype").forGetter(HiveCore::archetype),
                Identifier.CODEC.listOf().optionalFieldOf("talents", emptyList()).forGetter(HiveCore::talents),
                ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("generation", 0).forGetter(HiveCore::generation),
                Codec.unboundedMap(Identifier.CODEC, ExtraCodecs.POSITIVE_INT).optionalFieldOf("studied", emptyMap()).forGetter(HiveCore::studied),
            ).apply(i, ::HiveCore)
        }

        @JvmField
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, HiveCore> = ByteBufCodecs.fromCodecWithRegistries(CODEC)

        @JvmField
        val COMPONENT: DeferredHolder<DataComponentType<*>, DataComponentType<HiveCore>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("hive_core") { b -> b.persistent(CODEC).networkSynchronized(STREAM_CODEC) }

        /** A new Archive core. */
        fun fresh(): HiveCore = HiveCore(UUID.randomUUID())

        /** The core in [stack], or null if it is no core item or has not been started (one from the creative tab). */
        fun of(stack: ItemStack): HiveCore? = if (stack.`is`(HiveContent.HIVE_CORE.get())) stack.get(COMPONENT.get()) else null

        fun stack(core: HiveCore): ItemStack = ItemStack(HiveContent.HIVE_CORE.get()).also { it.set(COMPONENT.get(), core) }
    }
}

/** A hive core as an item, for a hive ([HiveBlockEntity]). Its icon's heart has the archetype's colour. */
class HiveCoreItem(properties: Properties) : Item(properties) {
    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        val core = HiveCore.of(stack)
        if (core == null || core.isUnfounded) {
            builder.accept(Component.translatable("tooltip.femtocraft.hive_core.archive").withStyle(ChatFormatting.GRAY))
            return
        }
        builder.accept(Component.translatable("tooltip.femtocraft.hive_core.kind", core.archetypeName, core.version).withColor(core.kind?.color ?: 0xAAAAAA))
        val talents = context.registries()?.lookup(Talents.KEY)?.orElse(null)
        for (id in core.talents) {
            val name = talents?.get(net.minecraft.resources.ResourceKey.create(Talents.KEY, id))?.orElse(null)?.value()?.displayName(id)
            builder.accept(Component.translatable("tooltip.femtocraft.hive_core.talent", name ?: Component.literal(id.toString())).withStyle(ChatFormatting.AQUA))
        }
        builder.accept(Component.translatable("tooltip.femtocraft.hive_core.studied", core.studied.size).withStyle(ChatFormatting.GRAY))
    }
}

/**
 * The husk of a hive core. A host using it pours in their Archive nanites, as many as they carry, until it has [COST]:
 * then it becomes an Archive [HiveCore]. It keeps what it was given ([FILL]), since a host's body stocks far fewer than
 * that at once.
 */
class HiveCoreShellItem(properties: Properties) : Item(properties) {
    override fun use(level: Level, player: Player, hand: InteractionHand): InteractionResult {
        if (level !is ServerLevel) return InteractionResult.SUCCESS
        val stack = player.getItemInHand(hand)
        if (!NaniteHost.isHost(player)) {
            tell(player, Component.translatable("message.femtocraft.hive_core_shell.not_host"))
            return InteractionResult.FAIL
        }
        val before = fill(stack)
        val taken = NaniteHost.drawTo(player, COST - before, level, player.eyePosition.add(player.lookAngle.scale(.8)))
        if (taken == 0) {
            tell(player, Component.translatable("message.femtocraft.hive_core_shell.no_nanites", before, COST))
            return InteractionResult.FAIL
        }
        val now = before + taken
        if (now < COST) {
            stack.set(FILL.get(), now)
            level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .7f, .6f + .6f * now / COST)
            tell(player, Component.translatable("message.femtocraft.hive_core_shell.filled", now, COST))
        } else {
            player.setItemInHand(hand, HiveCore.stack(HiveCore.fresh()))
            level.playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, .7f, 1.4f)
            tell(player, Component.translatable("message.femtocraft.hive_core_shell.done"))
        }
        return InteractionResult.SUCCESS
    }

    private fun tell(player: Player, message: Component) {
        player.sendOverlayMessage(message)
    }

    override fun isBarVisible(stack: ItemStack): Boolean = fill(stack) > 0

    override fun getBarWidth(stack: ItemStack): Int = Math.round(13f * fill(stack) / COST).coerceIn(0, 13)

    override fun getBarColor(stack: ItemStack): Int = NaniteHost.ARCHIVE_COLOR

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, display: TooltipDisplay, builder: Consumer<Component>, flag: TooltipFlag) {
        builder.accept(Component.translatable("tooltip.femtocraft.hive_core_shell", fill(stack), COST).withColor(NaniteHost.ARCHIVE_COLOR))
        builder.accept(Component.translatable("tooltip.femtocraft.hive_core_shell.use").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        /** Archive nanites a core is made of. A first guess. */
        const val COST = 50

        /** Archive nanites poured in so far. */
        @JvmField
        val FILL: DeferredHolder<DataComponentType<*>, DataComponentType<Int>> =
            FemtoRegistries.DATA_COMPONENTS.registerComponentType("hive_core_fill") { b -> b.persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT) }

        fun fill(stack: ItemStack): Int = stack.getOrDefault(FILL.get(), 0)
    }
}
