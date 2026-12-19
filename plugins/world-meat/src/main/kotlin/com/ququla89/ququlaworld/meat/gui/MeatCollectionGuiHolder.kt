package com.ququla89.ququlaworld.meat.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class MeatCollectionGuiHolder(
    val page: Int,
) : InventoryHolder {
    private lateinit var backingInventory: Inventory

    fun bind(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory = backingInventory
}
