package com.ququla89.ququlaworld.stew.gui

import com.ququla89.ququlaworld.stew.storage.CauldronPos
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder

class CauldronGuiHolder(val pos: CauldronPos, var discardArmed: Boolean = false) : InventoryHolder {
    private var boundInventory: Inventory? = null

    fun bind(inventory: Inventory) {
        boundInventory = inventory
    }

    override fun getInventory(): Inventory =
        checkNotNull(boundInventory) { "CauldronGuiHolder inventory has not been bound yet." }
}
