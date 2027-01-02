package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.client.Minecraft
import net.neoforged.neoforge.client.event.RenderFrameEvent
import net.neoforged.neoforge.common.NeoForge
import java.lang.management.ManagementFactory

/**
 * Client half of [DevBenchmark] (`tools/bench.sh client`): times the frames of each of its scenes and logs a `BENCH frame`
 * line for it. The time is the render thread's own processor time, which is what the mods' renderers add to, and not the
 * graphics card's. Only referenced on a client.
 */
object DevBenchmarkClient {
    private val threads = ManagementFactory.getThreadMXBean()
    private val times = ArrayList<Long>()
    private var showing: String? = null
    private var started = 0L
    private var particles = 0
    private var nothing = 0.0

    fun register() {
        if (!DevBenchmark.enabled) return
        NeoForge.EVENT_BUS.addListener { _: RenderFrameEvent.Pre -> started = threads.currentThreadCpuTime }
        NeoForge.EVENT_BUS.addListener { _: RenderFrameEvent.Post ->
            val took = threads.currentThreadCpuTime - started
            val scene = DevBenchmark.scene
            if (scene != showing) {
                showing?.let(::report)
                times.clear()
                showing = scene
                if (scene == DevBenchmark.DONE) Minecraft.getInstance().stop()
            } else if (scene != null) times += took
            particles = Minecraft.getInstance().particleEngine.countParticles().toIntOrNull() ?: 0
        }
    }

    private fun report(scene: String) {
        if (times.isEmpty()) return
        val sorted = times.sorted()
        val middle = sorted.subList(sorted.size / 4, sorted.size * 3 / 4).average() / 1e6
        if (nothing == 0.0) nothing = middle
        Femtocraft.LOGGER.info("BENCH frame %-45s %7.3f ms (%+.3f; 1 in 100: %.3f) %5d frames, %d particles".format(java.util.Locale.ROOT, scene, middle, middle - nothing, sorted[sorted.size * 99 / 100] / 1e6, sorted.size, particles))
        net.minecraft.client.Screenshot.grab(Minecraft.getInstance().gameDirectory, "bench_${scene.replace(Regex("[^a-z0-9]+"), "_")}.png", Minecraft.getInstance().mainRenderTarget, 1) { }
    }
}
