package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack

/**
 * The cores the best machines do not work without (DECISIONS D39): industry builds a housing, and a host makes a core of it in a lattice pit
 * ([Grids.MACHINE_CORE]). Any core runs a machine; each node that was awake makes it run better. A core can go back in for those it lacks.
 */
object MachineCores {
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    /** What a machine core can be made of in a pit, and cores that may lack something still. */
    @JvmField val TAKES_MACHINE_CORE: TagKey<Item> = TagKey.create(Registries.ITEM, id("takes_machine_core"))

    // AI-DESIGN: machine-cores
    /** Jobs take half the power. */
    @JvmField val THRIFTY = Weaves.register(Weave(id("thrifty_core"), null))

    /** Jobs take two thirds of the time. */
    @JvmField val QUICK = Weaves.register(Weave(id("quick_core"), null))

    /** The nanites a job cannot do without do for two. */
    @JvmField val FERTILE = Weaves.register(Weave(id("fertile_core"), null))

    fun init() {}

    fun isCore(stack: ItemStack): Boolean = stack.`is`(ArtsContent.MACHINE_CORE.get())

    /** How much of a job's usual power it takes with [core]. */
    fun power(core: ItemStack): Double = if (Weaves.has(core, THRIFTY.id)) .5 else 1.0

    /** How many times as fast a job runs with [core]. */
    fun speed(core: ItemStack): Double = if (Weaves.has(core, QUICK.id)) 1.5 else 1.0

    fun isFertile(core: ItemStack): Boolean = Weaves.has(core, FERTILE.id)
}
