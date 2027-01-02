package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.Gantry
import com.itszuvalex.femtocraft.arts.GantryBlock
import com.itszuvalex.femtocraft.arts.Grid
import com.itszuvalex.femtocraft.arts.PressureClampBlockEntity
import com.itszuvalex.femtocraft.arts.PieceItem
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.PlateStatus
import com.itszuvalex.femtocraft.arts.CapillaryBucketItem
import com.itszuvalex.femtocraft.arts.CatalystStandBlockEntity
import com.itszuvalex.femtocraft.arts.Conversions
import com.itszuvalex.femtocraft.arts.Dissolutions
import com.itszuvalex.femtocraft.arts.FragMicrostructureTank
import com.itszuvalex.femtocraft.arts.Integration
import com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity
import com.itszuvalex.femtocraft.arts.IntegrationTableBlockEntity
import com.itszuvalex.femtocraft.arts.Added
import com.itszuvalex.femtocraft.arts.Integrations
import com.itszuvalex.femtocraft.arts.GridState
import com.itszuvalex.femtocraft.arts.Grids
import com.itszuvalex.femtocraft.arts.Lattice
import com.itszuvalex.femtocraft.arts.LatticePitBlock
import com.itszuvalex.femtocraft.arts.LatticePitBlockEntity
import com.itszuvalex.femtocraft.arts.PieceKind
import com.itszuvalex.femtocraft.arts.PitAction
import com.itszuvalex.femtocraft.arts.PitHands
import com.itszuvalex.femtocraft.arts.LatticeState
import com.itszuvalex.femtocraft.arts.Lattices
import com.itszuvalex.femtocraft.arts.Strain
import com.itszuvalex.femtocraft.arts.Microstructures
import com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity
import com.itszuvalex.femtocraft.arts.SelfMendingWeave
import com.itszuvalex.femtocraft.arts.TableStatus
import com.itszuvalex.femtocraft.arts.VesselBlockEntity
import com.itszuvalex.femtocraft.arts.BenchAction
import com.itszuvalex.femtocraft.arts.BenchHands
import com.itszuvalex.femtocraft.arts.BenchPayload
import com.itszuvalex.femtocraft.arts.DrawersBlock
import com.itszuvalex.femtocraft.arts.FragDrawers
import com.itszuvalex.femtocraft.logistics.LogisticsContent
import com.itszuvalex.femtocraft.logistics.NaniteRepositoryBlockEntity
import com.itszuvalex.femtocraft.arts.DrawersBlockEntity
import com.itszuvalex.itszulib.core.HorizontalFacing
import com.itszuvalex.femtocraft.arts.WaryLanternBlock
import com.itszuvalex.femtocraft.arts.Weaves
import com.itszuvalex.femtocraft.dev.DevGameTests.place
import com.itszuvalex.femtocraft.hive.Discoveries
import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCoreShellItem
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.nanite.NaniteStack
import com.itszuvalex.femtocraft.nanite.PlayerNanites
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.core.BlockEntityCore
import com.itszuvalex.itszulib.core.BreakBehavior
import com.itszuvalex.itszulib.research.TechTree
import com.itszuvalex.itszulib.team.TeamKnowledge
import com.itszuvalex.itszulib.verify.BlockEntityContents
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.server.level.ServerPlayer
import net.minecraft.tags.TagKey
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import java.util.UUID

/** Game tests for the nanite arts (DECISIONS D30): their data, touch conversions, the plate, vessels, the integration table and what it makes. Stepped by hand. */
object ArtsGameTests {
    private val AT = BlockPos(4, 1, 4)
    private val BENCH = BlockPos(4, 1, 3)
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
    private val ARTS = id("nanite_arts")

    fun register() {
        BlockEntityContents.register(MicrostructureContentsProbe)
        DevGameTests.test("arts_data_is_sound", body = ::sound)
        DevGameTests.test("plate_dissolves_what_the_team_knows", body = ::dissolves)
        DevGameTests.test("plate_dissolves_creatures_but_no_ones_pets", body = ::creatures)
        DevGameTests.test("plate_waits_without_nanites_or_room", body = ::plateWaits)
        DevGameTests.test("plate_takes_what_is_dropped_on_it", maxTicks = 100, body = ::floats)
        DevGameTests.test("old_basins_become_plates") { helper ->
            val old = net.minecraft.resources.Identifier.fromNamespaceAndPath(com.itszuvalex.femtocraft.Femtocraft.ID, "nanite_basin")

            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(old) === ArtsContent.PLATE.get(), "block")
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(old) === ArtsContent.PLATE_ITEM.get(), "item")
            helper.assertTrue(net.minecraft.core.registries.BuiltInRegistries.BLOCK_ENTITY_TYPE.getValue(old) === ArtsContent.PLATE_BE.get(), "block entity")
            helper.succeed()
        }
        DevGameTests.test("plate_fills_vessels_by_kind", body = ::decants)
        DevGameTests.test("cartridge_carries_microstructures_by_hand", body = ::cartridge)
        DevGameTests.test("plate_pours_into_vessels_on_its_own", maxTicks = 100, body = ::poursAlone)
        DevGameTests.test("host_converts_blocks_by_touch", body = ::converts)
        DevGameTests.test("drawer_wall_is_one_store", body = ::drawerWall)
        DevGameTests.test("drawers_label_the_slot_clicked", body = ::drawerSlots)
        DevGameTests.test("integration_drinks_from_a_drawer_wall", body = ::integratesFromDrawers)
        DevGameTests.test("touch_conversion_ends_when_the_host_leaves", body = ::convertCancelled)
        DevGameTests.test("host_converts_a_bottle_in_hand", body = ::convertsHeld)
        DevGameTests.test("integration_spends_and_makes", body = ::integrates)
        DevGameTests.test("integration_waits_and_can_be_abandoned", body = ::tableWaits)
        DevGameTests.test("slipped_integration_loses_catalysts_and_only_a_bad_one_the_item", body = ::slips)
        DevGameTests.test("steady_table_never_slips", body = ::steady)
        DevGameTests.test("integration_goes_on_after_a_reload", body = ::reloads)
        DevGameTests.test("weave_is_added_once_and_keeps_the_item", body = ::weaves)
        DevGameTests.test("lattice_pit_builds_a_part", body = ::pitBuilds)
        DevGameTests.test("pit_makes_machine_cores", body = ::pitMakesCores)
        DevGameTests.test("pit_makes_swarmweave", body = ::pitMakesArmor)
        DevGameTests.test("lattice_pit_by_hand", body = ::pitByHand)
        DevGameTests.test("lattice_pit_head", body = ::pitHead)
        DevGameTests.test("lattice_pit_again", body = ::pitAgain)
        DevGameTests.test("lattice_pit_gamble", body = ::pitGamble)
        DevGameTests.test("integration_bench_holds_an_item", body = ::benchHolds)
        DevGameTests.test("pickaxe_is_opened_worked_on_and_closed", body = ::lattice)
        DevGameTests.test("rushing_a_lattice_leaves_flaws_then_shatters_it", body = ::rushes)
        DevGameTests.test("bench_draws_on_ports", body = ::benchDraws)
        DevGameTests.test("holding_an_item_open_takes_nanites", body = ::benchHoldsOpen)
        DevGameTests.test("bench_is_worked_by_hand_in_reach", body = ::benchByHand)
        DevGameTests.test("self_mending_item_repairs_itself", body = ::mends)
        DevGameTests.test("capillary_bucket_fills_and_pours", body = ::bucket)
        DevGameTests.test("wary_lantern_warns_of_monsters", body = ::lantern)
    }

    private fun host(helper: GameTestHelper): Pair<ServerPlayer, UUID> {
        @Suppress("DEPRECATION", "removal")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(GameType.SURVIVAL)
        player.snapTo(helper.absoluteVec(Vec3(1.5, 1.0, 4.5)))
        ItszuLib.TEAMS.change { it.ensurePlayer(player.uuid, "arts_host") }
        NaniteHost.contact(player)
        return player to ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
    }

    private fun leave(helper: GameTestHelper, player: ServerPlayer) = helper.level.server.playerList.remove(player)

    private fun give(player: ServerPlayer, archetype: String, amount: Int) {
        val tank = PlayerNanites.tank(player)
        tank.fill(NaniteStack(archetype, amount), true)
        PlayerNanites.save(player, tank)
    }

    private fun learn(helper: GameTestHelper, team: UUID, vararg subjects: String) {
        for (s in subjects) TeamKnowledge.learn(helper.level.server, team, Discoveries.CATEGORY, id(s))
    }

    private fun sound(helper: GameTestHelper) {
        val access = helper.level.registryAccess()
        val problems = ArrayList<String>()
        problems += Microstructures.REGISTRY.problems(access) + Dissolutions.REGISTRY.problems(access) + Conversions.REGISTRY.problems(access) + Integrations.REGISTRY.problems(access)
        val dissolutions = Dissolutions.REGISTRY.of(access).all
        for ((id, d) in dissolutions.toSortedMap()) for (tag in d.match.itemTags)
            if (BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, tag)).none()) problems += "$id: item tag $tag is empty"
        val microstructures = Microstructures.REGISTRY.of(access)
        val made = dissolutions.values.flatMapTo(HashSet()) { it.microstructures.keys }
        val used = HashSet<Identifier>()
        for ((id, i) in Integrations.REGISTRY.of(access).all.toSortedMap()) {
            used += i.microstructures.keys
            for (ingredient in i.catalysts + i.input) if (ingredient.items().findAny().isEmpty) problems += "$id: an ingredient matches nothing"
            for (phase in i.phases) if (!phase.displayName.string.first().isUpperCase()) problems += "$id: phase ${phase.kind} has no name"
            for ((m, n) in i.microstructures) if (n > VesselBlockEntity.CAPACITY) problems += "$id: more $m than a vessel holds"
        }
        for ((id, m) in microstructures.all.toSortedMap()) {
            if (id !in made) problems += "$id: nothing dissolves into it"
            if (id !in used) problems += "$id: nothing is made of it"
            if (m.displayName(id).string == com.itszuvalex.femtocraft.arts.Microstructure.translationKey(id)) problems += "$id: no name"
        }
        for (weave in Weaves.ids()) if (Integrations.REGISTRY.of(access).all.values.none { it.weave.orElse(null) == weave } && Lattices.PICKAXE.nodes.values.none { it.weave == weave } && weave !in Grids.weaves) problems += "$weave: nothing weaves it"
        helper.assertValueEqual(problems, emptyList<String>(), "problems")
        helper.succeed()
    }

    private fun plate(helper: GameTestHelper, player: ServerPlayer): DismantlingPlateBlockEntity =
        helper.place<DismantlingPlateBlockEntity>(AT, ArtsContent.PLATE.get()).also { it.ownership.claim(player.uuid) }

    private fun drop(helper: GameTestHelper, item: Item, count: Int = 1): ItemEntity {
        val at = helper.absoluteVec(AT.center)
        return ItemEntity(helper.level, at.x, at.y, at.z, ItemStack(item, count), 0.0, 0.0, 0.0).also { helper.level.addFreshEntity(it) }
    }

    private fun <T : Mob> creature(helper: GameTestHelper, type: EntityType<T>): T {
        val at = helper.absoluteVec(AT.center)
        val mob = type.create(helper.level, EntitySpawnReason.COMMAND)!!
        mob.snapTo(at.x, at.y - .2, at.z, 0f, 0f)
        helper.level.addFreshEntity(mob)
        return mob
    }

    private fun work(helper: GameTestHelper, plate: DismantlingPlateBlockEntity, ticks: Int) = repeat(ticks) { plate.work(helper.level) }

    private fun lay(plate: DismantlingPlateBlockEntity, player: ServerPlayer, item: Item, count: Int = 1) {
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item, count))
        plate.put(player, player.mainHandItem, InteractionHand.MAIN_HAND)
    }

    private fun dissolves(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val plate = plate(helper, player)
        lay(plate, player, Items.WHEAT, 2)
        helper.assertTrue(plate.held().isEmpty && player.mainHandItem.count == 2, "what the team has not studied is not taken")
        val before = NaniteHost.archiveNanites(player)
        learn(helper, team, "growth/wheat", "growth/logs")
        lay(plate, player, Items.COBBLESTONE)
        helper.assertTrue(plate.held().isEmpty && player.mainHandItem.count == 1, "nor what nothing is known about")
        repeat(2) {
            lay(plate, player, Items.WHEAT, 5)
            helper.assertTrue(plate.held().count == 1 && player.mainHandItem.count == 4, "a single one is")
            plate.put(player, player.mainHandItem, InteractionHand.MAIN_HAND)
            helper.assertTrue(plate.held().count == 1 && player.mainHandItem.count == 4, "no second one waits on it")
            work(helper, plate, 40)
            helper.assertTrue(plate.held().isEmpty, "gone")
        }
        helper.assertValueEqual(plate.tank.contents(), mapOf(id("fibre_scaffold") to 2, id("gel_matrix") to 2), "what they leave")
        helper.assertValueEqual(before - NaniteHost.archiveNanites(player), 1, "one of the host's nanites did both")
        lay(plate, player, Items.OAK_LOG)
        work(helper, plate, 10)
        val pipe = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK, plate.blockPos, net.minecraft.core.Direction.UP)!!
        plate.onUse(player)
        helper.assertTrue(plate.held().`is`(Items.OAK_LOG) && player.inventory.countItem(Items.OAK_LOG) == 0, "an empty hand does not get it back")
        net.neoforged.neoforge.transfer.transaction.Transaction.openRoot().use { tx ->
            val log = net.neoforged.neoforge.transfer.item.ItemResource.of(Items.OAK_LOG)
            helper.assertTrue(pipe.extract(0, log, 1, tx) == 0 && pipe.insert(0, log, 1, tx) == 0, "nor does a pipe, or add to it")
        }
        helper.assertTrue(plate.held().count == 1, "it is still there")
        helper.setBlock(AT, net.minecraft.world.level.block.Blocks.AIR)
        helper.assertItemEntityNotPresent(Items.OAK_LOG)
        val next = plate(helper, player)
        net.neoforged.neoforge.transfer.transaction.Transaction.openRoot().use { tx ->
            val handler = helper.level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Item.BLOCK, next.blockPos, net.minecraft.core.Direction.UP)!!
            helper.assertValueEqual(handler.insert(0, net.neoforged.neoforge.transfer.item.ItemResource.of(Items.OAK_LOG), 5, tx), 1, "a pipe puts on one")
            tx.commit()
        }
        helper.assertValueEqual(next.held().count, 1, "on it")
        leave(helper, player)
        helper.succeed()
    }

    private fun creatures(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val plate = plate(helper, player)
        give(player, "Archive", 10)
        val pig = creature(helper, EntityType.PIG)
        work(helper, plate, 150)
        helper.assertTrue(pig.isAlive, "an unknown creature is left alone")
        learn(helper, team, "fauna/pig", "fauna/wolf", "fauna/horse", "fauna/fish")
        work(helper, plate, 99)
        helper.assertTrue(pig.isAlive, "not at once")
        work(helper, plate, 1)
        helper.assertTrue(!pig.isAlive && plate.tank[id("protein_strands")] == 10, "a known one dissolves")

        val spared = ArrayList<Entity>()
        spared += creature(helper, EntityType.WOLF).also { it.tame(player) }
        spared += creature(helper, EntityType.HORSE).also { it.isTamed = true }
        spared += creature(helper, EntityType.PIG).also { it.customName = Component.literal("Dinner") }
        spared += creature(helper, EntityType.COD).also { it.setFromBucket(true) }
        val inside = helper.absoluteVec(AT.center)
        player.snapTo(inside.x, inside.y, inside.z)
        work(helper, plate, 600)
        helper.assertTrue(spared.all { it.isAlive } && player.isAlive && player.health == player.maxHealth, "pets, named ones, caught fish and players are spared")
        val wild = creature(helper, EntityType.WOLF)
        work(helper, plate, 80)
        helper.assertTrue(!wild.isAlive, "a wild wolf is not")
        spared.forEach(Entity::discard)
        val led = creature(helper, EntityType.PIG)
        led.snapTo(led.x + 1.5, led.y, led.z, 0f, 0f)
        led.setLeashedTo(player, true)
        plate.onUse(player)
        helper.assertTrue(!led.isLeashed && led.boundingBox.intersects(DismantlingPlateBlockEntity.INSIDE.move(plate.blockPos)), "one on a lead is put on it")
        leave(helper, player)
        helper.succeed()
    }

    private fun plateWaits(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val plate = plate(helper, player)
        learn(helper, team, "growth/logs")
        NaniteHost.draw(player, 100)
        lay(plate, player, Items.OAK_LOG)
        work(helper, plate, 100)
        helper.assertTrue(plate.held().count == 1, "nothing happens without nanites")
        helper.assertValueEqual(plate.status, PlateStatus.NO_NANITES, "status")
        plate.nanites.fill(NaniteStack("Growth", 10), true)
        work(helper, plate, 40)
        helper.assertTrue(plate.held().isEmpty, "a hive's nanites do")
        repeat(16) {
            lay(plate, player, Items.OAK_LOG)
            work(helper, plate, 40)
        }
        helper.assertValueEqual(plate.tank.amount, DismantlingPlateBlockEntity.CAPACITY, "it fills up")
        helper.assertValueEqual(plate.status, PlateStatus.FULL, "status")
        helper.assertValueEqual(plate.held().count, 1, "and then leaves the rest alone")
        leave(helper, player)
        helper.succeed()
    }

    private fun floats(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val plate = plate(helper, player)
        learn(helper, team, "growth/logs")
        val log = drop(helper, Items.OAK_LOG, 5)
        val stone = drop(helper, Items.COBBLESTONE)
        helper.assertTrue(plate.slot.insert(0, IItemStack.of(ItemStack(Items.WHEAT))).stackSize() == 1, "pipes cannot put on what is not known")
        helper.runAfterDelay(20) {
            helper.assertTrue(log.item.count == 4 && plate.held().`is`(Items.OAK_LOG) && plate.held().count == 1, "one known thing is taken: ${plate.held()}")
            helper.assertTrue(stone.isAlive, "others lie there")
            helper.assertTrue(!log.boundingBox.intersects(net.minecraft.world.phys.AABB(plate.blockPos)), "the rest slides off")
            leave(helper, player)
            helper.succeed()
        }
    }

    private fun decants(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val plate = plate(helper, player)
        val east = helper.place<VesselBlockEntity>(AT.east(), ArtsContent.VESSEL.get())
        val north = helper.place<VesselBlockEntity>(AT.north(), ArtsContent.VESSEL.get())
        val gel = id("gel_matrix")
        val fibre = id("fibre_scaffold")
        north.label(player, ItemStack(Items.OAK_LOG))
        helper.assertValueEqual(north.tank.label!!, fibre, "labelled by what a log mostly leaves")
        plate.tank.fill(fibre, 10)
        plate.tank.fill(gel, 5)
        plate.decant(helper.level)
        helper.assertTrue(north.tank[fibre] == 10 && east.tank[gel] == 5 && plate.tank.amount == 0, "each kind in its vessel")
        plate.tank.fill(id("capillaries"), 3)
        plate.decant(helper.level)
        helper.assertValueEqual(plate.tank.amount, 3, "no vessel for a third kind")
        leave(helper, player)
        helper.succeed()
    }

    /** A plate fills drawers it cannot reach itself through a port; drawers that do not touch the wall get nothing. */
    private fun drawerWall(helper: GameTestHelper) {
        val plate = helper.place<DismantlingPlateBlockEntity>(BlockPos(1, 2, 1), ArtsContent.PLATE.get())
        fun drawers(x: Int, y: Int, z: Int = 1) = helper.place<DrawersBlockEntity>(BlockPos(x, y, z), ArtsContent.DRAWERS.get())
        val wall = listOf(drawers(5, 2), drawers(6, 2), drawers(6, 3), drawers(6, 3, 2))
        val apart = drawers(8, 2)
        val fibre = id("fibre_scaffold")
        plate.tank.fill(fibre, 40)
        plate.decant(helper.level)
        helper.assertValueEqual(plate.tank.amount, 40, "nothing in reach without a port")
        helper.setBlock(BlockPos(4, 2, 1), ArtsContent.DRAWER_PORT.get())
        wall[3].tanks[2].fill(fibre, 40)
        plate.tank.fill(id("gel_matrix"), 5)
        plate.decant(helper.level)
        helper.assertValueEqual(plate.tank.amount, 0, "left in the plate")
        helper.assertValueEqual(DrawersBlockEntity.contents(wall), mapOf(fibre to 80, id("gel_matrix") to 5), "in the wall")
        helper.assertValueEqual(wall[3].tanks[2].amount, DrawersBlockEntity.CAPACITY, "like to like first, around a corner too")
        helper.assertTrue(apart.contents().isEmpty(), "drawers apart from the wall stay empty")
        val left = helper.getBlockState(BlockPos(6, 2, 1))
        helper.assertTrue(left.getValue(DrawersBlock.LEFT) != left.getValue(DrawersBlock.RIGHT) && left.getValue(DrawersBlock.UP) && !left.getValue(DrawersBlock.DOWN), "edges join only where the wall goes on: $left")
        helper.destroyBlock(BlockPos(5, 2, 1))
        plate.tank.fill(id("capillaries"), 3)
        plate.decant(helper.level)
        helper.assertValueEqual(plate.tank.amount, 3, "the port is cut off")
        helper.succeed()
    }

    private fun drawerSlots(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val fibre = id("fibre_scaffold")
        for (facing in Direction.Plane.HORIZONTAL) {
            helper.setBlock(AT, ArtsContent.DRAWERS.get().defaultBlockState().setValue(HorizontalFacing.FACING, facing))
            val be = helper.getBlockEntity(AT, DrawersBlockEntity::class.java)
            val pos = helper.absolutePos(AT)
            // The top right one for somebody who looks at the front.
            val right = facing.opposite.clockWise
            val at = pos.center.add(facing.stepX * .5 + right.stepX * .25, .25, facing.stepZ * .5 + right.stepZ * .25)
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.OAK_LOG))
            player.gameMode.useItemOn(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND, BlockHitResult(at, facing, pos, false))
            helper.assertValueEqual(be.tanks.map { it.label }, listOf(null, fibre, null, null), "labels facing $facing")
            helper.setBlock(AT, Blocks.AIR)
        }
        leave(helper, player)
        helper.succeed()
    }

    /** Fills from a drawer's slot, pours into a vessel, is refused where there is another kind, is one of a stack, and is set down when sneaking. */
    private fun cartridge(helper: GameTestHelper) {
        val (gel, mesh) = id("gel_matrix") to id("mineral_mesh")
        val player = helper.makeMockServerPlayerInLevel()
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL)
        player.snapTo(helper.absolutePos(AT).center)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(ArtsContent.CARTRIDGE.get(), 2))
        val drawers = helper.place<DrawersBlockEntity>(AT, ArtsContent.DRAWERS.get())
        val facing = drawers.blockState.getValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING)
        val vessel = helper.place<VesselBlockEntity>(AT.east(2), ArtsContent.VESSEL.get())
        fun use(pos: net.minecraft.core.BlockPos, at: net.minecraft.world.phys.Vec3, side: Direction) {
            player.gameMode.useItemOn(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND, BlockHitResult(at, side, pos, false))
        }
        fun carried() = (0 until player.inventory.containerSize).map { player.inventory.getItem(it) }.filter { it.`is`(ArtsContent.CARTRIDGE_ITEM.get()) }
        fun hold(n: Int) = (0 until 9).first { com.itszuvalex.femtocraft.arts.CartridgeItem.contents(player.inventory.getItem(it))?.second == n }.let { player.inventory.setSelectedSlot(it) }
        drawers.tanks.forEachIndexed { i, tank -> tank.fill(if (i == 0) gel else mesh, 50) }
        // The middle of the top left slot.
        val right = facing.counterClockWise.unitVec3.scale(.25)
        val slot = drawers.blockPos.center.add(facing.unitVec3.scale(.5)).subtract(right).add(0.0, .25, 0.0)
        helper.assertValueEqual(DrawersBlockEntity.slotAt(facing, slot.subtract(net.minecraft.world.phys.Vec3.atLowerCornerOf(drawers.blockPos))), 0, "aims at the first slot")
        use(drawers.blockPos, slot, facing)
        val size = com.itszuvalex.femtocraft.arts.CartridgeBlockEntity.CAPACITY
        helper.assertValueEqual(drawers.tanks[0].amount, 50 - size, "filled from the slot used")
        helper.assertTrue(carried().sumOf { it.count } == 2 && carried().count { com.itszuvalex.femtocraft.arts.CartridgeItem.contents(it) == gel to size } == 1, "one of the two is full: ${carried()}")
        hold(size)
        vessel.tank.fill(gel, VesselBlockEntity.CAPACITY - 10)
        use(vessel.blockPos, vessel.blockPos.center, Direction.UP)
        helper.assertTrue(vessel.tank.room == 0 && com.itszuvalex.femtocraft.arts.CartridgeItem.contents(player.mainHandItem) == gel to size - 10, "poured what fit")
        vessel.tank.drain(gel, 64)
        vessel.tank.fill(mesh, 1)
        use(vessel.blockPos, vessel.blockPos.center, Direction.UP)
        helper.assertTrue(vessel.tank.amount == 1 && com.itszuvalex.femtocraft.arts.CartridgeItem.contents(player.mainHandItem) == gel to size - 10, "no other kind goes in")
        player.isShiftKeyDown = true
        use(vessel.blockPos, vessel.blockPos.center.add(0.0, .5, 0.0), Direction.UP)
        val placed = helper.level.getBlockEntity(vessel.blockPos.above()) as? com.itszuvalex.femtocraft.arts.CartridgeBlockEntity
        helper.assertTrue(placed?.tank?.contents() == mapOf(gel to size - 10), "set down with what it holds")
        // An emptied one is like new.
        val emptied = com.itszuvalex.femtocraft.arts.CartridgeItem.with(com.itszuvalex.femtocraft.arts.CartridgeItem.with(ItemStack(ArtsContent.CARTRIDGE.get()), gel, 3), gel, 0)
        helper.assertTrue(ItemStack.isSameItemSameComponents(emptied, ItemStack(ArtsContent.CARTRIDGE.get())), "an emptied one stacks with new ones")
        helper.assertTrue(com.itszuvalex.femtocraft.arts.MicrostructureStore.near(helper.level, drawers.blockPos, 3).any { it.pos == vessel.blockPos.above() }, "machines and plates reach it")
        helper.succeed()
    }

    /** Two ports to one wall count what it holds once, and microstructures it has no use for, in the wall or a vessel, add no risk. */
    private fun integratesFromDrawers(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val table = table(helper, player, "capillary_bucket", ItemStack(Items.BUCKET))
        val needs = integration(helper, "capillary_bucket").microstructures
        val before = table.view.stability
        needs.keys.forEachIndexed { i, _ -> helper.setBlock(BlockPos(6 + i % 3, 2 + i / 3, 2), Blocks.AIR) }
        val wall = helper.place<DrawersBlockEntity>(BlockPos(7, 4, 4), ArtsContent.DRAWERS.get())
        for (z in listOf(3, 5)) helper.setBlock(BlockPos(7, 4, z), ArtsContent.DRAWER_PORT.get())
        needs.entries.forEachIndexed { i, (kind, n) -> wall.tanks[i].fill(kind, n) }
        val useless = Microstructures.REGISTRY.of(helper.level.registryAccess()).all.keys.first { it !in needs }
        wall.tanks[3].fill(useless, 9)
        helper.place<VesselBlockEntity>(BlockPos(6, 2, 2), ArtsContent.VESSEL.get()).tank.fill(useless, 9)
        table.look(helper.level)
        helper.assertValueEqual(table.view.microstructures, needs, "what the wall has, counted once")
        helper.assertValueEqual(table.view.stability, before, "risk with useless kinds nearby")
        leave(helper, player)
        helper.succeed()
    }

    /** Left to tick by itself, at each place a player would put a vessel, labelled or not. */
    private fun poursAlone(helper: GameTestHelper) {
        val fibre = id("fibre_scaffold")
        val plate = helper.place<DismantlingPlateBlockEntity>(AT, ArtsContent.PLATE.get())
        // Touching, a step away, higher up and at the edge of its reach.
        val vessels = listOf(AT.north(), AT.south(2), AT.east(2).above(), AT.west(3)).map { helper.place<VesselBlockEntity>(it, ArtsContent.VESSEL.get()) }
        vessels[1].tank.label(fibre)
        vessels[2].tank.fill(id("gel_matrix"), 1)
        vessels[3].tank.fill(id("capillaries"), 1)
        plate.tank.fill(fibre, 40)
        plate.tank.fill(id("gel_matrix"), 5)
        plate.tank.fill(id("capillaries"), 5)
        helper.runAfterDelay(30) {
            helper.assertValueEqual(plate.tank.amount, 0, "left in the plate")
            helper.assertValueEqual(vessels.map { it.tank.amount }, listOf(0, 40, 6, 6), "in the vessels: labelled before empty, and like to like")
            helper.succeed()
        }
    }

    /** [player] clicks the block at [at] with what is in their hand, sneaking. */
    private fun sneakClick(helper: GameTestHelper, player: ServerPlayer, at: BlockPos): InteractionResult {
        val pos = helper.absolutePos(at)
        player.isShiftKeyDown = true
        return player.gameMode.useItemOn(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND, BlockHitResult(pos.center, Direction.UP, pos, false))
            .also { player.isShiftKeyDown = false }
    }

    private fun converts(helper: GameTestHelper) {
        val (player, team) = host(helper)
        give(player, "Archive", 20)
        helper.setBlock(AT, Blocks.CAULDRON)
        val at = helper.absolutePos(AT)
        sneakClick(helper, player, AT)
        helper.assertTrue(!Conversions.isConverting(helper.level, at), "not without the research")
        TechTree.unlock(helper.level.server, team, ARTS)
        val before = NaniteHost.archiveNanites(player)
        sneakClick(helper, player, AT)
        helper.assertTrue(Conversions.isConverting(helper.level, at), "it starts")
        repeat(79) { Conversions.tick(helper.level) }
        helper.assertBlockPresent(Blocks.CAULDRON, AT)
        Conversions.tick(helper.level)
        helper.assertBlockPresent(ArtsContent.PLATE.get(), AT)
        helper.assertValueEqual(before - NaniteHost.archiveNanites(player), 6, "nanites used")
        helper.assertValueEqual(helper.getBlockEntity(AT, DismantlingPlateBlockEntity::class.java).ownership.owner!!, player.uuid, "it is theirs")

        // The table needs its cluster, and touching the cluster counts too.
        val table = AT.south(2)
        helper.setBlock(table, Blocks.CRAFTING_TABLE)
        NaniteHost.give(player, 20)
        helper.assertTrue(Conversions.touch(player, helper.level, helper.absolutePos(table)) == null, "a plain crafting table opens as ever")
        helper.setBlock(table.above(), Blocks.AMETHYST_CLUSTER)
        sneakClick(helper, player, table.above())
        repeat(120) { Conversions.tick(helper.level) }
        helper.assertBlockPresent(ArtsContent.TABLE.get(), table)
        // The button is often still held when it is done. (Opening a screen for a mock player would throw.)
        sneakClick(helper, player, table)
        helper.assertTrue(player.containerMenu === player.inventoryMenu, "the touch that made it does not open it")
        helper.assertBlockPresent(Blocks.AIR, table.above())
        leave(helper, player)
        helper.succeed()
    }

    private fun convertCancelled(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        NaniteHost.give(player, 20)
        helper.setBlock(AT, Blocks.FLOWER_POT)
        val at = helper.absolutePos(AT)
        sneakClick(helper, player, AT)
        repeat(5) { Conversions.tick(helper.level) }
        helper.assertTrue(Conversions.isConverting(helper.level, at), "under way")
        player.snapTo(player.x, player.y + 40, player.z)
        Conversions.tick(helper.level)
        helper.assertTrue(!Conversions.isConverting(helper.level, at), "it ends")
        helper.assertBlockPresent(Blocks.FLOWER_POT, AT)
        leave(helper, player)
        helper.succeed()
    }

    private fun convertsHeld(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val before = NaniteHost.archiveNanites(player)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.GLASS_BOTTLE, 3))
        player.isShiftKeyDown = true
        // Straight up, at nothing.
        player.xRot = -90f
        player.gameMode.useItem(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND)
        helper.assertValueEqual(player.mainHandItem.count, 2, "bottles left")
        helper.assertTrue(player.inventory.contains(ItemStack(ArtsContent.VESSEL.get())), "a vessel for one")
        helper.assertValueEqual(before - NaniteHost.archiveNanites(player), 1, "nanites used")
        leave(helper, player)
        helper.succeed()
    }

    private fun integration(helper: GameTestHelper, name: String): Integration = Integrations.REGISTRY.of(helper.level.registryAccess())[id(name)]!!

    private val STANDS = listOf(AT.north(2), AT.south(2), AT.east(2), AT.west(2))

    /** A table with everything for [name], and nothing to spare. */
    private fun table(helper: GameTestHelper, player: ServerPlayer, name: String, input: ItemStack): IntegrationTableBlockEntity {
        val integration = integration(helper, name)
        val table = helper.place<IntegrationTableBlockEntity>(AT, ArtsContent.TABLE.get())
        table.ownership.claim(player.uuid)
        table.slot.setSlot(0, IItemStack.of(input))
        stock(helper, integration)
        integration.microstructures.entries.forEachIndexed { i, (kind, n) ->
            helper.place<VesselBlockEntity>(BlockPos(6 + i % 3, 2 + i / 3, 2), ArtsContent.VESSEL.get()).tank.fill(kind, n)
        }
        table.battery.setStorage(integration.power.toDouble())
        NaniteHost.draw(player, 100)
        for ((archetype, n) in integration.nanites) give(player, archetype, n)
        table.look(helper.level)
        return table
    }

    private fun stock(helper: GameTestHelper, integration: Integration) = integration.catalysts.forEachIndexed { i, c ->
        helper.place<CatalystStandBlockEntity>(STANDS[i], ArtsContent.STAND.get()).slot.setSlot(0, IItemStack.of(ItemStack(c.items().findFirst().get())))
    }

    private fun stands(helper: GameTestHelper, integration: Integration) =
        integration.catalysts.indices.map { helper.getBlockEntity(STANDS[it], CatalystStandBlockEntity::class.java).stack() }

    private fun run(helper: GameTestHelper, table: IntegrationTableBlockEntity, ticks: Int) = repeat(ticks) { table.step(helper.level) }

    private fun integrates(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val shell = integration(helper, "hive_core_shell")
        val table = table(helper, player, "hive_core_shell", ItemStack(Items.HONEYCOMB_BLOCK))
        table.roll = { .999 }
        helper.assertValueEqual(table.view.status, TableStatus.READY, "status")
        helper.assertValueEqual(table.view.stability.instability, shell.instability, "its own risk only")
        helper.assertTrue(table.start(helper.level), "it starts")
        run(helper, table, shell.ticks - 1)
        helper.assertTrue(table.stack().`is`(Items.HONEYCOMB_BLOCK), "not before its time")
        run(helper, table, 1)
        helper.assertTrue(table.stack().`is`(HiveContent.HIVE_CORE_SHELL.get()) && HiveCoreShellItem.fill(table.stack()) == 25, "a half full shell")
        helper.assertTrue(table.run == null && stands(helper, shell).all { it.isEmpty }, "the catalysts are used up")
        helper.assertValueEqual(table.battery.storage(), 0.0, "power left")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), 0, "nanites left")
        table.look(helper.level)
        helper.assertValueEqual(table.view.status, TableStatus.USELESS, "nothing to make of a shell")
        leave(helper, player)
        helper.succeed()
    }

    private fun tableWaits(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val table = table(helper, player, "capillary_bucket", ItemStack(Items.BUCKET))
        table.roll = { .999 }
        table.battery.setStorage(100.0)
        table.start(helper.level)
        run(helper, table, 100)
        val stuck = table.run!!.tick
        helper.assertTrue(stuck in 1..99, "it stops when the power runs out")
        helper.assertValueEqual(table.view.status, TableStatus.NO_POWER, "status")
        table.battery.setStorage(10_000.0)
        val stand = helper.getBlockEntity(STANDS[0], CatalystStandBlockEntity::class.java)
        val catalyst = stand.stack().copy()
        stand.slot.setSlot(0, IItemStack.Empty)
        run(helper, table, 5)
        helper.assertValueEqual(table.view.status, TableStatus.NO_CATALYSTS, "or a catalyst is taken")
        helper.assertValueEqual(table.run!!.tick, stuck, "and keeps its place")
        stand.slot.setSlot(0, IItemStack.of(catalyst))
        run(helper, table, 5)
        helper.assertValueEqual(table.run!!.tick, stuck + 5, "then goes on")
        table.slot.setSlot(0, IItemStack.Empty)
        helper.assertTrue(table.run == null, "taking the item away ends it")
        helper.assertTrue(!stand.stack().isEmpty, "and leaves the catalysts")
        leave(helper, player)
        helper.succeed()
    }

    private fun slips(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val lantern = integration(helper, "wary_lantern")
        val table = table(helper, player, "wary_lantern", ItemStack(Items.LANTERN))
        val rolls = ArrayDeque(listOf(0.0, .999))
        table.roll = { rolls.removeFirst() }
        table.start(helper.level)
        run(helper, table, lantern.phases[0].ticks)
        helper.assertTrue(table.run == null && table.stack().`is`(Items.LANTERN), "a slip leaves the item")
        helper.assertTrue(stands(helper, lantern).all { it.isEmpty }, "and takes the catalysts")

        stock(helper, lantern)
        for ((i, e) in lantern.microstructures.entries.withIndex()) helper.getBlockEntity(BlockPos(6 + i, 2, 2), VesselBlockEntity::class.java).tank.fill(e.key, e.value)
        table.battery.setStorage(10_000.0)
        give(player, "Archive", 10)
        rolls += listOf(0.0, 0.0)
        helper.assertTrue(table.start(helper.level), "again")
        run(helper, table, lantern.phases[0].ticks)
        helper.assertTrue(table.run == null && table.stack().isEmpty, "a monumental one destroys it")
        leave(helper, player)
        helper.succeed()
    }

    private fun steady(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val table = table(helper, player, "wary_lantern", ItemStack(Items.LANTERN))
        for (x in 3..6) {
            helper.setBlock(BlockPos(x, 0, 5), Blocks.STONE)
            helper.setBlock(BlockPos(x, 1, 5), Blocks.AMETHYST_CLUSTER)
        }
        table.look(helper.level)
        helper.assertValueEqual(table.view.stability.instability, 0, "instability with four clusters")
        // The worst luck there is.
        table.roll = { 0.0 }
        table.start(helper.level)
        run(helper, table, integration(helper, "wary_lantern").ticks)
        helper.assertTrue(table.stack().`is`(ArtsContent.WARY_LANTERN.get().asItem()), "it cannot fail")
        leave(helper, player)
        helper.succeed()
    }

    private fun reloads(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val table = table(helper, player, "wary_lantern", ItemStack(Items.LANTERN))
        table.start(helper.level)
        run(helper, table, 20)
        val saved = table.saveWithFullMetadata(helper.level.registryAccess())
        val loaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(table.blockPos, table.blockState, saved, helper.level.registryAccess()) as IntegrationTableBlockEntity
        helper.level.setBlockEntity(loaded)
        loaded.roll = { .999 }
        helper.assertValueEqual(loaded.run?.tick ?: -1, 20, "where it was")
        run(helper, loaded, integration(helper, "wary_lantern").ticks - 20)
        helper.assertTrue(loaded.stack().`is`(ArtsContent.WARY_LANTERN.get().asItem()), "it finishes")
        leave(helper, player)
        helper.succeed()
    }

    private fun weaves(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val pick = ItemStack(Items.IRON_PICKAXE).also { it.damageValue = 7 }
        val table = table(helper, player, "self_mending", pick)
        table.roll = { .999 }
        helper.assertValueEqual(table.view.integration.orElse(null), id("self_mending"), "chosen by its catalysts")
        table.start(helper.level)
        run(helper, table, integration(helper, "self_mending").ticks)
        val made = table.stack()
        helper.assertTrue(made.`is`(Items.IRON_PICKAXE) && made.damageValue == 7 && Weaves.has(made, id("self_mending")), "the same pickaxe, woven")
        helper.assertTrue(!integration(helper, "self_mending").takes(made), "not twice")
        helper.assertTrue(!integration(helper, "wall_grip").takes(made) && integration(helper, "wall_grip").takes(ItemStack(Items.IRON_BOOTS)), "grip is for boots")
        leave(helper, player)
        helper.succeed()
    }

    private fun mends(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val pick = Weaves.added(ItemStack(Items.IRON_PICKAXE), SelfMendingWeave.id).also { it.damageValue = 5 }
        val plain = ItemStack(Items.IRON_SHOVEL).also { it.damageValue = 5 }
        player.inventory.setItem(3, pick)
        player.inventory.setItem(4, plain)
        repeat(2) { i ->
            player.tickCount = SelfMendingWeave.TICKS * (i + 1)
            Weaves.tick(player)
            player.tickCount++
            Weaves.tick(player)
        }
        helper.assertValueEqual(player.inventory.getItem(3).damageValue, 3, "damage left")
        helper.assertValueEqual(player.inventory.getItem(4).damageValue, 5, "a plain tool's")
        leave(helper, player)
        helper.succeed()
    }

    private fun bucket(helper: GameTestHelper) {
        val (player, _) = host(helper)
        for (x in 3..5) for (z in 3..5) helper.setBlock(BlockPos(x, 0, z), Blocks.STONE)
        for (d in Direction.Plane.HORIZONTAL) helper.setBlock(AT.relative(d), Blocks.STONE)
        helper.setBlock(AT, Blocks.WATER)
        val over = helper.absoluteVec(AT.center).add(0.0, 1.0, 0.0)
        player.snapTo(over.x, over.y, over.z, 0f, 90f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(ArtsContent.CAPILLARY_BUCKET.get()))
        fun use() = player.gameMode.useItem(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND)
        use()
        helper.assertBlockPresent(Blocks.AIR, AT)
        helper.assertValueEqual(CapillaryBucketItem.fluid(player.mainHandItem).amount, 1000, "one bucket of it")
        use()
        helper.assertBlockPresent(Blocks.WATER, AT)
        helper.assertTrue(CapillaryBucketItem.fluid(player.mainHandItem).isEmpty, "poured out")
        repeat(3) {
            use()
            helper.setBlock(AT, Blocks.WATER)
        }
        val held = CapillaryBucketItem.fluid(player.mainHandItem)
        helper.assertTrue(held.amount == 3000 && held.fluid === Fluids.WATER, "it takes more than one")
        helper.setBlock(AT, Blocks.LAVA)
        use()
        helper.assertValueEqual(CapillaryBucketItem.fluid(player.mainHandItem).fluid, Fluids.WATER, "but never two fluids at once")
        leave(helper, player)
        helper.succeed()
    }

    private fun lantern(helper: GameTestHelper) {
        helper.setBlock(AT.below(), Blocks.STONE)
        helper.setBlock(AT, ArtsContent.WARY_LANTERN.get())
        val level = helper.level
        val pos = helper.absolutePos(AT)
        fun look(): Boolean {
            val state = level.getBlockState(pos)
            state.tick(level, pos, level.random)
            return level.getBlockState(pos).getValue(WaryLanternBlock.ALARMED)
        }
        // Other tests' monsters may be near: this only asks for the change.
        val zombie = creature(helper, EntityType.ZOMBIE)
        helper.assertTrue(look() && level.getBlockState(pos).getSignal(level, pos, Direction.UP) == 15, "alarmed, with a signal")
        zombie.discard()
        helper.succeed()
    }

    private fun bench(helper: GameTestHelper, stack: ItemStack): IntegrationBenchBlockEntity {
        FrameMultiblocks.INTEGRATION_BENCH.formAt(helper.level, helper.absolutePos(BENCH))
        // Not the home block: every block of it is the bench.
        return helper.getBlockEntity(BENCH.offset(2, 0, 1), IntegrationBenchBlockEntity::class.java).also { it.set(stack) }
    }

    /** Drawers with [each] of everything and nanites of three kinds, behind ports a bench reaches. */
    private fun stockBench(helper: GameTestHelper, each: Int = 64): Pair<List<DrawersBlockEntity>, List<NaniteRepositoryBlockEntity>> {
        val kinds = Microstructures.REGISTRY.of(helper.level.registryAccess()).all.keys.toList()
        val drawers = (1..3).map { helper.place<DrawersBlockEntity>(BlockPos(1, 1, 5 + it), ArtsContent.DRAWERS.get()) }
        kinds.forEachIndexed { i, kind -> drawers[i / 4].tanks[i % 4].fill(kind, each) }
        helper.setBlock(BlockPos(1, 2, 8), ArtsContent.DRAWER_PORT.get())
        val port = BlockPos(6, 1, 7)
        helper.setBlock(port, ArtsContent.NANITE_PORT.get())
        val tanks = mapOf("Industry" to port.above(), "Growth" to port.east(), "Energy" to port.south()).map { (archetype, at) ->
            helper.place<NaniteRepositoryBlockEntity>(at, LogisticsContent.NANITE_REPOSITORY.get()).also { it.naniteTank.fill(NaniteStack(archetype, 50), true) }
        }
        return drawers to tanks
    }

    private val PIT = BlockPos(3, 1, 0)

    private val HEAD = PIT.offset(2, 3, 2)

    /** The cutting edge's catalyst slot. */
    private const val SLOT = 46

    /** Puts the gantry up at once; it is taller than a test's area, so the lid goes. */
    private fun gantry(helper: GameTestHelper) {
        for (x in 0..4) for (z in 0..4) for (y in 4..7) helper.setBlock(PIT.offset(x, y, z), Blocks.AIR)
        repeat(Gantry.TOP) { helper.assertTrue(Gantry.grow(helper.level, helper.absolutePos(PIT)), "a layer") }
    }

    /** Powers a clamp on each corner; with all of them the pit holds whatever it is set to. */
    private fun clamps(helper: GameTestHelper) = Gantry.CLAMPS.map { at -> helper.place<PressureClampBlockEntity>(PIT.offset(at), ArtsContent.CLAMP.get()).also { it.battery.setStorage(it.battery.maxStorage()) } }

    private fun solve(pit: LatticePitBlockEntity) {
        repeat(Grids.SOLVED_PUSH - Grid.CALM) { pit.push(1) }
        for ((spot, kind) in Grids.CUTTING_EDGE_SOLVED) pit.put(spot, kind)
    }

    /** A pit, seen from a block that is not its home, next to drawers with [each] of every kind, under a gantry with a head. */
    private fun pit(helper: GameTestHelper, each: Int = 64): LatticePitBlockEntity {
        FrameMultiblocks.LATTICE_PIT.formAt(helper.level, helper.absolutePos(PIT))
        val drawers = (1..2).map { helper.place<DrawersBlockEntity>(BlockPos(1, 1, it), ArtsContent.DRAWERS.get()) }
        PieceKind.entries.forEachIndexed { i, kind -> drawers[i / 4].tanks[i % 4].fill(kind.microstructure, each) }
        helper.setBlock(BlockPos(1, 2, 1), ArtsContent.DRAWER_PORT.get())
        gantry(helper)
        helper.setBlock(HEAD, ArtsContent.PIT_HEAD.get())
        return helper.getBlockEntity(PIT.offset(4, 0, 4), LatticePitBlockEntity::class.java)
    }

    private fun drawersNear(helper: GameTestHelper) = (1..2).map { helper.getBlockEntity(BlockPos(1, 1, it), DrawersBlockEntity::class.java) }

    private fun items(helper: GameTestHelper) =
        helper.level.getEntitiesOfClass(ItemEntity::class.java, net.minecraft.world.phys.AABB(helper.absolutePos(PIT)).inflate(7.0)).map { it.item }

    /** From a housing to a machine core with all there is, and nothing left to add to that. */
    private fun pitMakesCores(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        clamps(helper)
        helper.assertTrue(pit.start(player, ItemStack(ArtsContent.CORE_HOUSING.get())), "a housing goes in")
        for ((spot, kind) in Grids.MACHINE_CORE_SOLVED) helper.assertTrue(pit.put(spot, kind), "a piece at $spot")
        repeat(Grids.CORE_PUSH - Grid.CALM) { pit.push(1) }
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(com.itszuvalex.femtocraft.industry.IndustryContent.BASIC_CIRCUIT.get()))
        helper.assertTrue(pit.put(player, Grids.MACHINE_CORE.nodes.entries.single { it.value.catalyst != null }.key) && pit.run(true), "with its circuit it starts")
        var beats = 0
        while (pit.grid() != null && beats++ < 500) pit.beat { 0 }
        val core = items(helper).single()
        helper.assertTrue(com.itszuvalex.femtocraft.arts.MachineCores.isCore(core), "a core, not $core")
        helper.assertValueEqual(Weaves.of(core).toSet(), setOf(id("thrifty_core"), id("quick_core"), id("fertile_core")), "with all of it")
        helper.assertFalse(pit.start(player, core), "nothing left to give it")
        helper.assertTrue(pit.start(player, ItemStack(ArtsContent.MACHINE_CORE.get())), "one that lacks something goes back in")
        leave(helper, player)
        helper.succeed()
    }

    /** Each piece of iron armor becomes its piece of the suit with all there is, and keeps its name; nothing is left to add to that. */
    private fun pitMakesArmor(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        val clamps = clamps(helper)
        val suit = com.itszuvalex.femtocraft.arts.Swarmweave.PARTS
        for ((i, part) in suit.withIndex()) {
            val solved = com.itszuvalex.femtocraft.arts.SwarmweaveGrids.ALL[i]
            val base = ItemStack(listOf(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS)[i])
            base.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Mine"))
            helper.assertTrue(pit.start(player, base), "$base goes in")
            helper.assertTrue(part.grid === solved.grid, "the grid of ${part.item.id}")
            for ((spot, kind) in solved.pieces) helper.assertTrue(pit.put(spot, kind), "a piece at $spot")
            repeat(solved.push - Grid.CALM) { pit.push(1) }
            val slot = solved.grid.nodes.entries.single { it.value.catalyst != null }
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(slot.value.catalystItem!!))
            helper.assertTrue(pit.put(player, slot.key) && pit.run(true), "with its catalyst it starts")
            var beats = 0
            while (pit.grid() != null && beats++ < 800) {
                clamps.forEach { it.battery.setStorage(it.battery.maxStorage()) }
                pit.beat { 0 }
            }
            helper.assertTrue(pit.grid() == null, "${part.item.id} is done")
            val made = items(helper).single { it.`is`(part.item.get()) }
            helper.assertValueEqual(Weaves.of(made).toSet(), solved.grid.nodes.values.mapNotNull { it.weave }.toSet(), "what $made can do")
            helper.assertValueEqual(made.hoverName.string, "Mine", "its name")
            helper.assertFalse(pit.start(player, made), "nothing left to give it")
        }
        leave(helper, player)
        helper.succeed()
    }

    /** From an iron pickaxe to a cutting edge, laid out without a flaw, paid for from the drawers. */
    private fun pitBuilds(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val pit = pit(helper)
        helper.assertTrue(helper.getBlockState(PIT.offset(1, 0, 3)).getValue(LatticePitBlock.FLOOR) && !helper.getBlockState(PIT.offset(0, 0, 3)).getValue(LatticePitBlock.FLOOR), "a floor inside a rim")
        helper.assertFalse(pit.start(player, ItemStack(Items.IRON_PICKAXE)), "not before nanite arts")
        TechTree.unlock(helper.level.server, team, ARTS)
        val clamps = clamps(helper)
        helper.assertTrue(pit.start(player, ItemStack(Items.IRON_PICKAXE)) && !pit.start(player, ItemStack(Items.IRON_PICKAXE)), "laid out once")
        helper.assertValueEqual(pit.home()!!.available.microstructures[PieceKind.CELL.microstructure] ?: 0, 64, "what clients are told there is")
        for ((spot, kind) in Grids.CUTTING_EDGE_SOLVED) helper.assertTrue(pit.put(spot, kind), "a piece at $spot")
        repeat(Grids.SOLVED_PUSH - Grid.CALM) { helper.assertTrue(pit.push(1), "pushed") }
        helper.assertFalse(pit.run(false), "not without the catalyst")
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.FLINT, 2))
        helper.assertTrue(pit.put(player, SLOT) && !pit.put(player, SLOT) && player.mainHandItem.count == 1, "one goes into the slot")
        val saved = pit.grid()!!
        val ops = com.mojang.serialization.JsonOps.INSTANCE
        helper.assertTrue(pit.run(false), "it starts")
        val running = pit.grid()!!
        for (state in listOf(saved, running)) helper.assertValueEqual(GridState.CODEC.parse(ops, GridState.CODEC.encodeStart(ops, state).getOrThrow()).getOrThrow(), state, "saved and loaded")
        // Everything is there but the nanites, which the last node waits for.
        repeat(150) { pit.beat { 0 } }
        helper.assertTrue(pit.grid()!!.run!!.left(pit.grid()!!.pieces)!!.kind == null, "waits at a node")
        val port = BlockPos(1, 1, 4)
        helper.setBlock(port, ArtsContent.NANITE_PORT.get())
        val tank = helper.place<NaniteRepositoryBlockEntity>(port.south(), LogisticsContent.NANITE_REPOSITORY.get()).naniteTank
        tank.fill(NaniteStack("Industry", 10), true)
        pit.rescan()
        clamps.forEach { it.battery.setStorage(it.battery.maxStorage()) }
        var beats = 0
        while (pit.grid() != null && beats++ < 190) pit.beat { 0 }
        helper.assertValueEqual(tank.amount, 6, "nanites left")
        helper.assertValueEqual(items(helper).map { "$it" }, listOf("1 femtocraft:cutting_edge"), "what comes out")
        val pick = items(helper).single()
        helper.assertValueEqual(Weaves.of(pick).toSet(), Grids.CUTTING_EDGE.nodes.values.mapNotNull { it.weave }.toSet(), "what it gives")
        val plain = ItemStack(Items.IRON_PICKAXE)
        helper.assertTrue(pick.`is`(ArtsContent.CUTTING_EDGE.get()) && pick.`is`(net.minecraft.tags.ItemTags.PICKAXES) && pick.maxDamage == 2 * plain.maxDamage && Lattices.digSpeed(pick) == 1.5f, "a cutting edge, which lasts longer and digs faster")
        for ((block, mines) in listOf(Blocks.OBSIDIAN to true, Blocks.STONE to true, Blocks.DIAMOND_ORE to true, Blocks.OAK_LOG to false)) {
            helper.assertValueEqual(pick.isCorrectToolForDrops(block.defaultBlockState()), mines, "mines $block")
            helper.assertValueEqual(pick.getDestroySpeed(block.defaultBlockState()), plain.getDestroySpeed(block.defaultBlockState()), "its own speed on $block")
        }
        val registry = helper.level.registryAccess().createSerializationContext(ops)
        helper.assertTrue(ItemStack.matches(ItemStack.CODEC.parse(registry, ItemStack.CODEC.encodeStart(registry, pick).getOrThrow()).getOrThrow(), pick), "saved and loaded")
        helper.assertFalse(pit.start(player, pick), "nothing left to give it")
        helper.assertValueEqual(items(helper).size, 1, "nothing thrown out")
        val left = drawersNear(helper).let(DrawersBlockEntity::contents)
        for ((kind, n) in Grids.CUTTING_EDGE_SOLVED.values.groupingBy { it }.eachCount()) helper.assertValueEqual(left[kind.microstructure] ?: 0, 64 - n * kind.need, "$kind left")
        leave(helper, player)
        helper.succeed()
    }

    /** What clicks in the world ask for: moving, a piece knocked out and pushed back in, giving up, breaking. */
    private fun pitByHand(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        val home = helper.absolutePos(PIT)
        player.snapTo(pit.center().add(0.0, 1.0, 2.0))
        fun act(action: PitAction, spot: Int = 0) = PitHands.act(player, home, action, spot)
        fun hold(stack: ItemStack) = player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        fun carried(kind: PieceKind) = player.inventory.countItem(kind.stack().item)
        hold(PieceKind.BRACE.stack(2))
        helper.assertFalse(act(PitAction.PUT, 0), "nothing laid out")
        pit.start(player, ItemStack(Items.IRON_PICKAXE))
        helper.assertTrue(act(PitAction.PUT, 48) && carried(PieceKind.BRACE) == 1, "one goes in")
        helper.assertFalse(act(PitAction.PUT, 48) || act(PitAction.PUT, 999) || act(PitAction.PUT, -4) || act(PitAction.TAKE, 3), "nonsense")
        helper.assertTrue(act(PitAction.TAKE, 48) && carried(PieceKind.BRACE) == 2, "and comes back")
        val near = player.position()
        player.snapTo(near.add(0.0, 0.0, 12.0))
        helper.assertFalse(act(PitAction.PUT, 0), "out of reach")
        player.snapTo(near)
        hold(ItemStack(Items.STICK))
        helper.assertFalse(act(PitAction.PUT, 0) || act(PitAction.PUT, SLOT), "not a piece, nor the catalyst")
        hold(ItemStack(Items.FLINT))
        helper.assertTrue(act(PitAction.PUT, SLOT) && player.mainHandItem.isEmpty && !act(PitAction.PUT, SLOT), "the catalyst goes in")
        helper.assertTrue(act(PitAction.TAKE, SLOT) && player.inventory.countItem(Items.FLINT) == 1 && !act(PitAction.TAKE, SLOT), "and comes back")
        pit.fill(SLOT)
        player.inventory.clearContent()

        // One loose filament, at the end of the order: with nobody pressing it, it knocks something out.
        clamps(helper)
        solve(pit)
        pit.put(48, PieceKind.LINK)
        helper.assertTrue(act(PitAction.RUN), "it starts")
        var beats = 0
        while (pit.grid()!!.run!!.trouble == null && beats++ < 50) pit.beat { 0 }
        helper.assertTrue(act(PitAction.PRESS, 48) && pit.grid()!!.run!!.trouble == null, "pressed in time")
        beats = 0
        fun missing() = pit.grid()!!.run!!.missing(pit.grid()!!.pieces)
        while (missing().isEmpty() && beats++ < 50) pit.beat { 0 }
        helper.assertValueEqual(missing(), mapOf(48 to PieceKind.LINK), "a link came out")
        hold(PieceKind.LINK.stack())
        helper.assertFalse(act(PitAction.PUT, 48) || pit.grid()!!.pieces.keys.any { act(PitAction.TAKE, it) }, "nothing goes in or out by hand")
        player.inventory.clearContent()
        helper.assertTrue(act(PitAction.PRESS, 48) && missing().isEmpty() && items(helper).isEmpty(), "pressed back in")
        val loose = pit.grid()!!.pieces.values.count { !it.fused }
        helper.assertTrue(loose < pit.grid()!!.pieces.size, "some is fused")
        helper.assertTrue(act(PitAction.CLEAR) && pit.grid() == null, "given up")
        helper.assertValueEqual(player.inventory.countItem(Items.IRON_PICKAXE), 1, "the pickaxe comes back")
        helper.assertValueEqual(player.inventory.countItem(Items.FLINT), 1, "and the catalyst, not used yet")
        helper.assertValueEqual(PieceKind.entries.sumOf { carried(it) }, loose, "and what was not fused")
        pit.start(player, ItemStack(Items.IRON_PICKAXE))
        pit.put(0, PieceKind.CELL)
        pit.fill(SLOT)
        helper.level.destroyBlock(helper.absolutePos(PIT.offset(2, 0, 4)), false)
        helper.assertBlockPresent(Blocks.AIR, PIT)
        helper.assertValueEqual(items(helper).count { it.`is`(Items.IRON_PICKAXE) }, 1, "the pickaxe dropped by breaking it")
        helper.assertValueEqual(items(helper).count { it.`is`(PieceKind.CELL.stack().item) }, 1, "and the gel")
        helper.assertValueEqual(items(helper).count { it.`is`(Items.FLINT) }, 1, "and the catalyst")
        leave(helper, player)
        helper.succeed()
    }

    /** What an iron pickaxe has stays with the cutting edge made of it, and a cutting edge goes back in only for what it lacks. */
    private fun pitAgain(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        helper.assertFalse(pit.start(player, ItemStack(Items.WOODEN_PICKAXE)) || pit.start(player, ItemStack(Items.IRON_INGOT)), "not out of anything")
        val used = Weaves.added(ItemStack(Items.IRON_PICKAXE), Weaves.SUPPLE_EDGE.id)
        used.damageValue = 7
        used.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Old Faithful"))
        helper.assertTrue(pit.start(player, used), "it lacks some")
        val grid = Grids.CUTTING_EDGE
        clamps(helper)
        fun awake() = grid.awake(pit.grid()!!).mapNotNull { grid.nodes.getValue(it).weave }
        pit.fill(SLOT)
        solve(pit)
        val saved = pit.state()!!
        helper.assertTrue(ItemStack.matches(saved.base, used), "what is worked on")
        helper.assertTrue(awake().size == 3 && pit.run(true), "it runs")
        var beats = 0
        while (pit.grid() != null && beats++ < 400) pit.beat { 0 }
        val made = items(helper).single { it.`is`(ArtsContent.CUTTING_EDGE.get()) }
        helper.assertTrue(made.damageValue == 7 && made.maxDamage == used.maxDamage && made.hoverName.string == "Old Faithful", "kept as it was, not made to last longer twice")
        helper.assertValueEqual(Weaves.of(made).size, 3, "with the rest")
        val less = Weaves.removed(made, Weaves.CRYSTALLINE_EDGE.id)
        helper.assertTrue(Weaves.of(less).size == 2 && less.maxDamage == made.maxDamage && !less.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()) && less.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()), "without one of them")
        helper.assertTrue(Weaves.removed(made, Weaves.SUPPLE_EDGE.id).let { it.maxDamage == ItemStack(Items.IRON_PICKAXE).maxDamage && it.damageValue == 7 }, "or the other")
        helper.assertFalse(Weaves.CRYSTALLINE_EDGE.isNewTo(ItemStack(Items.DIAMOND_PICKAXE)), "diamond mines that anyway")
        helper.assertFalse(pit.start(player, ItemStack(Items.DIAMOND_PICKAXE)), "which would be worse for it")
        helper.assertTrue(pit.start(player, Weaves.added(ItemStack(ArtsContent.CUTTING_EDGE.get()), Weaves.SUPPLE_EDGE.id)), "a cutting edge that lacks some")
        leave(helper, player)
        helper.succeed()
    }

    /** The gantry rises from the rim and carries heads, pumps and clamps, which fall with it; nothing runs without a head. */
    private fun pitHead(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        val anchor = helper.absolutePos(PIT)
        helper.level.destroyBlock(anchor.offset(Gantry.PARTS.last()), false)
        helper.assertTrue(Gantry.PARTS.all { helper.level.getBlockState(anchor.offset(it)).isAir } && helper.getBlockState(HEAD).isAir, "all of it falls, with the head")
        helper.assertValueEqual(items(helper).map { it.item }, listOf(ArtsContent.PIT_HEAD_ITEM.get() as net.minecraft.world.item.Item), "the head drops")
        pit.start(player, ItemStack(Items.IRON_PICKAXE))
        solve(pit)
        pit.fill(SLOT)
        helper.assertFalse(pit.run(true), "no head")
        fun use(item: net.minecraft.world.level.ItemLike): Boolean {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))
            val done = helper.level.getBlockState(anchor).useItemOn(player.mainHandItem, helper.level, player, InteractionHand.MAIN_HAND,
                net.minecraft.world.phys.BlockHitResult(anchor.center, net.minecraft.core.Direction.UP, anchor, false)).consumesAction()
            return done && player.mainHandItem.isEmpty
        }
        helper.assertFalse(use(ArtsContent.PIT_HEAD_ITEM.get()), "nowhere to hang it")
        helper.setBlock(HEAD, Blocks.STONE)
        helper.setBlock(HEAD.above(), Blocks.STONE)
        helper.assertFalse(use(ArtsContent.GANTRY_ITEM.get()), "something is in the way")
        helper.setBlock(HEAD, Blocks.AIR)
        helper.setBlock(HEAD.above(), Blocks.AIR)
        helper.assertTrue(use(ArtsContent.GANTRY_ITEM.get()) && !Gantry.isWhole(helper.level, anchor), "it starts to rise")
        helper.runAfterDelay(GantryBlock.LAYER_TICKS * 4L) {
            helper.assertTrue(Gantry.isWhole(helper.level, anchor), "and is up")
            helper.assertFalse(use(ArtsContent.GANTRY_ITEM.get()) || use(ArtsContent.PIT_PUMP_ITEM.get()), "no second one, and no pump without a head")
            helper.assertTrue(use(ArtsContent.PIT_HEAD_ITEM.get()) && use(ArtsContent.PIT_HEAD_ITEM.get()) && use(ArtsContent.PIT_PUMP_ITEM.get()), "two heads and a pump")
            helper.assertValueEqual(pit.heads().map { it.speed }.sorted(), listOf(1, 2), "the pump works for the head it is on")
            repeat(4) { helper.assertTrue(use(ArtsContent.CLAMP_ITEM.get()), "a clamp") }
            helper.assertFalse(use(ArtsContent.CLAMP_ITEM.get()), "no more corners")
            helper.assertValueEqual(pit.holds(), Grid.CALM, "no power")
            val clamps = Gantry.clamps(helper.level, anchor).onEach { it.battery.setStorage(1000.0) }
            helper.assertValueEqual(pit.holds(), Grid.MOST, "all it can be set to")
            helper.assertTrue(pit.run(true), "it runs")
            repeat(3) { pit.beat { 0 } }
            helper.assertValueEqual(clamps.map { it.battery.storage() }.sorted(), listOf(850.0, 850.0, 850.0, 1000.0), "only as many as are needed work")
            val running = pit.grid()!!
            helper.assertValueEqual(running.run!!.filled.values.toSet(), setOf(3, 2), "one piece for each head")
            val ops = com.mojang.serialization.JsonOps.INSTANCE
            helper.assertValueEqual(GridState.CODEC.parse(ops, GridState.CODEC.encodeStart(ops, running).getOrThrow()).getOrThrow(), running, "saved and loaded")
            for (head in pit.heads()) helper.level.setBlockAndUpdate(head.at, Blocks.AIR.defaultBlockState())
            pit.beat { 0 }
            helper.assertValueEqual(pit.grid()!!, running, "stands still without the head")
            helper.assertTrue(pit.heads().isEmpty(), "none left")
            leave(helper, player)
            helper.succeed()
        }
    }

    /** Pushed past what it holds, a run costs materials, then what was locked in, then the pickaxe; stopping in time keeps what there is. */
    private fun pitGamble(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val pit = pit(helper)
        player.snapTo(pit.center().add(0.0, 1.0, 2.0))
        fun act(action: PitAction, spot: Int = 0) = PitHands.act(player, helper.absolutePos(PIT), action, spot)
        fun locked() = Grids.CUTTING_EDGE.locked(pit.grid()!!).size
        fun start(stack: ItemStack) {
            helper.assertTrue(pit.start(player, stack), "laid out")
            for ((spot, kind) in Grids.CUTTING_EDGE_SOLVED) pit.put(spot, kind)
            pit.fill(SLOT)
            repeat(Grids.SOLVED_PUSH - Grid.CALM) { helper.assertTrue(act(PitAction.PUSH, 1), "pushed") }
            helper.assertTrue(pit.run(true) && !act(PitAction.STOP), "it runs, with nothing to keep yet")
        }
        /** Until an effect is locked in, with somebody who presses everything down. */
        fun first() {
            var beats = 0
            while (locked() == 0 && beats++ < 600) {
                pit.beat { 0 }
                pit.grid()!!.run!!.trouble?.let { act(PitAction.PRESS, it) }
            }
            helper.assertValueEqual(locked(), 1, "one is locked in")
        }
        start(ItemStack(Items.IRON_PICKAXE))
        first()
        helper.assertTrue(act(PitAction.STOP) && pit.grid() == null, "stopped there")
        val kept = items(helper).single { it.`is`(ArtsContent.CUTTING_EDGE.get()) }
        helper.assertValueEqual(Weaves.of(kept).size, 1, "with what it had")
        helper.assertTrue(items(helper).any { PieceItem.kind(it) != null }, "what was not fused comes back")
        helper.level.getEntitiesOfClass(ItemEntity::class.java, net.minecraft.world.phys.AABB(helper.absolutePos(PIT)).inflate(7.0)).forEach { it.discard() }

        // Nobody helps, and luck is always bad: first the new effect goes, then the one it came with, then all of it.
        start(Weaves.added(ItemStack(ArtsContent.CUTTING_EDGE.get()), Grids.CUTTING_EDGE.nodes.getValue(36).weave!!))
        first()
        var beats = 0
        while (locked() == 1 && beats++ < 600) pit.beat { 0 }
        helper.assertValueEqual(Weaves.of(pit.base()).size, 1, "what it came with is still there")
        while (Weaves.of(pit.base()).isNotEmpty() && beats++ < 600) pit.beat { 0 }
        helper.assertTrue(pit.grid() != null && Weaves.of(pit.base()).isEmpty(), "then that is gone too")
        while (pit.grid()!!.run!!.chance == null && beats++ < 600) pit.beat { 0 }
        helper.assertFalse(act(PitAction.CLEAR) || act(PitAction.STOP), "too late to take it out")
        for (at in pit.grid()!!.run!!.chance!!.risen) helper.assertTrue(act(PitAction.PRESS, at), "pressed down")
        pit.beat { 0 }
        helper.assertValueEqual(locked(), 1, "saved with an effect")
        while (pit.grid() != null && beats++ < 600) pit.beat { 0 }
        helper.assertTrue(pit.grid() == null && items(helper).none { it.`is`(ArtsContent.CUTTING_EDGE.get()) || it.`is`(Items.IRON_PICKAXE) }, "and then it shatters")
        leave(helper, player)
        helper.succeed()
    }

    /** What clicks in the world ask for, which the server checks again. */
    private fun benchByHand(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val bench = bench(helper, ItemStack(Items.IRON_PICKAXE))
        stockBench(helper)
        val home = helper.absolutePos(BENCH)
        val veins = id("copper_veins")
        fun act(action: BenchAction, node: Identifier = BenchPayload.NO_NODE) = BenchHands.act(player, home, action, node)
        helper.assertFalse(act(BenchAction.ADD, veins), "not while it is closed")
        val near = player.position()
        player.snapTo(near.add(0.0, 0.0, 12.0))
        helper.assertFalse(act(BenchAction.OPEN), "out of reach")
        player.snapTo(near)
        helper.assertTrue(act(BenchAction.OPEN) && Lattices.state(bench.stack()).open, "it opens")
        helper.assertValueEqual(bench.home()!!.available.nanites["Industry"] ?: 0, 50, "what clients are told there is")
        helper.assertFalse(act(BenchAction.ADD, id("nonsense")), "unknown node")
        helper.assertTrue(act(BenchAction.ADD, veins), "a node goes in")
        infuse(bench)
        helper.assertTrue(act(BenchAction.CLOSE), "it closes")
        helper.assertTrue(bench.stack().isEmpty && Lattices.state(player.mainHandItem).nodes == listOf(veins), "into the hand")
        helper.assertFalse(act(BenchAction.TAKE), "nothing left")
        leave(helper, player)
        helper.succeed()
    }

    private fun benchDraws(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val bench = bench(helper, ItemStack(Items.IRON_PICKAXE))
        bench.open(player)
        give(player, "Industry", 10)
        val veins = id("copper_veins")
        val own = NaniteHost.archiveNanites(player)
        helper.assertValueEqual(bench.add(player, veins), Added.NOT_POSSIBLE, "with nothing around, whatever the host carries")
        val (drawers, tanks) = stockBench(helper, 10)
        val industry = tanks[0].naniteTank
        industry.drain(NaniteStack("Industry", 49), true)
        helper.assertValueEqual(bench.add(player, veins), Added.NOT_POSSIBLE, "a nanite short")
        helper.assertValueEqual(DrawersBlockEntity.contents(drawers)[id("conductive_filaments")]!!, 10, "nothing is taken then")
        helper.assertValueEqual(NaniteHost.archiveNanites(player), own, "nor from the host")
        industry.fill(NaniteStack("Industry", 4), true)
        val cost = Lattices.PICKAXE.nodes.getValue(veins).cost
        helper.assertValueEqual(bench.add(player, veins), Added.STEADY, "with all of it")
        val filaments = id("conductive_filaments")
        fun left() = industry.amount to (DrawersBlockEntity.contents(drawers)[filaments] ?: 0)
        fun got() = Lattices.state(bench.stack()).infusing.single().got.total
        helper.assertValueEqual(left(), 5 to 10, "picking it takes nothing yet")
        helper.assertTrue(bench.infuse() && bench.infuse(), "it comes bit by bit")
        helper.assertValueEqual(left().first + left().second to got(), 13 to 2, "one at a time")
        helper.assertTrue(Lattices.state(bench.stack()).nodes.isEmpty(), "not in before all of it is")
        // Runs dry and goes on.
        val rest = industry.drain(NaniteStack("Industry", 50), true).amount
        infuse(bench)
        helper.assertTrue(Lattices.state(bench.stack()).nodes.isEmpty() && got() < cost.total && !bench.infuse(), "it waits for what is missing")
        industry.fill(NaniteStack("Industry", rest), true)
        infuse(bench)
        helper.assertTrue(Lattices.state(bench.stack()).let { it.nodes == listOf(veins) && it.infusing.isEmpty() }, "then it locks in")
        helper.assertValueEqual(industry.amount, 5 - cost.nanites.getValue("Industry"), "nanites left")
        helper.assertValueEqual(DrawersBlockEntity.contents(drawers)[id("conductive_filaments")]!!, 10 - cost.microstructures.getValue(id("conductive_filaments")), "filaments left")
        infuse(bench)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.STICK))
        helper.assertTrue(com.itszuvalex.femtocraft.arts.LatticeMenu(1, player.inventory, bench).handleAction(player, com.itszuvalex.femtocraft.arts.LatticeMenu.ACTION_CLOSE, 0), "it closes")
        helper.assertTrue(bench.stack().isEmpty && player.inventory.contains { it.`is`(Items.IRON_PICKAXE) && Lattices.state(it).nodes == listOf(veins) && !Lattices.state(it).open }, "closing hands it over")
        leave(helper, player)
        helper.succeed()
    }

    /** Looking is free; from the first node on it takes nanites, then heats up and closes itself. */
    private fun benchHoldsOpen(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val bench = bench(helper, ItemStack(Items.IRON_PICKAXE))
        val tanks = stockBench(helper).second.map { it.naniteTank }
        fun held() = tanks.sumOf { it.amount }
        fun state() = Lattices.state(bench.stack())
        bench.open(player)
        val all = held()
        helper.assertTrue(!bench.hold() && held() == all, "looking is free")
        val veins = id("copper_veins")
        bench.add(player, veins)
        infuse(bench)
        val before = held()
        bench.hold()
        helper.assertValueEqual(held(), before - 1, "one nanite holds it")
        helper.assertValueEqual(tanks[0].amount, 48, "of the kind there is most of")
        helper.assertValueEqual(state().rushed, 0, "heat while it is held")
        val steady = BlockPos(0, 1, 5)
        repeat(2) { helper.setBlock(steady.above(it), Blocks.AMETHYST_CLUSTER) }
        bench.hold()
        helper.assertValueEqual(held(), before - 1, "crystals nearby hold it alone")
        repeat(2) { helper.setBlock(steady.above(it), Blocks.AIR) }
        for (tank in tanks) for (stack in tank.contents().toList()) tank.drain(stack, true)
        helper.assertTrue(bench.hold() && state().open && state().rushed == 1, "heat without nanites")
        tanks[1].fill(NaniteStack("Growth", 1), true)
        bench.hold()
        helper.assertTrue(state().rushed == 1 && state().holding?.starved == 0, "saved in time")
        // Leaving the bench is no way to pause for free.
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
        bench.take(player)
        helper.assertValueEqual(Lattices.state(player.mainHandItem).rushed, 2, "heat after letting go")
        bench.set(player.mainHandItem.copy())
        repeat(Lattice.STARVES_AT) { helper.assertTrue(bench.hold(), "it starves") }
        helper.assertTrue(!state().open && state().nodes == listOf(veins) && !bench.hold(), "it closed itself")
        helper.assertValueEqual(Lattices.flaw(bench.stack(), Strain.HEAT), 2 + Lattice.STARVES_AT - 2, "flaw left")
        bench.open(player)
        helper.assertTrue(!bench.hold() && state().rushed == 2 + Lattice.STARVES_AT, "looking into it again is free")
        leave(helper, player)
        helper.succeed()
    }

    /** Draws in all that has been picked for the item on [bench], as far as it comes. */
    private fun infuse(bench: IntegrationBenchBlockEntity) {
        repeat(200) { if (!bench.infuse()) return }
    }

    private fun use(helper: GameTestHelper, player: ServerPlayer, at: BlockPos): InteractionResult {
        val pos = helper.absolutePos(at)
        val hit = BlockHitResult(pos.center, Direction.UP, pos, false)
        val state = helper.level.getBlockState(pos)
        val result = state.useItemOn(player.mainHandItem, helper.level, player, InteractionHand.MAIN_HAND, hit)
        return if (result === InteractionResult.TRY_WITH_EMPTY_HAND) state.useWithoutItem(helper.level, player, hit) else result
    }

    private fun benchHolds(helper: GameTestHelper) {
        val (player, _) = host(helper)
        val bench = bench(helper, ItemStack.EMPTY)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.IRON_SHOVEL))
        use(helper, player, BENCH)
        helper.assertTrue(bench.stack().isEmpty && player.mainHandItem.`is`(Items.IRON_SHOVEL), "a shovel has no lattice yet")
        val pick = ItemStack(Items.IRON_PICKAXE).also { it.damageValue = 5 }
        player.setItemInHand(InteractionHand.MAIN_HAND, pick.copy())
        use(helper, player, BENCH.offset(1, 0, 2))
        helper.assertTrue(player.mainHandItem.isEmpty && ItemStack.matches(bench.stack(), pick), "the pickaxe lies on it")
        player.isShiftKeyDown = true
        use(helper, player, BENCH)
        helper.assertTrue(bench.stack().isEmpty && ItemStack.matches(player.mainHandItem, pick), "and comes back")
        bench.set(pick.copy())
        helper.level.destroyBlock(helper.absolutePos(BENCH.offset(1, 0, 1)), false)
        helper.assertBlockPresent(Blocks.AIR, BENCH)
        val dropped = helper.level.getEntitiesOfClass(ItemEntity::class.java, net.minecraft.world.phys.AABB(helper.absolutePos(BENCH)).inflate(4.0)).map { it.item }
        helper.assertTrue(dropped.count { ItemStack.matches(it, pick) } == 1, "breaking it drops the pickaxe: $dropped")
        leave(helper, player)
        helper.succeed()
    }

    private fun lattice(helper: GameTestHelper) {
        val (player, team) = host(helper)
        val bench = bench(helper, ItemStack(Items.IRON_PICKAXE))
        stockBench(helper)
        helper.assertFalse(bench.open(player), "nobody opens one without the technology")
        TechTree.unlock(helper.level.server, team, ARTS)
        helper.assertTrue(bench.open(player), "the pickaxe opens")
        helper.assertValueEqual(Lattices.digSpeed(bench.stack()), 0f, "speed while open")
        val nanites = NaniteHost.archiveNanites(player)
        helper.assertValueEqual(bench.add(player, id("swift_edge")), Added.NOT_POSSIBLE, "without what it needs")
        val path = listOf("copper_veins", "aligned_grain", "cooling_fins", "swift_edge")
        for (node in path) {
            helper.assertValueEqual(bench.add(player, id(node)), Added.STEADY, node)
            infuse(bench)
        }
        helper.assertValueEqual(NaniteHost.archiveNanites(player), nanites - path.size, "nanites left")
        helper.assertFalse(Weaves.has(bench.stack(), id("swift_edge")), "nothing works before it is closed")
        helper.assertTrue(bench.close(player), "it closes")
        val pick = bench.stack().copy()
        helper.assertTrue(Weaves.has(pick, id("swift_edge")), "it has its ability")
        helper.assertValueEqual(Lattices.digSpeed(pick), 1.5f, "speed")
        helper.assertValueEqual(Lattices.flaw(pick, Strain.HEAT) + Lattices.flaw(pick, Strain.TENSION) + pick.damageValue, 0, "flaws and damage")
        helper.assertValueEqual(Lattices.state(pick).nodes, path.map(::id), "the way it was made")
        val stone = Blocks.STONE.defaultBlockState()
        val at = helper.absolutePos(AT)
        player.setItemInHand(InteractionHand.MAIN_HAND, pick)
        val fast = player.getDestroySpeed(stone, at)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.IRON_PICKAXE))
        helper.assertValueEqual(fast, player.getDestroySpeed(stone, at) * 1.5f, "digging speed in play")
        leave(helper, player)
        helper.succeed()
    }

    private fun rushes(helper: GameTestHelper) {
        val (player, team) = host(helper)
        TechTree.unlock(helper.level.server, team, ARTS)
        val bench = bench(helper, ItemStack(Items.IRON_PICKAXE))
        stockBench(helper)
        bench.open(player)
        for (node in listOf("aligned_grain", "self_mending")) {
            bench.add(player, id(node))
            infuse(bench)
        }
        bench.close(player)
        helper.assertValueEqual(Lattices.flaw(bench.stack(), Strain.TENSION), 1, "unheld tension")
        val damage = (bench.stack().maxDamage * Lattices.CLOSING_DAMAGE).toInt()
        helper.assertValueEqual(bench.stack().damageValue, damage, "it comes out damaged")
        bench.open(player)
        bench.close(player)
        helper.assertValueEqual(bench.stack().damageValue, damage, "only once")
        val used = bench.stack().copy()
        player.setItemInHand(InteractionHand.MAIN_HAND, used)
        // Both come by chance: dig until both have, far longer than either can reasonably take.
        for (dig in 1..2000) {
            if (used.damageValue > damage && player.isOnFire) break
            Lattices.dug(player, used)
        }
        helper.assertTrue(used.damageValue > damage && player.isOnFire, "it wears, and burns")

        bench.open(player)
        bench.add(player, id("braced_lattice"))
        infuse(bench)
        bench.close(player)
        helper.assertValueEqual(Lattices.flaw(bench.stack(), Strain.TENSION), 0, "a flaw can be mended later")

        bench.set(ItemStack(Items.DIAMOND_PICKAXE))
        give(player, "Archive", 10)
        bench.open(player)
        for (node in listOf("copper_veins", "aligned_grain")) {
            bench.add(player, id(node))
            infuse(bench)
        }
        val order = listOf("cooling_fins", "swift_edge", "braced_lattice", "self_mending")
        helper.assertValueEqual(order.map { bench.add(player, id(it)) }, listOf(Added.STEADY, Added.RUSHED, Added.RUSHED, Added.SHATTERED), "rushing")
        helper.assertTrue(bench.stack().isEmpty, "the pickaxe is gone")
        leave(helper, player)
        helper.succeed()
    }
}

/** Microstructures in a block entity's tank, for ItszuLib's content checks. */
object MicrostructureContentsProbe : BlockEntityContents.Probe {
    private val KIND = Identifier.fromNamespaceAndPath(Femtocraft.ID, "gel_matrix")

    private fun tanks(be: BlockEntityCore, behaviors: Set<BreakBehavior>) =
        be.contentFragments().filter { it.breakBehavior in behaviors }.flatMap { (it as? FragMicrostructureTank)?.let { f -> listOf(f.tank) } ?: (it as? FragDrawers)?.tanks.orEmpty() }

    override fun fill(be: BlockEntityCore, behaviors: Set<BreakBehavior>): Boolean = tanks(be, behaviors).map { it.fill(KIND, 23) > 0 }.any { it }

    override fun tally(be: BlockEntityCore, behaviors: Set<BreakBehavior>): BlockEntityContents.Tally {
        val counts = java.util.TreeMap<String, Long>()
        for (tank in tanks(be, behaviors)) for ((kind, n) in tank.contents()) counts.merge("microstructures:$kind", n.toLong(), Long::plus)
        return BlockEntityContents.Tally(counts)
    }
}
