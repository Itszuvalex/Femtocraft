package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.FemtoRegistries
import net.minecraft.world.level.block.SoundType
import net.neoforged.bus.api.IEventBus
import java.util.function.UnaryOperator

/** The hives' registrations: their data (aspects, subjects), the core and its shell, the hive block and its menu, the swarm cluster. */
object HiveContent {
    private val R = FemtoRegistries

    @JvmField val HIVE = R.BLOCKS.registerBlock("hive", ::HiveBlock, UnaryOperator { it.strength(2f).sound(SoundType.METAL).requiresCorrectToolForDrops().noOcclusion() })
    @JvmField val HIVE_ITEM = R.ITEMS.registerSimpleBlockItem("hive", HIVE)
    @JvmField val HIVE_CORE_SHELL = R.ITEMS.registerItem("hive_core_shell", ::HiveCoreShellItem, UnaryOperator { it.stacksTo(1) })
    @JvmField val HIVE_CORE = R.ITEMS.registerItem("hive_core", ::HiveCoreItem, UnaryOperator { it.stacksTo(1) })

    /** A core that a swarm pushed out; hives place it, so it has no item. */
    @JvmField val SWARM_CLUSTER = R.BLOCKS.registerBlock("swarm_cluster", ::SwarmClusterBlock, UnaryOperator { it.instabreak().sound(SoundType.AMETHYST_CLUSTER).noOcclusion().noCollision().lightLevel { 7 } })

    @JvmField val HIVE_BE = R.blockEntity("hive", ::HiveBlockEntity, HIVE::get)
    @JvmField val SWARM_CLUSTER_BE = R.blockEntity("swarm_cluster", ::SwarmClusterBlockEntity, SWARM_CLUSTER::get)
    @JvmField val HIVE_MENU = R.blockMenu<HiveBlockEntity, HiveMenu>("hive", ::HiveMenu)

    fun init(modBus: IEventBus) {
        Aspects.REGISTRY.register(modBus, "Aspects")
        HiveSubjects.REGISTRY.register(modBus, "Hive subjects")
        HiveFoods.REGISTRY.register(modBus, "Hive foods")
        HiveCore.COMPONENT
        HiveCoreShellItem.FILL
        HiveRegistry.init()
        HiveLinks.init()
    }
}
