package com.ququla89.ququlaworld.mdc.command

import com.ququla89.ququlaworld.mdc.config.MdcMode
import com.ququla89.ququlaworld.mdc.service.WorldMdcService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.entity.Player

class MdcCommand(
    private val service: WorldMdcService,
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

        if (args.isEmpty() || (args.size == 1 && args[0].equals("status", ignoreCase = true))) {
            sendStatus(player)
            return
        }

        when (val sub = args[0].lowercase()) {
            "toggle" -> {
                val updated = service.toggleAll(player.uniqueId)
                val label = if (updated.anyEnabled()) "ON" else "OFF"
                val color = if (updated.anyEnabled()) NamedTextColor.GREEN else NamedTextColor.GRAY
                player.sendMessage(Component.text("WorldMDC の全モードを $label に切り替えました。", color))
                sendStatus(player)
            }
            "on" -> {
                service.setAll(player.uniqueId, true)
                player.sendMessage(Component.text("WorldMDC の全モードを ON にしました。", NamedTextColor.GREEN))
            }
            "off" -> {
                service.setAll(player.uniqueId, false)
                player.sendMessage(Component.text("WorldMDC の全モードを OFF にしました。", NamedTextColor.GRAY))
            }
            else -> {
                val mode = MdcMode.fromKey(sub)
                if (mode == null) {
                    sendUsage(player)
                    return
                }
                val updated =
                    when (args.getOrNull(1)?.lowercase()) {
                        null -> service.toggleMode(player.uniqueId, mode)
                        "on" -> service.setMode(player.uniqueId, mode, true)
                        "off" -> service.setMode(player.uniqueId, mode, false)
                        else -> {
                            sendUsage(player)
                            return
                        }
                    }
                val enabled = updated.isEnabled(mode)
                val label = if (enabled) "ON" else "OFF"
                val color = if (enabled) NamedTextColor.GREEN else NamedTextColor.GRAY
                player.sendMessage(Component.text("${mode.displayName} を $label にしました。", color))
            }
        }
    }

    override fun suggest(
        commandSourceStack: CommandSourceStack,
        args: Array<String>,
    ): Collection<String> =
        when (args.size) {
            0, 1 -> {
                val prefix = args.firstOrNull()?.lowercase().orEmpty()
                FIRST_ARGS.filter { it.startsWith(prefix) }
            }
            2 -> {
                if (MdcMode.fromKey(args[0]) != null) {
                    val prefix = args[1].lowercase()
                    listOf("on", "off").filter { it.startsWith(prefix) }
                } else {
                    emptyList()
                }
            }
            else -> emptyList()
        }

    private fun sendStatus(player: Player) {
        val settings = service.getSettings(player.uniqueId)
        val stats = service.getStats(player.uniqueId)

        player.sendMessage(Component.text("=== WorldMDC 状態（スニーク中のみ発動）===", NamedTextColor.GOLD))
        for (mode in MdcMode.entries) {
            val enabled = settings.isEnabled(mode)
            val stateText = if (enabled) "ON" else "OFF"
            val stateColor = if (enabled) NamedTextColor.GREEN else NamedTextColor.GRAY
            val count =
                when (mode) {
                    MdcMode.MINE -> stats.veinMinedBlocks
                    MdcMode.DIG -> stats.veinDugBlocks
                    MdcMode.CUT -> stats.veinCutLogs
                    MdcMode.MELON -> stats.veinMelonBlocks
                    MdcMode.CROP -> stats.cropsHarvested
                }
            val unit = if (mode == MdcMode.CROP) "マス" else "ブロック"
            player.sendMessage(
                Component
                    .text("・${mode.displayName} (${mode.key}): ", NamedTextColor.WHITE)
                    .append(Component.text(stateText, stateColor))
                    .append(Component.text(" | 累計 $count $unit", NamedTextColor.DARK_GRAY)),
            )
        }
        player.sendMessage(
            Component.text(
                "切替: /mdc <toggle|on|off> または /mdc <mine|dig|cut|melon|crop> [on|off]",
                NamedTextColor.YELLOW,
            ),
        )
    }

    private fun sendUsage(player: Player) {
        player.sendMessage(
            Component.text(
                "使い方: /mdc [status|toggle|on|off|<mine|dig|cut|melon|crop> [on|off]]",
                NamedTextColor.YELLOW,
            ),
        )
    }

    companion object {
        private val FIRST_ARGS =
            listOf("status", "toggle", "on", "off") + MdcMode.entries.map { it.key }
    }
}
