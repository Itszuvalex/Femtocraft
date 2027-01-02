package com.itszuvalex.femtocraft.compat.jei

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.Conversion
import com.itszuvalex.femtocraft.arts.Conversions
import com.itszuvalex.femtocraft.arts.Dissolution
import com.itszuvalex.femtocraft.arts.Dissolutions
import com.itszuvalex.femtocraft.arts.Integration
import com.itszuvalex.femtocraft.arts.Integrations
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.femtocraft.host.NaniteArchetypes
import com.itszuvalex.itszulib.api.match.Matcher
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder
import mezz.jei.api.helpers.IGuiHelper
import mezz.jei.api.recipe.IFocusGroup
import mezz.jei.api.recipe.category.AbstractRecipeCategory
import mezz.jei.api.recipe.types.IRecipeType
import mezz.jei.api.registration.IRecipeCatalystRegistration
import mezz.jei.api.registration.IRecipeCategoryRegistration
import mezz.jei.api.registration.IRecipeRegistration
import net.minecraft.client.Minecraft
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.SpawnEggItem
import net.minecraft.world.level.ItemLike

/** The nanite arts in JEI (DECISIONS D30), read from the world's datapack registries: touch conversions, what dissolves into what, and integrations. */
object ArtsJei {
    class Touch(val from: List<ItemStack>, val above: List<ItemStack>, val conversion: Conversion)

    /** [creatures]: it is about entities, shown by their spawn eggs. */
    class Dissolving(val from: List<ItemStack>, val creatures: Boolean, val dissolution: Dissolution)

    val CONVERSION: IRecipeType<Touch> = IRecipeType.create(id("conversion"), Touch::class.java)
    val DISSOLUTION: IRecipeType<Dissolving> = IRecipeType.create(id("dissolution"), Dissolving::class.java)
    val INTEGRATION: IRecipeType<Integration> = IRecipeType.create(id("integration"), Integration::class.java)

    private fun id(path: String): Identifier = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)

    fun registerCategories(registration: IRecipeCategoryRegistration) {
        val gui = registration.jeiHelpers.guiHelper
        registration.addRecipeCategories(ConversionCategory(gui), DissolutionCategory(gui), IntegrationCategory(gui))
    }

    fun registerRecipes(registration: IRecipeRegistration) {
        val access = Minecraft.getInstance().level?.registryAccess() ?: return
        registration.addRecipes(CONVERSION, Conversions.REGISTRY.of(access).all.toSortedMap().values.map { Touch(items(it.from), it.above.map(::items).orElse(emptyList()), it) })
        registration.addRecipes(DISSOLUTION, Dissolutions.REGISTRY.of(access).all.toSortedMap().values.flatMap { d ->
            listOf(Dissolving(items(d.match), false, d), Dissolving(eggs(d.match), true, d))
        }.filter { it.from.isNotEmpty() })
        registration.addRecipes(INTEGRATION, Integrations.REGISTRY.of(access).all.toSortedMap().values.toList())
    }

    fun registerCatalysts(registration: IRecipeCatalystRegistration) {
        registration.addCraftingStation(DISSOLUTION, ArtsContent.PLATE.get())
        registration.addCraftingStation(INTEGRATION, ArtsContent.TABLE.get(), ArtsContent.STAND.get(), ArtsContent.VESSEL.get(), ArtsContent.DRAWERS.get(), ArtsContent.DRAWER_PORT.get())
    }

    /** The items [matcher] is about, a block as its item. */
    private fun items(matcher: Matcher): List<ItemStack> {
        val items = matcher.items.mapNotNull { BuiltInRegistries.ITEM.getOptional(it).orElse(null) as ItemLike? } +
            matcher.itemTags.flatMap { tag -> BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag)).map { it.value() } } +
            matcher.blocks.mapNotNull { BuiltInRegistries.BLOCK.getOptional(it).orElse(null) } +
            matcher.blockTags.flatMap { tag -> BuiltInRegistries.BLOCK.getTagOrEmpty(TagKey.create(Registries.BLOCK, tag)).map { it.value() } }
        return items.map { it.asItem() }.distinct().map(::ItemStack).filter { !it.isEmpty }
    }

    private fun eggs(matcher: Matcher): List<ItemStack> = (matcher.entities.mapNotNull { BuiltInRegistries.ENTITY_TYPE.getOptional(it).orElse(null) } +
        matcher.entityTags.flatMap { tag -> BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(TagKey.create(Registries.ENTITY_TYPE, tag)).map { it.value() } })
        .distinct().mapNotNull { SpawnEggItem.byId(it).map { egg -> ItemStack(egg.value()) }.orElse(null) }
}

private const val TEXT_COLOR = 0xFF404040.toInt()
private const val WIDTH = 150

private abstract class ArtsCategory<T : Any>(type: IRecipeType<T>, name: String, gui: IGuiHelper, icon: ItemLike, height: Int, private val arrowX: Int) :
    AbstractRecipeCategory<T>(type, Component.translatable("jei.femtocraft.$name"), gui.createDrawableItemLike(icon), WIDTH, height) {
    abstract fun lines(recipe: T): List<Component>

    override fun createRecipeExtras(builder: IRecipeExtrasBuilder, recipe: T, focuses: IFocusGroup) {
        builder.addRecipeArrow().setPosition(arrowX, 2)
        lines(recipe).forEachIndexed { i, line -> builder.addText(line, WIDTH, 10).setPosition(0, 24 + i * 10).setColor(TEXT_COLOR) }
    }

    /** [amounts] of microstructures, two to a line. */
    protected fun microstructures(amounts: Map<Identifier, Int>): List<Component> {
        val all = Minecraft.getInstance().level?.registryAccess()?.let(Microstructures.REGISTRY::of) ?: return emptyList()
        // In JEI's dark text: the bright colours are hard to read on its light background.
        return amounts.toSortedMap().entries.map { (id, n) -> "${all[id]?.displayName(id)?.string ?: id} $n" }.chunked(2).map { Component.literal(it.joinToString(", ")) }
    }
}

private class ConversionCategory(gui: IGuiHelper) : ArtsCategory<ArtsJei.Touch>(ArtsJei.CONVERSION, "conversion", gui, ArtsContent.PLATE.get(), 36, 62) {
    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: ArtsJei.Touch, focuses: IFocusGroup) {
        builder.addInputSlot(20, 2).setStandardSlotBackground().addItemStacks(recipe.from)
        if (recipe.above.isNotEmpty()) builder.addInputSlot(40, 2).setStandardSlotBackground().addItemStacks(recipe.above)
        builder.addOutputSlot(100, 2).setOutputSlotBackground().add(ItemStack(recipe.conversion.to))
    }

    override fun lines(recipe: ArtsJei.Touch): List<Component> = listOf(Component.translatable("jei.femtocraft.conversion.hint", recipe.conversion.nanites))
}

private class DissolutionCategory(gui: IGuiHelper) : ArtsCategory<ArtsJei.Dissolving>(ArtsJei.DISSOLUTION, "dissolution", gui, ArtsContent.PLATE.get(), 46, 62) {
    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: ArtsJei.Dissolving, focuses: IFocusGroup) {
        builder.addInputSlot(30, 2).setStandardSlotBackground().addItemStacks(recipe.from).addRichTooltipCallback { _, tooltip ->
            if (recipe.creatures) tooltip.add(Component.translatable("jei.femtocraft.dissolution.creature"))
        }
    }

    override fun lines(recipe: ArtsJei.Dissolving): List<Component> = microstructures(recipe.dissolution.microstructures)
}

private class IntegrationCategory(gui: IGuiHelper) : ArtsCategory<Integration>(ArtsJei.INTEGRATION, "integration", gui, ArtsContent.TABLE.get(), 76, 102) {
    override fun setRecipe(builder: IRecipeLayoutBuilder, recipe: Integration, focuses: IFocusGroup) {
        builder.addInputSlot(2, 2).setStandardSlotBackground().add(recipe.input)
        recipe.catalysts.forEachIndexed { i, catalyst -> builder.addInputSlot(24 + 18 * i, 2).setStandardSlotBackground().add(catalyst) }
        val made = recipe.weave.map { weave -> recipe.input.items().map { Weaves.added(ItemStack(it), weave) }.toList() }.orElseGet { listOf(recipe.make(ItemStack.EMPTY)) }
        builder.addOutputSlot(130, 2).setOutputSlotBackground().addItemStacks(made)
    }

    override fun lines(recipe: Integration): List<Component> = microstructures(recipe.microstructures) + listOf(
        Component.translatable("jei.femtocraft.integration.cost", recipe.power, recipe.nanites.entries.joinToString(", ") { (archetype, n) ->
            Component.translatable("gui.femtocraft.table.nanites", NaniteArchetypes.byId(archetype)?.displayName ?: archetype).string + " $n"
        }),
        Component.translatable("jei.femtocraft.integration.risk", recipe.instability),
    )
}
