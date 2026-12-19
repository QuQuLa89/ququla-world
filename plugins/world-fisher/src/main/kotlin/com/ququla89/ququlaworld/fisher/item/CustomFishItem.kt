package com.ququla89.ququlaworld.fisher.item

import com.ququla89.ququlaworld.fisher.service.AnomalyDirection
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.CaughtFish
import com.ququla89.ququlaworld.fisher.service.CustomFishData
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.Plugin
import java.util.Locale
import java.util.UUID

class CustomFishItem(
    plugin: Plugin,
) {
    private val keyFishId = NamespacedKey(plugin, "fish_id")
    private val keySizeCm = NamespacedKey(plugin, "size_cm")
    private val keyWeightKg = NamespacedKey(plugin, "weight_kg")
    private val keyAnomalyScore = NamespacedKey(plugin, "anomaly_score")
    private val keyAnomalyTier = NamespacedKey(plugin, "anomaly_tier")
    private val keyAnomalyDirection = NamespacedKey(plugin, "anomaly_direction")
    private val keyUniqueId = NamespacedKey(plugin, "custom_fish_uid")

    fun create(fish: CaughtFish): ItemStack {
        val stack = ItemStack(fish.species.material, 1)
        val meta = stack.itemMeta
        val pdc = meta.persistentDataContainer

        pdc.set(keyFishId, PersistentDataType.STRING, fish.species.id)
        pdc.set(keySizeCm, PersistentDataType.DOUBLE, fish.sizeCm)
        pdc.set(keyWeightKg, PersistentDataType.DOUBLE, fish.weightKg)
        pdc.set(keyAnomalyScore, PersistentDataType.DOUBLE, fish.anomalyScore)
        pdc.set(keyAnomalyTier, PersistentDataType.STRING, fish.anomalyTier.name)
        pdc.set(keyAnomalyDirection, PersistentDataType.STRING, fish.anomalyDirection.name)
        pdc.set(keyUniqueId, PersistentDataType.STRING, UUID.randomUUID().toString())

        meta.setEnchantmentGlintOverride(true)

        val displayName =
            when (fish.anomalyTier) {
                AnomalyTier.NORMAL ->
                    Component.text(fish.species.name, NamedTextColor.AQUA)
                AnomalyTier.ODD ->
                    Component.text("[珍品] ${fish.species.name}", NamedTextColor.LIGHT_PURPLE)
                AnomalyTier.LEGENDARY_ODD ->
                    Component
                        .text("[激レア珍品] ${fish.species.name}", NamedTextColor.GOLD)
                        .decorate(TextDecoration.BOLD)
            }
        meta.displayName(noItalic(displayName))

        val lore = mutableListOf<Component>()
        lore.add(
            noItalic(
                Component.text(
                    "体長: ${formatSize(fish.sizeCm)} / 重量: ${formatWeight(fish.weightKg)}",
                    NamedTextColor.WHITE,
                ),
            ),
        )
        val traitText = describeTrait(fish.anomalyTier, fish.anomalyDirection)
        if (traitText != null) {
            val traitColor =
                if (fish.anomalyTier == AnomalyTier.LEGENDARY_ODD) {
                    NamedTextColor.GOLD
                } else {
                    NamedTextColor.LIGHT_PURPLE
                }
            lore.add(noItalic(Component.text("特徴: $traitText", traitColor)))
        }
        lore.add(noItalic(Component.text("釣獲場所: ${fish.biomeKey}", NamedTextColor.DARK_GRAY)))
        lore.add(noItalic(Component.text("王国納品用チェストで納品可能（消費不可）", NamedTextColor.GRAY)))

        meta.lore(lore)
        stack.itemMeta = meta
        return stack
    }

    fun isCustomFish(item: ItemStack?): Boolean {
        if (item == null || item.amount <= 0) return false
        val meta = item.itemMeta ?: return false
        return meta.persistentDataContainer.has(keyFishId, PersistentDataType.STRING)
    }

    fun readCustomFish(item: ItemStack?): CustomFishData? {
        if (item == null || item.amount <= 0) return null
        val meta = item.itemMeta ?: return null
        val pdc = meta.persistentDataContainer
        val fishId = pdc.get(keyFishId, PersistentDataType.STRING) ?: return null
        val sizeCm = pdc.get(keySizeCm, PersistentDataType.DOUBLE) ?: return null
        val weightKg = pdc.get(keyWeightKg, PersistentDataType.DOUBLE) ?: return null
        val anomalyScore = pdc.get(keyAnomalyScore, PersistentDataType.DOUBLE) ?: 0.0
        val tierRaw = pdc.get(keyAnomalyTier, PersistentDataType.STRING)
        val directionRaw = pdc.get(keyAnomalyDirection, PersistentDataType.STRING)
        val tier = AnomalyTier.entries.firstOrNull { it.name == tierRaw } ?: AnomalyTier.NORMAL
        val direction = AnomalyDirection.entries.firstOrNull { it.name == directionRaw } ?: AnomalyDirection.BALANCED
        return CustomFishData(
            fishId = fishId,
            sizeCm = sizeCm,
            weightKg = weightKg,
            anomalyScore = anomalyScore,
            anomalyTier = tier,
            anomalyDirection = direction,
        )
    }

    private fun noItalic(component: Component): Component = component.decoration(TextDecoration.ITALIC, false)

    companion object {
        fun formatSize(sizeCm: Double): String = String.format(Locale.US, "%.1f cm", sizeCm)

        fun formatWeight(weightKg: Double): String = String.format(Locale.US, "%.2f kg", weightKg)

        fun describeTrait(
            tier: AnomalyTier,
            direction: AnomalyDirection,
        ): String? =
            when (tier) {
                AnomalyTier.NORMAL -> null
                AnomalyTier.ODD ->
                    if (direction == AnomalyDirection.LIGHT) "超軽量珍品" else "超高密度珍品"
                AnomalyTier.LEGENDARY_ODD ->
                    if (direction == AnomalyDirection.LIGHT) "物理法則無視の超軽量魚" else "超重力級の超高密度魚"
            }
    }
}
