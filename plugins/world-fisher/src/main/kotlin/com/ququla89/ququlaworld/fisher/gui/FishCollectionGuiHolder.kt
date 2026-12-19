package com.ququla89.ququlaworld.fisher.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class FishCollectionGuiHolder(
    val page: Int,
) : InventoryHolder {
    private lateinit var backingInventory: Inventory

    fun bind(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory = backingInventory
}
