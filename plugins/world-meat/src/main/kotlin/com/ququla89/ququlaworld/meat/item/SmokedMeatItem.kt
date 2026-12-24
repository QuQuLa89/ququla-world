package com.ququla89.ququlaworld.meat.item

import com.ququla89.ququlaworld.meat.config.MeatDefinition
import com.ququla89.ququlaworld.meat.service.CampfireKind
import com.ququla89.ququlaworld.meat.service.SmokeRank
import com.ququla89.ququlaworld.meat.service.SmokingCalculator
import com.ququla89.ququlaworld.meat.service.SmokingOutcome
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.FoodProperties
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.util.Locale

data class SmokedMeatMeta(
    val meatId: String,
    val aroma: Double,
    val umami: Double,
    val rank: SmokeRank,
    val campfireKind: CampfireKind,
    val woodSummary: String,
    val overSmoked: Boolean = false,
)

class SmokedMeatItem(plugin: Plugin) {
    private val keyMeatId = NamespacedKey(plugin, KEY_MEAT_ID)
    private val keyAroma = NamespacedKey(plugin, KEY_AROMA)
    private val keyUmami = NamespacedKey(plugin, KEY_UMAMI)
    private val keyRank = NamespacedKey(plugin, KEY_RANK)
    private val keyCampfireType = NamespacedKey(plugin, KEY_CAMPFIRE_TYPE)
    private val keyWoodSummary = NamespacedKey(plugin, KEY_WOOD_SUMMARY)
    private val keyOverSmoked = NamespacedKey(plugin, KEY_OVER_SMOKED)

    @Suppress("UnstableApiUsage")
    fun create(meat: MeatDefinition, amount: Int, outcome: SmokingOutcome): ItemStack {
        val item = ItemStack(meat.smokedMaterial, amount.coerceIn(1, meat.smokedMaterial.maxStackSize))
        val meta = item.itemMeta
        meta.setEnchantmentGlintOverride(true)

        val rankColor = rankColor(outcome.rank)
        meta.displayName(noItalic(Component.text("[${outcome.rank.displayName}] ${meat.displayName}", rankColor)))

        val unitPoints = SmokingCalculator.calculateUnitPoints(meat.basePoints, outcome.rank)
        val lore = mutableListOf<Component>()
        lore.add(noItalic(Component.text("品質ランク: ${outcome.rank.displayName}", rankColor)))
        lore.add(
            noItalic(
                Component.text(
                    "香り: ${formatScore(outcome.aroma)} / 旨味: ${formatScore(outcome.umami)}",
                    NamedTextColor.WHITE,
                ),
            ),
        )
        if (outcome.overSmoked) {
            lore.add(noItalic(Component.text("状態: 燻しすぎ（えぐみあり）", NamedTextColor.RED)))
        }
        lore.add(noItalic(Component.text("使用木材: ${outcome.woodSummary}", NamedTextColor.YELLOW)))
        lore.add(noItalic(Component.text("火種: ${outcome.campfireKind.displayName}", NamedTextColor.AQUA)))
        lore.add(noItalic(Component.text("王国納品価値: $unitPoints G / 個", NamedTextColor.GOLD)))
        lore.add(Component.empty())
        lore.add(noItalic(Component.text("スニークしながら消費するとバフ効果（通常右クリック保護）。", NamedTextColor.GRAY)))
        meta.lore(lore)

        val pdc = meta.persistentDataContainer
        pdc.set(keyMeatId, PersistentDataType.STRING, meat.id)
        pdc.set(keyAroma, PersistentDataType.DOUBLE, outcome.aroma)
        pdc.set(keyUmami, PersistentDataType.DOUBLE, outcome.umami)
        pdc.set(keyRank, PersistentDataType.STRING, outcome.rank.name)
        pdc.set(keyCampfireType, PersistentDataType.STRING, outcome.campfireKind.name)
        pdc.set(keyWoodSummary, PersistentDataType.STRING, outcome.woodSummary)
        pdc.set(keyOverSmoked, PersistentDataType.BYTE, if (outcome.overSmoked) 1.toByte() else 0.toByte())
        item.itemMeta = meta

        val baseFood = item.getData(DataComponentTypes.FOOD)
        val foodProperties =
            if (baseFood != null) {
                FoodProperties.food()
                    .nutrition(baseFood.nutrition())
                    .saturation(baseFood.saturation())
                    .canAlwaysEat(true)
                    .build()
            } else {
                FoodProperties.food()
                    .nutrition(6)
                    .saturation(7.2f)
                    .canAlwaysEat(true)
                    .build()
            }
        item.setData(DataComponentTypes.FOOD, foodProperties)
        return item
    }

    fun isSmokedMeat(item: ItemStack?): Boolean = readMetadata(item) != null

    fun readMetadata(item: ItemStack?): SmokedMeatMeta? {
        if (item == null || item.type.isAir) return null
        val pdc = item.persistentDataContainer
        val meatId = pdc.get(keyMeatId, PersistentDataType.STRING)?.takeIf { it.isNotBlank() } ?: return null
        val aroma = pdc.get(keyAroma, PersistentDataType.DOUBLE) ?: return null
        val umami = pdc.get(keyUmami, PersistentDataType.DOUBLE) ?: return null
        val rank = SmokeRank.fromName(pdc.get(keyRank, PersistentDataType.STRING)) ?: return null
        val campfireKind = CampfireKind.fromName(pdc.get(keyCampfireType, PersistentDataType.STRING))
        val woodSummary = pdc.get(keyWoodSummary, PersistentDataType.STRING).orEmpty()
        val overSmoked = (pdc.get(keyOverSmoked, PersistentDataType.BYTE) ?: 0.toByte()) == 1.toByte()
        return SmokedMeatMeta(
            meatId = meatId,
            aroma = aroma,
            umami = umami,
            rank = rank,
            campfireKind = campfireKind,
            woodSummary = woodSummary,
            overSmoked = overSmoked,
        )
    }

    companion object {
        const val KEY_MEAT_ID = "meat_id"
        const val KEY_AROMA = "aroma"
        const val KEY_UMAMI = "umami"
        const val KEY_RANK = "rank"
        const val KEY_CAMPFIRE_TYPE = "campfire_type"
        const val KEY_WOOD_SUMMARY = "wood_summary"
        const val KEY_OVER_SMOKED = "over_smoked"

        fun formatScore(value: Double): String = String.format(Locale.ROOT, "%.1f", value.coerceIn(0.0, 100.0))

        fun rankColor(rank: SmokeRank): NamedTextColor = when (rank) {
            SmokeRank.COMMON -> NamedTextColor.WHITE
            SmokeRank.FINE -> NamedTextColor.GREEN
            SmokeRank.PRIME -> NamedTextColor.AQUA
            SmokeRank.EXQUISITE -> NamedTextColor.GOLD
        }

        private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)
    }
}
