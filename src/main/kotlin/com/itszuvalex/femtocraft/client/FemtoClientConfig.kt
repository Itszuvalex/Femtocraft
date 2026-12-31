package com.itszuvalex.femtocraft.client

import net.neoforged.fml.ModLoadingContext
import net.neoforged.fml.config.ModConfig
import net.neoforged.neoforge.client.gui.ConfigurationScreen
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.common.ModConfigSpec

/** The player's own settings (`config/femtocraft-client.toml`, or Mods, Femtocraft, Config in the game). */
object FemtoClientConfig {
    private val builder = ModConfigSpec.Builder()

    private val IN_WORLD_INDICATORS: ModConfigSpec.BooleanValue = builder
        .comment("Show what a nanite host sees floating in the world, such as the inside of an item on an integration bench. If false, screens show it instead.")
        .translation("femtocraft.configuration.in_world_indicators")
        .define("inWorldIndicators", true)

    private val SPEC: ModConfigSpec = builder.build()

    /** Whether the player wants to see things floating in the world (also before the config loads). */
    fun inWorldIndicators(): Boolean = runCatching { IN_WORLD_INDICATORS.get() }.getOrDefault(true)

    fun register() {
        val container = ModLoadingContext.get().activeContainer
        container.registerConfig(ModConfig.Type.CLIENT, SPEC)
        container.registerExtensionPoint(IConfigScreenFactory::class.java) { IConfigScreenFactory { mod, parent -> ConfigurationScreen(mod, parent) } }
    }
}
