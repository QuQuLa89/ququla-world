package com.ququla89.ququlaworld.beer.service

import com.ququla89.ququlaworld.beer.config.BeerRecipeDefinition
import com.ququla89.ququlaworld.beer.config.IngredientDefinition
import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.storage.BeerDatabase
import com.ququla89.ququlaworld.beer.storage.BeerRecord
import com.ququla89.ququlaworld.beer.storage.PlayerBeerSummary
import com.ququla89.ququlaworld.beer.storage.StillBatch
import com.ququla89.ququlaworld.beer.storage.StillBatchStatus
import com.ququla89.ququlaworld.beer.storage.StillPos
import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import org.bukkit.Material
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface AddBottleResult {
    data class Added(val addedCount: Int, val totalBottles: Int) : AddBottleResult

    data class Rejected(val reason: String) : AddBottleResult
}

sealed interface AddIngredientResult {
    data class Added(val addedCount: Int, val extended: Boolean, val batch: StillBatch) : AddIngredientResult

    data class Rejected(val reason: String) : AddIngredientResult
}

sealed interface StartBrewResult {
    data class Started(val batch: StillBatch) : StartBrewResult

    data class Rejected(val reason: String) : StartBrewResult
}

data class ClaimedBeerResult(val outcome: BrewingOutcome, val bottleCount: Int)

class WorldBeerService(
    private val database: BeerDatabase,
    private val config: WorldBeerConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    private val activeStills = ConcurrentHashMap<StillPos, StillBatch>()

    init {
        activeStills.putAll(database.loadAllStills())
    }

    fun getConfig(): WorldBeerConfig = config

    fun getRecipes(): List<BeerRecipeDefinition> = config.sortedRecipes

    fun getIngredients(): List<IngredientDefinition> = config.ingredientsByMaterial.values.toList()

    fun getIngredientDef(material: Material): IngredientDefinition? = config.ingredientsByMaterial[material]

    fun getRecipeById(recipeId: String): BeerRecipeDefinition? = config.recipesById[recipeId]

    fun currentEpochSeconds(): Long = clock.instant().epochSecond

    fun getStill(pos: StillPos): StillBatch? = activeStills[pos]

    fun getAllStills(): List<StillBatch> = activeStills.values.toList()

    fun hasActiveStill(pos: StillPos): Boolean = activeStills.containsKey(pos)

    fun isReady(batch: StillBatch, nowEpochSec: Long = currentEpochSeconds()): Boolean =
        batch.status == StillBatchStatus.BREWING &&
            batch.readyAtEpochSec != null &&
            nowEpochSec >= batch.readyAtEpochSec

    fun remainingSeconds(batch: StillBatch, nowEpochSec: Long = currentEpochSeconds()): Long {
        if (batch.status != StillBatchStatus.BREWING) return 0L
        val readyAt = batch.readyAtEpochSec ?: return 0L
        return (readyAt - nowEpochSec).coerceAtLeast(0L)
    }

    fun previewParameters(batch: StillBatch): BrewingParameters? {
        if (batch.ingredients.isEmpty()) return null
        val defCounts = resolveIngredientDefinitions(batch.ingredients)
        if (defCounts.isEmpty()) return null
        return BrewingCalculator.calculateParameters(defCounts, batch.bottleCount.coerceAtLeast(1))
    }

    fun addWaterBottles(pos: StillPos, ownerId: UUID, requestedCount: Int): AddBottleResult {
        if (requestedCount <= 0) return AddBottleResult.Rejected("投入する水入りビンがありません。")
        val existing = activeStills[pos]
        if (existing != null && existing.status == StillBatchStatus.BREWING) {
            return if (isReady(existing)) {
                AddBottleResult.Rejected("先に完成したお酒を受け取ってください。")
            } else {
                AddBottleResult.Rejected("熟成中は水入りビンを追加できません。")
            }
        }
        val current = existing?.bottleCount ?: 0
        val room = config.maxBottlesPerBatch - current
        if (room <= 0) {
            return AddBottleResult.Rejected("水入りビンは最大 ${config.maxBottlesPerBatch} 本までです。")
        }
        val added = minOf(requestedCount, room)
        val updated =
            StillBatch(
                pos = pos,
                ownerId = existing?.ownerId ?: ownerId,
                status = StillBatchStatus.PREPARING,
                bottleCount = current + added,
                ingredients = existing?.ingredients ?: emptyMap(),
                startedAtEpochSec = null,
                readyAtEpochSec = null,
            )
        saveBatch(updated)
        return AddBottleResult.Added(added, updated.bottleCount)
    }

    fun removeAllWaterBottles(pos: StillPos): Int {
        val existing = activeStills[pos] ?: return 0
        if (existing.status != StillBatchStatus.PREPARING || existing.bottleCount <= 0) return 0
        val removed = existing.bottleCount
        if (existing.ingredients.isEmpty()) {
            deleteBatch(pos)
        } else {
            saveBatch(existing.copy(bottleCount = 0))
        }
        return removed
    }

    fun addIngredients(pos: StillPos, ownerId: UUID, material: Material, count: Int): AddIngredientResult {
        if (count <= 0) return AddIngredientResult.Rejected("投入する素材がありません。")
        if (!config.ingredientsByMaterial.containsKey(material)) {
            return AddIngredientResult.Rejected("このアイテムは造酒素材に対応していません。")
        }
        val existing = activeStills[pos]
        if (existing != null && isReady(existing)) {
            return AddIngredientResult.Rejected("完成済みのため追い足しできません。先に受け取ってください。")
        }

        val mergedIngredients = LinkedHashMap<Material, Int>()
        if (existing != null) {
            mergedIngredients.putAll(existing.ingredients)
        }
        val currentTotal = mergedIngredients.values.sumOf { it.toLong() }
        val remaining = (MAX_TOTAL_INGREDIENTS.toLong() - currentTotal).coerceAtLeast(0L).toInt()
        if (remaining <= 0) {
            return AddIngredientResult.Rejected("造酒素材は合計最大 $MAX_TOTAL_INGREDIENTS 個までです。")
        }
        val toAdd = minOf(count, remaining)
        mergedIngredients[material] = (mergedIngredients[material] ?: 0) + toAdd

        val now = currentEpochSeconds()
        var extended = false
        val startedAt: Long?
        val readyAt: Long?
        val status: StillBatchStatus
        if (existing?.status == StillBatchStatus.BREWING) {
            status = StillBatchStatus.BREWING
            startedAt = existing.startedAtEpochSec ?: now
            val currentReady = existing.readyAtEpochSec ?: (now + config.durationSeconds)
            val minReady = now + config.addIngredientExtendSeconds
            readyAt =
                if (config.addIngredientExtendSeconds > 0L && currentReady < minReady) {
                    extended = true
                    minOf(minReady, now + config.durationSeconds)
                } else {
                    currentReady
                }
        } else {
            status = StillBatchStatus.PREPARING
            startedAt = null
            readyAt = null
        }

        val updated =
            StillBatch(
                pos = pos,
                ownerId = existing?.ownerId ?: ownerId,
                status = status,
                bottleCount = existing?.bottleCount ?: 0,
                ingredients = mergedIngredients,
                startedAtEpochSec = startedAt,
                readyAtEpochSec = readyAt,
            )
        saveBatch(updated)
        return AddIngredientResult.Added(toAdd, extended, updated)
    }

    fun startBrewing(pos: StillPos, ownerId: UUID): StartBrewResult {
        val existing =
            activeStills[pos]
                ?: return StartBrewResult.Rejected("水入りビンと素材を入れてから開始してください。")
        if (existing.status == StillBatchStatus.BREWING) {
            return StartBrewResult.Rejected("すでに熟成中です。")
        }
        if (existing.bottleCount <= 0) {
            return StartBrewResult.Rejected("水入りビンを1本以上入れてください。")
        }
        if (existing.ingredients.isEmpty()) {
            return StartBrewResult.Rejected("造酒素材を1つ以上入れてください。")
        }

        val now = currentEpochSeconds()
        val updated =
            existing.copy(
                ownerId = existing.ownerId,
                status = StillBatchStatus.BREWING,
                startedAtEpochSec = now,
                readyAtEpochSec = now + config.durationSeconds,
            )
        saveBatch(updated)
        return StartBrewResult.Started(updated)
    }

    fun claimCompleted(pos: StillPos, claimantId: UUID): ClaimedBeerResult? {
        val batch = activeStills[pos] ?: return null
        if (!isReady(batch)) return null
        val defCounts = resolveIngredientDefinitions(batch.ingredients)
        if (defCounts.isEmpty() || batch.bottleCount <= 0) {
            deleteBatch(pos)
            return null
        }

        val outcome =
            BrewingCalculator.evaluate(
                ingredientCounts = defCounts,
                bottleCount = batch.bottleCount,
                recipes = config.sortedRecipes,
                fallbackRecipe = config.fallbackRecipe,
            )
        deleteBatch(pos)

        val ownerId = claimantId
        database.recordBrewed(ownerId, outcome.recipe.id, batch.bottleCount, outcome.rank, outcome.score)
        unlockAchievement(ownerId, ACHIEVEMENT_FIRST_BREW)
        if (outcome.rank == BeerRank.EXQUISITE) {
            unlockAchievement(ownerId, ACHIEVEMENT_EXQUISITE_BREW)
        }

        val nonFallbackIds = config.sortedRecipes.filter { !it.isFallback }.map { it.id }
        if (nonFallbackIds.isNotEmpty()) {
            val records = database.getPlayerRecords(ownerId)
            val completedAll = nonFallbackIds.all { (records[it]?.brewedCount ?: 0L) > 0L }
            if (completedAll) {
                unlockAchievement(ownerId, ACHIEVEMENT_COMPLETE_RECIPES)
            }
        }

        return ClaimedBeerResult(outcome = outcome, bottleCount = batch.bottleCount)
    }

    fun cancelOrDiscard(pos: StillPos): StillBatch? {
        val removed = activeStills.remove(pos)
        database.deleteStill(pos)
        return removed
    }

    fun appraiseBeer(recipeId: String, rank: BeerRank, amount: Int): DeliveryAppraisal? {
        if (amount <= 0) return null
        val recipe = config.recipesById[recipeId] ?: return null
        val totalGold = BrewingCalculator.calculateDeliveryGold(recipe.baseGold, rank, amount)
        if (totalGold <= 0L) return null
        val achievements = linkedSetOf(ACHIEVEMENT_FIRST_DELIVERY)
        if (rank == BeerRank.EXQUISITE) {
            achievements.add(ACHIEVEMENT_EXQUISITE_DELIVERY)
        }
        return DeliveryAppraisal(
            points = totalGold,
            itemCount = amount,
            categoryKey = "beer:${recipe.id}",
            achievementsToUnlock = achievements,
        )
    }

    fun recordBeerDelivered(playerId: UUID, recipeId: String, rank: BeerRank, amount: Int) {
        if (amount <= 0) return
        database.recordDelivered(playerId, recipeId, amount)
        unlockAchievement(playerId, ACHIEVEMENT_FIRST_DELIVERY)
        if (rank == BeerRank.EXQUISITE) {
            unlockAchievement(playerId, ACHIEVEMENT_EXQUISITE_DELIVERY)
        }
    }

    fun getPlayerRecords(playerId: UUID): Map<String, BeerRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): PlayerBeerSummary = database.getPlayerSummary(playerId)

    private fun resolveIngredientDefinitions(raw: Map<Material, Int>): Map<IngredientDefinition, Int> {
        val result = LinkedHashMap<IngredientDefinition, Int>()
        for ((material, count) in raw) {
            if (count <= 0) continue
            val def = config.ingredientsByMaterial[material] ?: continue
            result[def] = (result[def] ?: 0) + count
        }
        return result
    }

    private fun saveBatch(batch: StillBatch) {
        database.upsertStill(batch)
        activeStills[batch.pos] = batch
    }

    private fun deleteBatch(pos: StillPos) {
        activeStills.remove(pos)
        database.deleteStill(pos)
    }

    companion object {
        const val APPRAISER_ID = "worldbeer:beers"
        const val SHORTCUT_ID = "worldbeer:collection"
        const val MAX_TOTAL_INGREDIENTS = 576

        const val ACHIEVEMENT_FIRST_BREW = "worldbeer:first_brew"
        const val ACHIEVEMENT_EXQUISITE_BREW = "worldbeer:exquisite_brew"
        const val ACHIEVEMENT_FIRST_DELIVERY = "worldbeer:first_delivery"
        const val ACHIEVEMENT_COMPLETE_RECIPES = "worldbeer:complete_recipes"
        const val ACHIEVEMENT_EXQUISITE_DELIVERY = "worldbeer:exquisite_delivery"

        fun defaultAchievements(): List<AchievementDefinition> = listOf(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_BREW,
                name = "初めての醸造",
                description = "初めて蒸留台でお酒を完成させる",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_BREW,
                name = "極上の杜氏",
                description = "極上ランクのお酒を完成させる",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_DELIVERY,
                name = "王国の酒商人",
                description = "初めてお酒を王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_DELIVERY,
                name = "至高の一杯",
                description = "極上ランクのお酒を王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_RECIPES,
                name = "全酒種制覇",
                description = "雑酒を除くすべての名酒を醸造する",
            ),
        )
    }
}
