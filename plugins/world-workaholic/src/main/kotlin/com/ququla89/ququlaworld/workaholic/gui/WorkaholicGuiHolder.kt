package com.ququla89.ququlaworld.workaholic.gui

import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class WorkaholicGuiHolder(val viewState: WorkaholicGuiViewState) : InventoryHolder {
    private lateinit var backingInventory: Inventory

    fun bind(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory = backingInventory
}
