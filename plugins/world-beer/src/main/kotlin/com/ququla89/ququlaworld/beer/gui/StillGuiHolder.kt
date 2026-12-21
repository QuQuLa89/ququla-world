package com.ququla89.ququlaworld.beer.gui

import com.ququla89.ququlaworld.beer.storage.StillPos
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class StillGuiHolder(val pos: StillPos, val confirmDiscard: Boolean = false) : InventoryHolder {
    private lateinit var backingInventory: Inventory

    fun bind(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory = backingInventory
}
