package com.ququla89.ququlaworld.stew.command

import com.ququla89.ququlaworld.stew.config.StewIngredientCategory
import com.ququla89.ququlaworld.stew.gui.StewCollectionGui
import com.ququla89.ququlaworld.stew.service.StewRecipeCalculator
import com.ququla89.ququlaworld.stew.service.WorldStewService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class StewCommand(private val service: WorldStewService, private val collectionGui: StewCollectionGui) : BasicCommand {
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

            "ingredients" -> sendIngredientList(player)

            else ->
                player.sendMessage(
                    Component.text("使い方: /stew [text|ingredients] （短縮: /ws）", NamedTextColor.YELLOW),
                )
        }
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> = when {
        args.size <= 1 -> {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text", "ingredients").filter { it.startsWith(prefix) }
        }

        else -> emptyList()
    }

    private fun sendTextSummary(player: Player) {
        val config = service.getConfig()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)
        val specialtyTotal = config.specialtyRecipes.size

        player.sendMessage(
            Component.text(
                "=== 大釜シチュー図鑑 (名物 ${summary.discoveredSpecialtyRecipes}/$specialtyTotal 発見 / 累計調理 ${summary.totalCooked} 皿 / 納品 ${summary.totalDelivered} 皿) ===",
                NamedTextColor.GOLD,
            ),
        )
        for (recipe in config.recipes) {
            val rec = records[recipe.id]
            if (rec != null && rec.cookedCount > 0) {
                val gold = StewRecipeCalculator.calculateUnitGold(recipe.baseGold, rec.highestRank)
                player.sendMessage(
                    Component.text(
                        "・[発見] ${recipe.displayName} (最高: ${rec.highestRank.displayName} / $gold G) 調理:${rec.cookedCount} 納品:${rec.deliveredCount}",
                        NamedTextColor.GREEN,
                    ),
                )
            } else {
                player.sendMessage(
                    Component.text("・[未発見] ??? — ヒント: ${recipe.hint}", NamedTextColor.GRAY),
                )
            }
        }
    }

    private fun sendIngredientList(player: Player) {
        val ingredients = service.getConfig().ingredients.values
        player.sendMessage(Component.text("=== 大釜シチュー 対応具材一覧 (${ingredients.size} 種) ===", NamedTextColor.GOLD))
        for (category in StewIngredientCategory.entries) {
            val grouped = ingredients.filter { it.category == category }
            if (grouped.isEmpty()) continue
            val names = grouped.joinToString(" / ") { it.displayName }
            player.sendMessage(Component.text("【${category.displayName}】$names", NamedTextColor.AQUA))
        }
        player.sendMessage(
            Component.text("※点灯した焚き火（通常／魂）の上の大釜を右クリックすると煮込み台が開きます。", NamedTextColor.GRAY),
        )
    }
}
