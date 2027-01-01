package com.itszuvalex.femtocraft.power

import com.itszuvalex.itszulib.api.storage.PowerBattery
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The Orbital Equalizer's rules (DECISIONS D33), without a game. */
class PowerBalanceTest {
    private fun participant(stored: Double, max: Double, rate: Double, priority: Double = 0.0) =
        PowerParticipant(PowerBattery(max) {}.also { it.setStorage(stored) }, { rate }, priority)

    private val half = OrbitalEqualizerBlockEntity.TARGET
    private val rate = OrbitalEqualizerBlockEntity.TRANSFER_RATE

    @Test
    fun of_CountsTransferLimitsAndLeavesOutGates() {
        val balance = PowerBalance.of(
            listOf(participant(500.0, 1000.0, 20.0), participant(5.0, 1000.0, 20.0), participant(1000.0, 1000.0, 200.0, priority = -1.0)),
            listOf(participant(0.0, 100.0, 10.0), participant(98.0, 100.0, 10.0), participant(0.0, 1000.0, 200.0, priority = -1.0)),
        )
        assertEquals(PowerBalance(12.0, 25.0), balance)
        assertEquals(13.0, balance.spare)
        assertEquals(0.0, balance.shortfall)
    }

    @Test
    fun drawFor_TakesWhatTheWiresLackOverHalf() {
        assertEquals(30.0, OrbitalEqualizerBlockEntity.drawFor(30.0, 100.0, half))
        assertEquals(20.0, OrbitalEqualizerBlockEntity.drawFor(30.0, 20.0, half), "no more than can be spared")
        assertEquals(rate, OrbitalEqualizerBlockEntity.drawFor(9e9, 9e9, half), "nor than it passes")
        assertEquals(100.0, OrbitalEqualizerBlockEntity.drawFor(30.0, 100.0, 0.0), "below half it fills up first")
    }

    @Test
    fun drawFor_LeavesStorageAloneWithoutNeed() {
        assertEquals(0.0, OrbitalEqualizerBlockEntity.drawFor(0.0, 100.0, 0.0), "no shortfall")
        assertEquals(0.0, OrbitalEqualizerBlockEntity.drawFor(30.0, 0.0, 0.0), "nothing to spare")
        assertEquals(0.0, OrbitalEqualizerBlockEntity.drawFor(30.0, 100.0, half + 30), "already holds it")
    }

    @Test
    fun balancedBattery_GivesAboveItsTargetAndTakesBelow() {
        val battery = PowerBattery(100.0) {}
        val view = BalancedBattery(battery, 50.0)
        assertEquals(50.0, view.fill(80.0))
        assertEquals(50.0, battery.storage())
        assertEquals(0.0, view.room())
        assertEquals(0.0, view.drain(10.0), "nothing to give at its target")
        battery.setStorage(70.0)
        assertEquals(20.0, view.storage())
        assertEquals(20.0, view.drain(80.0))
        assertEquals(50.0, battery.storage())
        assertEquals(-30.0, view.takeFlow(), "50 from the wires, 20 to them")
        assertEquals(0.0, view.takeFlow())
    }
}
