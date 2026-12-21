package com.ququla89.ququlaworld.stew.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class StewCollectionGuiHolder(val page: Int) : InventoryHolder {
    private var boundInventory: Inventory? = null

    fun bind(inventory: Inventory) {
        boundInventory = inventory
    }

    override fun getInventory(): Inventory =
        checkNotNull(boundInventory) { "StewCollectionGuiHolder inventory has not been bound yet." }
}
