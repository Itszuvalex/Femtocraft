package com.itszuvalex.femtocraft.dev

import com.itszuvalex.femtocraft.Femtocraft
import com.itszuvalex.femtocraft.industry.FrameItem
import com.itszuvalex.femtocraft.industry.FrameMultiblocks
import com.itszuvalex.femtocraft.industry.IndustryContent
import com.itszuvalex.femtocraft.logistics.LogisticsContent
import com.itszuvalex.femtocraft.power.CrystalMountBlockEntity
import com.itszuvalex.femtocraft.power.PowerContent
import com.itszuvalex.femtocraft.power.PowerCrystalData
import com.itszuvalex.femtocraft.power.PowerCrystals
import com.itszuvalex.itszulib.api.adapters.IItemStack
import com.itszuvalex.femtocraft.worldgen.WorldgenContent
import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * A stage for checking models without playing: with `-Dfemtocraft.showcase` set (`./gradlew runClient -Pshowcase`),
 * the first player to join is made a spectator, the Femtocraft blocks with OBJ models are built on a platform on the
 * ground at the world's centre, and the camera moves through [VIEWS], logging `SHOWCASE view <i>` at each and
 * `SHOWCASE done` at the end (for screenshots taken from outside the game). The client half hides the HUD (see
 * [DevShowcaseClient]). Dev only.
 */
object DevShowcase {
    @JvmStatic
    val enabled: Boolean get() = System.getProperty("femtocraft.showcase") != null

    /**
     * The first view to show (`-Pshowcase=<n>`), 0 by default.
     */
    private val firstView: Int get() = System.getProperty("femtocraft.showcase")?.toIntOrNull() ?: 0

    /**
     * The stage's origin, on the ground at the world's centre (found when the stage is built). Sections high in open sky
     * were never lit, so a stage there renders black.
     */
    private var BASE = BlockPos(0, 120, 0)
    private const val BUILD_AT = 40
    private const val VIEW_TICKS = 400
    private const val INFUSE_AT = 100

    /**
     * Camera position and the point it looks at, relative to [BASE].
     */
    private val VIEWS = listOf(
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        Vec3(2.5, 2.2, -2.5) to Vec3(2.5, 0.5, 2.5),
        Vec3(2.0, 1.6, 0.2) to Vec3(2.5, 0.7, 2.5),
        Vec3(1.0, 3.5, -3.5) to Vec3(1.5, 0.5, 1.5),
        Vec3(7.5, 2.5, -2.0) to Vec3(7.5, 0.5, 2.5),
        Vec3(15.5, 4.5, -6.0) to Vec3(16.0, 1.5, 1.0),
        Vec3(18.0, 4.0, -3.0) to Vec3(18.0, 2.2, 1.0),
        Vec3(8.0, 2.5, 2.0) to Vec3(9.0, 0.8, 6.0),
        Vec3(12.0, 3.0, 1.0) to Vec3(13.0, -0.5, 3.5),
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        Vec3(16.5, 2.5, 3.0) to Vec3(16.5, 0.5, 6.5),
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        Vec3(17.5, 3.0, -2.5) to Vec3(17.5, 1.5, 1.0),
        Vec3(12.5, 2.5, 4.0) to Vec3(12.5, 0.5, 7.0),
        Vec3(13.0, 3.0, 2.5) to Vec3(14.5, 1.0, 6.5),
        Vec3(16.0, 3.5, 1.0) to Vec3(19.5, 3.0, 7.5),
        Vec3(23.5, 3.0, -3.5) to Vec3(23.5, 1.5, 1.5),
        Vec3(27.0, 5.0, -7.0) to Vec3(27.0, 1.5, 1.5),
        Vec3(25.0, 3.2, -2.2) to Vec3(27.5, 1.2, 1.5),
        Vec3(25.0, 3.2, -2.2) to Vec3(27.5, 1.2, 1.5),
        Vec3(10.5, 2.5, -1.0) to Vec3(10.5, 0.5, 2.0),
        // 22: the storage multiblock items in item frames; 23: one in hand; 24: dropped on the ground
        Vec3(30.0, 1.6, 4.2) to Vec3(30.0, 1.4, 7.0),
        Vec3(30.0, 1.6, 4.2) to Vec3(30.0, 1.6, 7.0),
        Vec3(30.0, 1.9, 4.0) to Vec3(30.0, 0.2, 6.0),
        // 25-28: the channel panel: joined, waiting for a deleted channel, the team's channels, asking before a delete
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        // 29-30: a long list of long names: the scrollbar, then scrolled down
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        Vec3(2.5, 2.0, 9.0) to Vec3(2.5, 0.5, 5.5),
        // 31: the chips shown on a conduit, close up; 32: one chip's own screen
        Vec3(11.6, 1.9, 0.6) to Vec3(11.2, 0.5, 2.5),
        Vec3(11.6, 1.9, 0.6) to Vec3(11.2, 0.5, 2.5),
        // 33: the host screen: the Archive talent tree with talents unlocked
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        // 34: computation conduits between a red and a blue mainframe, blending (D31); 35: close up; 36: the
        // autocrafter's screen with a recipe set; 37: an autocrafter's screen while a recipe is edited
        Vec3(4.5, 3.0, -4.5) to Vec3(4.5, 0.5, -9.5),
        Vec3(4.5, 1.4, -7.6) to Vec3(4.5, 0.5, -9.5),
        Vec3(4.5, 3.0, -4.5) to Vec3(4.5, 0.5, -9.5),
        Vec3(4.5, 3.0, -4.5) to Vec3(4.5, 0.5, -9.5),
        // 38: an autocrafter's colour tab (D32): fading from a picked colour to its crystal's; 39: the machines with
        // their lights set (mainframes pulsing and fading, the autocrafters solid and fading)
        Vec3(4.5, 3.0, -4.5) to Vec3(4.5, 0.5, -9.5),
        Vec3(4.5, 2.6, -4.2) to Vec3(4.5, 0.5, -8.5),
        // 40: the host screen on the Growth hives' tree, with some subjects discovered; 41: Fauna's
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        // 42: hives (D29): Growth studying a wither rose, Fauna a cow, and an Archive core; 43: the Growth hive and
        // an empty one close up, on grass (no gaps in their shells);
        // 44: its screen with the aspects tab; 45: the Archive core's screen, with what could found it
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        Vec3(0.5, 1.7, -17.4) to Vec3(0.5, 0.4, -19.5),
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        // 46: a core shell drawing Archive nanites from the player, beside the hive; 47: its screen
        Vec3(12.0, 1.62, -18.0) to Vec3(9.0, 0.6, -22.0),
        Vec3(12.0, 1.62, -18.0) to Vec3(9.0, 0.6, -22.0),
        // 48: the same in first person: motes near the camera shrink away
        Vec3(12.0, 1.62, -18.0) to Vec3(9.0, 0.6, -22.0),
        // 49: a Growth hive told to skip something and not to feed, with its Skipped tab; 50: an Archive core kept from Growth
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        // 51: a restless Growth hive; 52: its screen, with what the swarm could bring pulsing; 53: after it swarmed, with the core pushed out beside it; 54: its screen
        Vec3(2.6, 1.9, -16.8) to Vec3(1.6, 0.5, -19.5),
        Vec3(2.6, 1.9, -16.8) to Vec3(1.6, 0.5, -19.5),
        Vec3(2.6, 1.9, -16.8) to Vec3(1.6, 0.5, -19.5),
        Vec3(2.6, 1.9, -16.8) to Vec3(1.6, 0.5, -19.5),
        // 55: eating a hive core, with the warning (out of reach of the hives, which would take the click)
        Vec3(2.6, 1.9, -14.5) to Vec3(1.6, 1.4, -19.5),
        // 56: a Nano Furnace's hive tab, linked to an Industry hive; 57: that hive's linked machines
        Vec3(5.0, 3.2, -11.0) to Vec3(5.0, 0.3, -16.5),
        Vec3(5.0, 3.2, -11.0) to Vec3(5.0, 0.3, -16.5),
        // 58: a restless hive whose swarm can be chosen; 59: with a talent chosen; 60: its tree expanded
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        Vec3(5.0, 3.2, -14.0) to Vec3(5.0, 0.3, -19.5),
        // 61: an arc climbing between two charging poles (D22), at night; 62: one of their screens; 63: the horns by day
        Vec3(23.0, 4.0, -13.0) to Vec3(23.0, 3.0, -20.0),
        Vec3(23.0, 4.0, -13.0) to Vec3(23.0, 3.0, -20.0),
        Vec3(22.5, 7.0, -17.0) to Vec3(21.0, 4.9, -19.8),
        // 64: the preview of a germination chamber about to be placed from frames (within a player's reach); 65: turned a quarter; 66: of a packed
        // fluid reservoir; 67: of an item vault where it does not fit; 68: chambers facing north, east, south and west
        Vec3(-0.8, 2.3, -34.0) to Vec3(0.5, -1.0, -30.9),
        Vec3(-0.8, 2.3, -34.0) to Vec3(0.5, -1.0, -30.9),
        Vec3(-0.8, 2.3, -34.0) to Vec3(0.5, -1.0, -30.9),
        Vec3(9.2, 2.3, -34.0) to Vec3(10.5, -1.0, -30.9),
        Vec3(25.0, 6.0, -32.0) to Vec3(25.0, 1.0, -39.0),
        // 69: the power cubes (D33) on conduits, and one of each in other colours; 70: the Nano Cube's screen with its colour tab;
        // 71: the Micro Cube's; 72: both as items, in frames
        Vec3(35.5, 4.5, -17.5) to Vec3(38.5, 1.2, -24.0),
        Vec3(35.5, 4.5, -17.5) to Vec3(38.5, 1.2, -24.0),
        Vec3(35.5, 4.5, -17.5) to Vec3(38.5, 1.2, -24.0),
        Vec3(37.5, 1.6, -18.2) to Vec3(37.5, 1.5, -16.0),
        // 73: the gates between wired and wireless power (D33): a cube's power to a mount and a furnace, and a crystal's to a cube;
        // 74: both close by; 75: the pedestal's screen; 76: both as items, in frames
        Vec3(38.0, 4.5, -30.5) to Vec3(38.0, 0.8, -37.0),
        Vec3(38.0, 2.8, -34.2) to Vec3(38.0, 1.3, -37.0),
        Vec3(38.0, 4.5, -30.5) to Vec3(38.0, 0.8, -37.0),
        Vec3(37.5, 1.6, -18.2) to Vec3(37.5, 1.5, -16.0),
        // 77: choosing what a frame builds; 78: the list scrolled to its end and the last one clicked
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        Vec3(9.0, 4.5, -9.0) to Vec3(9.0, 1.0, 2.0),
        // 79: the Orbital Equalizer (D33) between a cube on wires and a crystal mount, feeding a furnace; 80: its screen; 81: as an item, in a frame
        Vec3(37.0, 3.3, -32.2) to Vec3(37.0, 0.4, -37.0),
        Vec3(37.0, 3.3, -32.2) to Vec3(37.0, 0.4, -37.0),
        Vec3(37.5, 1.6, -18.2) to Vec3(37.5, 1.5, -16.0),
    )

    /** Views apart from the others, by number, so that adding to [VIEWS] does not move them. */
    const val ARTS_VIEW = 80
    private var artsBuilt = false
    private val ARTS_VIEWS = listOf(
        // 80: nanite arts (D30): an integration under way; 81: the plate close up, with something it dissolves and
        // something the team does not know; 82: the table's screen during the run; 83: with the next one ready, showing its risk;
        // 84: an integration bench with an open pickaxe; 85: its screen; 86: a wall of drawers with its port;
        // 87: the open pickaxe's inside floating over the bench, one node looked at; 88: a lattice pit being laid out;
        // 89 and 90 (from further away, with its heads): its run, with things going wrong
        Vec3(5.0, 3.4, -28.5) to Vec3(4.5, 0.6, -33.5),
        Vec3(1.2, 2.2, -30.6) to Vec3(.5, 0.6, -32.5),
        Vec3(5.0, 3.4, -28.5) to Vec3(4.5, 0.6, -33.5),
        Vec3(5.0, 3.4, -28.5) to Vec3(4.5, 0.6, -33.5),
        Vec3(11.8, 3.0, -34.2) to Vec3(9.5, 0.9, -38.5),
        Vec3(11.8, 3.0, -34.2) to Vec3(9.5, 0.9, -38.5),
        Vec3(-1.2, 2.2, -34.6) to Vec3(-.8, 1.3, -39.5),
        Vec3(9.5, 1.7, -35.4) to Vec3(9.5, 2.84, -38.5),
        Vec3(18.5, 3.1, -35.9) to Vec3(18.5, 0.45, -38.5),
        Vec3(18.1, 3.0, -36.6) to Vec3(18.5, 0.75, -40.5),
        Vec3(23.4, 5.4, -30.2) to Vec3(18.7, 2.9, -38.5),
        // 91: a machine core laid out in the pit (D39)
        Vec3(18.5, 2.75, -36.9) to Vec3(18.5, 0.3, -38.6),
    )

    /** Also apart, well clear of the arts views. */
    private const val CORE_VIEW = 91
    const val PROGRESSION_VIEW = 110
    private val PROGRESSION_VIEWS = listOf(
        // 110: the ore line (D37), left to right: plate, vessels, infuser, hive, crystallizer, demolisher, nano furnace; 111: the
        // infuser's screen, short of microstructures; 112: the crystallizer's; 113: the new items, in frames
        Vec3(24.5, 2.9, -46.0) to Vec3(24.5, 0.4, -51.0),
        Vec3(24.5, 2.9, -46.0) to Vec3(24.5, 0.4, -51.0),
        Vec3(24.5, 2.9, -46.0) to Vec3(24.5, 0.4, -51.0),
        Vec3(37.5, 1.6, -18.2) to Vec3(37.5, 1.5, -16.0),
        // 114: dismantling plates at work on a log and on redstone, and vessels (D38)
        Vec3(22.0, 1.8, -60.6) to Vec3(22.0, 0.6, -62.5),
        // 115: microstructures on the move (D40): a vessel, conduits with chips, cartridges and a drawer wall's port; 116: a filtered chip's screen
        Vec3(23.0, 2.3, -60.0) to Vec3(23.0, 0.4, -63.0),
        Vec3(23.0, 2.3, -60.0) to Vec3(23.0, 0.4, -63.0),
        // 117: a mining rig (D41) over ground cut open, ores in it and rock where some were; 118: its screen; 119: strip mining, sped up
        Vec3(27.5, 2.6, -56.6) to Vec3(23.6, .6, -63.0),
        Vec3(27.5, 2.6, -56.6) to Vec3(23.6, .6, -63.0),
        Vec3(30.0, 9.0, -47.5) to Vec3(23.5, -1.0, -62.0),
        // 120: all of a rig's zone, marked out; 121: looking at it, so that the zone shows through the rock
        Vec3(38.0, 10.0, -47.0) to Vec3(23.5, .5, -62.0),
        Vec3(28.0, 2.5, -56.5) to Vec3(23.5, 1.5, -62.5),
        // 122: a field tender (D42) at work among its crops; 123: its screen; 124: all of a large field; 125: an empty field being planted
        Vec3(28.5, 4.2, -56.0) to Vec3(23.2, 1.0, -61.8),
        Vec3(28.5, 4.2, -56.0) to Vec3(23.2, 1.0, -61.8),
        Vec3(34.5, 9.0, -50.5) to Vec3(23.5, 0.0, -61.0),
        Vec3(28.5, 4.2, -56.0) to Vec3(23.2, 1.0, -61.8),
    )

    private fun camera(view: Int): Pair<Vec3, Vec3>? = VIEWS.getOrNull(view) ?: ARTS_VIEWS.getOrNull(view - ARTS_VIEW) ?: PROGRESSION_VIEWS.getOrNull(view - PROGRESSION_VIEW)

    private const val ITEMS_VIEW = 22
    private const val HAND_VIEW = 23
    private const val DROPPED_VIEW = 24
    private const val CHANNELS_VIEW = 25
    private val CHANNEL_BLOCK = BlockPos(2, 0, 6)
    private val CHANNEL_BLOCK_2 = BlockPos(4, 0, 6)

    /** The view being shown, for the client half (screenshots). */
    @Volatile
    @JvmStatic
    var currentView = -1

    /** Ticks into the current view. */
    @Volatile
    @JvmStatic
    var viewTicks = 0

    private const val BARE_FRAMES_VIEW = 6
    private const val FRAMES_VIEW = 9
    private const val SIDE_CONFIG_VIEW = 10
    private const val CODEX_VIEW = 11
    private const val MACHINE_VIEW = 12
    private const val MULTIBLOCK_VIEW = 13
    private const val COMPUTATION_VIEW = 14
    private val MAINFRAME = BlockPos(11, 0, 7)
    private const val LIGHTNING_VIEW = 16
    private const val VAULT_VIEW = 17
    private const val CONDUIT_VIEW = 21

    /** A close look at the chips shown on a conduit, then one chip's own screen. */
    private const val CHIPS_VIEW = 31
    private const val HOST_VIEW = 33
    const val HIVE_TREE_VIEW = 40
    const val AUTOCRAFTER_VIEW = 34

    /** Hives at work and their screens (D29). */
    const val HIVES_VIEW = 42

    /** The client holds use for the end of it ([DevShowcaseClient]). */
    const val EATING_VIEW = 55
    const val CHOOSING_VIEW = 58
    const val LINKS_VIEW = 56
    const val ARCS_VIEW = 61

    /** Multiblocks about to be placed, turned, and placed facing each way. */
    const val PLACING_VIEW = 64

    /** The wired power cubes (D33). */
    const val CUBES_VIEW = 69

    /** The first view of the power gates. */
    const val GATES_VIEW = 73

    /** The frame's multiblock selection, then scrolled down. */
    const val SELECTION_VIEW = 77

    /** The first view of the Orbital Equalizer. */
    const val EQUALIZER_VIEW = 79

    /** The colour tab (D32) and machines with their lights set. */
    const val LIGHTS_VIEW = 38
    private val ITEM_VAULT = BlockPos(22, 0, 0)
    private val POLE = BlockPos(19, 0, 7)
    private val CHAMBER = BlockPos(17, 0, 0)
    private val FURNACE = BlockPos(9, 2, -7)
    private const val MENU_DELAY = 40
    private var hivesBuilt = false
    private val SIDE_CONFIG = BlockPos(16, 0, 6)

    private var player: ServerPlayer? = null
    private var ticks = 0

    fun register() {
        if (!enabled) return
        NeoForge.EVENT_BUS.addListener { e: PlayerEvent.PlayerLoggedInEvent -> if (player == null) start(e.entity as ServerPlayer) }
        NeoForge.EVENT_BUS.addListener { _: ServerTickEvent.Post -> tick() }
    }

    private fun start(p: ServerPlayer) {
        player = p
        ticks = 0
        p.setGameMode(GameType.SPECTATOR)
        val server = p.level().server
        listOf("time set noon", "weather clear").forEach { server.commands.performPrefixedCommand(server.createCommandSourceStack(), it) }
        look(p, 0)
    }

    private fun tick() {
        val p = player ?: return
        ticks++
        val level = p.level() as ServerLevel
        if (ticks == BUILD_AT - 20) {
            BASE = BlockPos(0, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0) + 1, 0)
            look(p, 0)
        }
        if (ticks == BUILD_AT) {
            build(level)
            Femtocraft.LOGGER.info("SHOWCASE built")
        }
        if (ticks < BUILD_AT) return
        building()?.progress = 0
        val view = firstView + (ticks - BUILD_AT) / VIEW_TICKS
        if (view >= PROGRESSION_VIEW) progressionViews(p, level, view, (ticks - BUILD_AT) % VIEW_TICKS)
        else if (view >= ARTS_VIEW) artsViews(p, level, view, (ticks - BUILD_AT) % VIEW_TICKS)
        // The side configuration view opens the demolisher's screen, with its 3D side configuration panel, a
        // little after the view starts (once the client has the block entity).
        // Frames for a multiblock that needs nothing but its frames, whose needs list is empty. They start building a tick
        // after they are placed, so they are held back for two seconds: long enough for the client to draw them.
        if (view == BARE_FRAMES_VIEW && (ticks - BUILD_AT) % VIEW_TICKS in MENU_DELAY..MENU_DELAY + 40) {
            val at = BASE.offset(20, 0, 0)
            if ((ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) FrameItem.place(level, at, FrameMultiblocks.CRYSTAL_FOCUSING_CHAMBER)
            (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.industry.FrameBlockEntity)?.let {
                it.frameState()?.building = false
                it.markDirtyAndSync()
            }
        }
        if (view == SIDE_CONFIG_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY)
            (level.getBlockEntity(BASE.offset(SIDE_CONFIG)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // The Codex view queues research for the player's team, records two Archives and opens the Codex.
        if (view == CODEX_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.closeContainer()
            codex(p, level)
        }
        // The machine view opens a nano furnace's screen: an input slot, an output slot and a power gauge.
        // (Placed first, so the client has its block entity when the menu opens.)
        if (view == MACHINE_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == 1) {
            level.setBlockAndUpdate(BASE.offset(FURNACE), com.itszuvalex.femtocraft.industry.IndustryContent.NANO_FURNACE.get().defaultBlockState())
        }
        if (view == MACHINE_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.closeContainer()
            (level.getBlockEntity(BASE.offset(FURNACE)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // ...and closes it again, so the furnace itself shows in the world (its colour layer behind the base texture).
        if (view == MACHINE_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY + 120) p.closeContainer()
        // The multiblock view opens the germination chamber's screen: its side configuration panel shows the whole
        // structure, with two outer faces of different members configured.
        if (view == MULTIBLOCK_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.closeContainer()
            for ((offset, face) in listOf(BlockPos.ZERO to net.minecraft.core.Direction.NORTH, BlockPos(1, 2, 1) to net.minecraft.core.Direction.UP)) {
                val member = level.getBlockEntity(BASE.offset(CHAMBER).offset(offset)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity
                member?.getModule(com.itszuvalex.itszulib.api.Modules.ITEM_STORAGE_CONFIGURABLE, null)
                    ?.let { com.itszuvalex.femtocraft.industry.ConfiguratorItem.cycle(it, face, false) }
                (member as? com.itszuvalex.itszulib.core.BlockEntityCore)?.markDirtyAndSync()
            }
            (level.getBlockEntity(BASE.offset(CHAMBER)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // The computation view opens the mainframe's screen (it computes for the logistics conduit beside it).
        // The next view closes it again to show the blocks (and the cryo-endothermal stack beside them).
        if (view == COMPUTATION_VIEW + 1 && (ticks - BUILD_AT) % VIEW_TICKS == 1) p.closeContainer()
        if (view == COMPUTATION_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.closeContainer()
            (level.getBlockEntity(BASE.offset(MAINFRAME)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // The vault view opens the item vault's terminal; the next shows the three vaults.
        if (view == VAULT_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            p.closeContainer()
            (level.getBlockEntity(BASE.offset(ITEM_VAULT)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        if (view == VAULT_VIEW + 1 && (ticks - BUILD_AT) % VIEW_TICKS == 1) p.closeContainer()
        // ...then the fluid reservoir's screen.
        if (view == VAULT_VIEW + 3 && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            (level.getBlockEntity(BASE.offset(ITEM_VAULT).offset(4, 0, 0)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // The conduit view opens a logistics conduit holding filtered chips.
        if (view == CONDUIT_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == 1) p.closeContainer()
        if (view == CONDUIT_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            (level.getBlockEntity(BASE.offset(10, 0, 2)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)
                ?.let { p.openMenu(it, it.menuPos()) }
        }
        // The host view makes the player a host whose team researched some technologies, unlocks part of the Archive
        // tree, breeds nanites with it beside talentless ones, and opens the host screen.
        if (view == HOST_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == 1) p.closeContainer()
        if (view == HOST_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) host(p, level)
        if ((view == HIVE_TREE_VIEW || view == HIVE_TREE_VIEW + 1) && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id
            for (subject in listOf("growth/wheat", "growth/carrots", "growth/potatoes", "growth/cactus", "fauna/cow", "fauna/sheep", "fauna/rabbit")) if (team != null) {
                com.itszuvalex.itszulib.team.TeamKnowledge.learn(level.server, team, com.itszuvalex.femtocraft.hive.Discoveries.CATEGORY,
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, subject))
            }
            host(p, level)
        }
        if (view == CHIPS_VIEW && (ticks - BUILD_AT) % VIEW_TICKS == 1) p.closeContainer()
        if (view == CHIPS_VIEW + 1 && (ticks - BUILD_AT) % VIEW_TICKS == MENU_DELAY) {
            (level.getBlockEntity(BASE.offset(11, 0, 2)) as? com.itszuvalex.femtocraft.logistics.ConduitBlockEntity)
                ?.openChipMenu(p, net.minecraft.core.Direction.EAST.get3DDataValue() * com.itszuvalex.femtocraft.logistics.LogisticsConduit.CHIPS_PER_FACE)
        }
        // The lightning view strikes the atmospheric pole every half second (harmless bolts on the capacitor's top).
        if (view == LIGHTNING_VIEW && (ticks - BUILD_AT) % 10 == 5) {
            (level.getBlockEntity(BASE.offset(POLE)) as? com.itszuvalex.femtocraft.power.AtmosphericChargingBaseBlockEntity)?.let { pole ->
                pole.tipPos()?.let { pole.strike(level, it) }
            }
        }
        currentView = view
        viewTicks = (ticks - BUILD_AT) % VIEW_TICKS
        if (view >= ITEMS_VIEW) extraViews(p, level, view, viewTicks)
        if (view >= AUTOCRAFTER_VIEW) autocrafterViews(p, level, view, viewTicks)
        if (view >= HIVES_VIEW) hiveViews(p, level, view, viewTicks)
        if (view >= ARCS_VIEW) arcViews(p, level, view, viewTicks)
        if (view in PLACING_VIEW until CUBES_VIEW && viewTicks == 1) placingViews(p, level, view)
        if (view in GATES_VIEW until SELECTION_VIEW) gateViews(p, level, view, viewTicks)
        if (view in SELECTION_VIEW until EQUALIZER_VIEW && viewTicks == 1) {
            p.closeContainer()
            p.setGameMode(GameType.SPECTATOR)
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, FrameItem.withSelection(net.minecraft.world.item.ItemStack(IndustryContent.FRAME_ITEM.get()), FrameMultiblocks.GERMINATION_CHAMBER.id))
        }
        if (view in SELECTION_VIEW until EQUALIZER_VIEW && viewTicks == MENU_DELAY) FrameItem.openSelection(p)
        if (view in EQUALIZER_VIEW until VIEWS.size) equalizerViews(p, level, view, viewTicks)
        if (view in CUBES_VIEW until GATES_VIEW) cubeViews(p, level, view, viewTicks)
        if ((ticks - BUILD_AT) % VIEW_TICKS != 0) return
        if (camera(view) == null) {
            if (camera(view - 1) != null) Femtocraft.LOGGER.info("SHOWCASE done")
            return
        }
        // The last view also fills the player's nanites, so the HUD shows the nanite gauge sliding in, and hands the
        // player frames for a germination chamber, so the frame preview outlines it where the camera looks.
        if (view == FRAMES_VIEW) {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                FrameItem.withSelection(net.minecraft.world.item.ItemStack(com.itszuvalex.femtocraft.industry.IndustryContent.FRAME_ITEM.get(), 64), FrameMultiblocks.GERMINATION_CHAMBER.id))
            val tank = com.itszuvalex.femtocraft.nanite.PlayerNanites.tank(p)
            tank.fill(com.itszuvalex.femtocraft.nanite.NaniteRegistry.dumb(60), true)
            com.itszuvalex.femtocraft.nanite.PlayerNanites.save(p, tank)
        }
        look(p, view)
        Femtocraft.LOGGER.info("SHOWCASE view {}", view)
    }

    /**
     * The views for the storage multiblock items and the channel panel. Item frames hold the three machine items (and a
     * full item vault), the next view holds one in hand, the next drops them on the ground; then the dev channel
     * block's menu opens on the channel tab, a channel is deleted under it, and the team's channels and a delete
     * confirmation show (the last by the client half).
     */
    private fun extraViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val server = level.server
        fun run(command: String) = server.commands.performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command)
        fun at(x: Int, y: Int, z: Int) = BASE.offset(x, y, z)
        fun stackOf(multi: com.itszuvalex.femtocraft.industry.FrameMultiblock, full: Boolean): net.minecraft.world.item.ItemStack {
            val state = multi.newState() as com.itszuvalex.femtocraft.industry.PackedState
            if (full && state is com.itszuvalex.femtocraft.logistics.ItemVaultState) {
                state.storage.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND, 40)))
                state.storage.setSlot(1, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_INGOT, 12)))
            }
            return com.itszuvalex.femtocraft.industry.PackedMultiblocks.pack(multi, state, level.registryAccess())
        }
        val multis = listOf(FrameMultiblocks.ITEM_VAULT, FrameMultiblocks.FLUID_RESERVOIR, FrameMultiblocks.NANITE_VAULT)
        if (view != HAND_VIEW && view < HIVES_VIEW + 4 && t == 1) p.setGameMode(GameType.SPECTATOR)
        if (view == ITEMS_VIEW && t == 1) {
            for (x in 26..34) for (y in 0..2) level.setBlockAndUpdate(at(x, y, 8), Blocks.SMOOTH_STONE.defaultBlockState())
            val frame = net.minecraft.world.entity.EntityType.ITEM_FRAME
            listOf(multis[0] to false, multis[1] to false, multis[2] to false, multis[0] to true).forEachIndexed { i, (multi, full) ->
                val item = net.minecraft.world.entity.decoration.ItemFrame(level, at(27 + i * 2, 1, 7), net.minecraft.core.Direction.NORTH)
                item.setItem(stackOf(multi, full), false)
                level.addFreshEntity(item)
            }
        }
        if (view == HAND_VIEW && t == 1) {
            p.setGameMode(GameType.CREATIVE)
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stackOf(multis[0], true))
        }
        if (view == DROPPED_VIEW && t == 1) {
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY)
            multis.forEachIndexed { i, multi ->
                val e = net.minecraft.world.entity.item.ItemEntity(level, BASE.x + 28.5 + i * 1.5, BASE.y + 0.3, BASE.z + 6.0, stackOf(multi, i == 0))
                e.setNoPickUpDelay()
                e.setDeltaMovement(0.0, 0.0, 0.0)
                level.addFreshEntity(e)
            }
        }
        // The channel views: two dev channel blocks, a few channels, the first block on "Alpha".
        if (view == CHANNELS_VIEW && t == 1) {
            p.closeContainer()
            level.getEntitiesOfClass(net.minecraft.world.entity.Entity::class.java, net.minecraft.world.phys.AABB(Vec3.atLowerCornerOf(BASE).add(20.0, -2.0, -6.0), Vec3.atLowerCornerOf(BASE).add(40.0, 6.0, 8.0)))
                .filter { it !is ServerPlayer }.forEach { it.discard() }
            val channels = com.itszuvalex.itszulib.ItszuLib.CHANNELS
            for (resource in listOf(com.itszuvalex.itszulib.dev.DevChannelBlockEntity.POWER, com.itszuvalex.itszulib.dev.DevChannelBlockEntity.ITEMS)) {
                com.itszuvalex.itszulib.channel.ChannelResources.register(resource, net.minecraft.network.chat.Component.literal(resource.path.removePrefix("dev_").replaceFirstChar { it.uppercase() }))
            }
            level.setBlockAndUpdate(at(CHANNEL_BLOCK.x, 0, CHANNEL_BLOCK.z), com.itszuvalex.itszulib.dev.DevContent.DEV_CHANNEL_BLOCK.get().defaultBlockState())
            level.setBlockAndUpdate(at(CHANNEL_BLOCK_2.x, 0, CHANNEL_BLOCK_2.z), com.itszuvalex.itszulib.dev.DevContent.DEV_CHANNEL_BLOCK.get().defaultBlockState())
            val power = com.itszuvalex.itszulib.dev.DevChannelBlockEntity.POWER
            val existing = channels.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER).map { it.name }
            for (name in listOf("Alpha", "Beta", "Workshop north", "Far field")) if (name !in existing) channels.create(p.uuid, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER, power, name)
            val alpha = channels.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER).first { it.name == "Alpha" }
            for (pos in listOf(CHANNEL_BLOCK, CHANNEL_BLOCK_2)) {
                (level.getBlockEntity(at(pos.x, 0, pos.z)) as? com.itszuvalex.itszulib.dev.DevChannelBlockEntity)?.channels?.bind(power, p.uuid, alpha)
            }
            if (channels.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.TEAM).none { it.name == "Shared base" }) {
                channels.create(p.uuid, com.itszuvalex.itszulib.channel.ChannelScope.TEAM, power, "Shared base")
            }
        }
        if (view == CHANNELS_VIEW && t == MENU_DELAY) {
            (level.getBlockEntity(at(CHANNEL_BLOCK.x, 0, CHANNEL_BLOCK.z)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)
                ?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        }
        // Delete "Alpha" under the open menu: both blocks are waiting for it.
        if (view == CHANNELS_VIEW + 1 && t == 1) {
            val power = com.itszuvalex.itszulib.dev.DevChannelBlockEntity.POWER
            com.itszuvalex.itszulib.ItszuLib.CHANNELS.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER).firstOrNull { it.name == "Alpha" }
                ?.let { com.itszuvalex.itszulib.ItszuLib.CHANNELS.delete(p.uuid, it.id) }
        }
        // The team's channels.
        if (view == CHANNELS_VIEW + 2 && t == 1) {
            (p.containerMenu as? com.itszuvalex.itszulib.menu.MenuCore)?.channels?.handle(com.itszuvalex.itszulib.menu.MenuChannels.ACTION_SCOPE, 1)
        }
        // More channels than fit, with names too long for a row.
        if (view == CHANNELS_VIEW + 4 && t == 1) {
            val power = com.itszuvalex.itszulib.dev.DevChannelBlockEntity.POWER
            val existing = com.itszuvalex.itszulib.ItszuLib.CHANNELS.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER).map { it.name }
            for (i in 1..14) {
                val name = "Workshop north-east line %02d".format(i)
                if (name !in existing) com.itszuvalex.itszulib.ItszuLib.CHANNELS.create(p.uuid, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER, power, name)
            }
        }
        // Back to the player's own, with a block on "Beta" so the confirmation says it is in use; the client half then asks
        // before deleting the first channel in the list.
        if (view == CHANNELS_VIEW + 3 && t == 1) {
            val power = com.itszuvalex.itszulib.dev.DevChannelBlockEntity.POWER
            com.itszuvalex.itszulib.ItszuLib.CHANNELS.visible(p.uuid, power, com.itszuvalex.itszulib.channel.ChannelScope.PLAYER).firstOrNull { it.name == "Beta" }?.let { beta ->
                (level.getBlockEntity(at(CHANNEL_BLOCK.x, 0, CHANNEL_BLOCK.z)) as? com.itszuvalex.itszulib.dev.DevChannelBlockEntity)?.channels?.bind(power, p.uuid, beta)
            }
            (p.containerMenu as? com.itszuvalex.itszulib.menu.MenuCore)?.channels?.handle(com.itszuvalex.itszulib.menu.MenuChannels.ACTION_SCOPE, 0)
        }
    }

    /**
     * The D31 views: a line of five computation conduits between two mainframes, each the child of a crystal mount of
     * its own colour (red west, blue east), so the conduits blend from red to blue; then an autocrafter's screen with
     * the stick recipe set and some planks buffered, and another's while a recipe is being edited (ghosts).
     */
    private fun autocrafterViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        fun at(x: Int, z: Int) = BASE.offset(x, 0, z)
        val computation = com.itszuvalex.femtocraft.computation.ComputationContent
        val industry = com.itszuvalex.femtocraft.industry.IndustryContent
        fun open(pos: BlockPos) = (level.getBlockEntity(pos) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)
            ?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        if (view == AUTOCRAFTER_VIEW && t == 1) {
            p.closeContainer()
            for (x in -1..9) for (z in -12..-5) {
                level.setBlockAndUpdate(BASE.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState())
                for (y in 0..4) level.setBlockAndUpdate(BASE.offset(x, y, z), Blocks.AIR.defaultBlockState())
            }
            level.setBlockAndUpdate(at(0, -9), PowerContent.CRYSTAL_MOUNT.get().defaultBlockState())
            level.setBlockAndUpdate(at(9, -9), PowerContent.CRYSTAL_MOUNT.get().defaultBlockState())
            mountCrystal(level, at(0, -9), 0xFF3030)
            mountCrystal(level, at(9, -9), 0x3060FF)
            for (x in listOf(1, 8)) {
                level.setBlockAndUpdate(at(x, -9), computation.MAINFRAME.get().defaultBlockState())
                (level.getBlockEntity(at(x, -9)) as? com.itszuvalex.femtocraft.computation.MainframeBlockEntity)
                    ?.processors?.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(computation.MICRO_LOGIC_CORE.get())))
            }
            for (x in 2..7) level.setBlockAndUpdate(at(x, -9), computation.COMPUTATION_CONDUIT.get().defaultBlockState())
            for (x in listOf(3, 6)) {
                level.setBlockAndUpdate(at(x, -7), industry.AUTOCRAFTER.get().defaultBlockState())
                (level.getBlockEntity(at(x, -7)) as? com.itszuvalex.femtocraft.industry.AutocrafterBlockEntity)?.let { be ->
                    be.inventory.setSlot(com.itszuvalex.femtocraft.industry.Autocrafter.TEMPLATE_SLOT, IItemStack.of(net.minecraft.world.item.ItemStack(industry.CRAFTING_TEMPLATE.get())))
                    be.battery.setStorage(com.itszuvalex.femtocraft.industry.Autocrafter.BATTERY_SIZE * 0.6)
                }
            }
            val planks = net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS)
            (level.getBlockEntity(at(3, -7)) as? com.itszuvalex.femtocraft.industry.AutocrafterBlockEntity)?.let { be ->
                be.setGhost(1, planks)
                be.setGhost(4, planks)
                be.setRecipe()
                be.holders.setSlot(1, IItemStack.of(planks.copyWithCount(3)))
                be.holders.setSlot(4, IItemStack.of(planks.copyWithCount(4)))
                be.outputs.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK, 12)))
                be.job.stored = 60.0
            }
            (level.getBlockEntity(at(6, -7)) as? com.itszuvalex.femtocraft.industry.AutocrafterBlockEntity)?.let { be ->
                for (i in 0 until 9) if (i != 4) be.setGhost(i, planks)
                be.holders.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BIRCH_PLANKS, 2)))
            }
        }
        if (view == AUTOCRAFTER_VIEW + 2 && t == MENU_DELAY) open(at(3, -7))
        if (view == AUTOCRAFTER_VIEW + 3 && t == 1) p.closeContainer()
        if (view == AUTOCRAFTER_VIEW + 3 && t == MENU_DELAY) open(at(6, -7))
        if (view == LIGHTS_VIEW && t == 1) {
            p.closeContainer()
            fun lights(pos: BlockPos) = (level.getBlockEntity(pos) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)
                ?.getModule(com.itszuvalex.itszulib.api.Modules.COLORABLE, null) as? com.itszuvalex.itszulib.api.color.IColorEffectHost
            lights(at(3, -7))?.setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(com.itszuvalex.itszulib.api.color.ColorMode.FADE, first = 0xFF40E0A0.toInt(), secondFromSource = true, period = 60))
            lights(at(6, -7))?.setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(com.itszuvalex.itszulib.api.color.ColorMode.SOLID, first = 0xFFFFB020.toInt()))
            lights(at(1, -9))?.setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(com.itszuvalex.itszulib.api.color.ColorMode.PULSE, firstFromSource = true, period = 40))
            lights(at(8, -9))?.setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(com.itszuvalex.itszulib.api.color.ColorMode.FADE, firstFromSource = true, second = 0xFFFF40C0.toInt(), period = 80))
        }
        if (view == LIGHTS_VIEW && t == MENU_DELAY) open(at(3, -7))
        if (view == LIGHTS_VIEW + 1 && t == 1) p.closeContainer()
    }

    /** Three hives claimed by the player, each with a core and fuel and something to study beside it. */
    private fun hiveViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val hives = com.itszuvalex.femtocraft.hive.HiveContent
        fun id(path: String) = net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
        fun hive(x: Int) = BASE.offset(x, 0, -20)
        fun open(pos: BlockPos) = (level.getBlockEntity(pos) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)
            ?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        if (!hivesBuilt && t == 1) {
            hivesBuilt = true
            p.closeContainer()
            val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id ?: return
            com.itszuvalex.itszulib.research.TechTree.unlock(level.server, team, com.itszuvalex.femtocraft.host.NaniteArchetypes.GROWTH.unlockedBy!!)
            for (subject in listOf("growth/wheat", "growth/carrots", "growth/potatoes", "growth/cactus", "fauna/sheep", "fauna/rabbit")) {
                com.itszuvalex.itszulib.team.TeamKnowledge.learn(level.server, team, com.itszuvalex.femtocraft.hive.Discoveries.CATEGORY, id(subject))
            }
            for (x in -3..13) for (z in -24..-14) {
                level.setBlockAndUpdate(BASE.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState())
                for (y in 0..5) level.setBlockAndUpdate(BASE.offset(x, y, z), Blocks.AIR.defaultBlockState())
            }
            val cores = listOf(
                1 to com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID(1, 1), "Growth", listOf(id("growth/quick_harvest")), 1, mapOf(id("growth/wheat") to 3, id("growth/carrots") to 1)),
                5 to com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID(1, 2), "Fauna"),
                9 to com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID(1, 3)),
            )
            for (x in -2..2) for (z in -21..-19) level.setBlockAndUpdate(BASE.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState())
            level.setBlockAndUpdate(hive(-1), hives.HIVE.get().defaultBlockState())
            for ((x, core) in cores) {
                level.setBlockAndUpdate(hive(x), hives.HIVE.get().defaultBlockState())
                (level.getBlockEntity(hive(x)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.let { be ->
                    be.claim(p.uuid)
                    be.seat(com.itszuvalex.femtocraft.hive.HiveCore.stack(core))
                    if (core.archetype == "Growth") be.food.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 24)))
                    if (!core.isUnfounded) be.tank.bred.fill(com.itszuvalex.femtocraft.nanite.NaniteStack(core.archetype, 35), true)
                }
            }
            level.setBlockAndUpdate(BASE.offset(3, -1, -20), Blocks.SOUL_SAND.defaultBlockState())
            level.setBlockAndUpdate(BASE.offset(3, 0, -20), Blocks.WITHER_ROSE.defaultBlockState())
            net.minecraft.world.entity.EntityType.COW.spawn(level, BASE.offset(6, 0, -18), net.minecraft.world.entity.EntitySpawnReason.COMMAND)?.isNoAi = true
        }
        if (view == HIVES_VIEW + 2 && t == MENU_DELAY) open(hive(1))
        if (view == HIVES_VIEW + 3 && t == 1) p.closeContainer()
        if (view == HIVES_VIEW + 3 && t == MENU_DELAY) open(hive(9))
        if (view == HIVES_VIEW + 4 && t == 1) {
            p.closeContainer()
            p.setGameMode(GameType.CREATIVE)
            com.itszuvalex.femtocraft.archive.NaniteHost.contact(p)
            com.itszuvalex.femtocraft.archive.NaniteHost.give(p, 50)
            (level.getBlockEntity(hive(9)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.slot
                ?.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(hives.HIVE_CORE_SHELL.get())))
        }
        if (view == HIVES_VIEW + 5 && t == MENU_DELAY) open(hive(9))
        if (view == HIVES_VIEW + 6 && t == 1) p.closeContainer()
        if (view == HIVES_VIEW + 7 && t == MENU_DELAY) {
            val be = level.getBlockEntity(hive(1)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity
            be?.toggleFeeds()
            open(hive(1))
        }
        // Once it has something to skip.
        if (view == HIVES_VIEW + 7 && t == 180) (level.getBlockEntity(hive(1)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.let { be -> be.study?.subject?.let(be::skip) }
        if (view == HIVES_VIEW + 8 && t == 1) p.closeContainer()
        if (view == HIVES_VIEW + 8 && t == MENU_DELAY) {
            val be = level.getBlockEntity(hive(9)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity
            be?.slot?.setSlot(0, IItemStack.of(com.itszuvalex.femtocraft.hive.HiveCore.stack(com.itszuvalex.femtocraft.hive.HiveCore.fresh())))
            be?.toggleKind("Growth")
            open(hive(9))
        }
        val swarming = level.getBlockEntity(hive(1)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity
        if (view == HIVES_VIEW + 9 && t == 1) p.closeContainer()
        if (view == HIVES_VIEW + 10 && t == MENU_DELAY) open(hive(1))
        if (view == HIVES_VIEW + 11 && t == 1) {
            p.closeContainer()
            swarming?.hastenSwarm(level)
        }
        if (view == HIVES_VIEW + 12 && t == MENU_DELAY) open(hive(1))
        if (view == LINKS_VIEW && t == 1) linkedMachines(p, level)
        if (view == LINKS_VIEW && t == MENU_DELAY) open(BASE.offset(2, 0, -16))
        if (view == LINKS_VIEW + 1 && t == 1) p.closeContainer()
        if (view == LINKS_VIEW + 1 && t == MENU_DELAY) open(BASE.offset(5, 0, -17))
        if (view == CHOOSING_VIEW && t == 1) p.closeContainer()
        if (view == CHOOSING_VIEW && t == MENU_DELAY) {
            // The Fauna hive has not swarmed yet; it gets more to choose from.
            val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id ?: return
            com.itszuvalex.itszulib.research.TechTree.unlock(level.server, team, com.itszuvalex.femtocraft.hive.Swarms.GUIDED)
            for (subject in com.itszuvalex.femtocraft.hive.HiveSubjects.REGISTRY.of(level.registryAccess()).all.keys.filter { it.path.startsWith("fauna/") }) {
                com.itszuvalex.itszulib.team.TeamKnowledge.learn(level.server, team, com.itszuvalex.femtocraft.hive.Discoveries.CATEGORY, subject)
            }
            (level.getBlockEntity(hive(5)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.food?.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BEEF, 16)))
            open(hive(5))
        }
        if (view == CHOOSING_VIEW + 1 && t == MENU_DELAY) (level.getBlockEntity(hive(5)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.let { be ->
            com.itszuvalex.femtocraft.host.Talents.of(level.registryAccess()).inArchetype("Fauna").keys.sorted().any(be::choose)
        }
        if (view == EATING_VIEW && t == 1) {
            p.closeContainer()
            p.setGameMode(GameType.SURVIVAL)
            com.itszuvalex.femtocraft.archive.NaniteHost.contact(p)
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, com.itszuvalex.femtocraft.hive.HiveCore.stack(com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID(1, 4), "Growth", listOf(id("growth/quick_harvest")), 1)))
        }
    }

    /** Two Industry hives, one of them with talents, and five furnaces with nanites around it. */
    private fun linkedMachines(p: ServerPlayer, level: ServerLevel) {
        fun id(path: String) = net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
        p.closeContainer()
        for ((at, talents) in listOf(BASE.offset(5, 0, -17) to listOf("industry/hot_forge", "industry/true_bearings"), BASE.offset(12, 0, -16) to emptyList())) {
            level.setBlockAndUpdate(at, com.itszuvalex.femtocraft.hive.HiveContent.HIVE.get().defaultBlockState())
            val hive = level.getBlockEntity(at) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity ?: continue
            hive.claim(p.uuid)
            hive.seat(com.itszuvalex.femtocraft.hive.HiveCore.stack(com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID.randomUUID(), "Industry", talents.map(::id), talents.size)))
            hive.step(level)
        }
        com.itszuvalex.femtocraft.nanite.PlayerNanites.tank(p).let {
            it.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 14), true)
            com.itszuvalex.femtocraft.nanite.PlayerNanites.save(p, it)
        }
        for (x in listOf(2, 3, 7, 8, 10)) {
            val at = BASE.offset(x, 0, -16)
            level.setBlockAndUpdate(at, com.itszuvalex.femtocraft.industry.IndustryContent.NANO_FURNACE.get().defaultBlockState())
            val furnace = level.getBlockEntity(at) as? com.itszuvalex.femtocraft.industry.NanoFurnaceBlockEntity ?: continue
            furnace.hiveLinks.claim(p.uuid)
            furnace.boost.tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 12), true)
            furnace.battery.setStorage(4000.0)
            furnace.inventory.setSlot(0, IItemStack.of(net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.RAW_IRON, 32)))
            furnace.hiveLinks.look()
        }
    }

    /** Two horned poles of different heights, five blocks apart, arcing all the time. */
    private fun arcViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val poles = listOf(BASE.offset(20, 0, -20) to 3, BASE.offset(25, 0, -20) to 4)
        if (view == ARCS_VIEW && t == 1) {
            p.closeContainer()
            level.server.commands.performPrefixedCommand(level.server.createCommandSourceStack(), "time set midnight")
            for ((at, coils) in poles) {
                for (y in 0..8) level.setBlockAndUpdate(at.above(y), Blocks.AIR.defaultBlockState())
                level.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState())
                level.setBlockAndUpdate(at, PowerContent.ATMOSPHERIC_BASE.get().defaultBlockState())
                for (y in 1..coils) level.setBlockAndUpdate(at.above(y), PowerContent.ATMOSPHERIC_COIL.get().defaultBlockState())
                level.setBlockAndUpdate(at.above(coils + 1), PowerContent.ATMOSPHERIC_CAPACITOR.get().defaultBlockState())
                level.setBlockAndUpdate(at.above(coils + 2), PowerContent.ATMOSPHERIC_HORN.get().defaultBlockState())
            }
        }
        if (view == ARCS_VIEW + 2 && t == 1) {
            p.closeContainer()
            level.server.commands.performPrefixedCommand(level.server.createCommandSourceStack(), "time set noon")
        }
        val (a, b) = poles.map { level.getBlockEntity(it.first) as? com.itszuvalex.femtocraft.power.AtmosphericChargingBaseBlockEntity }
        if (t > 20 && a != null && b != null && a.arc == null && b.arc == null) a.startArc(level, b)
        if (view == ARCS_VIEW + 1 && t == MENU_DELAY) a?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
    }

    private fun host(p: ServerPlayer, level: ServerLevel) {
        com.itszuvalex.femtocraft.archive.NaniteHost.contact(p)
        val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id ?: return
        val techs = com.itszuvalex.itszulib.research.TechTree.of(level.registryAccess())
        techs.inTree(com.itszuvalex.femtocraft.archive.ArchiveContent.TREE).filterValues { !it.unlockedByDefault }.keys.sorted().take(14)
            .forEach { com.itszuvalex.itszulib.research.TechTree.unlock(level.server, team, it) }
        for (path in listOf("deep_reservoir", "quickened_breeding", "dense_thought", "flash_of_insight")) {
            com.itszuvalex.femtocraft.host.HostStrains.unlock(p, net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, "archive/$path"))
        }
        com.itszuvalex.femtocraft.archive.NaniteHost.draw(p, 4)
        com.itszuvalex.femtocraft.archive.NaniteHost.give(p, 6)
        com.itszuvalex.femtocraft.core.FemtoNetwork.openScreen(p, com.itszuvalex.femtocraft.host.HostMenu.SCREEN)
    }

    private fun codex(p: ServerPlayer, level: ServerLevel) {
        val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id ?: return
        val tech = { path: String -> net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, path) }
        com.itszuvalex.itszulib.research.TechTree.queue(level.server, team, tech("machining"))
        com.itszuvalex.itszulib.research.TechTree.queue(level.server, team, tech("basic_circuits"))
        com.itszuvalex.itszulib.research.TechTree.focus(level.server, team, com.itszuvalex.femtocraft.archive.ArchiveContent.TREE)
            ?.let { com.itszuvalex.itszulib.research.TechTree.addProgress(level.server, team, it, 12) }
        val archive = { x: Int, status: com.itszuvalex.femtocraft.archive.ArchiveStatus ->
            com.itszuvalex.femtocraft.archive.ArchiveRegistry.report(
                com.itszuvalex.femtocraft.archive.ArchiveRecord(net.minecraft.core.GlobalPos.of(level.dimension(), BASE.offset(x, 0, 12)), p.uuid, status))
        }
        archive(0, com.itszuvalex.femtocraft.archive.ArchiveStatus.RESEARCHING)
        archive(6, com.itszuvalex.femtocraft.archive.ArchiveStatus.NO_HOST)
        com.itszuvalex.femtocraft.archive.CodexItem.open(p)
    }

    /** What the player holds while the placement previews are looked at, and the chambers of the last view. */
    private fun placingViews(p: ServerPlayer, level: ServerLevel, view: Int) {
        p.closeContainer()
        p.setGameMode(GameType.CREATIVE)
        p.abilities.flying = true
        p.onUpdateAbilities()
        val stack = when (view) {
            PLACING_VIEW, PLACING_VIEW + 1 ->
                FrameItem.withSelection(net.minecraft.world.item.ItemStack(com.itszuvalex.femtocraft.industry.IndustryContent.FRAME_ITEM.get(), 64), FrameMultiblocks.GERMINATION_CHAMBER.id)
            PLACING_VIEW + 2 -> net.minecraft.world.item.ItemStack(LogisticsContent.FLUID_RESERVOIR_ITEM.get())
            PLACING_VIEW + 3 -> net.minecraft.world.item.ItemStack(LogisticsContent.ITEM_VAULT_ITEM.get())
            else -> net.minecraft.world.item.ItemStack.EMPTY
        }
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack)
        com.itszuvalex.femtocraft.industry.MultiblockPlacement.setTurns(p, if (view == PLACING_VIEW + 1) 1 else 0)
        if (view == PLACING_VIEW + 3) level.setBlockAndUpdate(BASE.offset(12, 0, -31), Blocks.STONE.defaultBlockState())
        if (view == PLACING_VIEW + 4) listOf(net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST)
            .forEachIndexed { i, facing -> FrameMultiblocks.GERMINATION_CHAMBER.formAt(level, BASE.offset(20 + i * 3, -1, -40), facing) }
    }

    /** A Nano Cube and Micro Cubes in their first colours, joined by conduits, and one of each recoloured. */
    private fun cubeViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val nano = BASE.offset(35, 0, -26)
        val nano2 = BASE.offset(41, 0, -26)
        val micro = BASE.offset(33, 0, -22)
        val micro2 = BASE.offset(39, 0, -22)
        fun module(at: BlockPos) = level.getBlockEntity(at) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity
        if (view == CUBES_VIEW && t == 1) {
            p.closeContainer()
            p.setGameMode(GameType.SPECTATOR)
            p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY)
            for (x in 31..46) for (z in -28..-14) for (y in -1..5) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
            for (at in listOf(nano, nano2)) FrameMultiblocks.NANO_CUBE.formAt(level, at)
            for (at in listOf(micro, micro2, micro.above())) level.setBlockAndUpdate(at, PowerContent.MICRO_CUBE.get().defaultBlockState())
            for (at in listOf(micro.north(), micro.north(2), micro.north(2).east(), micro.east(), micro.east(2), micro2.west(), micro2.west(2), micro2.west(3))) {
                level.setBlockAndUpdate(at, PowerContent.POWER_CONDUIT.get().defaultBlockState())
            }
            (module(nano) as com.itszuvalex.femtocraft.power.PowerCube).battery.setStorage(3_210_000.0)
            (module(micro) as com.itszuvalex.femtocraft.power.PowerCube).battery.setStorage(20_000.0)
            fun lights(at: BlockPos, effect: com.itszuvalex.itszulib.api.color.ColorEffect) =
                (module(at)?.getModule(com.itszuvalex.itszulib.api.Modules.COLORABLE, null) as? com.itszuvalex.itszulib.api.color.IColorEffectHost)?.setEffect(effect)
            // The second cube's colour is set through its far corner.
            lights(nano2.offset(2, 2, 2), com.itszuvalex.itszulib.api.color.ColorEffect(first = 0xFFFF7A20.toInt()))
            lights(micro2, com.itszuvalex.itszulib.api.color.ColorEffect(first = 0xFFFF40C0.toInt()))
        }
        fun open(at: BlockPos) = module(at)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        if (view == CUBES_VIEW + 1 && t == MENU_DELAY) open(nano)
        if (view == CUBES_VIEW + 2 && t == 1) p.closeContainer()
        if (view == CUBES_VIEW + 2 && t == MENU_DELAY) open(micro)
        if (view == CUBES_VIEW + 3 && t == 1) {
            p.closeContainer()
            framed(level, listOf(PowerContent.MICRO_CUBE.get().asItem(), PowerContent.NANO_CUBE_ITEM.get()))
        }
    }

    /** Two items in frames on a wall. */
    private fun framed(level: ServerLevel, items: List<net.minecraft.world.item.Item>) {
        for (x in 35..40) for (y in 0..2) level.setBlockAndUpdate(BASE.offset(x, y, -15), Blocks.SMOOTH_STONE.defaultBlockState())
        for ((i, item) in items.withIndex()) {
            val frame = net.minecraft.world.entity.decoration.ItemFrame(level, BASE.offset(36 + i * 2, 1, -16), net.minecraft.core.Direction.NORTH)
            frame.setItem(net.minecraft.world.item.ItemStack(item), false)
            level.addFreshEntity(frame)
        }
    }

    /** A Power Pedestal and a Power Sink on conduits from a Micro Cube each, with a crystal mount and a furnace near them. */
    private fun gateViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val pedestal = BASE.offset(36, 1, -37)
        val sink = BASE.offset(39, 1, -37)
        fun module(at: BlockPos) = level.getBlockEntity(at) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity
        if (t != 1 && !(view == GATES_VIEW + 2 && t == MENU_DELAY)) return
        if (t == 1) p.closeContainer()
        when (view) {
            GATES_VIEW -> {
                p.setGameMode(GameType.SPECTATOR)
                for (x in 31..46) for (z in -42..-29) for (y in -1..5) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
                for (at in listOf(pedestal.below(), pedestal.below().west(), sink.below(), sink.below().east())) level.setBlockAndUpdate(at, PowerContent.POWER_CONDUIT.get().defaultBlockState())
                val full = pedestal.below().west(2)
                for (at in listOf(full, sink.below().east(2))) level.setBlockAndUpdate(at, PowerContent.MICRO_CUBE.get().defaultBlockState())
                level.setBlockAndUpdate(pedestal, PowerContent.POWER_PEDESTAL.get().defaultBlockState())
                level.setBlockAndUpdate(sink, PowerContent.POWER_SINK.get().defaultBlockState())
                (module(full) as com.itszuvalex.femtocraft.power.PowerCube).battery.setStorage(40_000.0)
                (module(sink)?.getModule(com.itszuvalex.itszulib.api.Modules.COLORABLE, null) as? com.itszuvalex.itszulib.api.color.IColorEffectHost)
                    ?.setEffect(com.itszuvalex.itszulib.api.color.ColorEffect(first = 0xFFFF7A20.toInt()))
                level.setBlockAndUpdate(BASE.offset(37, 0, -40), PowerContent.CRYSTAL_MOUNT.get().defaultBlockState())
                mountCrystal(level, BASE.offset(37, 0, -40), 0xFF40C0)
                level.setBlockAndUpdate(BASE.offset(34, 0, -35), com.itszuvalex.femtocraft.industry.IndustryContent.NANO_FURNACE.get().defaultBlockState())
            }
            GATES_VIEW + 2 -> if (t == MENU_DELAY) module(pedestal)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
            GATES_VIEW + 3 -> framed(level, listOf(PowerContent.POWER_PEDESTAL.get().asItem(), PowerContent.POWER_SINK.get().asItem()))
        }
    }

    /** An Orbital Equalizer on a conduit from a Micro Cube, with a crystal mount and a furnace near it. */
    private fun equalizerViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val at = BASE.offset(37, 0, -37)
        fun module(at: BlockPos) = level.getBlockEntity(at) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity
        if (t == 1) p.closeContainer()
        if (view == EQUALIZER_VIEW && t == 1) {
            p.setGameMode(GameType.SPECTATOR)
            for (x in 31..46) for (z in -42..-29) for (y in -1..5) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
            level.setBlockAndUpdate(at.west(), PowerContent.POWER_CONDUIT.get().defaultBlockState())
            level.setBlockAndUpdate(at.west(2), PowerContent.MICRO_CUBE.get().defaultBlockState())
            level.setBlockAndUpdate(at, PowerContent.ORBITAL_EQUALIZER.get().defaultBlockState())
            (module(at.west(2)) as com.itszuvalex.femtocraft.power.PowerCube).battery.setStorage(40_000.0)
            (module(at) as com.itszuvalex.femtocraft.power.OrbitalEqualizerBlockEntity).battery.setStorage(com.itszuvalex.femtocraft.power.OrbitalEqualizerBlockEntity.TARGET)
            level.setBlockAndUpdate(at.offset(2, 0, -3), PowerContent.CRYSTAL_MOUNT.get().defaultBlockState())
            mountCrystal(level, at.offset(2, 0, -3), 0xFF40C0)
            level.setBlockAndUpdate(at.offset(3, 0, 0), com.itszuvalex.femtocraft.industry.IndustryContent.NANO_FURNACE.get().defaultBlockState())
        }
        if (view == EQUALIZER_VIEW + 1 && t == MENU_DELAY) module(at)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        if (view == EQUALIZER_VIEW + 2 && t == 1) framed(level, listOf(PowerContent.ORBITAL_EQUALIZER.get().asItem()))
    }

    private fun look(p: ServerPlayer, view: Int) {
        val (eye, target) = camera(view) ?: return
        val from = Vec3.atLowerCornerOf(BASE).add(eye)
        val to = Vec3.atLowerCornerOf(BASE).add(target)
        val d = to.subtract(from)
        val yaw = Math.toDegrees(atan2(-d.x, d.z)).toFloat()
        val pitch = (-Math.toDegrees(atan2(d.y, sqrt(d.x * d.x + d.z * d.z)))).toFloat()
        p.teleportTo(p.level() as ServerLevel, from.x, from.y - p.eyeHeight, from.z, setOf(), yaw, pitch, true)
    }

    private fun building(): com.itszuvalex.femtocraft.industry.FrameState? =
        (player?.level()?.getBlockEntity(BASE.offset(10, 0, 5)) as? com.itszuvalex.femtocraft.industry.FrameBlockEntity)?.frameState()

    /** Both sides of the mod making each other's parts (DECISIONS D37). */
    private fun progressionViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val industry = com.itszuvalex.femtocraft.industry.IndustryContent
        val arts = com.itszuvalex.femtocraft.arts.ArtsContent
        fun at(x: Int) = BASE.offset(x, 0, -51)
        fun stack(item: net.minecraft.world.level.ItemLike, n: Int = 1) = IItemStack.of(net.minecraft.world.item.ItemStack(item, n))
        fun nanites(n: Int) = com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", n)
        fun infuser() = level.getBlockEntity(at(23)) as? com.itszuvalex.femtocraft.nanite.NaniteInfuserBlockEntity
        fun crystallizer() = level.getBlockEntity(at(26)) as? com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity
        val mesh = com.itszuvalex.femtocraft.industry.CrystallizerBlockEntity.TAILINGS
        fun vessel() = level.getBlockEntity(at(22)) as? com.itszuvalex.femtocraft.arts.VesselBlockEntity
        if (t == 1) p.closeContainer()
        if (view == PROGRESSION_VIEW && t == 1) {
            p.setGameMode(GameType.SPECTATOR)
            for (x in 18..31) for (z in -54..-43) for (y in -1..5) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
            val south = net.minecraft.core.Direction.SOUTH
            fun machine(x: Int, block: net.minecraft.world.level.block.Block) = level.setBlockAndUpdate(at(x), block.defaultBlockState().setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, south))
            level.setBlockAndUpdate(at(20), arts.PLATE.get().defaultBlockState())
            (level.getBlockEntity(at(20)) as? com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity)?.let { it.ownership.claim(p.uuid); it.nanites.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Archive", 20), true) }
            level.setBlockAndUpdate(at(22), arts.VESSEL.get().defaultBlockState())
            vessel()?.tank?.fill(mesh, 12)
            level.setBlockAndUpdate(at(24), com.itszuvalex.femtocraft.hive.HiveContent.HIVE.get().defaultBlockState())
            (level.getBlockEntity(at(24)) as? com.itszuvalex.femtocraft.hive.HiveBlockEntity)?.let { hive ->
                hive.claim(p.uuid)
                hive.seat(com.itszuvalex.femtocraft.hive.HiveCore.stack(com.itszuvalex.femtocraft.hive.HiveCore(java.util.UUID.randomUUID(), "Industry")))
            }
            machine(23, com.itszuvalex.femtocraft.nanite.NaniteContent.NANITE_INFUSER.get())
            machine(26, industry.CRYSTALLIZER.get())
            machine(27, industry.DEMOLISHER.get())
            machine(28, industry.NANO_FURNACE.get())
            infuser()?.let { it.battery.setStorage(4000.0); it.naniteTank.fill(nanites(9), true); it.inventory.setSlot(0, stack(industry.RIFTIRON_INGOT_DEVOID.get(), 8)) }
            crystallizer()?.let { be ->
                be.hiveLinks.claim(p.uuid)
                be.battery.setStorage(4200.0)
                be.boost.tank.fill(nanites(12), true)
                be.tank.fill(com.itszuvalex.itszulib.api.adapters.IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 3000)), true)
                be.inventory.setSlot(0, stack(net.minecraft.world.item.Items.IRON_ORE, 16))
                be.inventory.setSlot(1, stack(industry.IRON_ORE_CRYSTAL.get(), 6))
                be.inventory.setSlot(2, IItemStack.of(com.itszuvalex.femtocraft.arts.Weaves.added(net.minecraft.world.item.ItemStack(arts.MACHINE_CORE.get()), com.itszuvalex.femtocraft.arts.MachineCores.QUICK.id)))
            }
            level.setBlockAndUpdate(at(27).above(), PowerContent.CRYSTAL_MOUNT.get().defaultBlockState())
            mountCrystal(level, at(27).above(), 0x40C0FF)
        }
        fun open(pos: BlockPos) = (level.getBlockEntity(pos) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity)?.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        if (view == PROGRESSION_VIEW + 1 && t == 1) vessel()?.tank?.let { it.drain(mesh, it[mesh]) }
        if (view == PROGRESSION_VIEW + 1 && t == MENU_DELAY) {
            // The job under way is done, so that it waits for the next.
            level.removeBlock(at(23), false)
            level.setBlockAndUpdate(at(23), com.itszuvalex.femtocraft.nanite.NaniteContent.NANITE_INFUSER.get().defaultBlockState().setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, net.minecraft.core.Direction.SOUTH))
            infuser()?.let { it.battery.setStorage(3000.0); it.naniteTank.fill(nanites(9), true); it.inventory.setSlot(0, stack(industry.RIFTIRON_INGOT_DEVOID.get(), 8)); it.inventory.setSlot(1, stack(industry.RIFTIRON_INGOT_ACTIVATED.get(), 3)) }
        }
        if (view == PROGRESSION_VIEW + 1 && t == MENU_DELAY + 10) open(at(23))
        if (view == PROGRESSION_VIEW + 2 && t == 1) crystallizer()?.battery?.setStorage(4200.0)
        if (view == PROGRESSION_VIEW + 2 && t == MENU_DELAY) open(at(26))
        if (view == PROGRESSION_VIEW + 4 && t == 1) {
            for (x in 12..34) for (z in -72..-56) for (y in -1..6) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
            p.setGameMode(GameType.SPECTATOR)
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(BASE.offset(20, 0, -63)).inflate(16.0)).forEach { it.discard() }
            for (x in 20..21) level.setBlockAndUpdate(BASE.offset(x, 0, -63), arts.PLATE.get().defaultBlockState())
            for ((x, kind, n) in listOf(Triple(22, "gel_matrix", 40), Triple(23, "conductive_filaments", 22))) {
                val at = BASE.offset(x, 0, -63)
                level.setBlockAndUpdate(at, arts.VESSEL.get().defaultBlockState())
                (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.arts.VesselBlockEntity)?.tank?.fill(net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, kind), n)
            }
        }
        if (view == PROGRESSION_VIEW + 4 && t == 140) for ((x, item) in listOf(20 to net.minecraft.world.item.Items.OAK_LOG, 21 to net.minecraft.world.item.Items.REDSTONE))
            (level.getBlockEntity(BASE.offset(x, 0, -63)) as? com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity)?.let {
                it.nanites.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Archive", 20), true)
                it.slot.setSlot(0, stack(item, 16))
            }
        if (view in PROGRESSION_VIEW + 5..PROGRESSION_VIEW + 6) {
            fun kind(path: String) = net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
            fun cartridge(path: String, n: Int) = com.itszuvalex.femtocraft.arts.CartridgeItem.with(net.minecraft.world.item.ItemStack(arts.CARTRIDGE.get()), kind(path), n)
            val conduits = (21..24).map { BASE.offset(it, 0, -63) }
            if (t == 1) {
                for (x in 12..34) for (z in -72..-56) for (y in -1..6) level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0) Blocks.SMOOTH_STONE else Blocks.AIR).defaultBlockState())
                p.setGameMode(GameType.CREATIVE)
                p.abilities.flying = true
                p.onUpdateAbilities()
                level.setBlockAndUpdate(BASE.offset(20, 0, -63), arts.VESSEL.get().defaultBlockState())
                (level.getBlockEntity(BASE.offset(20, 0, -63)) as? com.itszuvalex.femtocraft.arts.VesselBlockEntity)?.tank?.fill(kind("mineral_mesh"), 64)
                conduits.forEach { level.setBlockAndUpdate(it, com.itszuvalex.femtocraft.logistics.LogisticsContent.CONDUIT.get().defaultBlockState()) }
                level.setBlockAndUpdate(BASE.offset(25, 0, -63), arts.DRAWER_PORT.get().defaultBlockState())
                for ((y, x) in listOf(0 to 26, 1 to 25, 1 to 26)) level.setBlockAndUpdate(BASE.offset(x, y, -63), arts.DRAWERS.get().defaultBlockState().setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, net.minecraft.core.Direction.SOUTH))
                for ((x, y, z, path, n) in listOf(listOf(22, 0, -62, "capillaries", 36), listOf(23, 0, -62, "gel_matrix", 20), listOf(23, 1, -63, "mineral_mesh", 4))) {
                    val at = BASE.offset(x as Int, y as Int, z as Int)
                    level.setBlockAndUpdate(at, arts.CARTRIDGE.get().defaultBlockState())
                    (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.arts.CartridgeBlockEntity)?.tank?.fill(kind(path as String), n as Int)
                }
                listOf(net.minecraft.world.item.ItemStack(arts.CARTRIDGE.get(), 4), cartridge("mineral_mesh", 36), cartridge("gel_matrix", 12), cartridge("conductive_filaments", 36),
                    net.minecraft.world.item.ItemStack(com.itszuvalex.femtocraft.logistics.LogisticsContent.MICROSTRUCTURE_CHIP.get(), 8)).forEachIndexed { i, s -> p.inventory.setItem(i, s) }
                p.inventory.setSelectedSlot(1)
            }
            val chips = com.itszuvalex.femtocraft.logistics.MicrostructureChipKind
            fun chip(at: BlockPos, face: net.minecraft.core.Direction, direction: com.itszuvalex.femtocraft.logistics.ConnectionDirection, held: net.minecraft.world.item.ItemStack? = null) {
                val stack = net.minecraft.world.item.ItemStack(com.itszuvalex.femtocraft.logistics.LogisticsContent.MICROSTRUCTURE_CHIP.get())
                val d = chips.defaults(face)
                val filter = held?.let { d.filter.apply(com.itszuvalex.itszulib.api.filter.FilterActions.set(0), it) } ?: d.filter
                stack.set(chips.component, d.with(settings = d.settings.copy(direction = direction), filter = filter))
                (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.logistics.ConduitBlockEntity)?.conduit?.chips?.get(face.get3DDataValue())?.setSlot(3, IItemStack.of(stack))
            }
            if (t == 30) {
                chip(conduits[0], net.minecraft.core.Direction.WEST, com.itszuvalex.femtocraft.logistics.ConnectionDirection.INPUT, cartridge("mineral_mesh", 1))
                chip(conduits[2], net.minecraft.core.Direction.UP, com.itszuvalex.femtocraft.logistics.ConnectionDirection.OUTPUT)
                chip(conduits[3], net.minecraft.core.Direction.EAST, com.itszuvalex.femtocraft.logistics.ConnectionDirection.OUTPUT)
            }
            if (view == PROGRESSION_VIEW + 6 && t == MENU_DELAY)
                (level.getBlockEntity(conduits[0]) as? com.itszuvalex.femtocraft.logistics.ConduitBlockEntity)?.openChipMenu(p, net.minecraft.core.Direction.WEST.get3DDataValue() * com.itszuvalex.femtocraft.logistics.LogisticsConduit.CHIPS_PER_FACE + 3)
        }
        if (view in PROGRESSION_VIEW + 7..PROGRESSION_VIEW + 11) {
            val at = BASE.offset(22, 0, -64)
            if (t == 1) {
                for (x in 12..34) for (z in -72..-52) for (y in -4..6)
                    level.setBlockAndUpdate(BASE.offset(x, y, z), (if (y < 0 && z < -62) (if (y == -1) Blocks.GRASS_BLOCK else Blocks.STONE) else if (y == -4) Blocks.SEA_LANTERN else Blocks.AIR).defaultBlockState())
                p.setGameMode(GameType.CREATIVE)
                p.abilities.flying = true
                p.onUpdateAbilities()
                for ((x, y, ore) in listOf(Triple(21, -2, Blocks.IRON_ORE), Triple(22, -2, Blocks.IRON_ORE), Triple(22, -3, Blocks.IRON_ORE), Triple(24, -3, Blocks.DIAMOND_ORE), Triple(25, -2, Blocks.GOLD_ORE), Triple(26, -3, Blocks.REDSTONE_ORE), Triple(25, -3, Blocks.GOLD_ORE)))
                    level.setBlockAndUpdate(BASE.offset(x, y, -63), ore.defaultBlockState())
                com.itszuvalex.femtocraft.industry.FrameMultiblocks.MINING_RIG.formAt(level, at)
                p.inventory.clearContent()
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(at).inflate(12.0)).forEach { it.discard() }
            }
            val rig = (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.industry.MiningRigBlockEntity)?.state()
            if (t == 1 && rig != null) {
                rig.inventory.setSlot(0, IItemStack.of(com.itszuvalex.femtocraft.arts.Weaves.added(net.minecraft.world.item.ItemStack(arts.MINING_HEAD.get()), com.itszuvalex.femtocraft.industry.MiningHeads.QUICK_HEAD.id)))
                for ((slot, item) in listOf(net.minecraft.world.item.Items.RAW_IRON to 23, net.minecraft.world.item.Items.COAL to 41, net.minecraft.world.item.Items.DIAMOND to 2).withIndex())
                    rig.inventory.setSlot(1 + slot, IItemStack.of(net.minecraft.world.item.ItemStack(item.first, item.second)))
            }
            rig?.battery?.setStorage(4200.0)
            rig?.boost?.tank?.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 30), true)
            if (view in PROGRESSION_VIEW + 8..PROGRESSION_VIEW + 9 && t == 1) {
                com.itszuvalex.femtocraft.core.FemtoServerConfig.STRIP_MINING.set(true)
                if (rig?.strip == false) rig.toggleStrip()
            }
            if (view == PROGRESSION_VIEW + 9 && t == 1) {
                for (x in 12..34) for (z in -72..-52) for (y in -4..-1) level.setBlock(BASE.offset(x, y, z), (if (y == -1) Blocks.GRASS_BLOCK else if ((x * 7 + z * 5 + y) % 23 == 0) Blocks.IRON_ORE else Blocks.STONE).defaultBlockState(), 2)
            }
            if (view == PROGRESSION_VIEW + 9) repeat(60) {
                rig?.battery?.setStorage(4200.0)
                rig?.boost?.tank?.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 30), true)
                for (slot in 1..9) rig?.inventory?.setSlot(slot, IItemStack.Empty)
                (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.industry.MiningRigBlockEntity)?.step(level)
            }
            if (view == PROGRESSION_VIEW + 8 && t == 1) listOf(net.minecraft.world.item.Items.RAW_IRON, net.minecraft.world.item.Items.DIAMOND).forEachIndexed { i, item ->
                rig?.changeList(com.itszuvalex.itszulib.api.filter.FilterActions.set(i), net.minecraft.world.item.ItemStack(item))
            }
            if (view == PROGRESSION_VIEW + 8 && t == MENU_DELAY) open(at)
        }
        if (view in PROGRESSION_VIEW + 12..PROGRESSION_VIEW + 15) {
            val at = BASE.offset(23, 0, -62)
            val size = if (view == PROGRESSION_VIEW + 14) 15 else 9
            if (t == 1) {
                for (x in 12..34) for (z in -72..-52) for (y in -4..6)
                    level.setBlock(BASE.offset(x, y, z), (if (y < -1) Blocks.DIRT else if (y == -1) Blocks.GRASS_BLOCK else Blocks.AIR).defaultBlockState(), 2)
                p.setGameMode(GameType.CREATIVE)
                p.abilities.flying = true
                p.onUpdateAbilities()
                p.inventory.clearContent()
                com.itszuvalex.femtocraft.industry.FrameMultiblocks.FIELD_TENDER.formAt(level, at)
                val crops = listOf(Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS, Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS, Blocks.WHEAT)
                val r = size / 2
                if (view != PROGRESSION_VIEW + 15) for (x in -r..r) for (z in -r..r) if (x != 0 || z != 0) {
                    val crop = crops[com.itszuvalex.femtocraft.industry.Farming.part(x, z, size)] as net.minecraft.world.level.block.CropBlock
                    level.setBlock(at.offset(x, -1, z), Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7), 2)
                    level.setBlock(at.offset(x, 0, z), crop.getStateForAge(minOf(crop.maxAge, (x * 7 + z * 5 + 99) % 11)), 2)
                }
            }
            if (t == 2) level.getEntitiesOfClass(net.minecraft.world.entity.Entity::class.java, net.minecraft.world.phys.AABB(at).inflate(60.0)) { it is net.minecraft.world.entity.item.ItemEntity || it is net.minecraft.world.entity.monster.Slime }.forEach { it.discard() }
            val tender = (level.getBlockEntity(at) as? com.itszuvalex.femtocraft.industry.FieldTenderBlockEntity)?.state()
            if (t == 1 && tender != null) {
                if (size != tender.size) tender.cycleSize()
                val seeds = listOf(net.minecraft.world.item.Items.WHEAT_SEEDS, net.minecraft.world.item.Items.CARROT, net.minecraft.world.item.Items.POTATO, net.minecraft.world.item.Items.BEETROOT_SEEDS)
                for (i in 0 until 9) tender.inventory.setSlot(i, IItemStack.of(net.minecraft.world.item.ItemStack(seeds[i % 4], 40 - i)))
                for ((slot, item) in listOf(net.minecraft.world.item.Items.WHEAT to 52, net.minecraft.world.item.Items.CARROT to 31, net.minecraft.world.item.Items.BEETROOT to 9).withIndex())
                    tender.inventory.setSlot(9 + slot, IItemStack.of(net.minecraft.world.item.ItemStack(item.first, item.second)))
            }
            tender?.battery?.setStorage(4200.0)
            tender?.boost?.tank?.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Growth", 30), true)
            if (view == PROGRESSION_VIEW + 13 && t == MENU_DELAY) open(at)
        }
        if (view == PROGRESSION_VIEW + 3 && t == 1) framed(level, listOf(industry.IRON_ORE_CRYSTAL.get(), industry.RIFTIRON_ORE_CRYSTAL.get(), industry.PHASEMETAL_ORE_CRYSTAL.get()))
    }

    /** A plate with vessels beside it, and an integration table among its stands and vessels. */
    private fun artsViews(p: ServerPlayer, level: ServerLevel, view: Int, t: Int) {
        val arts = com.itszuvalex.femtocraft.arts.ArtsContent
        fun id(path: String) = net.minecraft.resources.Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
        fun at(x: Int, y: Int, z: Int) = BASE.offset(x, y, z)
        if (t == 1) p.setGameMode(GameType.CREATIVE)
        fun stack(item: net.minecraft.world.level.ItemLike, n: Int = 1) = net.minecraft.world.item.ItemStack(item, n)
        val table = at(5, 0, -34)
        fun table() = level.getBlockEntity(table) as? com.itszuvalex.femtocraft.arts.IntegrationTableBlockEntity
        fun vessel(x: Int, y: Int, z: Int, kind: String, n: Int) {
            level.setBlockAndUpdate(at(x, y, z), arts.VESSEL.get().defaultBlockState())
            (level.getBlockEntity(at(x, y, z)) as? com.itszuvalex.femtocraft.arts.VesselBlockEntity)?.tank?.fill(id(kind), n)
        }
        fun drop(item: net.minecraft.world.level.ItemLike, n: Int) {
            val c = at(0, 0, -33).center
            level.addFreshEntity(net.minecraft.world.entity.item.ItemEntity(level, c.x, c.y + .3, c.z, stack(item, n), 0.0, 0.0, 0.0))
        }
        fun stock() {
            for ((x, z, item) in listOf(Triple(3, -34, net.minecraft.world.item.Items.SLIME_BALL), Triple(7, -34, net.minecraft.world.item.Items.LEATHER),
                Triple(4, -32, net.minecraft.world.item.Items.HONEYCOMB), Triple(6, -32, net.minecraft.world.item.Items.IRON_INGOT))) {
                level.setBlockAndUpdate(at(x, 0, z), arts.STAND.get().defaultBlockState())
                (level.getBlockEntity(at(x, 0, z)) as? com.itszuvalex.femtocraft.arts.CatalystStandBlockEntity)?.slot?.setSlot(0, IItemStack.of(stack(item)))
            }
        }
        if (!artsBuilt && t == 1) {
            artsBuilt = true
            p.closeContainer()
            for (x in -4..12) for (z in -40..-27) {
                level.setBlockAndUpdate(at(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState())
                for (y in 0..5) level.setBlockAndUpdate(at(x, y, z), Blocks.AIR.defaultBlockState())
            }
            val team = com.itszuvalex.itszulib.ItszuLib.TEAMS.state.teamOf(p.uuid)?.id ?: return
            com.itszuvalex.itszulib.research.TechTree.unlock(level.server, team, id("nanite_arts"))
            com.itszuvalex.itszulib.team.TeamKnowledge.learn(level.server, team, com.itszuvalex.femtocraft.hive.Discoveries.CATEGORY, id("growth/logs"))
            level.setBlockAndUpdate(at(0, 0, -33), arts.PLATE.get().defaultBlockState())
            (level.getBlockEntity(at(0, 0, -33)) as? com.itszuvalex.femtocraft.arts.DismantlingPlateBlockEntity)?.let { be ->
                be.ownership.claim(p.uuid)
                be.nanites.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Archive", 20), true)
                be.tank.fill(id("fibre_scaffold"), 12)
            }
            // Behind the plate, out of its reach but for the port.
            val held = listOf("gel_matrix" to 40, "fibre_scaffold" to 64, "protein_strands" to 12, "luminous_cells" to 51, "conductive_filaments" to 24, "capillaries" to 5, "fibre_scaffold" to 30)
            val front = arts.DRAWERS.get().defaultBlockState().setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, net.minecraft.core.Direction.SOUTH)
            for (x in -3..1) for (y in 0..2) if (x < 1 || y == 0) level.setBlockAndUpdate(at(x, y, -39), if (x == 1) arts.DRAWER_PORT.get().defaultBlockState() else front)
            for (x in -3..0) for (y in 0..2) (level.getBlockEntity(at(x, y, -39)) as? com.itszuvalex.femtocraft.arts.DrawersBlockEntity)?.tanks?.forEachIndexed { i, tank ->
                val (kind, n) = held.getOrNull((x + 3) * 5 + y * 3 + i * 2 - 4) ?: return@forEachIndexed
                tank.fill(id(kind), n)
            }
            vessel(-1, 0, -33, "gel_matrix", 40)
            vessel(1, 0, -34, "fibre_scaffold", 20)
            vessel(3, 0, -36, "protein_strands", 60)
            vessel(4, 0, -37, "gel_matrix", 30)
            vessel(6, 0, -37, "luminous_cells", 45)
            vessel(7, 0, -36, "conductive_filaments", 24)
            for ((x, z) in listOf(8 to -33, 2 to -33)) level.setBlockAndUpdate(at(x, 0, z), Blocks.AMETHYST_CLUSTER.defaultBlockState())
            level.setBlockAndUpdate(at(9, 0, -34), arts.WARY_LANTERN.get().defaultBlockState())
            level.setBlockAndUpdate(table, arts.TABLE.get().defaultBlockState())
            // The nanites it takes come from the player.
            com.itszuvalex.femtocraft.archive.NaniteHost.contact(p)
            val tank = com.itszuvalex.femtocraft.nanite.PlayerNanites.tank(p)
            tank.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Fauna", 20), true)
            com.itszuvalex.femtocraft.nanite.PlayerNanites.save(p, tank)
        }
        if ((view == ARTS_VIEW || view == ARTS_VIEW + 2) && t == 20) table()?.let { be ->
            p.closeContainer()
            stock()
            be.ownership.claim(p.uuid)
            be.slot.setSlot(0, IItemStack.of(stack(net.minecraft.world.item.Items.DIAMOND_PICKAXE)))
            be.battery.setStorage(9000.0)
            be.look(level)
            be.start(level)
        }
        if (view in ARTS_VIEW..ARTS_VIEW + 1 && t == 100) {
            drop(net.minecraft.world.item.Items.OAK_LOG, 16)
            drop(net.minecraft.world.item.Items.COBBLESTONE, 3)
        }
        val bench = at(8, 0, -40)
        if ((view in ARTS_VIEW + 4..ARTS_VIEW + 5 || view == ARTS_VIEW + 7) && t == 1) {
            p.closeContainer()
            FrameMultiblocks.INTEGRATION_BENCH.formAt(level, bench)
            val west = com.itszuvalex.itszulib.core.HorizontalFacing.FACING to net.minecraft.core.Direction.WEST
            level.setBlockAndUpdate(at(12, 0, -40), arts.DRAWERS.get().defaultBlockState().setValue(west.first, west.second))
            level.setBlockAndUpdate(at(12, 0, -39), arts.DRAWER_PORT.get().defaultBlockState())
            (level.getBlockEntity(at(12, 0, -40)) as? com.itszuvalex.femtocraft.arts.DrawersBlockEntity)?.tanks?.zip(listOf("mineral_mesh", "crystal_grains", "conductive_filaments", "capillaries"))
                ?.forEach { (tank, kind) -> tank.fill(id(kind), 48) }
            level.setBlockAndUpdate(at(12, 0, -37), arts.NANITE_PORT.get().defaultBlockState())
            level.setBlockAndUpdate(at(12, 1, -37), LogisticsContent.NANITE_REPOSITORY.get().defaultBlockState().setValue(west.first, west.second))
            (level.getBlockEntity(at(12, 1, -37)) as? com.itszuvalex.femtocraft.logistics.NaniteRepositoryBlockEntity)?.naniteTank?.fill(com.itszuvalex.femtocraft.nanite.NaniteStack("Industry", 60), true)
            (level.getBlockEntity(bench) as? com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity)?.let { be ->
                be.set(stack(net.minecraft.world.item.Items.IRON_PICKAXE))
                com.itszuvalex.femtocraft.archive.NaniteHost.give(p, 10)
                be.open(p)
            }
        }
        if ((view == ARTS_VIEW + 5 || view == ARTS_VIEW + 7) && t == MENU_DELAY - 20) (level.getBlockEntity(bench) as? com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity)?.let { be ->
            for (node in listOf("copper_veins", "aligned_grain")) {
                be.add(p, id(node))
                while (be.infuse()) Unit
            }
        }
        // Still being drawn in when it is looked at.
        if ((view == ARTS_VIEW + 5 || view == ARTS_VIEW + 7) && t == INFUSE_AT) (level.getBlockEntity(bench) as? com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity)?.let { be ->
            be.add(p, id("braced_lattice"))
            // As in survival: 85 with nanites to hold it, 87 without.
            val open = be.stack().copy()
            val inside = com.itszuvalex.femtocraft.arts.Lattices.state(open)
            open.set(com.itszuvalex.femtocraft.arts.LatticeState.COMPONENT.get(), inside.copy(holding = com.itszuvalex.femtocraft.arts.Holding()))
            if (view == ARTS_VIEW + 7) be.supply().let { it.hold(level, it.available.nanites.values.sum(), be.center()) }
            be.set(open)
        }
        if (view == ARTS_VIEW + 5 && t == MENU_DELAY) (level.getBlockEntity(bench) as? com.itszuvalex.femtocraft.arts.IntegrationBenchBlockEntity)?.let { be ->
            be.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        }
        val pit = at(16, 0, -41)
        fun pit() = level.getBlockEntity(pit) as? com.itszuvalex.femtocraft.arts.LatticePitBlockEntity
        val isCore = view == CORE_VIEW
        if (view in ARTS_VIEW + 8..CORE_VIEW) {
            val grids = com.itszuvalex.femtocraft.arts.Grids
            if (t == 1 && pit() == null) {
                // An earlier run in this world left its own, one block lower.
                for (x in 15..21) for (z in -43..-36) for (y in 0..8) level.setBlockAndUpdate(at(x, y, z), Blocks.AIR.defaultBlockState())
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity::class.java, net.minecraft.world.phys.AABB(pit).inflate(12.0)).forEach { it.discard() }
                FrameMultiblocks.LATTICE_PIT.formAt(level, pit)
                repeat(com.itszuvalex.femtocraft.arts.Gantry.TOP) { com.itszuvalex.femtocraft.arts.Gantry.grow(level, pit) }
                for ((x, z) in listOf(17 to -39, 19 to -39, 18 to -38)) level.setBlockAndUpdate(at(x, 3, z), arts.PIT_HEAD.get().defaultBlockState())
                for (x in listOf(16, 20)) {
                    level.setBlockAndUpdate(at(x, 5, -41), arts.CLAMP.get().defaultBlockState())
                    (level.getBlockEntity(at(x, 5, -41)) as? com.itszuvalex.femtocraft.arts.PressureClampBlockEntity)?.let { it.battery.setStorage(it.battery.maxStorage()) }
                }
                for (y in 5..6) level.setBlockAndUpdate(at(19, y, -39), arts.PIT_PUMP.get().defaultBlockState())
                level.setBlockAndUpdate(at(18, 0, -42), arts.DRAWERS.get().defaultBlockState())
                level.setBlockAndUpdate(at(19, 0, -42), arts.DRAWER_PORT.get().defaultBlockState())
                (level.getBlockEntity(at(18, 0, -42)) as? com.itszuvalex.femtocraft.arts.DrawersBlockEntity)?.tanks?.zip(listOf("mineral_mesh", "crystal_grains", "conductive_filaments", "capillaries"))
                    ?.forEach { (tank, kind) -> tank.fill(id(kind), 60) }
            }
            if (t == 10) pit()?.start(p, stack(if (isCore) arts.CORE_HOUSING.get() else net.minecraft.world.item.Items.IRON_PICKAXE))
            if (t == 10) com.itszuvalex.femtocraft.arts.PieceKind.entries.forEachIndexed { i, kind -> p.inventory.setItem(i, kind.stack(16)) }
            // Pushed past what two clamps hold, so that things go wrong.
            if (t == 12) pit()?.let { it.push((if (isCore) grids.CORE_PUSH else grids.SOLVED_PUSH) - (it.grid()?.push ?: 0)) }
            val sketch = (if (isCore) grids.MACHINE_CORE_SOLVED else grids.CUTTING_EDGE_SOLVED).entries.sortedBy { it.key }
            if (t in 15..15 + sketch.size) sketch.getOrNull(t - 15)?.let { (spot, kind) -> pit()?.put(spot, kind) }
            if (t == 10) p.inventory.setItem(5, stack(if (isCore) com.itszuvalex.femtocraft.industry.IndustryContent.BASIC_CIRCUIT.get() else net.minecraft.world.item.Items.FLINT, 16))
            // What comes of it, in hand.
            if (t == 11 && view == ARTS_VIEW + 10) p.inventory.setItem(0, grids.CUTTING_EDGE.nodes.values.mapNotNull { it.weave }.fold(stack(arts.CUTTING_EDGE.get())) { made, weave -> com.itszuvalex.femtocraft.arts.Weaves.added(made, weave) })
            if (t == 50) pit()?.fill(if (isCore) 43 else 46)
            if (view in ARTS_VIEW + 9..ARTS_VIEW + 10 && t == 60) pit()?.run(true)
            // Well under way.
            if (view in ARTS_VIEW + 9..ARTS_VIEW + 10 && t == 61) repeat(6) { pit()?.beat() }
            // One that came out, among those still to be filled.
            if (view in ARTS_VIEW + 9..ARTS_VIEW + 10 && t == 62) pit()?.let { be -> be.grid()?.pieces?.entries?.sortedBy { it.key }?.firstOrNull { !it.value.fused }?.let { (at, _) -> be.state()?.let { s -> s.grid = s.grid?.let { g -> g.copy(pieces = g.pieces - at) } } } }
        }
        if (view in ARTS_VIEW + 2..ARTS_VIEW + 3 && t == MENU_DELAY) table()?.let { be ->
            if (view == ARTS_VIEW + 3) {
                be.stop()
                stock()
                be.battery.setStorage(9000.0)
                be.slot.setSlot(0, IItemStack.of(stack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE)))
                be.look(level)
            }
            be.getModule(com.itszuvalex.itszulib.api.Modules.MENU, null)?.let { p.openMenu(it, it.menuPos()) }
        }
    }

    private fun mountCrystal(level: ServerLevel, pos: BlockPos, color: Int) {
        val stack = net.minecraft.world.item.ItemStack(PowerContent.POWER_CRYSTAL.get())
        PowerCrystals.set(stack, PowerCrystalData("Showcase", PowerCrystals.TYPE_SMALL, color, 0f, 100.0, 0.0, 0.0, 1000.0))
        (level.getBlockEntity(pos) as? CrystalMountBlockEntity)?.storage?.setSlot(0, IItemStack.of(stack))
    }

    private fun build(level: ServerLevel) {
        fun set(x: Int, y: Int, z: Int, block: Block) = level.setBlockAndUpdate(BASE.offset(x, y, z), block.defaultBlockState())
        for (x in -3..34) for (z in -3..8) {
            set(x, -1, z, Blocks.SMOOTH_STONE)
            for (y in 0..8) set(x, y, z, Blocks.AIR)
        }
        // Crystal mounts: bottom only, then with a solid block above (top and bottom).
        set(0, 0, 2, PowerContent.CRYSTAL_MOUNT.get())
        set(2, 0, 2, PowerContent.CRYSTAL_MOUNT.get())
        set(2, 1, 2, Blocks.SMOOTH_STONE)
        set(4, 1, 2, PowerContent.CRYSTAL_MOUNT.get())
        // Crystals in two of them (the renderer floats them, in the crystal's color).
        mountCrystal(level, BASE.offset(0, 0, 2), 0x00FFFF)
        mountCrystal(level, BASE.offset(2, 0, 2), 0xFF40C0)
        // The two mounts with crystals form a wireless network (a power beam between them); a charging array nearby
        // is its leaf (a diffusion beam).
        set(1, 0, 0, PowerContent.CRYSTAL_CHARGING_ARRAY.get())
        // Power conduits: a corner, so arms show along x and z.
        for (x in 6..8) set(x, 0, 2, PowerContent.POWER_CONDUIT.get())
        set(8, 0, 3, PowerContent.POWER_CONDUIT.get())
        set(8, 1, 2, PowerContent.POWER_CONDUIT.get())
        // Logistics conduits ending at a chest (an inventory arm).
        for (x in 10..11) set(x, 0, 2, LogisticsContent.CONDUIT.get())
        set(12, 0, 2, Blocks.CHEST)
        // A frame structure and a finished germination chamber, both 2x3x2.
        FrameItem.place(level, BASE.offset(14, 0, 0), FrameMultiblocks.GERMINATION_CHAMBER)
        FrameMultiblocks.GERMINATION_CHAMBER.formAt(level, BASE.offset(17, 0, 0))
        // Crystal clusters, each with its own random color.
        for (x in listOf(0, 2, 4)) set(x, 0, 5, WorldgenContent.CRYSTAL_CLUSTER.get())
        // Glow sticks, each with its own random pale color.
        for (x in listOf(6, 7, 8)) set(x, 0, 6, PowerContent.GLOW_STICK.get())
        // A frame structure that keeps building (nanite particles; [tick] holds its progress at 0).
        FrameItem.place(level, BASE.offset(10, 0, 5), FrameMultiblocks.GERMINATION_CHAMBER)
        building()?.building = true
        (level.getBlockEntity(BASE.offset(10, 0, 5)) as? com.itszuvalex.femtocraft.industry.FrameBlockEntity)?.markDirtyAndSync()
        // A demolisher between a logistics conduit and a chest, under a block, with its top set to pull items
        // in and its east face to push results out.
        level.setBlockAndUpdate(BASE.offset(SIDE_CONFIG), com.itszuvalex.femtocraft.industry.IndustryContent.DEMOLISHER.get().defaultBlockState()
            .setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, net.minecraft.core.Direction.NORTH))
        set(SIDE_CONFIG.x - 1, 0, SIDE_CONFIG.z, LogisticsContent.CONDUIT.get())
        set(SIDE_CONFIG.x + 1, 0, SIDE_CONFIG.z, Blocks.CHEST)
        set(SIDE_CONFIG.x, 1, SIDE_CONFIG.z, Blocks.SMOOTH_STONE)
        val machine = level.getBlockEntity(BASE.offset(SIDE_CONFIG)) as? com.itszuvalex.itszulib.api.adapters.IBlockEntity
        machine?.getModule(com.itszuvalex.itszulib.api.Modules.ITEM_STORAGE_CONFIGURABLE, null)?.let {
            com.itszuvalex.femtocraft.industry.ConfiguratorItem.cycle(it, net.minecraft.core.Direction.UP, false)
            com.itszuvalex.femtocraft.industry.ConfiguratorItem.cycle(it, net.minecraft.core.Direction.WEST, false)
            com.itszuvalex.femtocraft.industry.ConfiguratorItem.cycle(it, net.minecraft.core.Direction.WEST, false)
        }
        (machine as? com.itszuvalex.itszulib.core.BlockEntityCore)?.markDirtyAndSync()
        // Computation: a mainframe with two Micro Logic Cores and ice beside it, a computation conduit to an Archive
        // Interface and a logistics conduit.
        val computation = com.itszuvalex.femtocraft.computation.ComputationContent
        level.setBlockAndUpdate(BASE.offset(MAINFRAME), computation.MAINFRAME.get().defaultBlockState()
            .setValue(com.itszuvalex.itszulib.core.HorizontalFacing.FACING, net.minecraft.core.Direction.NORTH))
        (level.getBlockEntity(BASE.offset(MAINFRAME)) as? com.itszuvalex.femtocraft.computation.MainframeBlockEntity)?.let { mf ->
            repeat(2) { mf.processors.setSlot(it, IItemStack.of(net.minecraft.world.item.ItemStack(computation.MICRO_LOGIC_CORE.get()))) }
            mf.battery.setStorage(com.itszuvalex.femtocraft.computation.MainframeBlockEntity.BATTERY_SIZE)
        }
        set(MAINFRAME.x - 1, 0, MAINFRAME.z, Blocks.PACKED_ICE)
        for (x in MAINFRAME.x + 1..MAINFRAME.x + 2) set(x, 0, MAINFRAME.z, computation.COMPUTATION_CONDUIT.get())
        set(MAINFRAME.x + 2, 1, MAINFRAME.z, computation.COMPUTATION_CONDUIT.get())
        set(MAINFRAME.x + 3, 0, MAINFRAME.z, computation.ARCHIVE_INTERFACE.get())
        set(MAINFRAME.x + 2, 0, MAINFRAME.z + 1, LogisticsContent.CONDUIT.get())
        // The alpha's cryo-endothermal charging base on two coils, ice beside the lower one, water in reach.
        set(15, 0, 5, PowerContent.CRYO_COIL.get())
        set(15, 1, 5, PowerContent.CRYO_COIL.get())
        set(15, 2, 5, PowerContent.CRYO_BASE.get())
        set(16, 0, 5, Blocks.ICE)
        set(15, 0, 4, Blocks.PACKED_ICE)
        set(16, 0, 4, Blocks.WATER)
        // Walls keep the water in reach of the base without flowing off across the stage (it washed away conduits).
        set(17, 0, 4, Blocks.SMOOTH_STONE)
        set(16, 0, 3, Blocks.SMOOTH_STONE)
        // The alpha's atmospheric charging pole: a base, three coils and a capacitor.
        set(POLE.x, 0, POLE.z, PowerContent.ATMOSPHERIC_BASE.get())
        for (y in 1..3) set(POLE.x, y, POLE.z, PowerContent.ATMOSPHERIC_COIL.get())
        set(POLE.x, 4, POLE.z, PowerContent.ATMOSPHERIC_CAPACITOR.get())
        // Filtered chips in the first logistics conduit: items (diamonds, iron, redstone) and fluids (water, lava).
        (level.getBlockEntity(BASE.offset(10, 0, 2)) as? com.itszuvalex.femtocraft.logistics.ConduitBlockEntity)?.let { conduit ->
            val up = net.minecraft.core.Direction.UP
            val item = com.itszuvalex.femtocraft.logistics.ItemChipKind
            val fluid = com.itszuvalex.femtocraft.logistics.FluidChipKind
            val itemChip = net.minecraft.world.item.ItemStack(LogisticsContent.ITEM_CHIP.get()).also { st ->
                st.set(item.component, item.defaults(up).with(filter = com.itszuvalex.itszulib.api.filter.ResourceFilter(item.filterKind, com.itszuvalex.femtocraft.logistics.ChipKind.FILTER_SLOTS,
                    listOf(net.minecraft.world.item.Items.DIAMOND, net.minecraft.world.item.Items.IRON_INGOT, net.minecraft.world.item.Items.REDSTONE).map { net.minecraft.world.item.ItemStack(it) })))
            }
            val fluidChip = net.minecraft.world.item.ItemStack(LogisticsContent.FLUID_CHIP.get()).also { st ->
                st.set(fluid.component, fluid.defaults(up).with(filter = com.itszuvalex.itszulib.api.filter.ResourceFilter(fluid.filterKind, com.itszuvalex.femtocraft.logistics.ChipKind.FILTER_SLOTS,
                    listOf(net.minecraft.world.level.material.Fluids.WATER, net.minecraft.world.level.material.Fluids.LAVA).map { net.neoforged.neoforge.fluids.FluidStack(it, 1) }, com.itszuvalex.itszulib.api.filter.FilterMode.DENY)))
            }
            conduit.conduit.chips[up.get3DDataValue()].setSlot(0, IItemStack.of(itemChip))
            conduit.conduit.chips[up.get3DDataValue()].setSlot(1, IItemStack.of(fluidChip))
            // The second conduit shows a chip of every kind on its arm to the chest, and one on the arm between the
            // conduits; the first item chip keeps the filter, for its own screen.
            (level.getBlockEntity(BASE.offset(11, 0, 2)) as? com.itszuvalex.femtocraft.logistics.ConduitBlockEntity)?.let { second ->
                val east = second.conduit.chips[net.minecraft.core.Direction.EAST.get3DDataValue()]
                east.setSlot(0, IItemStack.of(itemChip.copy()))
                east.setSlot(1, IItemStack.of(net.minecraft.world.item.ItemStack(LogisticsContent.ITEM_CHIP.get())))
                east.setSlot(2, IItemStack.of(net.minecraft.world.item.ItemStack(LogisticsContent.FLUID_CHIP.get())))
                east.setSlot(3, IItemStack.of(net.minecraft.world.item.ItemStack(LogisticsContent.NANITE_CHIP.get())))
                second.conduit.chips[net.minecraft.core.Direction.WEST.get3DDataValue()].setSlot(3, IItemStack.of(net.minecraft.world.item.ItemStack(LogisticsContent.FLUID_CHIP.get())))
            }
        }
        // The storage multiblocks; the item vault holds a little of many items (more than a terminal page).
        FrameMultiblocks.ITEM_VAULT.formAt(level, BASE.offset(ITEM_VAULT))
        FrameMultiblocks.FLUID_RESERVOIR.formAt(level, BASE.offset(ITEM_VAULT).offset(4, 0, 0))
        FrameMultiblocks.NANITE_VAULT.formAt(level, BASE.offset(ITEM_VAULT).offset(8, 0, 0))
        // The reservoir: tank 2 locked to lava, cells 3 and 4 linked into one tank, then water, lava and slurry poured in.
        (level.getBlockEntity(BASE.offset(ITEM_VAULT).offset(4, 0, 0)) as? com.itszuvalex.femtocraft.logistics.FluidReservoirBlockEntity)?.state()?.let { res ->
            res.toggleLock(1, net.minecraft.core.registries.BuiltInRegistries.FLUID.getKey(net.minecraft.world.level.material.Fluids.LAVA))
            res.toggleLink(2)
            val cap = com.itszuvalex.femtocraft.logistics.FluidReservoirState.CAPACITY
            listOf(net.minecraft.world.level.material.Fluids.WATER to cap * 3 / 4, net.minecraft.world.level.material.Fluids.LAVA to cap / 3,
                com.itszuvalex.femtocraft.industry.FemtoFluids.GRITTY_SLURRY.get() to cap * 3 / 2)
                .forEach { (fluid, amount) -> res.tanks.fill(com.itszuvalex.itszulib.api.adapters.IFluidStack.of(net.neoforged.neoforge.fluids.FluidStack(fluid, amount)), true) }
        }
        (level.getBlockEntity(BASE.offset(ITEM_VAULT)) as? com.itszuvalex.femtocraft.logistics.ItemVaultBlockEntity)?.state()?.storage?.let { vault ->
            net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter { it != net.minecraft.world.item.Items.AIR }.limit(80).toList().forEachIndexed { i, item ->
                vault.insert(IItemStack.of(net.minecraft.world.item.ItemStack(item, minOf(item.defaultMaxStackSize, 1 + (i * 37) % 64))))
                if (i % 7 == 0) repeat(4) { vault.insert(IItemStack.of(net.minecraft.world.item.ItemStack(item, item.defaultMaxStackSize))) }
            }
        }
    }
}
