package com.itszuvalex.femtocraft.client

import com.itszuvalex.femtocraft.power.CrystalHeatExchangerBlockEntity
import com.itszuvalex.femtocraft.power.CrystalMachineMenu
import com.itszuvalex.femtocraft.power.CrystalMountMenu
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory

/**
 * The crystal mount: its crystal slot. The network statistics are in the power tab ([PowerTab]).
 */
class CrystalMountScreen(menu: CrystalMountMenu, inventory: Inventory, title: Component) : FemtoScreen<CrystalMountMenu>(menu, inventory, title)

class CrystalMachineScreen(menu: CrystalMachineMenu, inventory: Inventory, title: Component) : FemtoScreen<CrystalMachineMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        text(graphics, Component.translatable("gui.femtocraft.power_per_tick", fmt1(menu.powerPerTick)), 22, 8 + 64)
        if (menu.blockEntity is CrystalHeatExchangerBlockEntity) {
            progress(graphics, 120, 64, 48, 4, if (menu.burnMax <= 0) 0.0 else menu.burnTime.toDouble() / menu.burnMax, 0xFFFF8833.toInt())
        }
    }
}

/** A Micro or Nano Cube: what it holds, and how much it takes or gives a tick. */
class PowerCubeScreen(menu: com.itszuvalex.femtocraft.power.PowerCubeMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.PowerCubeMenu>(menu, inventory, title) {
    override fun addComponents() {
        fun label(text: () -> Component) = com.itszuvalex.itszulib.client.screen.Label(text, fixedWidth = 140)
        addComponent(com.itszuvalex.itszulib.client.screen.Row(listOf(
            powerGauge { menu.battery },
            com.itszuvalex.itszulib.client.screen.Column(listOf(
                label { Component.translatable("gui.femtocraft.power_cube.stored", fmt0(menu.battery.stored), fmt0(menu.battery.capacity)) },
                label { Component.translatable("gui.femtocraft.power_cube.rate", fmt0(menu.transferRate)) },
            ), gap = 5),
        ), gap = 8), 8, 18)
    }
}

/** A gate between wired and wireless power: which way it works, what it holds, and how much it passes a tick. */
class PowerGateScreen(menu: com.itszuvalex.femtocraft.power.PowerGateMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.PowerGateMenu>(menu, inventory, title) {
    override fun addComponents() {
        fun label(text: () -> Component) = com.itszuvalex.itszulib.client.screen.Label(text, fixedWidth = 140)
        addComponent(com.itszuvalex.itszulib.client.screen.Row(listOf(
            powerGauge { menu.battery },
            com.itszuvalex.itszulib.client.screen.Column(listOf(
                label { Component.translatable(if (menu.blockEntity?.toWireless != false) "gui.femtocraft.power_gate.to_wireless" else "gui.femtocraft.power_gate.to_wired") },
                label { Component.translatable("gui.femtocraft.power_cube.stored", fmt0(menu.battery.stored), fmt0(menu.battery.capacity)) },
                label { Component.translatable("gui.femtocraft.power_cube.rate", fmt0(com.itszuvalex.femtocraft.power.PowerGateBlockEntity.TRANSFER_RATE)) },
            ), gap = 5),
        ), gap = 8), 8, 18)
    }
}

/** The Orbital Equalizer: what it holds, which way power goes through it, and the most it passes a tick. */
class OrbitalEqualizerScreen(menu: com.itszuvalex.femtocraft.power.OrbitalEqualizerMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.OrbitalEqualizerMenu>(menu, inventory, title) {
    override fun addComponents() {
        fun label(text: () -> Component) = com.itszuvalex.itszulib.client.screen.Label(text, fixedWidth = 140)
        addComponent(com.itszuvalex.itszulib.client.screen.Row(listOf(
            powerGauge { menu.battery },
            com.itszuvalex.itszulib.client.screen.Column(listOf(
                label {
                    when {
                        kotlin.math.abs(menu.flow) < .05 -> Component.translatable("gui.femtocraft.orbital_equalizer.balanced")
                        else -> Component.translatable("gui.femtocraft.orbital_equalizer." + if (menu.flow > 0) "to_wired" else "to_wireless", fmt1(kotlin.math.abs(menu.flow)))
                    }
                },
                label { Component.translatable("gui.femtocraft.power_cube.stored", fmt0(menu.battery.stored), fmt0(menu.battery.capacity)) },
                label { Component.translatable("gui.femtocraft.power_cube.rate", fmt0(com.itszuvalex.femtocraft.power.OrbitalEqualizerBlockEntity.TRANSFER_RATE)) },
            ), gap = 5),
        ), gap = 8), 8, 18)
    }
}

private const val FIRE = 0xFFFF8833.toInt()

/** The steam generator: what burns and how far, its water, and what it makes or lacks. */
class SteamGeneratorScreen(menu: com.itszuvalex.femtocraft.power.SteamGeneratorMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.SteamGeneratorMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        progress(graphics, 50, 24, 68, 4, menu.fire, FIRE)
        waterTank(graphics, menu.water, com.itszuvalex.femtocraft.power.SteamGeneratorBlockEntity.TANK_SIZE, mouseX, mouseY)
        text(graphics, Component.translatable("gui.femtocraft.cryo.generation", fmt1(menu.generation)), 22, 42)
        if (menu.waiting.isNotEmpty()) waiting(graphics, menu.waiting, 22, 56, mouseX, mouseY)
        else if (menu.heated) text(graphics, Component.translatable("gui.femtocraft.steam_generator.exhaust"), 22, 56)
    }
}

/** The magnetohydrodynamic generator: its dust and fire, what it makes, and the steam generators on its heat. */
class MhdGeneratorScreen(menu: com.itszuvalex.femtocraft.power.MhdGeneratorMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.MhdGeneratorMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        progress(graphics, 50, 24, 110, 4, menu.fire, FIRE)
        text(graphics, Component.translatable("gui.femtocraft.cryo.generation", fmt1(menu.generation)), 22, 42)
        val steam = Component.translatable("gui.femtocraft.mhd_generator.steam", menu.steamGenerators)
        text(graphics, steam, 22, 56)
        com.itszuvalex.itszulib.client.ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + 22, topPos + 56, font.width(steam), 9,
            listOf(Component.translatable("gui.femtocraft.mhd_generator.steam.tip")))
    }
}

/** The magnetic induction generator: the magnets beside it, and what they have made lately. */
class InductionGeneratorScreen(menu: com.itszuvalex.femtocraft.power.InductionGeneratorMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.InductionGeneratorMenu>(menu, inventory, title) {
    override fun addComponents() {
        addPowerGauge(8, 18) { menu.battery }
    }

    override fun extractContents(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        text(graphics, Component.translatable("gui.femtocraft.cryo.generation", fmt1(menu.generation)), 22, 22)
        val magnets = Component.translatable("gui.femtocraft.induction_generator.magnets", menu.magnets)
        text(graphics, magnets, 22, 36)
        com.itszuvalex.itszulib.client.ScreenHelpers.tooltipIfHovered(graphics, mouseX, mouseY, leftPos + 22, topPos + 36, font.width(magnets), 9,
            listOf(Component.translatable("gui.femtocraft.induction_generator.tip")))
    }
}

private fun fmt0(power: Double) = "%,d".format(java.util.Locale.ROOT, Math.round(power))

/**
 * The cryo-endothermal charging base: its battery, how many coils feed it and their average output.
 */
class CryoChargingBaseScreen(menu: com.itszuvalex.femtocraft.power.CryoChargingBaseMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.CryoChargingBaseMenu>(menu, inventory, title) {
    override fun addComponents() {
        addComponent(com.itszuvalex.itszulib.client.screen.Row(listOf(
            powerGauge { menu.battery },
            com.itszuvalex.itszulib.client.screen.Column(listOf(
                com.itszuvalex.itszulib.client.screen.Label({ Component.translatable("gui.femtocraft.cryo.coils", menu.coils, com.itszuvalex.femtocraft.power.CryoChargingBaseBlockEntity.MAX_COILS) }, fixedWidth = 120),
                com.itszuvalex.itszulib.client.screen.Label({ Component.translatable("gui.femtocraft.cryo.generation", fmt1(menu.generation)) }, fixedWidth = 120),
            ), gap = 5),
        ), gap = 8), 8, 18)
    }
}

/**
 * The atmospheric charging base: its battery, the pole (coils, capacitor), power per tick and lightning strikes taken.
 */
class AtmosphericChargingBaseScreen(menu: com.itszuvalex.femtocraft.power.AtmosphericChargingBaseMenu, inventory: Inventory, title: Component) :
    FemtoScreen<com.itszuvalex.femtocraft.power.AtmosphericChargingBaseMenu>(menu, inventory, title) {
    override fun addComponents() {
        fun label(text: () -> Component) = com.itszuvalex.itszulib.client.screen.Label(text, fixedWidth = 120)
        addComponent(com.itszuvalex.itszulib.client.screen.Row(listOf(
            powerGauge { menu.battery },
            com.itszuvalex.itszulib.client.screen.Column(listOf(
                label { Component.translatable("gui.femtocraft.atmospheric.coils", menu.coils, com.itszuvalex.femtocraft.power.AtmosphericChargingBaseBlockEntity.MAX_COILS) },
                label { if (menu.horned) Component.translatable("gui.femtocraft.atmospheric.horned", menu.partners) else Component.translatable(if (menu.capped) "gui.femtocraft.atmospheric.capped" else "gui.femtocraft.atmospheric.uncapped") },
                label { Component.translatable("gui.femtocraft.cryo.generation", "%.2f".format(java.util.Locale.ROOT, menu.powerPerTick)) },
                label { if (menu.horned) Component.translatable("gui.femtocraft.atmospheric.strikes_arcs", menu.strikes, menu.arcs) else Component.translatable("gui.femtocraft.atmospheric.strikes", menu.strikes) },
            ), gap = 3),
        ), gap = 8), 8, 18)
    }
}
