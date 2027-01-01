package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.core.FemtoParticles
import com.itszuvalex.femtocraft.core.NaniteTrail
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.particle.NoRenderParticle
import net.minecraft.client.particle.ParticleProvider
import net.minecraft.client.particle.SingleQuadParticle
import net.minecraft.client.particle.SpriteSet
import net.minecraft.core.particles.ColorParticleOption
import net.minecraft.util.RandomSource
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent

/**
 * Client side of [FemtoParticles]: ports of v3's `EntityFxPower` and `EntityFxNanites`. Both are fullbright (v3 drew
 * them without the light map) and colored by their option.
 */
object FemtoParticleProviders {
    fun register(event: RegisterParticleProvidersEvent) {
        event.registerSpriteSet(FemtoParticles.POWER.get()) { sprites -> provider(sprites, ::PowerParticle) }
        event.registerSpriteSet(FemtoParticles.NANITE.get()) { sprites -> provider(sprites) { l, x, y, z, xd, yd, zd, set -> NaniteParticle(l, x, y, z, xd, yd, zd, set) } }
        event.registerSpriteSet(FemtoParticles.NANITE_TRAIL.get()) { sprites ->
            ParticleProvider<NaniteTrail> { options, level, x, y, z, _, _, _, _ -> TrailParticle(level, Vec3(x, y, z), options, sprites) }
        }
    }

    private fun provider(
        sprites: SpriteSet,
        create: (ClientLevel, Double, Double, Double, Double, Double, Double, SpriteSet) -> SingleQuadParticle,
    ) = ParticleProvider<ColorParticleOption> { options, level, x, y, z, xd, yd, zd, _ ->
        create(level, x, y, z, xd, yd, zd, sprites).also { it.setColor(options.red, options.green, options.blue) }
    }

    /**
     * A short spark: eight frames over 8 to 40 ticks, drifting slowly. Each channel varies 0.8-1x and the whole
     * particle 0.6-1x, as the 1.7.10 alpha's `EntityFxPower` (v3 narrowed the shade to 0.8-1x).
     */
    class PowerParticle(level: ClientLevel, x: Double, y: Double, z: Double, xd: Double, yd: Double, zd: Double, private val sprites: SpriteSet) :
        SingleQuadParticle(level, x, y, z, xd, yd, zd, sprites.first()) {
        init {
            this.xd *= .1
            this.yd *= .1
            this.zd *= .1
            friction = .96f
            speedUpWhenYMotionIsBlocked = true
            quadSize *= .75f
            lifetime = (8.0 / (random.nextDouble() * .8 + .2)).toInt()
            setSpriteFromAge(sprites)
        }

        override fun setColor(r: Float, g: Float, b: Float) {
            val shade = random.nextFloat() * .4f + .6f
            super.setColor((random.nextFloat() * .2f + .8f) * r * shade, (random.nextFloat() * .2f + .8f) * g * shade, (random.nextFloat() * .2f + .8f) * b * shade)
        }

        override fun tick() {
            super.tick()
            setSpriteFromAge(sprites)
        }

        override fun getLayer(): Layer = Layer.TRANSLUCENT

        override fun getLightCoords(a: Float): Int = FULLBRIGHT
    }

    /**
     * A nanite: lives three seconds (or [life] ticks), growing over its first third and shrinking over its last, cycling its
     * frames twice, moving at its given velocity with drag (v3).
     */
    class NaniteParticle(level: ClientLevel, x: Double, y: Double, z: Double, xd: Double, yd: Double, zd: Double, private val sprites: SpriteSet, life: Int = 60, size: Float = 1f) :
        SingleQuadParticle(level, x, y, z, 0.0, 0.0, 0.0, sprites.first()) {
        private val baseSize: Float
        private val fade = life / 3

        init {
            this.xd = xd
            this.yd = yd
            this.zd = zd
            friction = FemtoParticles.NANITE_FRICTION.toFloat()
            gravity = 0f
            hasPhysics = false
            lifetime = life
            baseSize = quadSize * size
            frame()
        }

        override fun tick() {
            super.tick()
            frame()
        }

        private fun frame() {
            quadSize = baseSize * when {
                age < fade -> age / fade.toFloat()
                lifetime - age < fade -> (lifetime - age) / fade.toFloat()
                else -> 1f
            }
            setSprite(sprites.get((age * 16 / lifetime) % 8, 7))
        }

        /** Motes swarm around the player too: those close to the camera shrink away instead of covering the view. */
        override fun getQuadSize(a: Float): Float {
            val distance = Minecraft.getInstance().gameRenderer.mainCamera.position().distanceTo(Vec3(x, y, z))
            return super.getQuadSize(a) * ((distance - NEAR) / (FAR - NEAR)).coerceIn(0.0, 1.0).toFloat()
        }

        override fun getLayer(): Layer = Layer.TRANSLUCENT

        override fun getLightCoords(a: Float): Int = FULLBRIGHT
    }

    /** Draws nothing itself: spawns the nanites of a [NaniteTrail] as their turn comes, then the swarm at its end. */
    class TrailParticle(level: ClientLevel, from: Vec3, private val trail: NaniteTrail, private val sprites: SpriteSet) :
        NoRenderParticle(level, from.x, from.y, from.z) {
        private val path = NaniteTrail.Path(from, trail.target)
        private var shown = 0

        init {
            lifetime = path.ticks
        }

        override fun tick() {
            val now = path.shown(age)
            while (shown < now) {
                repeat(2) { strand -> spawn(path.place(shown, strand), Vec3.ZERO, STEP_LIFE, STEP_SIZE) }
                shown++
            }
            if (age++ < lifetime) return
            val around = AABB.ofSize(trail.target, .9, .9, .9)
            repeat(trail.swarm.coerceAtMost(MAX_SWARM)) { FemtoParticles.orbiting(random, around).let { spawn(it.at, it.velocity, SWARM_LIFE, 1f) } }
            remove()
        }

        private fun spawn(at: Vec3, velocity: Vec3, life: Int, size: Float) {
            val mote = NaniteParticle(level, at.x, at.y, at.z, velocity.x, velocity.y, velocity.z, sprites, life, size)
            mote.setColor((trail.color shr 16 and 0xFF) / 255f, (trail.color shr 8 and 0xFF) / 255f, (trail.color and 0xFF) / 255f)
            Minecraft.getInstance().particleEngine.add(mote)
        }
    }

    private const val STEP_LIFE = 15

    /** Smaller than a swarm's, so that the two strands show. */
    private const val STEP_SIZE = .65f
    private const val SWARM_LIFE = 40
    private const val MAX_SWARM = 24

    /** Nanites are hidden within [NEAR] blocks of the camera and full size from [FAR]. */
    private const val NEAR = .8
    private const val FAR = 2.0

    private const val FULLBRIGHT = 0xF000F0
}
