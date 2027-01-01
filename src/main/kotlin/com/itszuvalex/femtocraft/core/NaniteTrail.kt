package com.itszuvalex.femtocraft.core

import com.mojang.serialization.Codec
import com.mojang.serialization.MapCodec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleType
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.ByteBufCodecs
import net.minecraft.network.codec.StreamCodec
import net.minecraft.world.phys.Vec3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Nanites passing from where this particle is spawned to [target]. None of them moves: each appears in its place, and the
 * places light up one after another along the way, in two strands winding around each other. Then [swarm] of them circle
 * the target. Sent as one particle, which spawns the rest on the client (`client/FemtoParticleProviders.kt`).
 */
data class NaniteTrail(val target: Vec3, val color: Int, val swarm: Int) : ParticleOptions {
    override fun getType(): ParticleType<NaniteTrail> = FemtoParticles.NANITE_TRAIL.get()

    /** The places of a trail from [from] to [to], in order. */
    class Path(private val from: Vec3, to: Vec3) {
        private val way = to.subtract(from)
        private val length = way.length()

        // Two directions across the way, for the strands to wind in.
        private val side: Vec3
        private val up: Vec3

        init {
            val along = if (length < 1e-4) Vec3(0.0, 1.0, 0.0) else way.scale(1 / length)
            side = along.cross(if (along.y * along.y > .9) Vec3(1.0, 0.0, 0.0) else Vec3(0.0, 1.0, 0.0)).normalize()
            up = side.cross(along)
        }

        /** How many places each strand has. */
        val steps: Int = (length * PER_BLOCK).roundToInt().coerceIn(2, MAX_STEPS)

        /** Ticks from the first place to the last. */
        val ticks: Int = (length * TICKS_PER_BLOCK).roundToInt().coerceIn(4, MAX_TICKS)

        /** The place of [step] (0 until [steps]) on [strand] (0 or 1). The strands meet at both ends. */
        fun place(step: Int, strand: Int): Vec3 {
            val t = step / (steps - 1.0)
            val bulge = sin(PI * t)
            val angle = t * length * TURNS_PER_BLOCK * 2 * PI + strand * PI
            val radius = minOf(RADIUS, length * .1) * bulge
            return from.add(way.scale(t)).add(side.scale(cos(angle) * radius)).add(up.scale(sin(angle) * radius))
        }

        /** How many of the [steps] have appeared [age] ticks in. */
        fun shown(age: Int): Int = if (age >= ticks) steps else steps * (age + 1) / (ticks + 1)
    }

    companion object {
        private const val PER_BLOCK = 4.0
        private const val TICKS_PER_BLOCK = 4.0
        private const val TURNS_PER_BLOCK = .4
        private const val RADIUS = .2
        private const val MAX_STEPS = 100
        private const val MAX_TICKS = 30

        val CODEC: MapCodec<NaniteTrail> = RecordCodecBuilder.mapCodec { i ->
            i.group(
                Vec3.CODEC.fieldOf("target").forGetter(NaniteTrail::target),
                Codec.INT.fieldOf("color").forGetter(NaniteTrail::color),
                Codec.INT.optionalFieldOf("swarm", 0).forGetter(NaniteTrail::swarm),
            ).apply(i, ::NaniteTrail)
        }

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, NaniteTrail> = StreamCodec.composite(
            Vec3.STREAM_CODEC, NaniteTrail::target,
            ByteBufCodecs.INT, NaniteTrail::color,
            ByteBufCodecs.VAR_INT, NaniteTrail::swarm,
            ::NaniteTrail,
        )
    }
}
