package com.ququla89.ququlaworld.core.command

import com.ququla89.ququlaworld.core.chest.DeliveryChestItem
import com.ququla89.ququlaworld.core.service.WorldCoreService
import io.papermc.paper.command.brigadier.BasicCommand
import io.papermc.paper.command.brigadier.CommandSourceStack
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.CompassMeta

class DeliveryChestCommand(private val deliveryChestItem: DeliveryChestItem) : BasicCommand {
    override fun execute(commandSourceStack: CommandSourceStack, args: Array<String>) {
        val player = commandSourceStack.sender as? Player
        if (player == null) {
            commandSourceStack.sender.sendMessage(
                Component.text("このコマンドはプレイヤーのみ実行できます。", NamedTextColor.RED),
            )
            return
        }

        if (args.isNotEmpty()) {
            player.sendMessage(
                Component.text("使い方: /deliv（メインハンドに通常のチェストを持って引数なしで実行）", NamedTextColor.RED),
            )
            return
        }

        val mainHand = player.inventory.itemInMainHand
        if (mainHand.type != Material.CHEST || mainHand.amount <= 0) {
            player.sendMessage(
                Component.text("メインハンドに通常のチェストを持って実行してください。", NamedTextColor.RED),
            )
            return
        }
        if (deliveryChestItem.isDeliveryChest(mainHand)) {
            player.sendMessage(
                Component.text("手に持っているのはすでに王国納品用チェストです。", NamedTextColor.YELLOW),
            )
            return
        }
        if (!WorldCoreService.isPlainVanillaItem(mainHand)) {
            player.sendMessage(
                Component.text("特殊データ・名前付き・中身入りのチェストは変換できません。", NamedTextColor.RED),
            )
            return
        }

        val contents = player.inventory.storageContents
        val compassCountsBySlot =
            contents.map { item ->
                if (isRegularCompass(item)) item!!.amount else 0
            }
        val plan = WorldCoreService.planCompassConsumption(mainHand.amount, compassCountsBySlot)
        if (plan.convertCount <= 0) {
            player.sendMessage(
                Component.text("インベントリに通常のコンパスがありません。", NamedTextColor.RED),
            )
            return
        }

        for ((slotIndex, deductAmount) in plan.deductionsBySlot) {
            val slotItem = contents[slotIndex] ?: continue
            val remaining = slotItem.amount - deductAmount
            if (remaining <= 0) {
                contents[slotIndex] = null
            } else {
                slotItem.amount = remaining
                contents[slotIndex] = slotItem
            }
        }
        player.inventory.storageContents = contents

        val updatedMainHand = player.inventory.itemInMainHand
        val remainingChests = updatedMainHand.amount - plan.convertCount
        val created = deliveryChestItem.create(plan.convertCount)
        if (remainingChests <= 0) {
            player.inventory.setItemInMainHand(created)
        } else {
            updatedMainHand.amount = remainingChests
            player.inventory.setItemInMainHand(updatedMainHand)
            val leftovers = player.inventory.addItem(created)
            for (leftover in leftovers.values) {
                player.world.dropItemNaturally(player.location, leftover)
            }
        }

        player.sendMessage(
            Component.text(
                "コンパスを${plan.convertCount}個消費し、王国納品用チェストを${plan.convertCount}個作成しました。",
                NamedTextColor.GREEN,
            ),
        )
    }

    companion object {
        internal fun isRegularCompass(item: ItemStack?): Boolean {
            if (item == null || item.type != Material.COMPASS || item.amount <= 0) return false
            if (!WorldCoreService.isPlainVanillaItem(item)) return false
            val compassMeta = item.itemMeta as? CompassMeta ?: return true
            return !compassMeta.hasLodestone() && !compassMeta.isLodestoneCompass
        }
    }
}
