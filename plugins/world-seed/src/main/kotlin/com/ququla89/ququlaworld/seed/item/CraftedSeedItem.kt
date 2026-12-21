package com.ququla89.ququlaworld.seed.item

import com.ququla89.ququlaworld.seed.config.SeedDefinition
import com.ququla89.ququlaworld.seed.config.WorldSeedConfig
import com.ququla89.ququlaworld.seed.service.SeedRank
import com.ququla89.ququlaworld.seed.service.SeedSelectorCalculator
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

data class CraftedSeedMeta(val seedId: String, val rank: SeedRank)

class CraftedSeedItem(plugin: Plugin) {
    private val keySeedId = NamespacedKey(plugin, KEY_SEED_ID)
    private val keyRank = NamespacedKey(plugin, KEY_RANK)

    fun create(seed: SeedDefinition, rank: SeedRank, amount: Int): ItemStack {
        val item = ItemStack(seed.material, amount.coerceIn(1, seed.material.maxStackSize.coerceAtLeast(1)))
        val meta = item.itemMeta
        meta.setEnchantmentGlintOverride(true)
        try {
            val hideFlag = ItemFlag.entries.firstOrNull { it.name == "HIDE_ADDITIONAL_TOOLTIP" }
            if (hideFlag != null) {
                meta.addItemFlags(hideFlag)
            }
        } catch (_: Throwable) {
            // API非対応環境ではフラグ付与をスキップする
        }

        val rankColor = rankColor(rank)
        meta.displayName(noItalic(Component.text("[${rank.displayName}] ${seed.displayName}", rankColor)))

        val unitGold = SeedSelectorCalculator.calculateUnitGold(seed.baseGold, rank)
        meta.lore(
            listOf(
                noItalic(Component.text("品質ランク: ${rank.displayName}", rankColor)),
                noItalic(Component.text("王国納品価値: $unitGold G / 粒", NamedTextColor.GOLD)),
                Component.empty(),
                noItalic(Component.text("コレクション・王国納品用のため植えたり消費できません。", NamedTextColor.GRAY)),
            ),
        )

        val pdc = meta.persistentDataContainer
        pdc.set(keySeedId, PersistentDataType.STRING, seed.id)
        pdc.set(keyRank, PersistentDataType.STRING, rank.name)
        item.itemMeta = meta
        return item
    }

    fun isCraftedSeed(item: ItemStack?): Boolean = readMetadata(item) != null

    fun readMetadata(item: ItemStack?): CraftedSeedMeta? {
        if (item == null || item.amount <= 0) return null
        val pdc = item.persistentDataContainer
        val seedId = pdc.get(keySeedId, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val rank = SeedRank.fromName(pdc.get(keyRank, PersistentDataType.STRING)) ?: return null
        return CraftedSeedMeta(seedId = seedId, rank = rank)
    }

    companion object {
        const val KEY_SEED_ID = "seed_id"
        const val KEY_RANK = "rank"

        fun isVanillaSeed(item: ItemStack?, config: WorldSeedConfig): Boolean {
            if (item == null || item.amount <= 0) return false
            if (config.getSeed(item.type) == null) return false
            val meta = item.itemMeta ?: return true
            if (!meta.persistentDataContainer.isEmpty) return false
            if (meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants()) return false
            return true
        }

        fun rankColor(rank: SeedRank): NamedTextColor = when (rank) {
            SeedRank.COMMON -> NamedTextColor.WHITE
            SeedRank.FINE -> NamedTextColor.GREEN
            SeedRank.PRIME -> NamedTextColor.AQUA
            SeedRank.EXQUISITE -> NamedTextColor.GOLD
        }

        private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)
    }
}
