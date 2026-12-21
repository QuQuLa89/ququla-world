package com.ququla89.ququlaworld.seed.gui

import org.bukkit.Material
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

data class TowerPos(val world: String, val x: Int, val y: Int, val z: Int)

class SieveGuiHolder(val pos: TowerPos, val stagedSeeds: LinkedHashMap<Material, Int> = linkedMapOf()) :
    InventoryHolder {
    private var boundInventory: Inventory? = null

    fun bind(inventory: Inventory) {
        boundInventory = inventory
    }

    override fun getInventory(): Inventory =
        checkNotNull(boundInventory) { "SieveGuiHolder inventory has not been bound yet." }
}
