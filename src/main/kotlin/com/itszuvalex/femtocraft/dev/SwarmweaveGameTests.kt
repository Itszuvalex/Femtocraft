package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.MendingSwarmWeave
import com.itszuvalex.femtocraft.arts.RecycledBreathWeave
import com.itszuvalex.femtocraft.arts.SunleafWeave
import com.itszuvalex.femtocraft.arts.Swarmweave
import com.itszuvalex.femtocraft.arts.Weave
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.itszulib.ItszuLib
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3

/** Game tests for what the Swarmweave armor does when worn (DECISIONS D44); how a pit makes it is in [ArtsGameTests]. */
object SwarmweaveGameTests {
    fun register() {
        DevGameTests.test("swarmweave_is_armor_as_good_as_iron", body = ::armor)
        DevGameTests.test("swarmweave_vest_heals_and_hardens", body = ::vest)
        DevGameTests.test("swarmweave_vest_saves_a_life", body = ::lastStand)
        DevGameTests.test("swarmweave_boots_take_falls_and_step_on_air", body = ::boots)
        DevGameTests.test("swarmweave_hood_gives_air_and_food", body = ::hood)
    }

    /** A host in survival with ten Archive nanites. */
    private fun host(helper: GameTestHelper): ServerPlayer {
        @Suppress("DEPRECATION", "removal")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        player.connection.markClientLoaded()
        player.snapTo(helper.absoluteVec(Vec3(4.5, 1.0, 4.5)))
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "swarm_host") }
        NaniteHost.contact(player)
        return player
    }

    private fun leave(helper: GameTestHelper, player: ServerPlayer) {
        helper.level.server.playerList.remove(player)
        helper.succeed()
    }

    private fun wear(player: ServerPlayer, part: Swarmweave.Part, vararg weaves: Weave) =
        player.setItemSlot(part.type.slot, weaves.fold(ItemStack(part.item.get())) { stack, weave -> Weaves.added(stack, weave.id) })

    private fun hurt(helper: GameTestHelper, player: ServerPlayer, amount: Float, source: net.minecraft.world.damagesource.DamageSource): Float {
        player.health = player.maxHealth
        player.invulnerableTime = 0
        player.hurtServer(helper.level, source, amount)
        return player.maxHealth - player.health
    }

    private fun armor(helper: GameTestHelper) {
        val iron = mapOf(Swarmweave.HOOD to Items.IRON_HELMET, Swarmweave.VEST to Items.IRON_CHESTPLATE, Swarmweave.LEGGINGS to Items.IRON_LEGGINGS, Swarmweave.BOOTS to Items.IRON_BOOTS)
        for ((part, item) in iron) {
            val made = ItemStack(part.item.get())
            val plain = ItemStack(item)
            fun defence(stack: ItemStack) = stack.attributeModifiers.compute(Attributes.ARMOR, 0.0, part.type.slot)
            helper.assertValueEqual(defence(made), defence(plain), "armor of $made")
            helper.assertValueEqual(made.maxDamage, plain.maxDamage, "how long $made lasts")
            helper.assertTrue(plain.`is`(part.takes) && made.`is`(part.takes), "a pit takes $plain and $made")
            helper.assertValueEqual(made.tags().filter { it.location().path.startsWith("enchantable/") }.toList().toSet(), plain.tags().filter { it.location().path.startsWith("enchantable/") }.toList().toSet(), "enchantments for $made")
        }
        val bare = ItemStack(Swarmweave.LEGGINGS.item.get())
        fun of(stack: ItemStack, attribute: net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute>) = stack.attributeModifiers.compute(attribute, 1.0, EquipmentSlot.LEGS)
        val all = listOf(Swarmweave.LONG_STRIDE, Swarmweave.SLIPSTREAM, Swarmweave.COILED_SPRING).fold(bare) { stack, weave -> Weaves.added(stack, weave.id) }
        for (attribute in listOf(Attributes.STEP_HEIGHT, Attributes.MOVEMENT_SPEED, Attributes.WATER_MOVEMENT_EFFICIENCY, Attributes.JUMP_STRENGTH)) helper.assertTrue(of(all, attribute) > of(bare, attribute), "more $attribute")
        helper.assertValueEqual(of(all, Attributes.ARMOR), of(bare, Attributes.ARMOR), "armor is kept")
        val less = Weaves.removed(all, Swarmweave.COILED_SPRING.id)
        helper.assertTrue(of(less, Attributes.JUMP_STRENGTH) == 1.0 && of(less, Attributes.STEP_HEIGHT) > 1.0, "a lost effect is gone, the others stay")
        helper.succeed()
    }

    private fun vest(helper: GameTestHelper) {
        val player = host(helper)
        val generic = player.damageSources().generic()
        player.health = 10f
        helper.assertFalse(MendingSwarmWeave.mend(player.also { NaniteHost.draw(it, 10) }), "no nanites, no mending")
        NaniteHost.give(player, 10)
        helper.assertTrue(MendingSwarmWeave.mend(player) && player.health == 12f && NaniteHost.archiveNanites(player) == 9, "a nanite for a heart")
        player.health = player.maxHealth - 1
        helper.assertFalse(MendingSwarmWeave.mend(player), "not for less")
        // As iron without the weave.
        wear(player, Swarmweave.VEST)
        helper.assertValueEqual(hurt(helper, player, 8f, generic), 8f, "a bare vest's nanites do nothing")
        wear(player, Swarmweave.VEST, Swarmweave.HARDENING)
        helper.assertValueEqual(hurt(helper, player, 8f, generic), 4f, "half a hard hit")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 7, "two nanites for four")
        helper.assertValueEqual(hurt(helper, player, 2f, generic), 2f, "scratches get through")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 7, "and take none")
        // What is kept for the last stand is not theirs.
        wear(player, Swarmweave.VEST, Swarmweave.HARDENING, Swarmweave.LAST_STAND)
        NaniteHost.draw(player, 1)
        helper.assertValueEqual(hurt(helper, player, 16f, generic), 13f, "only one to spare")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), Swarmweave.LAST_NANITES, "the rest is kept")
        leave(helper, player)
    }

    private fun lastStand(helper: GameTestHelper) {
        val player = host(helper)
        wear(player, Swarmweave.VEST, Swarmweave.LAST_STAND)
        hurt(helper, player, 100f, player.damageSources().generic())
        helper.assertTrue(player.isAlive && player.health == Swarmweave.LAST_HEALTH, "saved")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 5, "for five nanites")
        NaniteHost.draw(player, 1)
        helper.assertFalse(Swarmweave.lastStand(player), "not with fewer")
        NaniteHost.give(player, 6)
        hurt(helper, player, 1000f, player.damageSources().genericKill())
        helper.assertFalse(player.isAlive, "nor from what nothing saves from")
        leave(helper, player)
    }

    private fun boots(helper: GameTestHelper) {
        val player = host(helper)
        val fall = player.damageSources().fall()
        wear(player, Swarmweave.BOOTS, Swarmweave.SOFT_LANDING)
        helper.assertValueEqual(hurt(helper, player, 9f, fall), 0f, "a fall")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 7, "three nanites for nine")
        NaniteHost.draw(player, 6)
        helper.assertValueEqual(hurt(helper, player, 9f, fall), 5f, "what one cannot take")
        NaniteHost.give(player, 2)
        player.setOnGround(false)
        helper.assertFalse(Swarmweave.step(player), "not without the effect")
        wear(player, Swarmweave.BOOTS, Swarmweave.AIR_STEP)
        player.fallDistance = 20.0
        helper.assertTrue(Swarmweave.step(player) && player.fallDistance == 0.0, "a step on air ends the fall")
        helper.assertTrue(Swarmweave.step(player) && !Swarmweave.step(player), "as long as there are nanites")
        NaniteHost.give(player, 2)
        player.setOnGround(true)
        helper.assertFalse(Swarmweave.step(player), "on the ground it is only a jump")
        leave(helper, player)
    }

    private fun hood(helper: GameTestHelper) {
        val player = host(helper)
        val hood = Weaves.added(ItemStack(Swarmweave.HOOD.item.get()), RecycledBreathWeave.id)
        player.airSupply = 30
        RecycledBreathWeave.tick(player, hood)
        helper.assertValueEqual(player.airSupply, 30, "not in the air")
        for (x in 3..5) for (z in 3..5) for (y in 1..3) helper.setBlock(BlockPos(x, y, z), if (x == 4 && z == 4) Blocks.WATER else Blocks.GLASS)
        // Whether eyes are in water is worked out as the player ticks.
        player.baseTick()
        player.airSupply = 30
        RecycledBreathWeave.tick(player, hood)
        helper.assertValueEqual(player.airSupply, 30 + RecycledBreathWeave.AIR, "air under water")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 9, "for a nanite")
        RecycledBreathWeave.tick(player, hood)
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 9, "once it is needed")
        helper.assertFalse(SunleafWeave.feed(player), "not hungry")
        player.foodData.foodLevel = 10
        val sky = helper.level.canSeeSky(BlockPos.containing(player.eyePosition)) && helper.level.isBrightOutside && !helper.level.isRaining
        helper.assertValueEqual(SunleafWeave.feed(player), sky, "fed in the sun")
        helper.setBlock(BlockPos(4, 4, 4), Blocks.STONE)
        // The light takes a moment to follow.
        helper.runAfterDelay(20) {
            player.foodData.foodLevel = 10
            helper.assertFalse(SunleafWeave.feed(player), "but not below a roof")
            leave(helper, player)
        }
    }
}
