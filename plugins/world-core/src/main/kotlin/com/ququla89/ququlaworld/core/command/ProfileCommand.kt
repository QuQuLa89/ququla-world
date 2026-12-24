package com.ququla89.ququlaworld.core.command

import com.ququla89.ququlaworld.core.gui.ProfileGui
import com.ququla89.ququlaworld.core.gui.ProfileScreen
import com.ququla89.ququlaworld.core.service.WorldCoreService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class ProfileCommand(private val service: WorldCoreService, private val profileGui: ProfileGui) : BasicCommand {
    override fun execute(commandSourceStack: CommandSourceStack, args: Array<String>) {
        val player = commandSourceStack.sender as? Player
        if (player == null) {
            commandSourceStack.sender.sendMessage(
                Component.text("このコマンドはプレイヤーのみ実行できます。", NamedTextColor.RED),
            )
            return
        }

        if (args.isEmpty()) {
            settleAndNotify(player)
            profileGui.open(player, ProfileScreen.Main)
            return
        }

        if (args.size == 1) {
            when (args[0].lowercase()) {
                "text" -> {
                    settleAndNotify(player)
                    sendTextProfile(player)
                    return
                }

                "rank", "nobility" -> {
                    settleAndNotify(player)
                    profileGui.open(player, ProfileScreen.Nobility(false))
                    return
                }

                "medal", "medals" -> {
                    settleAndNotify(player)
                    profileGui.open(player, ProfileScreen.Medals(0, null))
                    return
                }

                "donate", "donation" -> {
                    settleAndNotify(player)
                    profileGui.open(player, ProfileScreen.Donation(null))
                    return
                }
            }
        }

        player.sendMessage(
            Component.text(
                "使い方: /profile [text|rank|medal|donate] （短縮: /pf [text|rank|medal|donate]）",
                NamedTextColor.YELLOW,
            ),
        )
    }

    override fun suggest(commandSourceStack: CommandSourceStack, args: Array<String>): Collection<String> {
        if (args.size <= 1) {
            val prefix = args.firstOrNull().orEmpty()
            return listOf("text", "rank", "medal", "donate").filter { it.startsWith(prefix, ignoreCase = true) }
        }
        return emptyList()
    }

    private fun settleAndNotify(player: Player) {
        val settled = service.settleDueDeliveries(player.uniqueId) ?: return
        player.sendMessage(
            Component.text(
                "王国からの納品報酬が反映されました！（+${settled.totalPoints} G / 現在: ${settled.newBalance} G）",
                NamedTextColor.GOLD,
            ),
        )
    }

    private fun sendTextProfile(player: Player) {
        val profile = service.getProfile(player.uniqueId)
        val definitions = service.getAchievementDefinitions()
        val now = service.currentEpochSeconds()

        val badge = service.getDisplayBadge(player.uniqueId)
        val totalDonated = service.getPlayerTotalDonated(player.uniqueId)
        val fund = service.getKingdomFundStatus()

        player.sendMessage(Component.text("=== ${player.name} の王国プロフィール ===", NamedTextColor.GOLD))
        player.sendMessage(Component.text("爵位: ${badge.rank.name}", badge.rank.textColor))
        val medalText = badge.equippedMedal?.let { "${it.symbol} ${it.name}" } ?: "未装備"
        player.sendMessage(Component.text("装備中の勲章: $medalText", badge.equippedMedal?.textColor ?: NamedTextColor.GRAY))
        player.sendMessage(Component.text("所持ゴールド: ${profile.points} G", NamedTextColor.YELLOW))
        player.sendMessage(Component.text("累計寄付額: $totalDonated G", NamedTextColor.GREEN))
        player.sendMessage(Component.text("累計納品数: ${profile.totalDeliveredItems} 個", NamedTextColor.AQUA))
        if (fund.isEventActive) {
            val eventRem = WorldCoreService.formatRemainingDuration(fund.eventRemainingSeconds)
            player.sendMessage(
                Component.text(
                    "開催中イベント: ${fund.eventName}（残り $eventRem）",
                    NamedTextColor.GOLD,
                ),
            )
        }

        if (profile.pendingDeliveriesCount > 0) {
            val nextSec = profile.nextDeliveryAtEpochSec
            val remainingText =
                if (nextSec != null) {
                    WorldCoreService.formatRemainingDuration((nextSec - now).coerceAtLeast(0L))
                } else {
                    "計算中"
                }
            player.sendMessage(
                Component.text(
                    "入金待ち納品: ${profile.pendingDeliveriesCount} 件（予定合計: +${profile.pendingPointsTotal} G / 次回まで: $remainingText）",
                    NamedTextColor.GREEN,
                ),
            )
        } else {
            player.sendMessage(Component.text("入金待ち納品: なし", NamedTextColor.GRAY))
        }

        if (profile.unlockedAchievements.isEmpty()) {
            player.sendMessage(Component.text("解除済み実績: まだありません", NamedTextColor.GRAY))
        } else {
            val names =
                profile.unlockedAchievements.joinToString(" / ") { id ->
                    definitions[id]?.name ?: id
                }
            player.sendMessage(
                Component.text(
                    "解除済み実績 (${profile.unlockedAchievements.size}): $names",
                    NamedTextColor.LIGHT_PURPLE,
                ),
            )
        }
    }
}
