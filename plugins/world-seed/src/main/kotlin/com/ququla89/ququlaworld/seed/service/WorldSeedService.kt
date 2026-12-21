package com.ququla89.ququlaworld.seed.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.seed.config.WorldSeedConfig
import com.ququla89.ququlaworld.seed.storage.PlayerSeedRecord
import com.ququla89.ququlaworld.seed.storage.SeedDatabase
import com.ququla89.ququlaworld.seed.storage.SeedPlayerSummary
import org.bukkit.Material
import java.time.Clock
import java.util.UUID
import kotlin.random.Random

data class BatchSieveSummary(
    val results: List<SieveSeedResult>,
    val totalInput: Int,
    val totalSelected: Int,
    val totalBoneMeal: Int,
)

class WorldSeedService(
    private val database: SeedDatabase,
    private val config: WorldSeedConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val random: Random = Random.Default,
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    fun getConfig(): WorldSeedConfig = config

    fun getPlayerRecords(playerId: UUID): Map<String, PlayerSeedRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): SeedPlayerSummary = database.getPlayerSummary(playerId)

    fun sieveAll(playerId: UUID, stagedSeeds: Map<Material, Int>): BatchSieveSummary {
        val now = clock.instant().epochSecond
        val results = mutableListOf<SieveSeedResult>()
        var totalInput = 0
        var totalSelected = 0
        var totalBoneMeal = 0
        var foundExquisite = false

        for ((material, count) in stagedSeeds) {
            if (count <= 0) continue
            val seed = config.getSeed(material) ?: continue
            val result = SeedSelectorCalculator.sieveBatch(seed, count, config.rankWeights, random)
            results.add(result)
            totalInput += result.inputCount
            totalSelected += result.totalSelected
            totalBoneMeal += result.boneMealCount
            if (result.selectedByRank.containsKey(SeedRank.EXQUISITE)) {
                foundExquisite = true
            }
            database.recordSieveResult(
                playerId = playerId,
                seedId = seed.id,
                sievedDelta = result.inputCount,
                foundDelta = result.totalSelected,
                highestFoundRank = result.highestRank,
                nowEpochSec = now,
            )
        }

        if (totalSelected > 0) {
            unlockAchievement(playerId, ACHIEVEMENT_FIRST_FIND)
        }
        if (foundExquisite) {
            unlockAchievement(playerId, ACHIEVEMENT_EXQUISITE_FIND)
        }
        val summary = database.getPlayerSummary(playerId)
        if (config.seedList.isNotEmpty() && summary.discoveredSeeds >= config.seedList.size) {
            unlockAchievement(playerId, ACHIEVEMENT_COMPLETE_SEEDS)
        }

        return BatchSieveSummary(
            results = results,
            totalInput = totalInput,
            totalSelected = totalSelected,
            totalBoneMeal = totalBoneMeal,
        )
    }

    fun recordDelivery(playerId: UUID, seedId: String, count: Int, rank: SeedRank) {
        if (count <= 0) return
        database.recordDelivered(playerId, seedId, count, rank, clock.instant().epochSecond)
        unlockAchievement(playerId, ACHIEVEMENT_FIRST_DELIVERY)
        if (rank == SeedRank.EXQUISITE) {
            unlockAchievement(playerId, ACHIEVEMENT_EXQUISITE_DELIVERY)
        }
    }

    companion object {
        const val APPRAISER_ID = "worldseed:seeds"
        const val SHORTCUT_ID = "worldseed:collection"

        const val ACHIEVEMENT_FIRST_FIND = "worldseed:first_find"
        const val ACHIEVEMENT_EXQUISITE_FIND = "worldseed:exquisite_find"
        const val ACHIEVEMENT_FIRST_DELIVERY = "worldseed:first_delivery"
        const val ACHIEVEMENT_EXQUISITE_DELIVERY = "worldseed:exquisite_delivery"
        const val ACHIEVEMENT_COMPLETE_SEEDS = "worldseed:complete_seeds"

        fun defaultAchievements(): List<AchievementDefinition> = listOf(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_FIND,
                name = "初めての選別品",
                description = "ふるい選別機で厳選の種を初めて見つける",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_FIND,
                name = "幻の一粒",
                description = "幻の一粒ランクの厳選の種を引き当てる",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_DELIVERY,
                name = "王国の種苗商",
                description = "初めて厳選の種を王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_DELIVERY,
                name = "奇跡の献上",
                description = "幻の一粒ランクの厳選の種を王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_SEEDS,
                name = "全種厳選制覇",
                description = "すべての対象種で厳選の種を発見する",
            ),
        )
    }
}
