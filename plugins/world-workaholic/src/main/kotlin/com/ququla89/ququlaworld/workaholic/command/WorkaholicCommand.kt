package com.ququla89.ququlaworld.workaholic.command

import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.gui.WorkaholicGui
import com.ququla89.ququlaworld.workaholic.service.EligibilityResult
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class WorkaholicCommand(private val service: WorldWorkaholicService, private val gui: WorkaholicGui) : BasicCommand {
    override fun execute(commandSourceStack: CommandSourceStack, args: Array<String>) {
        val player = commandSourceStack.sender as? Player
        if (player == null) {
            commandSourceStack.sender.sendMessage(
                Component.text("このコマンドはプレイヤーのみ実行できます。", NamedTextColor.RED),
            )
            return
        }

        if (args.isEmpty()) {
            gui.open(player)
            return
        }

        when (args[0].lowercase()) {
            "text" -> {
                var kingdomOnly = false
                val tier =
                    if (args.size >= 2) {
                        if (args[1].equals("kingdom", ignoreCase = true)) {
                            kingdomOnly = true
                            null
                        } else {
                            WorkaholicTier.fromConfigKey(args[1]).also {
                                if (it == null) {
                                    player.sendMessage(
                                        Component.text(
                                            "不明な分類です。kingdom / common / uncommon / rare / epic / mythic から指定してください。",
                                            NamedTextColor.RED,
                                        ),
                                    )
                                    return
                                }
                            }
                        }
                    } else {
                        null
                    }
                sendTextSummary(player, tier, kingdomOnly)
            }

            "check" -> sendHandItemCheck(player)

            else ->
                player.sendMessage(
                    Component.text(
                        "使い方: /workaholic [text [kingdom|tier]|check] （短縮: /ww）",
                        NamedTextColor.YELLOW,
                    ),
                )
        }
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> = when {
        args.size <= 1 -> {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text", "check").filter { it.startsWith(prefix) }
        }

        args.size == 2 && args[0].equals("text", ignoreCase = true) -> {
            val prefix = args[1].lowercase()
            (listOf("kingdom") + WorkaholicTier.entries.map { it.configKey }).filter { it.startsWith(prefix) }
        }

        else -> emptyList()
    }

    private fun sendTextSummary(player: Player, tierFilter: WorkaholicTier?, kingdomOnly: Boolean) {
        val catalog = service.getCatalogList()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)

        val scope =
            when {
                kingdomOnly -> catalog.filter { service.isWorldCoreVanillaMaterial(it.material) }
                tierFilter != null -> catalog.filter { it.tier == tierFilter }
                else -> catalog.filter { (records[it.material.name]?.deliveredCount ?: 0L) > 0L }
            }

        player.sendMessage(
            Component.text(
                "=== 王国納品図鑑 (${summary.completedMaterials}/${catalog.size} 品目達成 / 累計 ${summary.totalDeliveredItems} 個 / ボーナス ${summary.totalBonusGold} G) ===",
                NamedTextColor.GOLD,
            ),
        )

        if (scope.isEmpty()) {
            player.sendMessage(
                Component.text(
                    when {
                        kingdomOnly -> "王国指定品がありません。"
                        tierFilter != null -> "指定難度の対象品目はありません。"
                        else -> "まだ納品記録がありません。王国納品用チェストへアイテムを入れてみましょう。"
                    },
                    NamedTextColor.GRAY,
                ),
            )
            return
        }

        val sorted =
            scope.sortedWith(
                compareByDescending<com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalogEntry> {
                    records[it.material.name]?.completed == true
                }.thenByDescending { records[it.material.name]?.deliveredCount ?: 0L }
                    .thenBy { it.material.name },
            )
        for (entry in sorted.take(TEXT_LIMIT)) {
            val record = records[entry.material.name]
            val count = record?.deliveredCount ?: 0L
            val status = if (record?.completed == true) "[達成]" else "[進行]"
            val color = if (record?.completed == true) NamedTextColor.GREEN else NamedTextColor.WHITE
            val tierName = service.getConfig().getTierSettings(entry.tier).displayName
            player.sendMessage(
                Component.text(
                    "・$status ${entry.material.name} ($tierName): $count / ${entry.targetCount} 個 (ボーナス ${entry.bonusGold} G)",
                    color,
                ),
            )
        }
        if (sorted.size > TEXT_LIMIT) {
            player.sendMessage(
                Component.text("...ほか ${sorted.size - TEXT_LIMIT} 件（GUI /ww で全件確認できます）", NamedTextColor.GRAY),
            )
        }
    }

    private fun sendHandItemCheck(player: Player) {
        val item = player.inventory.itemInMainHand
        if (item.type.isAir || item.amount <= 0) {
            player.sendMessage(
                Component.text("メインハンドに判定したいアイテムを持って実行してください。", NamedTextColor.YELLOW),
            )
            return
        }

        when (val result = service.checkEligibility(item)) {
            is EligibilityResult.Ineligible ->
                player.sendMessage(Component.text("判定結果: 対象外 — ${result.reason}", NamedTextColor.RED))

            is EligibilityResult.Eligible -> {
                val entry = result.entry
                val record = service.getPlayerRecords(player.uniqueId)[entry.material.name]
                val delivered = record?.deliveredCount ?: 0L
                val status = if (record?.completed == true) "達成済み" else "未達成"
                val tierName = service.getConfig().getTierSettings(entry.tier).displayName
                player.sendMessage(
                    Component.text(
                        "判定結果: 納品可能 (${entry.material.name} / $tierName)",
                        NamedTextColor.GREEN,
                    ),
                )
                player.sendMessage(
                    Component.text(
                        "進捗: $delivered / ${entry.targetCount} 個 ($status) | 達成ボーナス: ${entry.bonusGold} G",
                        NamedTextColor.YELLOW,
                    ),
                )
                val kingdomPrice = service.getWorldCoreVanillaUnitGold(entry.material)
                val priceLine =
                    if (kingdomPrice != null) {
                        "納品単価: +$kingdomPrice G / 1個（王国指定品・開拓進捗にも加算）"
                    } else {
                        "通常納品単価: +${entry.unitGold} G / 1個"
                    }
                player.sendMessage(Component.text(priceLine, NamedTextColor.AQUA))
            }
        }
    }

    companion object {
        private const val TEXT_LIMIT = 15
    }
}
