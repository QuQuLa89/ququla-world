package com.ququla89.ququlaworld.carrier.command

import com.ququla89.ququlaworld.carrier.gui.CarrierCollectionGui
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class CarrierCommand(
    private val service: WorldCarrierService,
    private val collectionGui: CarrierCollectionGui,
) : BasicCommand {
    override fun execute(
        commandSourceStack: CommandSourceStack,
        args: Array<String>,
    ) {
        val player = commandSourceStack.sender as? Player
        if (player == null) {
            commandSourceStack.sender.sendMessage(
                Component.text("このコマンドはプレイヤーのみ実行できます。", NamedTextColor.RED),
            )
            return
        }

        if (args.isEmpty()) {
            collectionGui.open(player, 0)
            return
        }

        if (args.size == 1 && args[0].equals("text", ignoreCase = true)) {
            sendTextCollection(player)
            return
        }

        player.sendMessage(
            Component.text("使い方: /carrier（GUI表示） または /carrier text（チャット表示）", NamedTextColor.YELLOW),
        )
    }

    override fun suggest(
        commandSourceStack: CommandSourceStack,
        args: Array<String>,
    ): Collection<String> =
        if (args.size <= 1) {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text").filter { it.startsWith(prefix) }
        } else {
            emptyList()
        }

    private fun sendTextCollection(player: Player) {
        val entries = service.getCollectionEntries(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val catalogCount = service.getConfig().mobCatalog.size
        val deliveredCatalog = entries.count { it.isCatalogMob && it.record != null }

        player.sendMessage(
            Component.text(
                "=== MOB納品コレクション ($deliveredCatalog/$catalogCount 種 / 累計 ${summary.totalDeliveredMobs} 体 / ${summary.totalEarnedPoints} pt) ===",
                NamedTextColor.GOLD,
            ),
        )
        for (entry in entries) {
            val record = entry.record
            if (record != null) {
                player.sendMessage(
                    Component.text(
                        "・${entry.displayName}: ${record.deliveredCount} 体 (累計 ${record.totalPoints} pt / 1体 ${entry.deliveryPoints} pt)",
                        NamedTextColor.GREEN,
                    ),
                )
            } else {
                player.sendMessage(
                    Component.text(
                        "・${entry.displayName} (未納品 / ${entry.deliveryPoints} pt)",
                        NamedTextColor.GRAY,
                    ),
                )
            }
        }
    }
}
