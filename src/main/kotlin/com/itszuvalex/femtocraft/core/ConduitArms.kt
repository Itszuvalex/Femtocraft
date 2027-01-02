package com.itszuvalex.femtocraft.core

import net.minecraft.core.Direction
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.PipeBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

/**
 * The arms of a conduit's model: one boolean block state property per face (vanilla's `north`...`down`), true where the
 * conduit connects. The block entity owns the connections; [Sync] copies them into the block state from its server
 * tick (never during chunk loading), so the multipart blockstate draws the arms and the shape follows them.
 */
object ConduitArms {
    @JvmField
    val PROPERTIES: Map<Direction, BooleanProperty> = PipeBlock.PROPERTY_BY_DIRECTION

    fun addProperties(builder: StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState>) {
        PROPERTIES.values.forEach { builder.add(it) }
    }

    fun withoutArms(state: BlockState): BlockState = PROPERTIES.values.fold(state) { s, p -> s.setValue(p, false) }

    /**
     * Keeps [be]'s block state arms as its connections, from its server tick. Large bases have thousands of conduits, so
     * it remembers what it last saw and only looks at the block state when that, or the state, is another.
     */
    class Sync(private val be: BlockEntity) {
        private var seen: BlockState? = null
        private var bits = -1

        /** Sets the arms to [connected]: bit `face.ordinal` for each face, as in ItszuLib's `FaceBitSet.bits`. */
        fun sync(connected: Int) {
            val current = be.blockState
            if (connected == bits && current === seen) return
            val level = be.level ?: return
            if (level.isClientSide) return
            val wanted = PROPERTIES.entries.fold(current) { s, (face, p) -> if (p in s.properties) s.setValue(p, connected shr face.ordinal and 1 != 0) else s }
            if (wanted !== current) level.setBlock(be.blockPos, wanted, Block.UPDATE_CLIENTS)
            bits = connected
            seen = be.blockState
        }
    }

    private val CORE: VoxelShape = Block.box(6.0, 6.0, 6.0, 10.0, 10.0, 10.0)
    private val ARMS: Map<Direction, VoxelShape> = mapOf(
        Direction.NORTH to Block.box(6.0, 6.0, 0.0, 10.0, 10.0, 6.0),
        Direction.SOUTH to Block.box(6.0, 6.0, 10.0, 10.0, 10.0, 16.0),
        Direction.WEST to Block.box(0.0, 6.0, 6.0, 6.0, 10.0, 10.0),
        Direction.EAST to Block.box(10.0, 6.0, 6.0, 16.0, 10.0, 10.0),
        Direction.DOWN to Block.box(6.0, 0.0, 6.0, 10.0, 6.0, 10.0),
        Direction.UP to Block.box(6.0, 10.0, 6.0, 10.0, 16.0, 10.0),
    )
    private val SHAPES = HashMap<Int, VoxelShape>()

    /**
     * The core plus the arms [state] shows.
     */
    fun shape(state: BlockState): VoxelShape {
        var mask = 0
        PROPERTIES.forEach { (face, p) -> if (p in state.properties && state.getValue(p)) mask = mask or (1 shl face.ordinal) }
        return SHAPES.getOrPut(mask) {
            Direction.entries.filter { mask and (1 shl it.ordinal) != 0 }.fold(CORE) { s, d -> Shapes.or(s, ARMS.getValue(d)) }
        }
    }
}
