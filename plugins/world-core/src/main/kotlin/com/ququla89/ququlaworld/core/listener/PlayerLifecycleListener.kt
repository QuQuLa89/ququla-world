package com.ququla89.ququlaworld.core.listener

import com.ququla89.ququlaworld.core.chest.DeliveryChestItem
import com.ququla89.ququlaworld.core.service.WorldCoreService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.player.PlayerJoinEvent

class PlayerLifecycleListener(
    private val service: WorldCoreService,
    private val deliveryChestItem: DeliveryChestItem,
) : Listener {
    @EventHandler(priority = EventPriority.NORMAL)
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val player = event.player
        if (service.claimStarterChestGrant(player.uniqueId)) {
            val starterChests = deliveryChestItem.create(2)
            val leftovers = player.inventory.addItem(starterChests)
            for (leftover in leftovers.values) {
                player.world.dropItemNaturally(player.location, leftover)
            }
            player.sendMessage(
                Component.text(
                    "王国から初期支給として「王国納品用チェスト」を2個受け取りました！",
                    NamedTextColor.GOLD,
                ),
            )
        }

        val settled = service.settleDueDeliveries(player.uniqueId)
        if (settled != null) {
            player.sendMessage(
                Component.text(
                    "王国からの納品報酬が反映されました！（+${settled.totalPoints} pt / 現在: ${settled.newBalance} pt）",
                    NamedTextColor.GOLD,
                ),
            )
        }
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val player = event.player
        val result = service.applyReviveFee(player.uniqueId)
        if (result.feeDeducted > 0L) {
            player.sendMessage(
                Component.text(
                    "蘇生代として ${result.feeDeducted} pt が差し引かれました。（残り: ${result.newBalance} pt）",
                    NamedTextColor.RED,
                ),
            )
        }
    }
}
