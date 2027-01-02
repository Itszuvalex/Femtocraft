package com.itszuvalex.femtocraft.industry

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.TagKey
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.AttachedStemBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CocoaBlock
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.FarmlandBlock
import net.minecraft.world.level.block.StemBlock
import net.minecraft.world.level.block.SweetBerryBushBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.IntegerProperty

/**
 * What a Field Tender (DECISIONS D42) knows of crops: what is ripe, what its harvest leaves, and where a seed can go. Crops of other mods count if their block is a
 * [CropBlock] or [StemBlock], or is in one of the tags here (docs/COMPAT.md).
 */
object Farming {
    private fun tag(path: String): TagKey<Block> = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Femtocraft.ID, path))

    /** Plants with an `age` that are ripe at its end and start over when harvested, as nether wart is. */
    @JvmField val CROPS = tag("tender_crops")

    /** Plants that grow as a column of one block, whose foot stays: sugar cane. */
    @JvmField val STALKS = tag("tender_stalks")

    /** Blocks that are ripe once they stand on farmland, and are taken whole: a torchflower. */
    @JvmField val GROWN = tag("tender_grown")

    /** Ground to make farmland of. */
    @JvmField val TILLS = tag("tender_tills")

    /** Plants it never touches. */
    @JvmField val SPARED = tag("tender_spares")

    private const val TALLEST = 32
    private const val LIGHT = 8

    /**
     * A harvest: the blocks at [taken] give their drops and go, from the top down, and [stays] stands where the plant was ([at]).
     *
     * @param replants Whether one of the plant's seeds goes back into the ground.
     */
    class Cut(val at: BlockPos, val taken: List<BlockPos>, val stays: BlockState, val replants: Boolean)

    /** What is to be had of the plant [state] at [pos], or null if it is not ripe, or no plant. */
    fun cut(level: ServerLevel, pos: BlockPos, state: BlockState): Cut? {
        if (state.isAir || state.`is`(SPARED)) return null
        val block = state.block
        return when {
            block is CropBlock -> if (block.isMaxAge(state)) Cut(pos, listOf(pos), block.getStateForAge(0), true) else null
            // It keeps its stem, and the berries are all the player's.
            block is SweetBerryBushBlock -> if (state.getValue(SweetBerryBushBlock.AGE) == SweetBerryBushBlock.MAX_AGE) Cut(pos, listOf(pos), state.setValue(SweetBerryBushBlock.AGE, 1), false) else null
            state.`is`(CROPS) -> age(state)?.takeIf { state.getValue(it) == it.possibleValues.max() }?.let { Cut(pos, listOf(pos), state.setValue(it, it.possibleValues.min()), true) }
            state.`is`(STALKS) -> if (level.getBlockState(pos.below()).`is`(block)) null else {
                val above = (1..TALLEST).map(pos::above).takeWhile { level.getBlockState(it).`is`(block) }
                if (above.isEmpty()) null else Cut(pos, above.asReversed(), state, false)
            }
            state.`is`(GROWN) && level.getBlockState(pos.below()).block is FarmlandBlock || isFruit(level, pos, state) -> Cut(pos, listOf(pos), Blocks.AIR.defaultBlockState(), false)
            else -> null
        }
    }

    private fun age(state: BlockState): IntegerProperty? = state.properties.firstOrNull { it is IntegerProperty && it.name == "age" } as? IntegerProperty

    /** Whether a stem beside it holds on to it. */
    private fun isFruit(level: ServerLevel, pos: BlockPos, state: BlockState): Boolean {
        if (state.block is FarmlandBlock || state.`is`(TILLS) || state.hasBlockEntity()) return false
        return Direction.Plane.HORIZONTAL.any { side ->
            val beside = level.getBlockState(pos.relative(side))
            beside.block is AttachedStemBlock && beside.getValue(AttachedStemBlock.FACING) == side.opposite
        }
    }

    /** Whether [state] is a plant that is looked after (so that nothing is planted in its place). */
    fun isPlant(state: BlockState): Boolean = state.block.let { it is CropBlock || it is StemBlock || it is AttachedStemBlock } || state.`is`(CROPS) || state.`is`(STALKS) || state.`is`(GROWN)

    fun isStalk(state: BlockState): Boolean = state.`is`(STALKS)

    /** Whether a [plant][isPlant] may still get somewhere by being tended. */
    fun grows(state: BlockState): Boolean = state.isRandomlyTicking && !state.`is`(SPARED)

    /** The plant [stack] is the seed of, if a tender can plant it. */
    fun plant(stack: ItemStack): Block? = (stack.item as? BlockItem)?.block?.takeIf {
        val state = it.defaultBlockState()
        it !is CocoaBlock && !state.`is`(SPARED) && (it is CropBlock || it is StemBlock || state.`is`(CROPS) || state.`is`(STALKS))
    }

    private fun needsFarmland(plant: Block) = plant is CropBlock || plant is StemBlock

    /** Stems need the plot beside them for their fruit, so they only get every other column of a field. */
    fun hasRoom(plant: Block, dx: Int): Boolean = plant !is StemBlock || dx % 2 == 0

    /** Whether [plant] can go to [pos] now, or could if the ground were tilled. */
    fun canPlant(level: ServerLevel, pos: BlockPos, plant: Block): Boolean {
        val there = level.getBlockState(pos)
        if (!there.canBeReplaced() || !there.fluidState.isEmpty || isPlant(there)) return false
        return plant.defaultBlockState().canSurvive(level, pos) || mustTill(level, pos, plant)
    }

    /** Whether the ground under [pos] has to be made farmland for [plant], and can be. */
    fun mustTill(level: ServerLevel, pos: BlockPos, plant: Block): Boolean =
        needsFarmland(plant) && level.getBlockState(pos.below()).`is`(TILLS) && level.getRawBrightness(pos, 0) >= LIGHT

    /** Which of the nine parts of a field of [size] by [size] plots the one at [dx], [dz] from its middle is in: from the north west, row by row. */
    fun part(dx: Int, dz: Int, size: Int): Int = (dx + size / 2) * 3 / size + (dz + size / 2) * 3 / size * 3
}
