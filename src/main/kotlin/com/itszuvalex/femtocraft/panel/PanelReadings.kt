package com.itszuvalex.femtocraft.panel

import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.Identifier

/** What an info panel shows. Saved by name; appended to only. */
enum class PanelMode {
    /** How many there are of the items it watches. */
    ITEMS,

    /** A power network: what it makes, uses and holds. */
    POWER,

    /** A computation network: the FLOPS its computers offer and its jobs take. */
    COMPUTATION,
    ;

    /** Whether it shows a network's flow over time, rather than counts. */
    val isFlow: Boolean get() = this != ITEMS
    val key: String get() = name.lowercase()
}

/** How far back a panel's graph goes: always [PanelHistory.SIZE] points, one every [seconds]. */
enum class PanelSpan(val seconds: Int) {
    // AI-DESIGN: info-panels
    MINUTE(1),
    TEN_MINUTES(10),
    HOUR(60),
    ;

    val key: String get() = name.lowercase()
    fun next(): PanelSpan = entries[(ordinal + 1) % entries.size]
}

/**
 * A network, averaged over a second: per tick, what there is to use ([supply]: power made, or FLOPS the computers could compute)
 * and what is [used]; then [held] and [limit]: power stored and the room for it, or (in [held]) the FLOPS the jobs asked for.
 */
data class PanelFlow(val supply: Float, val used: Float, val held: Float, val limit: Float) {
    companion object {
        @JvmField
        val NONE = PanelFlow(0f, 0f, 0f, 0f)
    }
}

/** Adds up a flow tick by tick, for its average. */
class FlowSum {
    private var supply = 0.0
    private var used = 0.0
    private var held = 0.0
    private var limit = 0.0
    private var ticks = 0

    fun add(supply: Double, used: Double, held: Double, limit: Double) {
        this.supply += supply
        this.used += used
        this.held += held
        this.limit += limit
        ticks++
    }

    /** The average since the last call ([PanelFlow.NONE] if nothing was added). */
    fun take(): PanelFlow {
        val n = ticks.coerceAtLeast(1)
        val flow = PanelFlow((supply / n).toFloat(), (used / n).toFloat(), (held / n).toFloat(), (limit / n).toFloat())
        supply = 0.0; used = 0.0; held = 0.0; limit = 0.0; ticks = 0
        return flow
    }
}

/** The last [SIZE] points of a graph, oldest first: a supply and a use each. */
class PanelHistory {
    private val supplies = FloatArray(SIZE)
    private val uses = FloatArray(SIZE)
    private var start = 0
    var size = 0
        private set

    fun supply(i: Int): Float = supplies[(start + i) % SIZE]
    fun used(i: Int): Float = uses[(start + i) % SIZE]

    fun add(supply: Float, used: Float) {
        val at = (start + size) % SIZE
        supplies[at] = supply
        uses[at] = used
        if (size < SIZE) size++ else start = (start + 1) % SIZE
    }

    fun clear() {
        start = 0
        size = 0
    }

    /** Whether another point of ([supply], [used]) would leave the graph as it is. */
    fun isFlatAt(supply: Float, used: Float): Boolean = size == SIZE && (0 until SIZE).all { supplies[it] == supply && uses[it] == used }

    /** The highest point (0 when empty). */
    fun top(): Float = (0 until size).maxOfOrNull { maxOf(supply(it), used(it)) } ?: 0f

    companion object {
        const val SIZE = 60
    }
}

/**
 * What a panel tells those who can see it, in parts that are only there if they changed: whether it is [connected], the
 * [flow], graph [points] (supply and use, in turn; the whole graph if [full]) and [counts] by watched cell.
 */
class PanelPayload(
    val pos: BlockPos,
    val full: Boolean,
    val connected: Boolean,
    val flow: PanelFlow?,
    val points: FloatArray,
    val counts: Map<Int, Long>,
) : CustomPacketPayload {
    override fun type(): CustomPacketPayload.Type<PanelPayload> = TYPE

    companion object {
        /** As many cells as a panel can watch. */
        // AI-DESIGN: info-panels
        const val CELLS = 9

        @JvmField
        val TYPE: CustomPacketPayload.Type<PanelPayload> = CustomPacketPayload.Type(Identifier.fromNamespaceAndPath("femtocraft", "info_panel"))

        @JvmField
        val STREAM_CODEC: StreamCodec<FriendlyByteBuf, PanelPayload> = StreamCodec.of(::write, ::read)

        private fun write(buf: FriendlyByteBuf, p: PanelPayload) {
            buf.writeBlockPos(p.pos)
            buf.writeByte((if (p.full) 1 else 0) or (if (p.connected) 2 else 0) or (if (p.flow != null) 4 else 0))
            p.flow?.let { for (v in floatArrayOf(it.supply, it.used, it.held, it.limit)) buf.writeFloat(v) }
            buf.writeByte(p.points.size / 2)
            p.points.forEach(buf::writeFloat)
            buf.writeByte(p.counts.size)
            p.counts.forEach { (cell, count) ->
                buf.writeByte(cell)
                buf.writeVarLong(count)
            }
        }

        private fun read(buf: FriendlyByteBuf): PanelPayload {
            val pos = buf.readBlockPos()
            val flags = buf.readByte().toInt()
            val flow = if (flags and 4 != 0) PanelFlow(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()) else null
            val points = FloatArray(buf.readByte().toInt().coerceIn(0, PanelHistory.SIZE) * 2) { buf.readFloat() }
            val counts = (0 until buf.readByte().toInt().coerceIn(0, CELLS)).associate { buf.readByte().toInt() to buf.readVarLong() }
            return PanelPayload(pos, flags and 1 != 0, flags and 2 != 0, flow, points, counts)
        }
    }
}
