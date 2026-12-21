package com.ququla89.ququlaworld.seed.command

import com.ququla89.ququlaworld.seed.gui.SeedCollectionGui
import com.ququla89.ququlaworld.seed.service.SeedSelectorCalculator
import com.ququla89.ququlaworld.seed.service.WorldSeedService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player
import java.util.Locale

class SeedCommand(private val service: WorldSeedService, private val collectionGui: SeedCollectionGui) : BasicCommand {
    override fun execute(commandSourceStack: CommandSourceStack, args: Array<String>) {
        val player = commandSourceStack.sender as? Player
        if (player == null) {
            commandSourceStack.sender.sendMessage(
                Component.text("このコマンドはプレイヤーのみ実行できます。", NamedTextColor.RED),
            )
            return
        }

        if (args.isEmpty()) {
            collectionGui.open(player)
            return
        }

        when (args[0].lowercase()) {
            "text" -> sendTextSummary(player)

            "list" -> sendSeedList(player)

            else ->
                player.sendMessage(
                    Component.text("使い方: /seed [text|list] （短縮: /wseed）", NamedTextColor.YELLOW),
                )
        }
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> = when {
        args.size <= 1 -> {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text", "list").filter { it.startsWith(prefix) }
        }

        else -> emptyList()
    }

    private fun sendTextSummary(player: Player) {
        val config = service.getConfig()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)

        player.sendMessage(
            Component.text(
                "=== 厳選の種図鑑 (${summary.discoveredSeeds}/${config.seedList.size} 種発見 / 選別 ${summary.totalSieved} / 当選 ${summary.totalFound} / 納品 ${summary.totalDelivered}) ===",
                NamedTextColor.GOLD,
            ),
        )
        for (seed in config.seedList) {
            val rec = records[seed.id]
            val highest = rec?.highestRank
            if (rec != null && rec.foundCount > 0L && highest != null) {
                val gold = SeedSelectorCalculator.calculateUnitGold(seed.baseGold, highest)
                player.sendMessage(
                    Component.text(
                        "・[発見] ${seed.displayName} (最高: ${highest.displayName} / $gold G) 選別:${rec.sievedCount} 当選:${rec.foundCount} 納品:${rec.deliveredCount}",
                        NamedTextColor.GREEN,
                    ),
                )
            } else {
                player.sendMessage(
                    Component.text("・[未発見] ??? — ヒント: ${seed.hint}", NamedTextColor.GRAY),
                )
            }
        }
    }

    private fun sendSeedList(player: Player) {
        val seeds = service.getConfig().seedList
        player.sendMessage(Component.text("=== 種ふるい選別機 対応種一覧 (${seeds.size} 種) ===", NamedTextColor.GOLD))
        for (seed in seeds) {
            val chancePct = String.format(Locale.ROOT, "%.1f", seed.selectChance * 100.0)
            val bmPct = String.format(Locale.ROOT, "%.0f", seed.boneMealChance * 100.0)
            player.sendMessage(
                Component.text(
                    "・${seed.displayName} (基本 ${seed.baseGold} G / 当選率 $chancePct% / 外れ骨粉率 $bmPct%)",
                    NamedTextColor.AQUA,
                ),
            )
        }
        player.sendMessage(
            Component.text("※配置: 上=コンポスター / 中=鉄格子 / 下=樽またはチェスト。上のコンポスターを右クリックで開きます。", NamedTextColor.GRAY),
        )
    }
}
