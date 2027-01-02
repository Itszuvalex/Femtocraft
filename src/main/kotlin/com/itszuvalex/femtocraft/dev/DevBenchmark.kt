package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.archive.NaniteHost
import com.itszuvalex.femtocraft.arts.ArtsContent
import com.itszuvalex.femtocraft.arts.Grids
import com.itszuvalex.femtocraft.arts.LatticePitBlockEntity
import com.itszuvalex.femtocraft.computation.ComputationContent
import com.itszuvalex.femtocraft.computation.MainframeBlockEntity
import com.itszuvalex.femtocraft.hive.HiveBlockEntity
import com.itszuvalex.femtocraft.hive.HiveContent
import com.itszuvalex.femtocraft.hive.HiveCore
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.industry.ProcessingMachineBlockEntity
import com.itszuvalex.femtocraft.logistics.ConduitBlockEntity
import com.itszuvalex.femtocraft.logistics.FluidReservoirBlockEntity
import com.itszuvalex.femtocraft.logistics.LogisticsContent
import com.itszuvalex.femtocraft.power.CrystalMachineBlockEntity
import com.itszuvalex.femtocraft.power.CrystalMountBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.PowerCrystalData
import com.itszuvalex.femtocraft.power.PowerCrystals
import com.itszuvalex.itszulib.ItszuLib
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.itszulib.api.adapters.IFluidStack
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.itszulib.research.TechTree
import com.mojang.authlib.GameProfile
import io.netty.buffer.Unpooled
import io.netty.channel.ChannelFutureListener
import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.RegistrySynchronization
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.NbtOps
import net.minecraft.network.Connection
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.protocol.BundlePacket
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.network.protocol.game.GameProtocols
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.CommonListenerCookie
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.levelgen.Heightmap
import net.neoforged.bus.api.EventPriority
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.tick.ServerTickEvent
import net.neoforged.neoforge.network.connection.ConnectionType
import net.neoforged.neoforge.network.registration.NetworkRegistry
import java.util.UUID
import java.util.zip.Deflater

/**
 * Measures what a large base costs the server and the network: with `-Dfemtocraft.bench` set (`tools/bench.sh`), a
 * dedicated server in a flat world without mobs builds every [Section] around a pretend player, runs them for [WARM]
 * ticks so that the code is compiled, and logs `BENCH` lines: how long a tick takes and what that player is sent (after
 * compression, as it would go over the wire), then the same with each of [screens] open, what it costs to break a block
 * of a large network, and what a login sends. Then it takes the sections away one at a time: what a tick gets shorter by
 * is what that section cost. Dev only.
 */
object DevBenchmark {
    @JvmStatic
    val enabled: Boolean get() = System.getProperty("femtocraft.bench") != null

    private const val START = 100
    private const val WARM = 1500
    private const val SETTLE = 60
    private const val MEASURED = 400
    private const val OPEN = 100

    /** Ticks a scene gets to be drawn before, and while, its frames are timed. */
    private const val SHOW = 60
    private const val FRAMES = 80

    /** Plots are this wide, in a square of 4 by 4 around the player: further away chunks would not tick. */
    private const val PLOT = 48

    /** How many layers of stone rigs take away. */
    private const val STRIPPED = 10

    /** The cutting edge's slot for a catalyst. */
    private const val CATALYST_SLOT = 46

    private class Section(val name: String, val build: (ServerLevel, BlockPos) -> Unit)

    private val sections: List<Section> = listOf(
        Section("wireless power: 49 mounts, 147 machines", ::wireless),
        Section("wired power: 1000 conduits, 100 machines", ::wired),
        Section("logistics: 1000 conduits, 200 chips", ::logistics),
        Section("computation: 300 conduits, 20 mainframes, 20 autocrafters", ::computation),
        Section("hives: 16", ::hives),
        Section("lattice pits: one filling, one waiting", ::pits),
        Section("multiblocks: 9 storage, 9 chambers", ::multiblocks),
        Section("light and crystals: 100 clusters, 4 poles", ::decoration),
        Section("progression: 50 crystallizers, 50 infusers, 25 vessels", ::progression),
        Section("100 dismantling plates at work") { level, at -> plates(level, at, true) },
        Section("microstructure logistics: 40 chips at the port of 200 full drawers", ::microstructures),
        Section("mining: 50 rigs", ::mining),
        Section("strip mining: 50 rigs", ::stripMining),
        Section("farming: 20 field tenders at work", ::farming),
    )

    /** What was sent, by what it was. */
    private class Traffic {
        class Line(var packets: Int = 0, var raw: Long = 0, var wire: Long = 0)

        val lines = HashMap<String, Line>()
        var nanos = 0L

        fun clear() {
            lines.clear()
            nanos = 0
        }
    }

    /** Screens a player may keep open, by the block they belong to: its section and place in the plot. */
    private val screens = listOf(
        Triple("nano furnace", 0, BlockPos(4, 0, 4)), Triple("crystal mount", 0, BlockPos(2, 0, 2)), Triple("demolisher", 1, BlockPos(4, 1, 2)),
        Triple("logistics conduit", 2, BlockPos(0, 0, 2)), Triple("mainframe", 3, BlockPos(4, 0, 1)), Triple("autocrafter", 3, BlockPos(6, 0, 1)),
        Triple("hive", 4, BlockPos(4, 0, 4)), Triple("item vault", 6, BlockPos(0, 0, 0)), Triple("fluid reservoir", 6, BlockPos(5, 0, 0)),
    )

    private val traffic = Traffic()
    private var ticks = 0
    private var started = 0L

    /** Whether the step just done opened a screen: what it sent counts towards the next. */
    private var opening = false
    private val times = ArrayList<Long>()
    private lateinit var player: ServerPlayer
    private var base = BlockPos.ZERO

    /** What keeps the base busy, every now and then: more food, power and ingredients. */
    private val upkeep = ArrayList<() -> Unit>()

    /** The [upkeep] of each section, by its place: it goes with its section, and the others are kept busy. */
    private val upkeepOf = HashMap<Int, List<() -> Unit>>()

    /** What is still to do, each with the ticks that pass before it. */
    private val steps = ArrayDeque<Pair<Int, () -> Unit>>()

    fun register() {
        if (!enabled) return
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, ServerTickEvent.Pre::class.java) { started = System.nanoTime(); traffic.nanos = 0 }
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, ServerTickEvent.Post::class.java) { event ->
            tick(event.server, System.nanoTime() - started - traffic.nanos)
        }
    }

    private fun log(text: String, vararg args: Any) = Femtocraft.LOGGER.info("BENCH " + text.format(java.util.Locale.ROOT, *args))

    private fun plot(i: Int): BlockPos = base.offset((i % 4 - 2) * PLOT, 0, (i / 4 - 2) * PLOT)

    private fun tick(server: MinecraftServer, took: Long) {
        if (!server.isDedicatedServer) return frames(server)
        if (++ticks < START) return
        val level = server.overworld()
        if (ticks == START) {
            level.getChunk(0, 0)
            base = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, BlockPos(0, 0, 0))
            val rules = level.gameRules
            rules.set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS, false, server)
            rules.set(net.minecraft.world.level.gamerules.GameRules.RANDOM_TICK_SPEED, 0, server)
            player = join(server, "bench", traffic)
            plan(server, level)
            server.tickRateManager().requestGameToSprint(1_000_000)
        }
        // Ticked by its connection, which the server does not know.
        for (one in server.playerList.players) {
            one.connection.tick()
            one.connection.chunkSender.onChunkBatchReceivedByClient(64f)
        }
        if (ticks % 200 == 0) upkeep.forEach { it() }
        times += took
        val (wait, step) = steps.first()
        if (times.size < wait) return
        steps.removeFirst()
        step()
        times.clear()
        if (!opening) traffic.clear()
        opening = false
    }

    private fun plan(server: MinecraftServer, level: ServerLevel) {
        steps += 100 to {
            sections.forEachIndexed { i, section ->
                val start = System.nanoTime()
                val before = upkeep.size
                section.build(level, plot(i))
                upkeepOf[i] = upkeep.drop(before)
                log("build %-60s %8.1f ms", section.name, (System.nanoTime() - start) / 1e6)
            }
        }
        steps += WARM to {}
        var all = 0.0
        steps += MEASURED to {
            all = report("with everything")
            sent(traffic, "playing", MEASURED / 20.0)
        }
        for ((name, section, at) in screens) {
            // Stay near enough for it to stay open; what that loads is not the screen's.
            steps += 1 to { player.setPos(plot(section).offset(at).above().center) }
            steps += 40 to {
                traffic.clear()
                opening = true
                val be = level.getBlockEntity(plot(section).offset(at)) as IBlockEntity
                val menu = be.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)!!
                player.openMenu(menu, menu.menuPos())
            }
            steps += 10 to { sent(traffic, "opening $name", null) }
            steps += OPEN to {
                check(player.containerMenu !== player.inventoryMenu) { "$name closed" }
                sent(traffic, "open $name", OPEN / 20.0)
                player.closeContainer()
            }
        }
        steps += 1 to {
            player.setPos(base.center.add(0.0, 1.0, 0.0))
            spikes(level)
        }
        val late = Traffic()
        steps += 1 to { join(server, "late", late) }
        steps += 200 to {
            sent(late, "login", null)
            registries(server)
            server.playerList.remove(server.playerList.getPlayerByName("late")!!)
        }
        sections.forEachIndexed { i, section ->
            steps += 1 to {
                upkeep -= upkeepOf[i].orEmpty().toSet()
                val start = System.nanoTime()
                clear(level, plot(i))
                log("clear %-60s %8.1f ms", section.name, (System.nanoTime() - start) / 1e6)
            }
            steps += SETTLE to {}
            steps += MEASURED to {
                val left = report("without " + section.name)
                log("COST  %-60s %8.3f ms a tick", section.name, all - left)
                all = left
            }
        }
        steps += 1 to { server.halt(false) }
    }

    // --- Frames ------------------------------------------------------------------------------------------------------

    /** What is in front of the player's eyes (client runs), for [DevBenchmarkClient] to time; null while it changes. */
    @Volatile
    @JvmField
    var scene: String? = null

    /** [scene] once all were shown. */
    const val DONE = "done"

    /** What to look at, one after the other, all from the same place. */
    private val scenes: List<Section> = listOf(
        Section("nothing") { _, _ -> },
        Section("200 machines, steady lights") { level, at -> lit(level, at, com.itszuvalex.itszulib.api.color.ColorMode.SOLID) },
        Section("200 machines, pulsing lights") { level, at -> lit(level, at, com.itszuvalex.itszulib.api.color.ColorMode.PULSE) },
        Section("49 mounts with beams, 147 machines", ::wireless),
        Section("1000 power conduits, 100 machines", ::wired),
        Section("1000 logistics conduits, 200 chips", ::logistics),
        Section("300 computation conduits, 40 machines", ::computation),
        Section("100 crystal clusters, 4 poles", ::decoration),
        Section("9 storage multiblocks, 9 chambers", ::multiblocks),
        Section("25 empty frames") { level, at -> for (i in 0 until 25) FrameMultiblocks.ITEM_VAULT.let { com.itszuvalex.femtocraft.industry.FrameItem.place(level, at.offset(i % 5 * 5, 0, i / 5 * 5), it) } },
        Section("2 lattice pits", ::pits),
        Section("50 mining rigs, their zones marked", ::mining),
        Section("20 field tenders at work, their fields marked", ::farming),
        Section("100 dismantling plates at work") { level, at -> plates(level, at, true) },
        Section("200 vessels, half full") { level, at -> plates(level, at, false) },
        Section("200 drawers, half full") { level, at ->
            for (i in 0 until 200) level.place<com.itszuvalex.femtocraft.arts.DrawersBlockEntity>(at.offset(i % 20, i / 20, 0), ArtsContent.DRAWERS.get())
                .tanks.forEach { it.fill(com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity.TAILINGS, 40) }
        },
    )

    /** Plates with more than enough to do, or vessels (D38). */
    private fun plates(level: ServerLevel, at: BlockPos, working: Boolean) {
        val mesh = com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity.TAILINGS
        if (!working) for (i in 0 until 200) level.place<com.itszuvalex.femtocraft.arts.VesselBlockEntity>(at.offset(i % 20, 0, i / 20 * 2), ArtsContent.VESSEL.get()).tank.fill(mesh, 40)
        else for (i in 0 until 100) level.place<com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity>(at.offset(i % 10 * 2, 0, i / 10 * 2), ArtsContent.PLATE.get()).let {
            it.nanites.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Archive", 20), true)
            it.slot.setSlot(0, IItemStack.of(ItemStack(if (i % 2 == 0) Items.OAK_LOG else Items.REDSTONE, 64)))
            upkeep += {
                for ((kind, n) in it.tank.contents()) it.tank.drain(kind, n)
                it.nanites.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Archive", 20), true)
                it.slot.setSlot(0, IItemStack.of(it.held().copyWithCount(64)))
            }
        }
    }

    private fun lit(level: ServerLevel, at: BlockPos, mode: com.itszuvalex.itszulib.api.color.ColorMode) {
        for (i in 0 until 200) {
            val machine = level.place<IBlockEntity>(at.offset(i % 20 * 2, 0, i / 20 * 3), IndustryContent.NANO_FURNACE.get())
            (machine.getModule(com.itszuvalex.itszulib.api.Modules.COLORABLE, null) as com.itszuvalex.itszulib.api.color.IColorEffectHost)
                .setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(mode, 0xFF30C0FF.toInt(), 0xFFFF4040.toInt()))
        }
    }

    /** A client run: shows [scenes] one at a time, each for [FRAMES] ticks after [SHOW] for the chunks to be drawn. */
    private fun frames(server: MinecraftServer) {
        val player = server.playerList.players.firstOrNull() ?: return
        val level = player.level()
        if (ticks == 0) {
            this.player = player
            level.getChunk(0, 0)
            base = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, BlockPos(0, 0, 0))
            level.gameRules.set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS, false, server)
            level.gameRules.set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME, false, server)
            level.gameRules.set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER, false, server)
            player.setGameMode(GameType.SPECTATOR)
        }
        val at = base.offset(-PLOT / 2, 0, -PLOT / 2)
        player.connection.teleport(base.x + .5, base.y + 14.0, base.z - PLOT / 2 - 10.0, 0f, 35f)
        // The client sees the first scene once it is in the world and its code is warm.
        val now = ticks++ - 200
        if (now < 0) return
        val section = scenes.getOrNull(now / (SHOW + FRAMES))
        when (now % (SHOW + FRAMES)) {
            0 -> {
                scene = null
                upkeep.clear()
                clear(level, at)
                if (section == null) scene = DONE else section.build(level, at)
            }
            SHOW -> scene = section?.name
        }
        // What works has to have something to work with.
        if (now % 20 == 0) upkeep.forEach { it() }
    }

    private fun clear(level: ServerLevel, at: BlockPos) {
        for (x in 0 until PLOT) for (z in 0 until PLOT) for (y in 0..12) at.offset(x, y, z).let { if (!level.getBlockState(it).isAir) level.setBlockAndUpdate(it, Blocks.AIR.defaultBlockState()) }
        level.getEntitiesOfClass(net.minecraft.world.entity.Entity::class.java, net.minecraft.world.phys.AABB(at).inflate(200.0)) { it !is ServerPlayer }.forEach { it.discard() }
    }

    /** Logs what a tick takes: the middle half of them, so that a garbage collection does not count. */
    private fun report(what: String): Double {
        val sorted = times.sorted()
        val mean = sorted.subList(sorted.size / 4, sorted.size * 3 / 4).average() / 1e6
        log("tick  %-70s %8.3f ms (1 in 100: %.3f ms)", what, mean, sorted[sorted.size * 99 / 100] / 1e6)
        return mean
    }

    /** Logs [traffic] as packets in all, or a second if it took [seconds]. */
    private fun sent(traffic: Traffic, name: String, seconds: Double?) {
        val (time, per) = if (seconds == null) 1.0 to "" else seconds to "/s"
        log("sent  %-28s %-50s %8.1f packets%s %9.0f bytes%s (%.0f raw)", name, "IN ALL", traffic.lines.values.sumOf { it.packets } / time, per, traffic.lines.values.sumOf { it.wire } / time, per, traffic.lines.values.sumOf { it.raw } / time)
        for ((what, line) in traffic.lines.entries.sortedByDescending { it.value.wire }.take(8)) {
            log("sent  %-28s %-50s %8.1f packets%s %9.0f bytes%s (%.0f raw)", name, what, line.packets / time, per, line.wire / time, per, line.raw / time)
        }
    }

    /** What one block costs when it joins or splits a large network. */
    private fun spikes(level: ServerLevel) {
        fun time(what: String, run: () -> Unit) {
            val all = List(7) { System.nanoTime().let { t -> run(); (System.nanoTime() - t) / 1e6 } }.sorted()
            log("spike %-60s %8.2f ms (worst %.2f)", what, all[3], all.last())
        }
        for ((name, i, block) in listOf(Triple("power conduit", 1, PowerContent.POWER_CONDUIT.get()), Triple("logistics conduit", 2, LogisticsContent.CONDUIT.get()))) {
            val middle = plot(i).offset(20, 0, 20)
            check(level.getBlockState(middle).`is`(block)) { "no $name at $middle" }
            time("break a $name in the middle and put it back") {
                level.setBlockAndUpdate(middle, Blocks.AIR.defaultBlockState())
                level.setBlockAndUpdate(middle, block.defaultBlockState())
            }
        }
    }

    private fun registries(server: MinecraftServer) {
        // What the configuration phase sends: every synced registry, to a client with and without the same mod files.
        val access = server.registryAccess()
        val known = server.resourceManager.listPacks().flatMap { it.location().knownPackInfo().stream() }.toList().toSet()
        for ((who, packs) in listOf("same mods" to known, "no known packs" to emptySet())) {
            RegistrySynchronization.packRegistries(access.createSerializationContext(NbtOps.INSTANCE), access, packs) { key, entries ->
                val buf = RegistryFriendlyByteBuf(Unpooled.buffer(), access, ConnectionType.NEOFORGE)
                ClientboundRegistryDataPacket.STREAM_CODEC.encode(buf, ClientboundRegistryDataPacket(key, entries))
                if (key.identifier().namespace != "minecraft") log("login registry %-50s (%s) %5d entries %9d bytes raw %9d sent", key.identifier(), who, entries.size, buf.readableBytes(), wire(buf))
            }
        }
    }

    /** Bytes [buf] takes on the wire, compressed as the server does by default. */
    private fun wire(buf: io.netty.buffer.ByteBuf): Int {
        val size = buf.readableBytes()
        if (size < 256) return size + 2
        val bytes = ByteArray(size)
        buf.getBytes(buf.readerIndex(), bytes)
        val deflater = Deflater()
        deflater.setInput(bytes)
        deflater.finish()
        val out = ByteArray(8192)
        var sent = 5
        while (!deflater.finished()) sent += deflater.deflate(out)
        deflater.end()
        return sent
    }

    /** A pretend player whose packets are encoded and counted in [traffic], then thrown away. */
    private fun join(server: MinecraftServer, name: String, traffic: Traffic): ServerPlayer {
        val cookie = CommonListenerCookie(GameProfile(UUID.nameUUIDFromBytes(name.toByteArray()), name), 0, net.minecraft.server.level.ClientInformation.createDefault(), false, ConnectionType.NEOFORGE)
        // A class of its own: NeoForge wants a real player to have been through the configuration phase.
        val player = object : ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation()) {}
        player.setPos(base.center.add(0.0, 1.0, 0.0))
        val codec by lazy { GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(server.registryAccess(), ConnectionType.NEOFORGE)).codec() }
        val connection = object : Connection(PacketFlow.SERVERBOUND) {
            override fun send(packet: Packet<*>, listener: ChannelFutureListener?, flush: Boolean) {
                if (!server.isSameThread) return
                val start = System.nanoTime()
                count(packet)
                traffic.nanos += System.nanoTime() - start
            }

            @Suppress("UNCHECKED_CAST")
            private fun count(packet: Packet<*>) {
                if (packet is BundlePacket<*>) return packet.subPackets().forEach(::count)
                if (packet is ClientboundKeepAlivePacket) player.connection.handleKeepAlive(ServerboundKeepAlivePacket(packet.id))
                val buf = Unpooled.buffer()
                codec.encode(buf, packet as Packet<in ClientGamePacketListener>)
                val what = when (packet) {
                    is ClientboundBlockEntityDataPacket -> "block entity " + BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(packet.type)
                    is ClientboundCustomPayloadPacket -> "payload " + packet.payload().type().id()
                    else -> packet.type().id().toString()
                }
                val line = traffic.lines.getOrPut(what) { Traffic.Line() }
                line.packets++
                line.raw += buf.readableBytes()
                line.wire += wire(buf)
            }
        }
        EmbeddedChannel(connection)
        NetworkRegistry.configureMockConnection(connection)
        server.playerList.placeNewPlayer(connection, player, cookie)
        player.setGameMode(GameType.CREATIVE)
        return player
    }

    // --- What is measured ------------------------------------------------------------------------------------------

    private fun ServerLevel.put(at: BlockPos, block: Block) = setBlockAndUpdate(at, block.defaultBlockState())

    private inline fun <reified T> ServerLevel.place(at: BlockPos, block: Block): T {
        put(at, block)
        return getBlockEntity(at) as T
    }

    private fun crystal(color: Int = 0x3060FF, passive: Float = 5f): ItemStack = ItemStack(PowerContent.POWER_CRYSTAL.get()).also {
        PowerCrystals.set(it, PowerCrystalData("Bench", PowerCrystals.TYPE_SMALL, color, passive, 100.0, 0.0, 500.0, 100000.0))
    }

    private fun work(machine: ProcessingMachineBlockEntity) = machine.inventory.setSlot(0, IItemStack.of(ItemStack(Items.RAW_IRON, 64)))

    private fun wireless(level: ServerLevel, at: BlockPos) {
        for (x in 0 until 7) for (z in 0 until 7) {
            val mount = at.offset(x * 6 + 2, 0, z * 6 + 2)
            level.place<CrystalMountBlockEntity>(mount, PowerContent.CRYSTAL_MOUNT.get()).storage.setSlot(0, IItemStack.of(crystal()))
            level.place<CrystalMachineBlockEntity>(mount.offset(2, 0, 0), PowerContent.CRYSTAL_CHARGING_ARRAY.get()).storage.setSlot(0, IItemStack.of(crystal()))
            level.place<CrystalMachineBlockEntity>(mount.offset(0, 0, 2), PowerContent.CRYSTAL_STORAGE_ARRAY.get()).storage.setSlot(0, IItemStack.of(crystal()))
            work(level.place(mount.offset(2, 0, 2), IndustryContent.NANO_FURNACE.get()))
        }
    }

    /** A comb: a spine along x, a tooth along z at every other x, 1000 blocks in all. */
    private fun comb(level: ServerLevel, at: BlockPos, block: Block) {
        for (x in 0 until 41) level.put(at.offset(x, 0, 0), block)
        for (x in 0 until 41 step 2) for (z in 1..46) level.put(at.offset(x, 0, z), block)
    }

    private fun wired(level: ServerLevel, at: BlockPos) {
        comb(level, at, PowerContent.POWER_CONDUIT.get())
        for (i in 0 until 100) {
            val pos = at.offset((i % 10) * 4, 1, (i / 10) * 4 + 2)
            if (i % 4 == 0) level.place<CrystalMachineBlockEntity>(pos, PowerContent.CRYSTAL_CHARGING_ARRAY.get()).storage.setSlot(0, IItemStack.of(crystal()))
            else work(level.place(pos, IndustryContent.DEMOLISHER.get()))
        }
    }

    /** Groups of four machines around a vessel; half of the infusers never get their microstructure and keep looking for it. */
    private fun progression(level: ServerLevel, at: BlockPos) {
        val mesh = com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity.TAILINGS
        for (i in 0 until 25) {
            val center = at.offset(i % 5 * 9 + 2, 0, i / 5 * 9 + 2)
            val vessel = level.place<com.itszuvalex.femtocraft.arts.VesselBlockEntity>(center, ArtsContent.VESSEL.get())
            val crystallizers = listOf(center.west(), center.east()).map { level.place<com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity>(it, IndustryContent.CRYSTALLIZER.get()) }
            val infusers = listOf(center.north(), center.south()).map { level.place<com.itszuvalex.femtocraft.nanite.NaniteInfuserBlockEntity>(it, com.itszuvalex.femtocraft.nanite.NaniteContent.NANITE_INFUSER.get()) }
            upkeep += {
                vessel.tank.fill(mesh, 64)
                for (be in crystallizers) {
                    be.battery.setStorage(5000.0)
                    be.tank.fill(com.itszuvalex.itszulib.api.adapters.IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000)), true)
                    be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 50), true)
                    be.inventory.setSlot(0, IItemStack.of(ItemStack(Items.IRON_ORE, 64)))
                    be.inventory.setSlot(1, IItemStack.Empty)
                    if (be.core.isEmpty) be.inventory.setSlot(2, IItemStack.of(ItemStack(ArtsContent.MACHINE_CORE.get())))
                }
                infusers.forEachIndexed { n, be ->
                    val ingot = if (n == 0) IndustryContent.RIFTIRON_INGOT_DEVOID else IndustryContent.PHASEMETAL_INGOT_DEVOID
                    be.battery.setStorage(4000.0)
                    for (kind in listOf("Industry", "Energy")) be.naniteTank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack(kind, 16), true)
                    be.inventory.setSlot(0, IItemStack.of(ItemStack(ingot.get(), 64)))
                    be.inventory.setSlot(1, IItemStack.Empty)
                }
            }
        }
    }

    /** An ore at the far end of what each looks through, put back once taken, so that no rig ever rests. */
    private fun mining(level: ServerLevel, at: BlockPos) {
        for (i in 0 until 50) {
            val pos = at.offset(i % 10 * 4, 0, i / 10 * 8)
            com.itszuvalex.femtocraft.industry.FrameMultiblocks.MINING_RIG.formAt(level, pos)
            val be = (level.getBlockEntity(pos) as com.itszuvalex.femtocraft.industry.MiningRigBlockEntity).state()!!
            be.inventory.setSlot(0, IItemStack.of(ItemStack(ArtsContent.MINING_HEAD.get())))
            upkeep += {
                be.battery.setStorage(5000.0)
                be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 50), true)
                for (slot in 1..com.itszuvalex.femtocraft.industry.MiningRigState.OUTPUTS) be.inventory.setSlot(slot, IItemStack.Empty)
                level.setBlock(pos.atY(maxOf(level.minY, pos.y - 40)), net.minecraft.world.level.block.Blocks.IRON_ORE.defaultBlockState(), 2)
            }
        }
    }

    /** Fields that never run dry or out of crops: half ripe wheat, harvested, replanted and tended. */
    private fun farming(level: ServerLevel, at: BlockPos) {
        for (i in 0 until 20) {
            val pos = at.offset(i % 5 * 9 + 4, 1, i / 5 * 9 + 4)
            val plots = BlockPos.betweenClosed(pos.offset(-4, 0, -4), pos.offset(4, 0, 4)).map { it.immutable() }.filter { it != pos }
            for (plot in plots) level.setBlock(plot.below(), net.minecraft.world.level.block.Blocks.FARMLAND.defaultBlockState(), 2)
            level.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState(), 2)
            val wheat = net.minecraft.world.level.block.Blocks.WHEAT as net.minecraft.world.level.block.CropBlock
            for (plot in plots) level.setBlock(plot, wheat.getStateForAge(level.random.nextInt(8)), 2)
            com.itszuvalex.femtocraft.industry.FrameMultiblocks.FIELD_TENDER.formAt(level, pos)
            val be = (level.getBlockEntity(pos) as com.itszuvalex.femtocraft.industry.FieldTenderBlockEntity).state()!!
            upkeep += {
                be.battery.setStorage(5000.0)
                be.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Growth", 50), true)
                for (slot in 0 until be.outputs.size()) be.outputs.setSlot(slot, IItemStack.Empty)
            }
        }
    }

    /** The same with a hill of stone below them to take away. */
    private fun stripMining(level: ServerLevel, at: BlockPos) {
        com.itszuvalex.femtocraft.core.FemtoServerConfig.STRIP_MINING.set(true)
        val top = at.above(STRIPPED)
        // Put back now and then, or there would be nothing left by the time it is measured.
        val fill = { BlockPos.betweenClosed(at, top.offset(40, -1, 36)).forEach { if (level.getBlockState(it).isAir) level.setBlock(it, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2) } }
        fill()
        upkeep += fill
        mining(level, top)
        for (i in 0 until 50) (level.getBlockEntity(top.offset(i % 10 * 4, 0, i / 10 * 8)) as com.itszuvalex.femtocraft.industry.MiningRigBlockEntity).state()!!.toggleStrip()
    }

    /** The worst case: 20 chips always have something to bring and 20 look for room in a wall of drawers that has none. */
    private fun microstructures(level: ServerLevel, at: BlockPos) {
        val mesh = net.minecraft.resources.Identifier.fromNamespaceAndPath(com.itszuvalex.femtocraft.Femtocraft.ID, "mineral_mesh")
        val kind = com.itszuvalex.femtocraft.logistics.MicrostructureChipKind
        for (i in 0 until 200) level.place<com.itszuvalex.femtocraft.arts.DrawersBlockEntity>(at.offset(i % 20, 1 + i / 20, 1), ArtsContent.DRAWERS.get()).tanks.forEach { it.fill(mesh, 64) }
        for (x in 0 until 20) {
            level.put(at.offset(x, 0, 0), LogisticsContent.CONDUIT.get())
            level.place<com.itszuvalex.femtocraft.arts.VesselBlockEntity>(at.offset(x, 0, -1), ArtsContent.VESSEL.get()).tank.fill(mesh, 64)
            level.put(at.offset(x, 1, 0), ArtsContent.DRAWER_PORT.get())
            val conduit = (level.getBlockEntity(at.offset(x, 0, 0)) as ConduitBlockEntity).conduit
            for ((face, direction) in listOf(Direction.NORTH to com.itszuvalex.femtocraft.logistics.ConnectionDirection.INPUT, Direction.UP to com.itszuvalex.femtocraft.logistics.ConnectionDirection.OUTPUT)) {
                val chip = ItemStack(LogisticsContent.MICROSTRUCTURE_CHIP.get())
                val d = kind.defaults(face)
                chip.set(kind.component, d.with(settings = d.settings.copy(direction = direction)))
                conduit.chips[face.get3DDataValue()].setSlot(0, IItemStack.of(chip))
            }
        }
    }

    private fun logistics(level: ServerLevel, at: BlockPos) {
        comb(level, at, LogisticsContent.CONDUIT.get())
        for (i in 0 until 100) {
            val conduit = at.offset((i % 10) * 4, 0, (i / 10) * 4 + 2)
            val chest = level.place<ChestBlockEntity>(conduit.above(), Blocks.CHEST)
            val output = i % 2 == 0
            if (!output) for (slot in 0 until 27) chest.setItem(slot, ItemStack(Items.COBBLESTONE, 64))
            val chips = (level.getBlockEntity(conduit) as ConduitBlockEntity).conduit.chips[Direction.UP.get3DDataValue()]
            val kind = com.itszuvalex.femtocraft.logistics.ItemChipKind
            for (slot in 0 until 2) {
                val chip = ItemStack(LogisticsContent.ITEM_CHIP.get())
                val d = kind.defaults(Direction.UP)
                chip.set(kind.component, d.with(settings = d.settings.copy(direction = if (output) com.itszuvalex.femtocraft.logistics.ConnectionDirection.OUTPUT else com.itszuvalex.femtocraft.logistics.ConnectionDirection.INPUT)))
                chips.setSlot(slot, IItemStack.of(chip))
            }
        }
    }

    private fun computation(level: ServerLevel, at: BlockPos) {
        for (i in 0 until 300) level.put(at.offset(i % 30, 0, (i / 30) * 4), ComputationContent.COMPUTATION_CONDUIT.get())
        for (z in 0..36) if (z % 4 != 0) level.put(at.offset(0, 0, z), ComputationContent.COMPUTATION_CONDUIT.get())
        for (i in 0 until 20) {
            val row = at.offset(0, 0, (i / 2) * 4)
            val mainframe = level.place<MainframeBlockEntity>(row.offset(4 + i % 2 * 8, 0, 1), ComputationContent.MAINFRAME.get())
            mainframe.processors.setSlot(0, IItemStack.of(ItemStack(ComputationContent.MICRO_LOGIC_CORE.get())))
            mainframe.battery.setStorage(MainframeBlockEntity.BATTERY_SIZE)
            val crafter = level.place<com.itszuvalex.femtocraft.industry.AutocrafterBlockEntity>(row.offset(6 + i % 2 * 8, 0, 1), IndustryContent.AUTOCRAFTER.get())
            crafter.inventory.setSlot(com.itszuvalex.femtocraft.industry.Autocrafter.TEMPLATE_SLOT, IItemStack.of(ItemStack(IndustryContent.CRAFTING_TEMPLATE.get())))
            crafter.battery.setStorage(com.itszuvalex.femtocraft.industry.Autocrafter.BATTERY_SIZE)
            val planks = ItemStack(Items.OAK_PLANKS)
            crafter.setGhost(1, planks)
            crafter.setGhost(4, planks)
            crafter.setRecipe()
            upkeep += {
                mainframe.battery.setStorage(MainframeBlockEntity.BATTERY_SIZE)
                crafter.battery.setStorage(com.itszuvalex.femtocraft.industry.Autocrafter.BATTERY_SIZE)
                crafter.outputs.setSlot(0, IItemStack.Empty)
                for (slot in listOf(1, 4)) crafter.holders.setSlot(slot, IItemStack.of(planks.copyWithCount(8)))
            }
        }
    }

    private fun hives(level: ServerLevel, at: BlockPos) {
        val team = ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id
        for (archetype in com.itszuvalex.femtocraft.host.NaniteArchetypes.ALL) archetype.unlockedBy?.let { TechTree.unlock(level.server, team, it) }
        for (x in 0 until 40) for (z in 0 until 40) {
            level.put(at.offset(x, -1, z), Blocks.GRASS_BLOCK)
            if ((x + z) % 3 == 0) level.put(at.offset(x, 0, z), Blocks.POPPY)
        }
        for (i in 0 until 16) {
            val hive = level.place<HiveBlockEntity>(at.offset(i % 4 * 10 + 4, 0, i / 4 * 10 + 4), HiveContent.HIVE.get())
            hive.claim(player.uuid)
            hive.seat(HiveCore.stack(HiveCore(UUID(7, i.toLong()), if (i % 2 == 0) "Growth" else "Fauna")))
            upkeep += {
                if (i % 2 == 0) hive.food.setSlot(0, IItemStack.of(ItemStack(Items.WHEAT, 64)))
                hive.tank.bred.contents().forEach { hive.tank.bred.drain(it, true) }
            }
        }
        repeat(10) { net.minecraft.world.entity.EntityType.COW.spawn(level, at.offset(it * 4, 0, 20), net.minecraft.world.entity.EntitySpawnReason.COMMAND)?.isNoAi = true }
    }

    private fun pits(level: ServerLevel, at: BlockPos) {
        NaniteHost.contact(player)
        TechTree.unlock(level.server, ItszuLib.TEAMS.state.teamOf(player.uuid)!!.id, net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, "nanite_arts"))
        for (i in 0 until 2) {
            val anchor = at.offset(4 + i * 16, 0, 4)
            FrameMultiblocks.LATTICE_PIT.formAt(level, anchor)
            repeat(com.itszuvalex.femtocraft.arts.Gantry.TOP) { com.itszuvalex.femtocraft.arts.Gantry.grow(level, anchor) }
            level.put(anchor.offset(2, 3, 2), ArtsContent.PIT_HEAD.get())
            val clamps = com.itszuvalex.femtocraft.arts.Gantry.CLAMPS.map { level.place<com.itszuvalex.femtocraft.arts.PressureClampBlockEntity>(anchor.offset(it), ArtsContent.CLAMP.get()) }
            val pit = level.getBlockEntity(anchor) as LatticePitBlockEntity
            // One that is filled, and one that waits for what it needs.
            fun start() {
                clamps.forEach { it.battery.setStorage(it.battery.maxStorage()) }
                if (pit.grid() != null) return
                check(pit.start(player, ItemStack(Items.IRON_PICKAXE))) { "the pit does not start" }
                for ((spot, kind) in Grids.CUTTING_EDGE_SOLVED) pit.put(spot, kind)
                pit.push(Grids.SOLVED_PUSH - com.itszuvalex.femtocraft.arts.Grid.CALM)
                pit.fill(CATALYST_SLOT)
                check(pit.run(i == 0)) { "the pit does not run" }
            }
            start()
            upkeep += ::start
        }
    }

    private fun multiblocks(level: ServerLevel, at: BlockPos) {
        for (i in 0 until 9) {
            val anchor = at.offset(i % 3 * 5, 0, i / 3 * 5)
            listOf(FrameMultiblocks.ITEM_VAULT, FrameMultiblocks.FLUID_RESERVOIR, FrameMultiblocks.NANITE_VAULT)[i % 3].formAt(level, anchor)
            // A vault of 200 different things.
            (level.getBlockEntity(anchor) as? com.itszuvalex.femtocraft.logistics.ItemVaultBlockEntity)?.state()?.let { vault ->
                BuiltInRegistries.ITEM.filter { it !== Items.AIR }.take(200).forEachIndexed { slot, item -> vault.storage.setSlot(slot, IItemStack.of(ItemStack(item, minOf(32, item.defaultInstance.maxStackSize)))) }
            }
            (level.getBlockEntity(anchor) as? FluidReservoirBlockEntity)?.state()?.tanks?.fill(IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 50000)), true)
            val chamber = at.offset(i % 3 * 5 + 20, 0, i / 3 * 5)
            (if (i % 2 == 0) FrameMultiblocks.GERMINATION_CHAMBER else FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER).formAt(level, chamber)
        }
    }

    private fun decoration(level: ServerLevel, at: BlockPos) {
        for (i in 0 until 100) level.put(at.offset(i % 10 * 2, 0, i / 10 * 2), com.itszuvalex.femtocraft.worldgen.WorldgenContent.CRYSTAL_CLUSTER.get())
        for (i in 0 until 4) {
            val pole = at.offset(28 + i % 2 * 6, 0, 4 + i / 2 * 6)
            level.put(pole, PowerContent.ATMOSPHERIC_BASE.get())
            for (y in 1..3) level.put(pole.above(y), PowerContent.ATMOSPHERIC_COIL.get())
            level.put(pole.above(4), PowerContent.ATMOSPHERIC_CAPACITOR.get())
        }
    }
}
