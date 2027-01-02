package com.itszuvalex.femtocraft.panel

import io.netty.buffer.Unpooled
import net.minecraft.core.BlockPos
import net.minecraft.network.FriendlyByteBuf
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PanelReadingsTest {
    @Test
    fun History_PastItsSize_DropsTheOldest() {
        val history = PanelHistory()
        repeat(PanelHistory.SIZE + 5) { history.add(it.toFloat(), -it.toFloat()) }
        assertEquals(PanelHistory.SIZE, history.size)
        assertEquals(5f, history.supply(0))
        assertEquals(-(PanelHistory.SIZE + 4f), history.used(PanelHistory.SIZE - 1))
        assertEquals(PanelHistory.SIZE + 4f, history.top())
    }

    @Test
    fun IsFlatAt_OnlyWhenFullOfTheSamePoint() {
        val history = PanelHistory()
        repeat(PanelHistory.SIZE - 1) { history.add(2f, 1f) }
        assertFalse(history.isFlatAt(2f, 1f), "one more point makes it longer")
        history.add(2f, 1f)
        assertTrue(history.isFlatAt(2f, 1f))
        assertFalse(history.isFlatAt(2f, 2f))
    }

    @Test
    fun FlowSum_Take_AveragesAndStartsAgain() {
        val sum = FlowSum()
        sum.add(10.0, 4.0, 100.0, 200.0)
        sum.add(20.0, 0.0, 110.0, 200.0)
        assertEquals(PanelFlow(15f, 2f, 105f, 200f), sum.take())
        assertEquals(PanelFlow.NONE, sum.take())
    }

    private fun sent(payload: PanelPayload): Pair<PanelPayload, Int> {
        val buf = FriendlyByteBuf(Unpooled.buffer())
        PanelPayload.STREAM_CODEC.encode(buf, payload)
        val size = buf.readableBytes()
        return PanelPayload.STREAM_CODEC.decode(buf).also { assertEquals(0, buf.readableBytes()) } to size
    }

    @Test
    fun Payload_SurvivesTheWire() {
        val payload = PanelPayload(BlockPos(1, -2, 3), true, true, PanelFlow(1f, 2f, 3f, 4f), floatArrayOf(1f, 2f, 3f, 4f), mapOf(0 to 5L, 8 to 12_000_000_000L))
        val (back, _) = sent(payload)
        assertEquals(payload.pos, back.pos)
        assertTrue(back.full && back.connected)
        assertEquals(payload.flow, back.flow)
        assertArrayEquals(payload.points, back.points)
        assertEquals(payload.counts, back.counts)
    }

    @Test
    fun Payload_WithOneCount_IsSmall() {
        val (back, size) = sent(PanelPayload(BlockPos.ZERO, false, false, null, FloatArray(0), mapOf(3 to 64L)))
        assertFalse(back.full || back.connected)
        assertNull(back.flow)
        assertEquals(mapOf(3 to 64L), back.counts)
        assertTrue(size <= 16, "$size bytes")
    }
}
