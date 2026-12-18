package com.ququla89.ququlaworld.core.chest

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

class DeliveryChestItem(
    plugin: Plugin,
) {
    private val key = NamespacedKey(plugin, PDC_KEY_NAME)

    fun create(amount: Int = 1): ItemStack {
        val stack = ItemStack(Material.CHEST, amount.coerceAtLeast(1))
        val meta = stack.itemMeta
        meta.displayName(
            Component
                .text("王国納品用チェスト", NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false),
        )
        meta.lore(
            listOf(
                Component
                    .text("設置して納品対象アイテムを入れ、", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false),
                Component
                    .text("チェストを閉じると王国へ納品されます。", NamedTextColor.GRAY)
                    .decoration(TextDecoration.ITALIC, false),
            ),
        )
        meta.persistentDataContainer.set(key, PersistentDataType.BYTE, 1)
        stack.itemMeta = meta
        return stack
    }

    fun isDeliveryChest(item: ItemStack?): Boolean {
        if (item == null || item.type != Material.CHEST) return false
        val meta = item.itemMeta ?: return false
        return meta.persistentDataContainer.has(key, PersistentDataType.BYTE)
    }

    companion object {
        const val PDC_KEY_NAME = "delivery_chest"
    }
}
