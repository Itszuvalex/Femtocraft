package com.itszuvalex.femtocraft.panel

import com.itszuvalex.femtocraft.logistics.LogisticsConduit
import com.itszuvalex.femtocraft.logistics.LogisticsModules
import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.api.storage.ItemStorageIndex
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.ChestBlock
import net.minecraft.world.level.block.state.properties.ChestType
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.transfer.ResourceHandler
import net.neoforged.neoforge.transfer.item.ItemResource

/**
 * Counts [watched] items (the same item with the same data) in inventories, a few slots at a time: [step] reads up to so many
 * slots and says whether all are read. Indexed inventories (an item vault's [ItemStorageIndex]) are asked and not searched.
 */
class ItemCounter(private val watched: List<ItemStack>, private val indexes: List<ItemStorageIndex>, private val inventories: List<ResourceHandler<ItemResource>>) {
    /** By watched cell; 0 for an empty one. Complete once [step] returned true. */
    val counts = LongArray(watched.size)
    val isConnected: Boolean get() = indexes.isNotEmpty() || inventories.isNotEmpty()

    /** The cells of each watched thing: one may be listed twice. */
    private val cells = HashMap<ItemResource, MutableList<Int>>()
    private var inventory = 0
    private var slot = 0

    init {
        watched.forEachIndexed { i, stack -> if (!stack.isEmpty) cells.getOrPut(ItemResource.of(stack), ::ArrayList) += i }
        for ((resource, at) in cells) {
            val like = IItemStack.of(resource.toStack())
            val held = indexes.sumOf { index -> index.count(like.item()) { resource.matches(it.toMinecraft()) } }
            for (i in at) counts[i] += held
        }
    }

    fun step(slots: Int): Boolean {
        if (cells.isEmpty()) return true
        var left = slots
        while (inventory < inventories.size) {
            val handler = inventories[inventory]
            while (slot < handler.size()) {
                if (left-- <= 0) return false
                val resource = handler.getResource(slot)
                if (!resource.isEmpty) cells[resource]?.let { at ->
                    val held = handler.getAmountAsLong(slot)
                    for (i in at) counts[i] += held
                }
                slot++
            }
            slot = 0
            inventory++
        }
        return true
    }

    companion object {
        /**
         * Counts what the block at [pos] holds on its [side], or, if it is a logistics conduit, every inventory its network touches: a
         * multiblock or a double chest once, whichever of its blocks the conduits touch.
         */
        @JvmStatic
        fun of(level: Level, pos: BlockPos, side: Direction, watched: List<ItemStack>): ItemCounter {
            val indexes = ArrayList<ItemStorageIndex>()
            val inventories = ArrayList<ResourceHandler<ItemResource>>()
            val seen = HashSet<Any>()
            fun add(at: BlockPos, face: Direction) {
                if (!level.isLoaded(at)) return
                val be = level.getBlockEntity(at)?.let(IBlockEntity::of)
                val index = be?.getModule(LogisticsModules.ITEM_INDEX, face)
                val inventory = if (index == null) level.getCapability(Capabilities.Item.BLOCK, at, face) ?: return else null
                if (!seen.add(be?.getModule(Modules.MULTIBLOCK_MEMBER, null)?.membership?.structureId ?: firstHalf(level, at))) return
                if (index != null) indexes += index else inventories += inventory!!
            }
            val conduit = if (level.isLoaded(pos)) level.getBlockEntity(pos)?.let(IBlockEntity::of)?.getModule(LogisticsConduit.MODULE, side) else null
            val network = conduit?.getNetwork()
            when {
                network != null -> for (node in network.getNodes()) if (!node.inventoryFaces.isEmpty()) {
                    val at = node.getLoc().pos
                    for (face in node.inventoryFaces.faces()) add(at.relative(face), face.opposite)
                }
                conduit == null -> add(pos, side)
            }
            return ItemCounter(watched, indexes, inventories)
        }

        /** The same position for both halves of a double chest; [at] for anything else. */
        private fun firstHalf(level: Level, at: BlockPos): BlockPos {
            val state = level.getBlockState(at)
            if (state.block !is ChestBlock || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return at
            return minOf(at, at.relative(ChestBlock.getConnectedDirection(state)))
        }
    }
}
