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
import java.util.Locale

class PlayerLifecycleListener(
    private val service: WorldCoreService,
    private val deliveryChestItem: DeliveryChestItem,
    private val chatDisplayListener: ChatDisplayListener? = null,
) : Listener {
    @EventHandler(priority = EventPriority.NORMAL)
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val player = event.player
        service.recordPlayerJoin(player.uniqueId, player.name)
        chatDisplayListener?.applyTabListName(player)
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
                    "王国からの納品報酬が反映されました！（+${settled.totalPoints} G / 現在: ${settled.newBalance} G）",
                    NamedTextColor.GOLD,
                ),
            )
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onPlayerDeath(event: PlayerDeathEvent) {
        val player = event.player
        val result = service.applyReviveFee(player.uniqueId)
        if (result.feeDeducted > 0L) {
            val discountNote =
                if (result.discountRate > 0.0) {
                    val percentText = String.format(Locale.ROOT, "%.1f", result.discountRate * 100.0)
                    val rankPrefix = result.rankName?.let { "$it " }.orEmpty()
                    "（${rankPrefix}爵位特典: -$percentText% 適用）"
                } else {
                    ""
                }
            player.sendMessage(
                Component.text(
                    "蘇生代として ${result.feeDeducted} G が差し引かれました。（残り: ${result.newBalance} G）$discountNote",
                    NamedTextColor.RED,
                ),
            )
        }
    }
}
