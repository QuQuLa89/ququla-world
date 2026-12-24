package com.ququla89.ququlaworld.core.listener

import com.ququla89.ququlaworld.core.service.PlayerDisplayBadge
import com.ququla89.ququlaworld.core.service.WorldCoreService
import io.papermc.paper.chat.ChatRenderer
import io.papermc.paper.event.player.AsyncChatEvent
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener

class ChatDisplayListener(private val service: WorldCoreService) : Listener {
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onAsyncChat(event: AsyncChatEvent) {
        val badge = service.getDisplayBadge(event.player.uniqueId)
        event.renderer(
            ChatRenderer { source, _, message, _ ->
                Component
                    .text("<", NamedTextColor.GRAY)
                    .append(formatPlayerDisplayName(source.name, badge))
                    .append(Component.text("> ", NamedTextColor.GRAY))
                    .append(message)
            },
        )
    }

    fun applyTabListName(player: Player) {
        val badge = service.getDisplayBadge(player.uniqueId)
        player.playerListName(formatPlayerDisplayName(player.name, badge))
    }

    companion object {
        fun formatPlayerDisplayName(playerName: String, badge: PlayerDisplayBadge): Component {
            var component = Component.empty()
            if (badge.rank.level > 0) {
                component =
                    component.append(
                        Component.text("[${badge.rank.name}] ", badge.rank.textColor),
                    )
            }
            val medal = badge.equippedMedal
            if (medal != null) {
                component =
                    component.append(
                        Component.text("${medal.symbol} ", medal.textColor),
                    )
            }
            return component.append(Component.text(playerName, NamedTextColor.WHITE))
        }
    }
}
