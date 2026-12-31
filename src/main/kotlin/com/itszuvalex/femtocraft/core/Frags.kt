package com.itszuvalex.femtocraft.core

import com.itszuvalex.itszulib.api.Modules
import com.itszuvalex.itszulib.api.adapters.IBlockEntity
import com.itszuvalex.itszulib.api.adapters.IColorable
import com.itszuvalex.itszulib.api.adapters.IModule
import com.itszuvalex.itszulib.api.color.ColorEffect
import com.itszuvalex.itszulib.api.color.IColorEffectHost
import com.itszuvalex.itszulib.core.frag.BlockEntityFragment
import com.itszuvalex.itszulib.core.frag.FragColorEffect
import net.minecraft.network.chat.Component
import com.itszuvalex.itszulib.util.Color
import net.minecraft.core.Direction
import net.minecraft.world.level.Level

/**
 * Exposes an object the block entity already owns as a module, on every side. No state of its own.
 */
class FragExpose<T : Any>(private val name: String, private val module: IModule<T>, private val value: () -> T?) :
    BlockEntityFragment<T>() {
    override fun name(): String = name
    override fun module(): IModule<T> = module
    override fun faceToModuleMapper(be: IBlockEntity): (Direction?) -> T? = { value() }
}

/**
 * A read-only color, worked out on demand (e.g. from the block's crystal or its power parent). Port of v3's
 * `ModuleColorableFrom*` modules. Setting it does nothing.
 */
class FragDerivedColor(private val color: () -> Color) : BlockEntityFragment<IColorable>(), IColorable {
    override fun name(): String = "Color"
    override fun module(): IModule<IColorable> = Modules.COLORABLE
    override fun faceToModuleMapper(be: IBlockEntity): (Direction?) -> IColorable? = { this }
    override fun getColor(): Color = color()
    override fun setColor(color: Color) {}

    companion object {
        /**
         * v3's color for "no crystal" / "no parent": opaque black.
         */
        @JvmField
        val NONE = Color(255.toByte(), 0, 0, 0)

        /**
         * True for "no color" ([NONE]; a machine's lights without a crystal give it too). Tints and blends use their
         * default instead.
         */
        @JvmStatic
        fun isNone(color: Color): Boolean = color == NONE
    }
}

/**
 * A machine's light colour (ItszuLib's colour tab, DECISIONS D32): a player-set effect whose "from crystal" colour is
 * [crystal] ([FragDerivedColor.NONE] for none), by default that colour, steady, as before the tab. Add it with
 * `fragList.addFragment(...)`: the machine's renderer (`FemtoRenderers.MachineLightsRenderer`) draws the colour every
 * frame, so it needs no chunk re-tint ticking (list the machine in `litMachines` and gen_assets' `LIT_MACHINES`).
 */
fun crystalColorEffect(crystal: () -> Color): FragColorEffect = FragColorEffect(
    // Crystal colours are RGB (alpha 0): make them opaque for the effect.
    { crystal().takeUnless(FragDerivedColor::isNone)?.withAlpha(0xFF.toByte()) },
    Component.translatable("gui.femtocraft.color.from_crystal"),
    missing = FragDerivedColor.NONE,
)

/**
 * The one colour of a whole multiblock, exposed by each of its blocks: every read and change goes to the home block's
 * effect ([home]), or to this block's [own] while there is none (not formed, or its chunk is not loaded). Add [own] with
 * `addInternalFragment`, so that it is saved and synced without being exposed itself.
 */
class FragHomeColor(private val own: FragColorEffect, private val home: () -> FragColorEffect?) : BlockEntityFragment<IColorable>(), IColorEffectHost {
    private val shared: FragColorEffect get() = home() ?: own

    override val effect: ColorEffect get() = shared.effect
    override fun setEffect(effect: ColorEffect) = shared.setEffect(effect)
    override val sourceName: Component? get() = own.sourceName
    override fun sourceColor(): Int? = shared.sourceColor()
    override fun getColor(): Color = shared.getColor()
    override fun setColor(color: Color) = shared.setColor(color)

    override fun name(): String = "HomeColor"
    override fun module(): IModule<IColorable> = Modules.COLORABLE
    override fun faceToModuleMapper(be: IBlockEntity): (Direction?) -> IColorable? = { this }
}

/**
 * The level of the block entity hosting a fragment, if it is in one.
 */
fun IBlockEntity.levelOrNull(): Level? = toMinecraft().level
