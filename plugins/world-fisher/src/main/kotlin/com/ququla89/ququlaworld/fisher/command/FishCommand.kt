package com.ququla89.ququlaworld.fisher.command

import com.ququla89.ququlaworld.fisher.gui.FishCollectionGui
import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import com.ququla89.ququlaworld.fisher.service.WorldFisherService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class FishCommand(private val service: WorldFisherService, private val collectionGui: FishCollectionGui) :
    BasicCommand {
    override fun execute(commandSourceStack: CommandSourceStack, args: Array<String>) {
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
            Component.text("使い方: /fish（GUI表示） または /fish text（チャット表示）", NamedTextColor.YELLOW),
        )
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> =
        if (args.size <= 1) {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text").filter { it.startsWith(prefix) }
        } else {
            emptyList()
        }

    private fun sendTextCollection(player: Player) {
        val speciesList = service.getSpeciesList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)

        player.sendMessage(
            Component.text(
                "=== 釣りコレクション (${summary.discoveredSpecies}/${speciesList.size}種 / 累計 ${summary.totalCatches}匹 / 珍品 ${summary.totalOddCatches}匹) ===",
                NamedTextColor.AQUA,
            ),
        )
        for (species in speciesList) {
            val record = records[species.id]
            if (record != null) {
                player.sendMessage(
                    Component.text(
                        "・${species.name}: ${record.catchCount}匹 (珍品 ${record.oddCount}) | " +
                            "体長 ${CustomFishItem.formatSize(
                                record.minSizeCm,
                            )}〜${CustomFishItem.formatSize(record.maxSizeCm)} | " +
                            "重量 ${CustomFishItem.formatWeight(
                                record.minWeightKg,
                            )}〜${CustomFishItem.formatWeight(record.maxWeightKg)}",
                        NamedTextColor.WHITE,
                    ),
                )
            } else {
                val hint = if (species.biomes.isEmpty()) "全バイオーム" else species.biomes.joinToString(", ")
                player.sendMessage(
                    Component.text("・??? (未発見) — 生息域: $hint", NamedTextColor.GRAY),
                )
            }
        }
    }
}
