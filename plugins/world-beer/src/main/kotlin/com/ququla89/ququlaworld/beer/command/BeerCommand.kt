package com.ququla89.ququlaworld.beer.command

import com.ququla89.ququlaworld.beer.gui.BeerCollectionGui
import com.ququla89.ququlaworld.beer.service.BrewingCalculator
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class BeerCommand(private val service: WorldBeerService, private val collectionGui: BeerCollectionGui) : BasicCommand {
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

        when (args[0].lowercase()) {
            "text" -> sendTextCollection(player)

            "ingredients" -> sendIngredientList(player)

            else ->
                player.sendMessage(
                    Component.text(
                        "使い方: /beer [text|ingredients] （短縮: /wb）",
                        NamedTextColor.YELLOW,
                    ),
                )
        }
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> =
        if (args.size <= 1) {
            val prefix = args.firstOrNull()?.lowercase().orEmpty()
            listOf("text", "ingredients").filter { it.startsWith(prefix) }
        } else {
            emptyList()
        }

    private fun sendTextCollection(player: Player) {
        val recipes = service.getRecipes()
        val records = service.getPlayerRecords(player.uniqueId)
        val summary = service.getPlayerSummary(player.uniqueId)

        player.sendMessage(
            Component.text(
                "=== 造酒コレクション (${summary.discoveredRecipes}/${recipes.size} 種 / 累計醸造 ${summary.totalBrewed} 本 / 納品 ${summary.totalDelivered} 本) ===",
                NamedTextColor.GOLD,
            ),
        )
        for (recipe in recipes) {
            val record = records[recipe.id]
            if (record != null && record.brewedCount > 0L) {
                val rankText = record.bestRank?.displayName ?: "なし"
                player.sendMessage(
                    Component.text(
                        "・${recipe.displayName}: 醸造 ${record.brewedCount} 本 / 納品 ${record.deliveredCount} 本 | 最高 $rankText",
                        NamedTextColor.WHITE,
                    ),
                )
            } else {
                player.sendMessage(
                    Component.text(
                        "・${recipe.displayName} (未醸造 / 基礎 ${recipe.baseGold} G) — ${recipe.hint}",
                        NamedTextColor.GRAY,
                    ),
                )
            }
        }
    }

    private fun sendIngredientList(player: Player) {
        val ingredients = service.getIngredients()
        player.sendMessage(
            Component.text("=== 造酒対応素材 (${ingredients.size} 種・風味傾向のみ) ===", NamedTextColor.GOLD),
        )
        for (def in ingredients) {
            player.sendMessage(
                Component.text(
                    "・${def.displayName} (${def.material.name}): ${BrewingCalculator.describeIngredientTraits(def)}",
                    NamedTextColor.AQUA,
                ),
            )
        }
    }
}
