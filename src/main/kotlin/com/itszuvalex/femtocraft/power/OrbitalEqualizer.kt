package com.itszuvalex.femtocraft.power

import com.itszuvalex.femtocraft.core.FemtoBlockEntity
import com.itszuvalex.femtocraft.core.FemtoEntityBlock
import com.itszuvalex.femtocraft.core.FemtoMenu
import com.itszuvalex.itszulib.api.adapters.IBattery
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.storage.PowerBattery
import com.itszuvalex.itszulib.core.Distributable
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import com.itszuvalex.itszulib.core.frag.FragMenu
import com.itszuvalex.itszulib.menu.MenuSyncs
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.storage.ValueInput
import net.minecraft.world.level.storage.ValueOutput
import kotlin.math.max
import kotlin.math.min

/**
 * What a network's own machines can take in a tick ([demand]) and what its own generators and storage can give
 * ([available]). Gates and equalizers ([PowerGateBlockEntity.PRIORITY], below 0) count as neither, so that two of them
 * never answer each other.
 */
data class PowerBalance(val demand: Double, val available: Double) {
    /** What its machines could take and it cannot give. */
    val shortfall: Double get() = max(0.0, demand - available)

    /** What it could give once its machines have theirs. */
    val spare: Double get() = max(0.0, available - demand)

    companion object {
        @JvmField
        val NONE = PowerBalance(0.0, 0.0)

        @JvmStatic
        fun of(sources: Iterable<Distributable>, consumers: Iterable<Distributable>) = PowerBalance(
            consumers.filter { it.priority >= 0 }.sumOf { min(it.room, it.transferMax).coerceAtLeast(0.0) },
            sources.filter { it.priority >= 0 }.sumOf { min(it.amount, it.transferMax).coerceAtLeast(0.0) },
        )
    }
}

/**
 * [battery] as a wired network sees it: what it holds above [target] is there to take, and what is missing below it is
 * room. So at [target] it neither gives nor takes.
 */
class BalancedBattery(private val battery: IBattery, private val target: Double) : IBattery {
    val giving: Boolean get() = battery.storage() > target

    /** Given to, less taken from, the wires since [takeFlow]. */
    private var flow = 0.0

    fun takeFlow(): Double = flow.also { flow = 0.0 }

    override fun storage(): Double = if (giving) battery.storage() - target else battery.storage()
    override fun maxStorage(): Double = if (giving) battery.maxStorage() - target else target
    override fun setStorage(storage: Double) = battery.setStorage(if (giving) target + storage else storage)
    override fun fill(amt: Double): Double = battery.fill(min(amt, target - battery.storage())).also { flow -= it }
    override fun drain(amt: Double): Double = battery.drain(min(amt, battery.storage() - target)).also { flow += it }

    // The battery itself is what is saved.
    override fun serialize(output: ValueOutput) {}
    override fun deserialize(input: ValueInput) {}
}

/**
 * The Orbital Equalizer: evens out a wired and a wireless power network (DECISIONS D33). To the wireless network it is a
 * full node and a storage, giving when the others run short and taking what they leave over; the wires bring it back to
 * half charge, whichever side of it it is on. When the wires run short it also takes what wireless storage can spare,
 * which storage alone would never do. On both sides it goes last, as the gates do.
 */
class OrbitalEqualizerBlockEntity(pos: BlockPos, state: BlockState) : FemtoBlockEntity(PowerContent.ORBITAL_EQUALIZER_BE.get(), pos, state) {
    @JvmField
    val battery: IBattery = PowerBattery(CAPACITY) { markDirty() }

    private val wiredBattery = BalancedBattery(battery, TARGET)

    @JvmField
    val node = FragWirelessPowerNode({ CrystalMountBlockEntity.RANGE }, { TRANSFER_RATE })

    @JvmField
    val color = FragColorEffect(initial = ColorEffect(first = COLOR))

    /** Power a tick from the wireless network to the wires (negative: the other way), averaged over about a second. */
    var flow = 0.0
        private set

    init {
        fragList.addFragment(FragPowerStorage({ battery }))
        fragList.addFragment(object : FragWirelessPowerStorageNode({ battery }, PowerStorageNodeType.STORAGE, { TRANSFER_RATE }, PowerGateBlockEntity.PRIORITY) {
            override fun draw(spare: Double): Double = drawFor(wiredNetworksOf(this@OrbitalEqualizerBlockEntity).sumOf { it.balance.shortfall }, spare, battery.storage())
        })
        fragList.addFragment(node)
        fragList.addFragment(object : FragWiredPowerLeafNode({ wiredBattery }, PowerStorageNodeType.NONE, PowerGateBlockEntity.PRIORITY, rate = { TRANSFER_RATE }) {
            override val powerType: PowerStorageNodeType get() = if (wiredBattery.giving) PowerStorageNodeType.PRODUCER else PowerStorageNodeType.CONSUMER
        })
        fragList.addFragment(color)
        fragList.addFragment(FragMenu(Component.translatable("block.femtocraft.orbital_equalizer"), { id, inv, _ -> OrbitalEqualizerMenu(id, inv, this) }))
    }

    override fun serverTick() {
        flow += (wiredBattery.takeFlow() - flow) / FLOW_TICKS
    }

    companion object {
        // AI-DESIGN: power-gates
        const val CAPACITY = 20_000.0

        // AI-DESIGN: power-gates
        const val TRANSFER_RATE = 1_000.0

        /** The charge it is kept at (the maintainer's: half). */
        const val TARGET = CAPACITY / 2

        /** The power conduits' default, as the gates'. */
        const val COLOR = 0xFF33CCFF.toInt()

        private const val FLOW_TICKS = 20

        /**
         * How much an equalizer holding [stored] asks of wireless storage: what the wires lack, if the wireless network
         * can spare it, over the half it keeps.
         */
        @JvmStatic
        fun drawFor(shortfall: Double, spare: Double, stored: Double): Double {
            val wanted = minOf(shortfall, spare, TRANSFER_RATE)
            return if (wanted <= 0) 0.0 else minOf(TARGET + wanted - stored, spare, TRANSFER_RATE).coerceAtLeast(0.0)
        }
    }
}

class OrbitalEqualizerBlock(p: BlockBehaviour.Properties) : FemtoEntityBlock<OrbitalEqualizerBlockEntity>(p, { PowerContent.ORBITAL_EQUALIZER_BE.get() })

/** Its battery and which way power goes through it (its networks are in the power tab, its colour in the colour tab). */
class OrbitalEqualizerMenu(containerId: Int, inventory: Inventory, be: OrbitalEqualizerBlockEntity?) :
    FemtoMenu<OrbitalEqualizerBlockEntity>(PowerContent.ORBITAL_EQUALIZER_MENU.get(), containerId, inventory, be) {
    @JvmField
    val battery = syncEnergy { be?.battery }

    var flow = 0.0

    init {
        addSync(MenuSyncs.double({ be?.flow ?: 0.0 }) { flow = it })
        addPlayerInventorySlots(inventory)
    }
}
