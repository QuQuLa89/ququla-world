package com.ququla89.ququlaworld.seed.listener

import com.ququla89.ququlaworld.seed.gui.SieveGui
import org.bukkit.Material
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot

class SieveListener(private val sieveGui: SieveGui) : Listener {
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        if (event.action != Action.RIGHT_CLICK_BLOCK) return
        val block = event.clickedBlock ?: return
        if (block.type != Material.COMPOSTER) return

        val middle = block.getRelative(0, -1, 0)
        val bottom = block.getRelative(0, -2, 0)
        if (!isSieveTower(block.type, middle.type, bottom.type)) return

        val player = event.player
        if (player.isSneaking) return

        event.isCancelled = true
        sieveGui.open(player, block)
    }

    companion object {
        private val CATCH_BLOCKS = setOf(Material.BARREL, Material.CHEST, Material.TRAPPED_CHEST)

        fun isSieveTower(top: Material, middle: Material, bottom: Material): Boolean =
            top == Material.COMPOSTER && middle == Material.IRON_BARS && bottom in CATCH_BLOCKS
    }
}
