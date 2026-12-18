package com.ququla89.ququlaworld.core.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class ProfileGuiHolder(
    val screen: ProfileScreen,
) : InventoryHolder {
    private lateinit var backingInventory: Inventory

    fun bind(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory = backingInventory
}
