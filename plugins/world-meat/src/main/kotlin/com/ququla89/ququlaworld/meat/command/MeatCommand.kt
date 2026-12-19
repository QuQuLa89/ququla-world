package com.ququla89.ququlaworld.meat.command

import com.ququla89.ququlaworld.meat.gui.MeatCollectionGui
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.service.WorldMeatService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class MeatCommand(
    private val service: WorldMeatService,
    private val collectionGui: MeatCollectionGui,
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
            Component.text("使い方: /meat（GUI表示） または /meat text（チャット表示）", NamedTextColor.YELLOW),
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
        val meatList = service.getMeatList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)

        player.sendMessage(
            Component.text(
                "=== 燻製肉コレクション (${summary.discoveredMeats}/${meatList.size} 種 / 累計作成 ${summary.totalSmoked} 個 / 納品 ${summary.totalDelivered} 個) ===",
                NamedTextColor.GOLD,
            ),
        )
        for (meat in meatList) {
            val record = records[meat.id]
            if (record != null && record.smokedCount > 0L) {
                val rankText = record.bestRank?.displayName ?: "なし"
                val aromaText = record.bestAroma?.let { SmokedMeatItem.formatScore(it) } ?: "-"
                val umamiText = record.bestUmami?.let { SmokedMeatItem.formatScore(it) } ?: "-"
                player.sendMessage(
                    Component.text(
                        "・${meat.displayName}: 作成 ${record.smokedCount} 個 / 納品 ${record.deliveredCount} 個 | 最高 $rankText (香り $aromaText / 旨味 $umamiText)",
                        NamedTextColor.WHITE,
                    ),
                )
            } else {
                player.sendMessage(
                    Component.text(
                        "・${meat.displayName} (未作成 / 基礎 ${meat.basePoints} pt)",
                        NamedTextColor.GRAY,
                    ),
                )
            }
        }
    }
}
