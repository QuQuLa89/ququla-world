package com.ququla89.ququlaworld.fisher.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.fisher.config.FishSpecies
import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import com.ququla89.ququlaworld.fisher.storage.FishRecord
import com.ququla89.ququlaworld.fisher.storage.FishRecordUpdate
import com.ququla89.ququlaworld.fisher.storage.FisherDatabase
import com.ququla89.ququlaworld.fisher.storage.PlayerFishSummary
import java.util.UUID
import kotlin.random.Random

data class CustomFishData(
    val fishId: String,
    val sizeCm: Double,
    val weightKg: Double,
    val anomalyScore: Double,
    val anomalyTier: AnomalyTier,
    val anomalyDirection: AnomalyDirection,
)

data class CatchOutcome(
    val fish: CaughtFish,
    val update: FishRecordUpdate,
)

class WorldFisherService(
    private val database: FisherDatabase,
    private val config: WorldFisherConfig,
    private val random: Random = Random.Default,
) {
    fun getConfig(): WorldFisherConfig = config

    fun getSpeciesList(): List<FishSpecies> = config.fishes.values.toList()

    fun getPlayerRecords(playerId: UUID): Map<String, FishRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): PlayerFishSummary {
        val records = database.getPlayerRecords(playerId)
        val activeIds = config.fishes.keys
        var discovered = 0
        var totalCatches = 0L
        var totalOdd = 0L
        for ((fishId, record) in records) {
            totalCatches += record.catchCount
            totalOdd += record.oddCount
            if (fishId in activeIds) {
                discovered += 1
            }
        }
        return PlayerFishSummary(
            discoveredSpecies = discovered,
            totalCatches = totalCatches,
            totalOddCatches = totalOdd,
        )
    }

    fun tryCatchCustomFish(
        playerId: UUID,
        biomeKey: String,
    ): CatchOutcome? {
        if (config.fishes.isEmpty()) return null
        if (random.nextDouble() >= config.catchChance) return null
        val fish = FishGenerator.generate(config, biomeKey, random)
        val update = database.recordCatch(playerId, fish)
        return CatchOutcome(fish = fish, update = update)
    }

    fun appraiseCustomFish(
        fishData: CustomFishData,
        amount: Int,
    ): DeliveryAppraisal {
        if (amount <= 0) {
            return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = "worldfisher:invalid")
        }
        val species =
            config.fishes[fishData.fishId]
                ?: return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = "worldfisher:unknown")

        val unitPoints =
            FishGenerator.calculateDeliveryPoints(
                species = species,
                sizeCm = fishData.sizeCm,
                tier = fishData.anomalyTier,
                config = config,
            )

        val achievements = linkedSetOf(ACHIEVEMENT_FIRST_FISH_DELIVERY)
        if (fishData.anomalyTier == AnomalyTier.ODD || fishData.anomalyTier == AnomalyTier.LEGENDARY_ODD) {
            achievements.add(ACHIEVEMENT_ODD_FISH_DELIVERY)
        }
        if (fishData.anomalyTier == AnomalyTier.LEGENDARY_ODD) {
            achievements.add(ACHIEVEMENT_LEGENDARY_ODD_DELIVERY)
        }

        return DeliveryAppraisal(
            points = unitPoints * amount.toLong(),
            itemCount = amount,
            categoryKey = "worldfisher:${species.id}",
            achievementsToUnlock = achievements,
        )
    }

    companion object {
        const val APPRAISER_ID = "worldfisher:fish"
        const val SHORTCUT_ID = "worldfisher:collection"

        const val ACHIEVEMENT_FIRST_FISH_DELIVERY = "worldfisher:first_fish_delivery"
        const val ACHIEVEMENT_ODD_FISH_DELIVERY = "worldfisher:odd_fish_delivery"
        const val ACHIEVEMENT_LEGENDARY_ODD_DELIVERY = "worldfisher:legendary_odd_delivery"

        fun defaultAchievements(): List<AchievementDefinition> =
            listOf(
                AchievementDefinition(
                    id = ACHIEVEMENT_FIRST_FISH_DELIVERY,
                    name = "初鮮魚納品",
                    description = "初めてカスタム魚を王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_ODD_FISH_DELIVERY,
                    name = "珍品ハンター",
                    description = "サイズと重量が大きく乖離した珍品魚を王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_LEGENDARY_ODD_DELIVERY,
                    name = "物理法則の破壊者",
                    description = "激レア珍品魚を王国に納品する",
                ),
            )
    }
}
