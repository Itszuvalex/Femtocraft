package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart
import net.minecraft.resources.Identifier
import net.neoforged.neoforge.client.event.ModelEvent
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey

/**
 * Single OBJ groups baked on their own, for block entity renderers to draw with a transform: the models at
 * models/block/part/<name>.json, written by tools/gen_assets.py (`part_models`). [NAMES] must list them all.
 */
object ObjParts {
    const val MOUNT_CRYSTAL = "crystal_mount_crystal"
    const val MOUNT_BOTTOM_GRIP = "crystal_mount_bottom_grip"
    const val MOUNT_TOP_GRIP = "crystal_mount_top_grip"

    /** The lit machines' colour layer (DECISIONS D32), its front towards [facing] (north, east, south or west). */
    fun machineLights(facing: net.minecraft.core.Direction) = "machine_lights_${facing.serializedName}"

    /** The Micro Cube's lights, and those of each outer block of the Nano Cube ([cell]: `FrameMultiblock.CELL`; its middle, [NANO_CUBE_MIDDLE], has none). */
    const val MICRO_CUBE_LIGHTS = "micro_cube_lights"
    const val ORBITAL_EQUALIZER_LIGHTS = "orbital_equalizer_lights"
    const val NANO_CUBE_MIDDLE = 13
    fun nanoCubeLights(cell: Int) = "nano_cube_lights_$cell"

    /** The alpha's generators' (DECISIONS D43); the magnetohydrodynamic one's as the Nano Cube's. */
    const val INDUCTION_GENERATOR_LIGHTS = "magnetic_induction_generator_lights"
    fun mhdLights(cell: Int) = "mhd_generator_lights_$cell"
    fun steamLights(facing: net.minecraft.core.Direction, lit: Boolean) = "steam_generator_${if (lit) "lit_" else ""}lights_${facing.serializedName}"

    /** The gates' moving parts (PowerGates.kt): one of the square rings each draws several of. */
    const val PEDESTAL_RING = "power_pedestal_ring"
    const val SINK_RING = "power_sink_ring"

    private val LIGHT_FACINGS = listOf("north", "east", "south", "west")

    fun sprinkler(i: Int) = "germination_chamber_sprinkler$i"

    fun clusterCrystal(i: Int) = "crystal_cluster_$i"

    /**
     * The frame's groups: four vertical edges, eight horizontal edges and eight corners, named by their sides
     * (B/T, N/S, E/W).
     */
    val FRAME_GROUPS = listOf(
        "NE", "NW", "SW", "SE", "BN", "BS", "TS", "TN", "TE", "BE", "BW", "TW",
        "BNE", "TNE", "TNW", "BNW", "BSW", "TSW", "TSE", "BSE",
    )

    fun frame(group: String) = "frame_${group.lowercase()}"

    val NAMES: List<String> = listOf(MOUNT_CRYSTAL, MOUNT_BOTTOM_GRIP, MOUNT_TOP_GRIP, PEDESTAL_RING, SINK_RING) + LIGHT_FACINGS.map { "machine_lights_$it" } +
        MICRO_CUBE_LIGHTS + ORBITAL_EQUALIZER_LIGHTS + (0..26).filter { it != NANO_CUBE_MIDDLE }.flatMap { listOf(nanoCubeLights(it), mhdLights(it)) } +
        INDUCTION_GENERATOR_LIGHTS + LIGHT_FACINGS.flatMap { listOf("steam_generator_lights_$it", "steam_generator_lit_lights_$it") } +
        (1..3).map(::sprinkler) + (1..10).map(::clusterCrystal) + FRAME_GROUPS.map(::frame)

    private val keys = NAMES.associateWith { name -> StandaloneModelKey<BlockStateModelPart> { "${Femtocraft.ID}:part/$name" } }

    fun register(event: ModelEvent.RegisterStandalone) {
        keys.forEach { (name, key) ->
            event.register(key, SimpleUnbakedStandaloneModel.simpleModelWrapper(Identifier.fromNamespaceAndPath(Femtocraft.ID, "block/part/$name")))
        }
    }

    /**
     * The baked part, or null before models load.
     */
    fun get(name: String): BlockStateModelPart? = keys[name]?.let { Minecraft.getInstance().modelManager.getStandaloneModel(it) }

    /** By model, so that those of a resource reload are looked at anew and the old ones forgotten. Render thread only. */
    private val translucent = java.util.WeakHashMap<BlockStateModelPart, Boolean>()

    /** Whether any of [part] is see-through (and not just cut out). */
    fun isTranslucent(part: BlockStateModelPart): Boolean = translucent.getOrPut(part) {
        (net.minecraft.core.Direction.entries + null).any { side -> part.getQuads(side).any { it.materialInfo().layer() == net.minecraft.client.renderer.chunk.ChunkSectionLayer.TRANSLUCENT } }
    }
}
