package com.itszuvalex.femtocraft.arts

import com.itszuvalex.femtocraft.Femtocraft
import net.minecraft.resources.Identifier

/** A [grid] with one way to lay it out that gives no piece a reason to go wrong: [pieces] wakes all of it at [push], and [calm] the slot and the first node at what any pit holds. */
internal class SolvedGrid(val grid: Grid, val push: Int, val pieces: Map<Int, PieceKind>, val calm: Map<Int, PieceKind>)

/**
 * The grids of the [Swarmweave] armor, one a piece, each laid out a little like what it is worn on. As with the others, what any pit holds wakes the first node and the
 * slot; the second takes pushing, and the third more of that and the nanites of some hive.
 */
internal object SwarmweaveGrids {
    // By name, so that the rules need nothing registered.
    private fun id(path: String) = Identifier.fromNamespaceAndPath(Femtocraft.ID, path)
    private fun node(id: String, at: Int, weave: Identifier, most: Int = Int.MAX_VALUE, nanites: Map<String, Int> = emptyMap()) = Node(id, at, nanites, weave = weave, most = most)
    private fun slot(at: Int, item: String) = Node("slot", at, catalyst = Identifier.withDefaultNamespace(item), most = at + 2)
    private fun laid(vararg kinds: Pair<PieceKind, List<Int>>) = kinds.flatMap { (kind, spots) -> spots.map { it to kind } }.toMap()

    // AI-DESIGN: swarmweave
    /** Two eyes at the top, the core between the ears. */
    @JvmField
    val HOOD = SolvedGrid(
        Grid(id("swarmweave_hood"),
            listOf(node("eyes", 5, id("luminous_eyes"), most = 6), node("breath", 10, id("recycled_breath")), node("sunleaf", 11, id("sunleaf"), nanites = mapOf("Growth" to 4)), slot(4, "amethyst_shard")),
            "..1.2..",
            ".#...~.",
            ".......",
            "~..C..#",
            ".......",
            ".#.~...",
            "4..3..."),
        12,
        laid(PieceKind.LINK to listOf(9, 16, 23, 25, 26, 28, 29, 30, 31, 33, 35, 40, 46, 47), PieceKind.BRACE to listOf(10, 19), PieceKind.CELL to listOf(32, 39),
            PieceKind.CHANNEL to listOf(11, 18), PieceKind.SEED to listOf(44, 48)),
        laid(PieceKind.LINK to listOf(3, 9, 16, 22, 23, 28, 29, 31, 32, 33, 35, 40, 46, 47), PieceKind.CELL to listOf(15, 30, 37, 39), PieceKind.SEED to listOf(5, 10, 11, 14, 26, 34, 44, 48)),
    )

    /** The largest, around a heart between ribs. */
    @JvmField
    val VEST = SolvedGrid(
        Grid(id("swarmweave_vest"),
            listOf(node("mending", 5, id("mending_swarm"), most = 7), node("hardening", 9, id("hardening")), node("last_stand", 12, id("last_stand"), nanites = mapOf("Fauna" to 6)), slot(4, "honeycomb")),
            "....1....",
            ".#.....#.",
            "....~....",
            "2.......3",
            "..#.C.#..",
            ".........",
            "~..#.#..~",
            ".........",
            "....4...."),
        13,
        laid(PieceKind.LINK to listOf(12, 13, 21, 23, 24, 28, 29, 30, 32, 33, 34, 39, 41, 43, 50, 51, 52, 60, 69, 77, 78), PieceKind.CELL to listOf(25, 31), PieceKind.SEED to listOf(11, 26)),
        laid(PieceKind.LINK to listOf(5, 14, 15, 24, 25, 26, 28, 29, 30, 32, 33, 39, 41, 49, 58, 67), PieceKind.CELL to listOf(19, 20, 23, 31, 34), PieceKind.SEED to listOf(11, 13, 17, 18, 21, 36, 43, 44, 48, 50)),
    )

    /** The core at the waist, and a leg down each side. */
    @JvmField
    val LEGGINGS = SolvedGrid(
        Grid(id("swarmweave_leggings"),
            listOf(node("stride", 5, id("long_stride"), most = 6), node("slipstream", 9, id("slipstream")), node("spring", 11, id("coiled_spring"), nanites = mapOf("Fauna" to 4)), slot(3, "leather")),
            "...C...",
            ".~...#.",
            "1..#..2",
            "...#...",
            ".#.#.~.",
            "...#...",
            "4..#..3"),
        12,
        laid(PieceKind.LINK to listOf(4, 5, 6, 9, 10, 13, 15, 16, 21, 27, 28, 34, 35, 41), PieceKind.SEED to listOf(11, 26, 40, 47)),
        laid(PieceKind.LINK to listOf(2, 4, 5, 6, 9, 13, 15, 16, 21, 27, 28, 34, 35, 36, 41, 43), PieceKind.CELL to listOf(10, 22, 23, 30), PieceKind.SEED to listOf(11, 19, 26, 37, 40, 47)),
    )

    /** The core at the heel. */
    @JvmField
    val BOOTS = SolvedGrid(
        Grid(id("swarmweave_boots"),
            listOf(node("landing", 4, id("soft_landing"), most = 6), node("grip", 9, id("wall_grip")), node("air_step", 11, id("air_step"), nanites = mapOf("Energy" to 4)), slot(3, "slime_ball")),
            "1..~..2",
            ".......",
            ".#...#.",
            "....~..",
            "~......",
            "..#...4",
            "C...3.."),
        11,
        laid(PieceKind.LINK to listOf(1, 2, 5, 9, 10, 11, 12, 16, 23, 30, 31, 32, 33, 34, 38, 43, 44, 45), PieceKind.CELL to listOf(4, 17, 18, 24), PieceKind.SEED to listOf(13, 29, 36, 39)),
        laid(PieceKind.LINK to listOf(5, 7, 8, 9, 10, 11, 12, 14, 16, 21, 22, 23, 24, 31, 38, 40, 43, 44, 45, 47), PieceKind.CELL to listOf(1, 2, 4, 17, 18, 29, 30), PieceKind.SEED to listOf(13, 36, 39)),
    )

    val ALL = listOf(HOOD, VEST, LEGGINGS, BOOTS)
}
