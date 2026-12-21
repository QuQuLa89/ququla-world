package com.ququla89.ququlaworld.core.api

import net.kyori.adventure.text.Component
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.UUID

data class ProfileShortcut(
    val id: String,
    val icon: Material,
    val title: Component,
    val loreProvider: (UUID) -> List<Component>,
    val onClick: (Player) -> Unit,
)

data class DeliverablesGuiProvider(
    val id: String,
    val buttonTitleProvider: (UUID) -> Component,
    val buttonLoreProvider: (UUID) -> List<Component>,
    val onOpen: (Player) -> Unit,
)

data class DeliveryRuleSummary(val minDelaySeconds: Long, val maxDelaySeconds: Long, val reviveFeeRate: Double)

data class DeliveryAppraisal(
    val points: Long,
    val itemCount: Int,
    val categoryKey: String,
    val achievementsToUnlock: Set<String> = emptySet(),
)

interface DeliveryAppraiser {
    val id: String

    fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal?

    fun dedupeKey(item: ItemStack): String? = null

    fun onDelivered(playerId: UUID, item: ItemStack, appraisal: DeliveryAppraisal) {}
}

interface DeliveryObserver {
    val id: String

    fun onVanillaDelivered(playerId: UUID, material: Material, itemCount: Int, points: Long)
}

data class AchievementDefinition(val id: String, val name: String, val description: String)

data class PlayerProfile(
    val playerId: UUID,
    val points: Long,
    val totalDeliveredItems: Long,
    val pendingDeliveriesCount: Int,
    val pendingPointsTotal: Long,
    val nextDeliveryAtEpochSec: Long?,
    val unlockedAchievements: Set<String>,
)

interface WorldCoreApi {
    fun getPoints(playerId: UUID): Long

    fun addPoints(playerId: UUID, amount: Long, reason: String): Long

    fun deductPoints(playerId: UUID, amount: Long, reason: String): Long

    fun registerAppraiser(appraiser: DeliveryAppraiser)

    fun unregisterAppraiser(id: String)

    fun getVanillaDeliveryMaterials(): Set<Material> = emptySet()

    fun getVanillaDeliveryPrices(): Map<Material, Long> = emptyMap()

    fun getDeliveryRuleSummary(): DeliveryRuleSummary? = null

    fun registerDeliverablesGuiProvider(provider: DeliverablesGuiProvider) {}

    fun unregisterDeliverablesGuiProvider(id: String) {}

    fun getDeliverablesGuiProvider(): DeliverablesGuiProvider? = null

    fun registerDeliveryObserver(observer: DeliveryObserver) {}

    fun unregisterDeliveryObserver(id: String) {}

    fun registerAchievement(definition: AchievementDefinition)

    fun getAchievementDefinitions(): Map<String, AchievementDefinition>

    fun unlockAchievement(playerId: UUID, achievementId: String): Boolean

    fun getUnlockedAchievements(playerId: UUID): Set<String>

    fun getProfile(playerId: UUID): PlayerProfile

    fun registerProfileShortcut(shortcut: ProfileShortcut)

    fun unregisterProfileShortcut(id: String)

    fun getProfileShortcuts(): List<ProfileShortcut>

    fun openProfileGui(player: Player)
}
