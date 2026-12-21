package com.ququla89.ququlaworld.seed.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class SeedCollectionGuiHolder(val page: Int) : InventoryHolder {
    private var boundInventory: Inventory? = null

    fun bind(inventory: Inventory) {
        boundInventory = inventory
    }

    override fun getInventory(): Inventory =
        checkNotNull(boundInventory) { "SeedCollectionGuiHolder inventory has not been bound yet." }
}
