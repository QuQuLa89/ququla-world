package com.ququla89.ququlaworld.stew.item

import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.StewRecipeDefinition
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.service.StewOutcome
import com.ququla89.ququlaworld.stew.service.StewRank
import com.ququla89.ququlaworld.stew.service.StewRecipeCalculator
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin

data class CraftedStewMeta(
    val recipeId: String,
    val rank: StewRank,
    val score: Double,
    val fireType: StewFireType,
    val ingredientSummary: String,
    val overStuffed: Boolean = false,
)

class CraftedStewItem(plugin: Plugin) {
    private val keyStewId = NamespacedKey(plugin, KEY_STEW_ID)
    private val keyRank = NamespacedKey(plugin, KEY_RANK)
    private val keyScore = NamespacedKey(plugin, KEY_SCORE)
    private val keyFireType = NamespacedKey(plugin, KEY_FIRE_TYPE)
    private val keyIngredients = NamespacedKey(plugin, KEY_INGREDIENTS_SUMMARY)
    private val keyOverStuffed = NamespacedKey(plugin, KEY_OVER_STUFFED)

    fun create(recipe: StewRecipeDefinition, amount: Int, outcome: StewOutcome): ItemStack {
        val item = ItemStack(Material.SUSPICIOUS_STEW, amount.coerceIn(1, MAX_STACK_SIZE))
        val meta = item.itemMeta
        meta.setMaxStackSize(MAX_STACK_SIZE)
        meta.setEnchantmentGlintOverride(true)
        try {
            val hideFlag = ItemFlag.entries.firstOrNull { it.name == "HIDE_ADDITIONAL_TOOLTIP" }
            if (hideFlag != null) {
                meta.addItemFlags(hideFlag)
            }
        } catch (_: Throwable) {
            // API非対応環境ではフラグ付与をスキップする
        }

        val rankColor = rankColor(outcome.rank)
        meta.displayName(noItalic(Component.text("[${outcome.rank.displayName}] ${recipe.displayName}", rankColor)))

        val unitGold = StewRecipeCalculator.calculateUnitGold(recipe.baseGold, outcome.rank)
        val lore = mutableListOf<Component>()
        lore.add(noItalic(Component.text("品質ランク: ${outcome.rank.displayName}", rankColor)))
        lore.add(noItalic(Component.text("火加減: ${outcome.fireType.displayName}", NamedTextColor.GOLD)))
        if (outcome.overStuffed) {
            lore.add(noItalic(Component.text("状態: 具材を入れすぎ（煮詰まり）", NamedTextColor.RED)))
        }
        lore.add(noItalic(Component.text("使用具材: ${outcome.ingredientSummary}", NamedTextColor.YELLOW)))
        lore.add(noItalic(Component.text("王国納品価値: $unitGold G / 皿", NamedTextColor.GOLD)))
        lore.add(Component.empty())
        lore.add(noItalic(Component.text("スニークしながら消費するとバフ効果（通常右クリック保護）。", NamedTextColor.GRAY)))
        meta.lore(lore)

        val pdc = meta.persistentDataContainer
        pdc.set(keyStewId, PersistentDataType.STRING, recipe.id)
        pdc.set(keyRank, PersistentDataType.STRING, outcome.rank.name)
        pdc.set(keyScore, PersistentDataType.DOUBLE, outcome.score)
        pdc.set(keyFireType, PersistentDataType.STRING, outcome.fireType.name)
        pdc.set(keyIngredients, PersistentDataType.STRING, outcome.ingredientSummary)
        pdc.set(keyOverStuffed, PersistentDataType.BYTE, if (outcome.overStuffed) 1.toByte() else 0.toByte())
        item.itemMeta = meta
        return item
    }

    fun isCraftedStew(item: ItemStack?): Boolean = readMetadata(item) != null

    fun readMetadata(item: ItemStack?): CraftedStewMeta? {
        if (item == null || item.type != Material.SUSPICIOUS_STEW) return null
        val pdc = item.persistentDataContainer
        val stewId = pdc.get(keyStewId, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val rank = StewRank.fromName(pdc.get(keyRank, PersistentDataType.STRING)) ?: return null
        val score = pdc.get(keyScore, PersistentDataType.DOUBLE) ?: return null
        val fireType =
            StewFireType.fromConfigKey(pdc.get(keyFireType, PersistentDataType.STRING)) ?: StewFireType.CAMPFIRE
        val summary = pdc.get(keyIngredients, PersistentDataType.STRING).orEmpty()
        val overStuffed = (pdc.get(keyOverStuffed, PersistentDataType.BYTE) ?: 0.toByte()) == 1.toByte()
        return CraftedStewMeta(
            recipeId = stewId,
            rank = rank,
            score = score,
            fireType = fireType,
            ingredientSummary = summary,
            overStuffed = overStuffed,
        )
    }

    companion object {
        const val KEY_STEW_ID = "stew_id"
        const val KEY_RANK = "rank"
        const val KEY_SCORE = "score"
        const val KEY_FIRE_TYPE = "fire_type"
        const val KEY_INGREDIENTS_SUMMARY = "ingredients_summary"
        const val KEY_OVER_STUFFED = "over_stuffed"
        const val MAX_STACK_SIZE = 16

        fun isVanillaBowl(item: ItemStack?): Boolean = isPlainVanillaItem(item, Material.BOWL)

        fun isVanillaWaterBucket(item: ItemStack?): Boolean = isPlainVanillaItem(item, Material.WATER_BUCKET)

        fun isVanillaIngredient(item: ItemStack?, config: WorldStewConfig): Boolean {
            if (item == null || item.amount <= 0) return false
            if (config.getIngredientProfile(item.type) == null) return false
            return isPlainVanillaItem(item, item.type)
        }

        private fun isPlainVanillaItem(item: ItemStack?, expected: Material): Boolean {
            if (item == null || item.type != expected || item.amount <= 0) return false
            val meta = item.itemMeta ?: return true
            if (!meta.persistentDataContainer.isEmpty) return false
            if (meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants()) return false
            return true
        }

        fun rankColor(rank: StewRank): NamedTextColor = when (rank) {
            StewRank.COMMON -> NamedTextColor.WHITE
            StewRank.FINE -> NamedTextColor.GREEN
            StewRank.PRIME -> NamedTextColor.AQUA
            StewRank.EXQUISITE -> NamedTextColor.GOLD
        }

        private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)
    }
}
