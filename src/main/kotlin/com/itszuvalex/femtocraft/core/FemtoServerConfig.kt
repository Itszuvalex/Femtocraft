package com.itszuvalex.femtocraft.core

import net.neoforged.fml.ModLoadingContext
import net.neoforged.fml.config.ModConfig
import net.neoforged.neoforge.common.ModConfigSpec

/** What a server's owner decides for everyone on it (`femtocraft-server.toml`, or Mods, Femtocraft, Config while in a world of one's own). */
object FemtoServerConfig {
    private val builder = ModConfigSpec.Builder()

    @JvmField
    val STRIP_MINING: ModConfigSpec.BooleanValue = builder
        .comment("Let players switch mining rigs to strip mining, which takes every block below a rig and leaves a pit. If false, rigs take only ores and leave the rock.")
        .translation("femtocraft.configuration.strip_mining")
        .define("stripMining", false)

    private val SPEC: ModConfigSpec = builder.build()

    /** Whether rigs may take more than ores (not before the config loads). */
    fun stripMining(): Boolean = SPEC.isLoaded && STRIP_MINING.get()

    fun register() = ModLoadingContext.get().activeContainer.registerConfig(ModConfig.Type.SERVER, SPEC)
}
