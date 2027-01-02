package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.CartridgeItem
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.core.FragDerivedColor
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.logistics.LogisticsContent
import com.itszuvalex.femtocraft.power.GlowStickBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.worldgen.CrystalClusterBlockEntity
import com.itszuvalex.femtocraft.worldgen.WorldgenContent
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCore
import com.mojang.serialization.MapCodec
import net.minecraft.client.color.block.BlockTintSource
import net.minecraft.client.color.item.ItemTintSource
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.block.BlockAndTintGetter
import net.minecraft.core.BlockPos
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent

/**
 * Block tints for the OBJ models' tinted materials (tint index 0, see tools/gen_obj.py): v3 drew those layers in the
 * block entity's color. The defaults are what items and unknown colors use, and match the item models' tints
 * (tools/gen_assets.py ITEM_TINTS).
 */
object FemtoTints {
    const val CLUSTER_DEFAULT = 0xFF73E6FF.toInt()
    const val POWER_CONDUIT_DEFAULT = 0xFF33CCFF.toInt()
    const val LOGISTICS_CONDUIT_DEFAULT = 0xFFFFB040.toInt()
    const val CHAMBER_DEFAULT = 0xFF60E060.toInt()
    const val GLOW_STICK_DEFAULT = 0xFFFFE0C0.toInt()
    const val COMPUTATION_CONDUIT_DEFAULT = 0xFF66FF99.toInt()

    /** A hive without a core. */
    const val HIVE_DEFAULT = 0xFF30343C.toInt()

    /**
     * The colour behind the holes in v3's machine textures (tools/gen_assets.py "machine" models): the machine's own
     * colour if it has one, else black.
     */
    const val MACHINE_DEFAULT = 0xFF000000.toInt()

    fun register(event: RegisterColorHandlersEvent.BlockTintSources) {
        event.register(listOf(ClusterTint), WorldgenContent.CRYSTAL_CLUSTER.get())
        event.register(listOf(ColorableTint(POWER_CONDUIT_DEFAULT)), PowerContent.POWER_CONDUIT.get())
        event.register(listOf(ColorableTint(LOGISTICS_CONDUIT_DEFAULT)), LogisticsContent.CONDUIT.get())
        event.register(listOf(ColorableTint(CHAMBER_DEFAULT)), IndustryContent.GERMINATION_CHAMBER.get())
        event.register(listOf(GlowStickTint), PowerContent.GLOW_STICK.get())
        event.register(listOf(ColorableTint(COMPUTATION_CONDUIT_DEFAULT)), com.itszuvalex.femtocraft.computation.ComputationContent.COMPUTATION_CONDUIT.get())
        event.register(listOf(ColorableTint(HIVE_DEFAULT)), HiveContent.HIVE.get(), HiveContent.SWARM_CLUSTER.get())
        // The lit machines' colour layer is drawn by FemtoRenderers.MachineLightsRenderer (DECISIONS D32).
        event.register(listOf(ColorableTint(MACHINE_DEFAULT)), com.itszuvalex.femtocraft.computation.ComputationContent.ARCHIVE_INTERFACE.get())
    }

    fun registerItems(event: RegisterColorHandlersEvent.ItemTintSources) {
        event.register(Identifier.fromNamespaceAndPath(Femtocraft.ID, "hive_core"), HiveCoreTint.CODEC)
        event.register(Identifier.fromNamespaceAndPath(Femtocraft.ID, "cartridge"), CartridgeTint.CODEC)
    }

    /** What a cartridge item holds, in its colour; dark for nothing. */
    object CartridgeTint : ItemTintSource {
        @JvmField
        val CODEC: MapCodec<CartridgeTint> = MapCodec.unit(this)

        override fun calculate(itemStack: ItemStack, level: ClientLevel?, owner: LivingEntity?): Int {
            val kind = CartridgeItem.contents(itemStack)?.first ?: return HIVE_DEFAULT
            val access = (level ?: net.minecraft.client.Minecraft.getInstance().level)?.registryAccess() ?: return HIVE_DEFAULT
            return Microstructures.REGISTRY.of(access).color(kind) or 0xFF000000.toInt()
        }

        override fun type(): MapCodec<CartridgeTint> = CODEC
    }

    /** A hive core item's archetype colour (an Archive core's if it has not been started). */
    object HiveCoreTint : ItemTintSource {
        @JvmField
        val CODEC: MapCodec<HiveCoreTint> = MapCodec.unit(this)

        override fun calculate(itemStack: ItemStack, level: ClientLevel?, owner: LivingEntity?): Int =
            (HiveCore.of(itemStack)?.kind?.color ?: NaniteHost.ARCHIVE_COLOR) or 0xFF000000.toInt()

        override fun type(): MapCodec<HiveCoreTint> = CODEC
    }

    /**
     * The cluster's own color (v3 `TileCrystalsWorldgen.color`).
     */
    private object ClusterTint : BlockTintSource {
        override fun color(state: BlockState): Int = CLUSTER_DEFAULT

        override fun colorInWorld(state: BlockState, level: BlockAndTintGetter, pos: BlockPos): Int =
            (level.getBlockEntity(pos) as? CrystalClusterBlockEntity)?.color?.let { it or 0xFF000000.toInt() } ?: CLUSTER_DEFAULT
    }

    /**
     * The glow stick's random pale color (v3 `TileGlowStick.color`; v3's renderer for it was never registered).
     */
    private object GlowStickTint : BlockTintSource {
        override fun color(state: BlockState): Int = GLOW_STICK_DEFAULT

        override fun colorInWorld(state: BlockState, level: BlockAndTintGetter, pos: BlockPos): Int =
            (level.getBlockEntity(pos) as? GlowStickBlockEntity)?.color?.let { it or 0xFF000000.toInt() } ?: GLOW_STICK_DEFAULT
    }

    /**
     * The block entity's [Modules.COLORABLE] color; [default] without one, or for "no color" ([FragDerivedColor.isNone]).
     */
    private class ColorableTint(private val default: Int) : BlockTintSource {
        override fun color(state: BlockState): Int = default

        override fun colorInWorld(state: BlockState, level: BlockAndTintGetter, pos: BlockPos): Int {
            val be = level.getBlockEntity(pos) as? IBlockEntity ?: return default
            val color = be.getModule(Modules.COLORABLE, null)?.getColor() ?: return default
            return if (FragDerivedColor.isNone(color)) default else color.toInt() or 0xFF000000.toInt()
        }
    }
}
