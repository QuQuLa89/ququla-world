package com.ququla89.ququlaworld.workaholic.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.workaholic.config.WorkaholicCatalogEntry
import com.ququla89.ququlaworld.workaholic.config.WorkaholicConfig
import com.ququla89.ququlaworld.workaholic.config.WorkaholicTier
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicDatabase
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicPlayerSummary
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicProgressRecord
import org.bukkit.Material
import org.bukkit.block.BrushableBlock
import org.bukkit.block.EntityBlockStorage
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.inventory.meta.BundleMeta
import org.bukkit.inventory.meta.Damageable
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import java.time.Clock
import java.util.UUID

sealed interface EligibilityResult {
    data class Eligible(val entry: WorkaholicCatalogEntry) : EligibilityResult

    data class Ineligible(val reason: String) : EligibilityResult
}

data class ItemCompletionEvent(
    val playerId: UUID,
    val entry: WorkaholicCatalogEntry,
    val newCount: Long,
    val bonusGold: Long,
)

class WorldWorkaholicService(
    private val database: WorkaholicDatabase,
    private val config: WorkaholicConfig,
    private val worldCoreVanillaPrices: Map<Material, Long> = emptyMap(),
    private val clock: Clock = Clock.systemUTC(),
    private val addGold: (UUID, Long, String) -> Unit = { _, _, _ -> },
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
    private val onItemCompleted: (ItemCompletionEvent) -> Unit = {},
) {
    fun getConfig(): WorkaholicConfig = config

    fun getEntry(material: Material): WorkaholicCatalogEntry? = config.catalog[material]

    fun getCatalogList(): List<WorkaholicCatalogEntry> = config.sortedCatalog

    fun isWorldCoreVanillaMaterial(material: Material): Boolean = material in worldCoreVanillaPrices

    fun getWorldCoreVanillaUnitGold(material: Material): Long? = worldCoreVanillaPrices[material]

    fun getWorldCoreVanillaMaterials(): Set<Material> = worldCoreVanillaPrices.keys

    fun getPlayerRecords(playerId: UUID): Map<String, WorkaholicProgressRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): WorkaholicPlayerSummary = database.getPlayerSummary(playerId)

    fun checkEligibility(item: ItemStack?): EligibilityResult {
        if (item == null || item.amount <= 0) {
            return EligibilityResult.Ineligible("対象アイテムがありません。")
        }
        val entry =
            config.catalog[item.type]
                ?: return EligibilityResult.Ineligible("このアイテムは王国納品図鑑の対象外です。")

        val meta = item.itemMeta
        if (meta != null) {
            val hasPersistentData = !meta.persistentDataContainer.isEmpty
            val hasDisplayName = meta.hasDisplayName()
            val hasItemName = meta.hasItemName()
            val hasLore = meta.hasLore()
            val hasEnchants = meta.hasEnchants()
            val isDamaged = meta is Damageable && meta.hasDamage()
            val hasArmorTrim = meta is ArmorMeta && meta.hasTrim()
            val hasStoredEnchants = meta is EnchantmentStorageMeta && meta.hasStoredEnchants()
            val hasContainerContents = hasNonEmptyContainerContents(meta)
            if (hasCustomData(
                    hasPersistentData = hasPersistentData,
                    hasDisplayName = hasDisplayName,
                    hasLore = hasLore,
                    hasEnchants = hasEnchants,
                    isDamaged = isDamaged,
                    hasContainerContents = hasContainerContents,
                    hasItemName = hasItemName,
                    hasArmorTrim = hasArmorTrim,
                    hasStoredEnchants = hasStoredEnchants,
                )
            ) {
                return EligibilityResult.Ineligible(
                    ineligibilityReason(
                        hasPersistentData = hasPersistentData,
                        hasDisplayName = hasDisplayName,
                        hasLore = hasLore,
                        hasEnchants = hasEnchants,
                        isDamaged = isDamaged,
                        hasContainerContents = hasContainerContents,
                        hasItemName = hasItemName,
                        hasArmorTrim = hasArmorTrim,
                        hasStoredEnchants = hasStoredEnchants,
                    ),
                )
            }
        }
        return EligibilityResult.Eligible(entry)
    }

    fun appraiseForWorkaholic(item: ItemStack?): DeliveryAppraisal? {
        if (item == null || item.amount <= 0) return null
        if (isWorldCoreVanillaMaterial(item.type)) return null
        val eligible = checkEligibility(item) as? EligibilityResult.Eligible ?: return null
        val entry = eligible.entry
        val totalGold = entry.unitGold * item.amount.toLong()
        if (totalGold <= 0L) return null
        return DeliveryAppraisal(
            points = totalGold,
            itemCount = item.amount,
            categoryKey = "workaholic:${entry.material.name}",
        )
    }

    fun recordDelivery(playerId: UUID, material: Material, amount: Int) {
        if (amount <= 0) return
        val entry = config.catalog[material] ?: return
        val now = clock.instant().epochSecond
        val outcome =
            database.recordDelivery(
                playerId = playerId,
                materialName = material.name,
                deltaCount = amount,
                targetCount = entry.targetCount,
                bonusGold = entry.bonusGold,
                nowEpochSec = now,
            )

        if (outcome.newlyCompleted) {
            if (outcome.bonusAwardedNow > 0L) {
                addGold(playerId, outcome.bonusAwardedNow, "workaholic_complete:${material.name}")
            }
            onItemCompleted(
                ItemCompletionEvent(
                    playerId = playerId,
                    entry = entry,
                    newCount = outcome.newCount,
                    bonusGold = outcome.bonusAwardedNow,
                ),
            )
            if (entry.tier == WorkaholicTier.EPIC || entry.tier == WorkaholicTier.MYTHIC) {
                unlockAchievement(playerId, ACHIEVEMENT_RARE_COMPLETE)
            }
        }

        val summary = database.getPlayerSummary(playerId)
        if (summary.completedMaterials >= 1) {
            unlockAchievement(playerId, ACHIEVEMENT_FIRST_COMPLETE)
        }
        if (summary.completedMaterials >= 10) {
            unlockAchievement(playerId, ACHIEVEMENT_COMPLETE_10)
        }
        if (summary.completedMaterials >= 50) {
            unlockAchievement(playerId, ACHIEVEMENT_COMPLETE_50)
        }
        if (summary.completedMaterials >= 100) {
            unlockAchievement(playerId, ACHIEVEMENT_COMPLETE_100)
        }
        if (summary.totalDeliveredItems >= 10_000L) {
            unlockAchievement(playerId, ACHIEVEMENT_TOTAL_10000)
        }
    }

    private fun hasNonEmptyContainerContents(meta: org.bukkit.inventory.meta.ItemMeta): Boolean {
        if (meta is BundleMeta && meta.hasItems()) return true
        if (meta !is BlockStateMeta || !meta.hasBlockState()) return false
        val state = meta.blockState
        if (state is InventoryHolder &&
            state.inventory.contents.any { it != null && it.amount > 0 && it.type != Material.AIR }
        ) {
            return true
        }
        if (state is EntityBlockStorage<*> && state.entityCount > 0) return true
        if (state is BrushableBlock) {
            val brushItem: ItemStack? = state.item
            if (brushItem != null && brushItem.amount > 0 && brushItem.type != Material.AIR) return true
        }
        return false
    }

    companion object {
        const val APPRAISER_ID = "worldworkaholic:items"
        const val OBSERVER_ID = "worldworkaholic:vanilla_observer"
        const val DELIVERABLES_PROVIDER_ID = "worldworkaholic:deliverables"

        const val ACHIEVEMENT_FIRST_COMPLETE = "worldworkaholic:first_complete"
        const val ACHIEVEMENT_COMPLETE_10 = "worldworkaholic:complete_10"
        const val ACHIEVEMENT_COMPLETE_50 = "worldworkaholic:complete_50"
        const val ACHIEVEMENT_COMPLETE_100 = "worldworkaholic:complete_100"
        const val ACHIEVEMENT_RARE_COMPLETE = "worldworkaholic:rare_complete"
        const val ACHIEVEMENT_TOTAL_10000 = "worldworkaholic:total_10000"

        fun hasCustomData(
            hasPersistentData: Boolean,
            hasDisplayName: Boolean,
            hasLore: Boolean,
            hasEnchants: Boolean,
            isDamaged: Boolean,
            hasContainerContents: Boolean,
            hasItemName: Boolean = false,
            hasArmorTrim: Boolean = false,
            hasStoredEnchants: Boolean = false,
        ): Boolean = hasPersistentData ||
            hasDisplayName ||
            hasItemName ||
            hasLore ||
            hasEnchants ||
            hasStoredEnchants ||
            hasArmorTrim ||
            isDamaged ||
            hasContainerContents

        fun ineligibilityReason(
            hasPersistentData: Boolean,
            hasDisplayName: Boolean,
            hasLore: Boolean,
            hasEnchants: Boolean,
            isDamaged: Boolean,
            hasContainerContents: Boolean,
            hasItemName: Boolean = false,
            hasArmorTrim: Boolean = false,
            hasStoredEnchants: Boolean = false,
        ): String = when {
            hasPersistentData -> "特殊データ付きアイテム（他プラグインのカスタム品等）のため対象外です。"
            hasDisplayName -> "名前変更されたアイテムは誤納品防止のため対象外です。"
            hasItemName -> "カスタムアイテム名付きアイテムは誤納品防止のため対象外です。"
            hasLore -> "説明文（Lore）付きアイテムは誤納品防止のため対象外です。"
            hasEnchants -> "エンチャント付きアイテムは誤納品防止のため対象外です。"
            hasStoredEnchants -> "格納エンチャント付きアイテムは誤納品防止のため対象外です。"
            hasArmorTrim -> "鍛冶型トリム装飾済み防具は誤納品防止のため対象外です。"
            isDamaged -> "耐久値が減少したアイテムは誤納品防止のため対象外です。"
            hasContainerContents -> "中身が入ったコンテナは消失防止のため対象外です。"
            else -> "王国納品図鑑の対象外です。"
        }

        fun defaultAchievements(): List<AchievementDefinition> = listOf(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_COMPLETE,
                name = "初任務達成",
                description = "いずれかの品目でパイオニア納品目標を達成する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_10,
                name = "新米パイオニア",
                description = "10品目の納品目標を達成する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_50,
                name = "熟練パイオニア",
                description = "50品目の納品目標を達成する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_100,
                name = "王国の開拓者",
                description = "100品目の納品目標を達成する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_RARE_COMPLETE,
                name = "希少品の開拓者",
                description = "希少(T4)または珍品(T5)の品目で納品目標を達成する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_TOTAL_10000,
                name = "一万個の軌跡",
                description = "王国納品図鑑の対象品目を累計10,000個納品する",
            ),
        )
    }
}
