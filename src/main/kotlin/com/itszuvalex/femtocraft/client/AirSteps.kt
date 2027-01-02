package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.arts.AirStepPayload
import com.itszuvalex.femtocraft.arts.Swarmweave
import net.minecraft.client.Minecraft
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.network.ClientPacketDistributor

/** Jumping again in the air, with boots that can ([Swarmweave.AIR_STEP]): a player moves themselves, and the server takes the nanite. */
object AirSteps {
    private var wasDown = false

    fun tick(@Suppress("UNUSED_PARAMETER") event: ClientTickEvent.Post) {
        val player = Minecraft.getInstance().player ?: return
        val isDown = player.input.keyPresses.jump()
        val isPressed = isDown && !wasDown
        wasDown = isDown
        // Where a second press means flying, it still does.
        if (!isPressed || player.abilities.mayfly || !Swarmweave.canStep(player)) return
        val motion = player.deltaMovement
        player.setDeltaMovement(motion.x, maxOf(motion.y, Swarmweave.STEP_SPEED), motion.z)
        player.resetFallDistance()
        ClientPacketDistributor.sendToServer(AirStepPayload)
    }
}
