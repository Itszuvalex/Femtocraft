package com.itszuvalex.femtocraft.hive

import com.itszuvalex.femtocraft.nanite.NaniteStack
import net.minecraft.core.BlockPos
import net.minecraft.core.GlobalPos
import net.minecraft.world.level.Level
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Which machines a hive supports, and what a machine's nanites buy it. */
class HiveLinksTest {
    private fun at(x: Int) = GlobalPos.of(Level.OVERWORLD, BlockPos(x, 64, 0))
    private val hive = at(0)
    private val other = at(100)

    private fun link(x: Int, to: GlobalPos? = hive, kind: String = "Growth") = HiveLink(at(x), kind, to, false)

    @Test
    fun Supported_TheFirstLinkedWithinRange() {
        val book = LinkBook(listOf(link(3), link(17), link(2), link(1)))
        assertEquals(listOf(link(3), link(2)), book.supported(hive, 16.0, 2), "one out of range takes no place")
        assertEquals(4, book.supported(hive, 17.0, 9).size, "the range is inclusive")
    }

    @Test
    fun InRange_NeverInAnotherDimension() {
        assertTrue(!LinkBook.inRange(hive, GlobalPos.of(Level.NETHER, hive.pos()), 16.0))
    }

    @Test
    fun With_OneHivePerKind_KeepsItsPlaceUnlessTheHiveChanges() {
        val book = LinkBook(listOf(link(1), link(2)))
        val chosen = book.with(link(1).copy(chosen = true))
        assertEquals(listOf(link(1).copy(chosen = true), link(2)), chosen.to(hive), "choosing the same hive keeps its place")
        val moved = book.with(link(1, other)).with(link(1))
        assertEquals(listOf(link(2), link(1)), moved.to(hive), "coming back goes to the end of the line")
        val both = book.with(link(1, other, "Industry"))
        assertEquals(hive, both.of(at(1), "Growth")?.hive)
        assertEquals(other, both.of(at(1), "Industry")?.hive, "another kind has its own hive")
        assertSame(book, book.with(link(1)), "nothing changed")
    }

    @Test
    fun Without_MachineOrHive() {
        val book = LinkBook(listOf(link(1), link(1, other, "Industry"), link(2)))
        assertEquals(listOf(link(2)), book.withoutMachine(at(1)).links.toList())
        assertEquals(listOf(link(1, other, "Industry")), book.withoutHive(hive).links.toList())
        assertNull(book.without(at(1), "Growth").of(at(1), "Growth"))
        assertSame(book, book.withoutMachine(at(9)))
    }

    private fun boost(nanites: Int) = NaniteBoost("Industry") {}.also { it.tank.fill(NaniteStack("Industry", nanites), true) }

    @Test
    fun Start_ANaniteLastsAMinuteOfWork() {
        val boost = boost(2)
        val jobs = generateSequence { boost.start(160, 1.0, 1.0) }.take(100).takeWhile { it > 1.0 }.count()
        assertEquals(15, jobs, "two nanites, 160 ticks a job")
        assertEquals(0, boost.tank.amount)
    }

    @Test
    fun Start_CostAndSpeedComeFromTheHive() {
        val boost = boost(1)
        assertEquals(NaniteBoost.SPEED * 1.4, boost.start(1200, .5, 1.4), 1e-9)
        assertEquals(.5, boost.credit, 1e-9)
        assertEquals(NaniteBoost.SPEED, boost.start(1200, .5, 1.0), 1e-9, "half a nanite was left")
        assertEquals(1.0, boost.start(1200, .5, 1.4), "nothing left: its own speed")
    }

    @Test
    fun Start_TooFewNanites_UsesNone() {
        val boost = boost(1)
        assertEquals(1.0, boost.start(2400, 1.0, 1.0))
        assertEquals(1, boost.tank.amount)
    }

    @Test
    fun Tank_TakesOnlyItsKind() {
        val boost = boost(0)
        assertEquals(5, boost.tank.fill(NaniteStack("Growth", 5), true).amount)
        assertEquals(0, boost.tank.fill(NaniteStack("Industry", 5), true).amount)
    }
}
