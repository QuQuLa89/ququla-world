package com.ququla89.ququlaworld.beer.item

import com.ququla89.ququlaworld.beer.config.BeerRecipeDefinition
import com.ququla89.ququlaworld.beer.service.BeerRank
import com.ququla89.ququlaworld.beer.service.BrewingCalculator
import com.ququla89.ququlaworld.beer.service.BrewingOutcome
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.PotionMeta
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import org.bukkit.potion.PotionType
import java.util.Locale

data class CraftedBeerMeta(
    val recipeId: String,
    val abv: Double,
    val body: Double,
    val sweet: Double,
    val rank: BeerRank,
    val ingredientSummary: String,
    val overBrewed: Boolean = false,
)

class CraftedBeerItem(plugin: Plugin) {
    private val keyBeerId = NamespacedKey(plugin, KEY_BEER_ID)
    private val keyAbv = NamespacedKey(plugin, KEY_ABV)
    private val keyBody = NamespacedKey(plugin, KEY_BODY)
    private val keySweet = NamespacedKey(plugin, KEY_SWEET)
    private val keyRank = NamespacedKey(plugin, KEY_RANK)
    private val keyIngredients = NamespacedKey(plugin, KEY_INGREDIENTS_SUMMARY)
    private val keyOverBrewed = NamespacedKey(plugin, KEY_OVER_BREWED)

    fun create(recipe: BeerRecipeDefinition, amount: Int, outcome: BrewingOutcome): ItemStack {
        val item = ItemStack(Material.POTION, amount.coerceIn(1, MAX_STACK_SIZE))
        val meta = item.itemMeta as PotionMeta
        meta.basePotionType = PotionType.WATER
        meta.color = Color.fromRGB(recipe.colorRgb and 0xFFFFFF)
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
        meta.displayName(
            noItalic(Component.text("[${outcome.rank.displayName}] ${recipe.displayName}", rankColor)),
        )

        val unitGold = BrewingCalculator.calculateUnitGold(recipe.baseGold, outcome.rank)
        val lore = mutableListOf<Component>()
        lore.add(noItalic(Component.text("品質ランク: ${outcome.rank.displayName}", rankColor)))
        lore.add(
            noItalic(
                Component.text(
                    "度数: ${formatParam(outcome.params.abv)} / コク: ${formatParam(
                        outcome.params.body,
                    )} / 甘さ: ${formatParam(outcome.params.sweet)}",
                    NamedTextColor.WHITE,
                ),
            ),
        )
        if (outcome.params.overBrewed) {
            lore.add(noItalic(Component.text("状態: 入れすぎ（えぐみあり）", NamedTextColor.RED)))
        }
        lore.add(noItalic(Component.text("使用素材: ${outcome.params.ingredientSummary}", NamedTextColor.YELLOW)))
        lore.add(noItalic(Component.text("王国納品価値: $unitGold G / 本", NamedTextColor.GOLD)))
        lore.add(Component.empty())
        lore.add(noItalic(Component.text("スニークしながら消費するとバフ効果（通常右クリック保護）。", NamedTextColor.GRAY)))
        meta.lore(lore)

        val pdc = meta.persistentDataContainer
        pdc.set(keyBeerId, PersistentDataType.STRING, recipe.id)
        pdc.set(keyAbv, PersistentDataType.DOUBLE, outcome.params.abv)
        pdc.set(keyBody, PersistentDataType.DOUBLE, outcome.params.body)
        pdc.set(keySweet, PersistentDataType.DOUBLE, outcome.params.sweet)
        pdc.set(keyRank, PersistentDataType.STRING, outcome.rank.name)
        pdc.set(keyIngredients, PersistentDataType.STRING, outcome.params.ingredientSummary)
        pdc.set(keyOverBrewed, PersistentDataType.BYTE, if (outcome.params.overBrewed) 1.toByte() else 0.toByte())
        item.itemMeta = meta
        return item
    }

    fun isCraftedBeer(item: ItemStack?): Boolean = readMetadata(item) != null

    fun readMetadata(item: ItemStack?): CraftedBeerMeta? {
        if (item == null || item.type != Material.POTION) return null
        val pdc = item.persistentDataContainer
        val beerId = pdc.get(keyBeerId, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val abv = pdc.get(keyAbv, PersistentDataType.DOUBLE) ?: return null
        val body = pdc.get(keyBody, PersistentDataType.DOUBLE) ?: return null
        val sweet = pdc.get(keySweet, PersistentDataType.DOUBLE) ?: return null
        val rank = BeerRank.fromName(pdc.get(keyRank, PersistentDataType.STRING)) ?: return null
        val summary = pdc.get(keyIngredients, PersistentDataType.STRING).orEmpty()
        val overBrewed = (pdc.get(keyOverBrewed, PersistentDataType.BYTE) ?: 0.toByte()) == 1.toByte()
        return CraftedBeerMeta(
            recipeId = beerId,
            abv = abv,
            body = body,
            sweet = sweet,
            rank = rank,
            ingredientSummary = summary,
            overBrewed = overBrewed,
        )
    }

    companion object {
        const val KEY_BEER_ID = "beer_id"
        const val KEY_ABV = "abv"
        const val KEY_BODY = "body"
        const val KEY_SWEET = "sweet"
        const val KEY_RANK = "rank"
        const val KEY_INGREDIENTS_SUMMARY = "ingredients_summary"
        const val KEY_OVER_BREWED = "over_brewed"
        const val MAX_STACK_SIZE = 16

        fun isVanillaWaterBottle(item: ItemStack?): Boolean {
            if (item == null || item.type != Material.POTION || item.amount <= 0) return false
            val meta = item.itemMeta as? PotionMeta ?: return false
            if (!meta.persistentDataContainer.isEmpty) return false
            if (meta.basePotionType != PotionType.WATER) return false
            if (meta.hasCustomEffects()) return false
            if (meta.hasDisplayName() || meta.hasLore() || meta.hasEnchants()) return false
            return true
        }

        fun formatParam(value: Double): String = String.format(Locale.ROOT, "%.1f", value.coerceIn(0.0, 20.0))

        fun rankColor(rank: BeerRank): NamedTextColor = when (rank) {
            BeerRank.COMMON -> NamedTextColor.WHITE
            BeerRank.FINE -> NamedTextColor.GREEN
            BeerRank.PRIME -> NamedTextColor.AQUA
            BeerRank.EXQUISITE -> NamedTextColor.GOLD
        }

        private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)
    }
}
