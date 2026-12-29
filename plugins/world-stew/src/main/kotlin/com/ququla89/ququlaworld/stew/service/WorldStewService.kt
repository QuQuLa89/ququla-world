package com.ququla89.ququlaworld.stew.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.stew.config.StewFireType
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.storage.CauldronBatch
import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus
import com.ququla89.ququlaworld.stew.storage.CauldronPos
import com.ququla89.ququlaworld.stew.storage.PlayerStewRecord
import com.ququla89.ququlaworld.stew.storage.StewDatabase
import com.ququla89.ququlaworld.stew.storage.StewPlayerSummary
import org.bukkit.Material
import java.time.Clock
import java.util.UUID

data class ClaimedStewResult(val bowlCount: Int, val outcome: StewOutcome)

sealed interface AddBowlResult {
    data class Added(val addedCount: Int, val totalBowls: Int) : AddBowlResult

    data class Rejected(val reason: String) : AddBowlResult
}

sealed interface AddStewIngredientResult {
    data class Added(val addedCount: Int) : AddStewIngredientResult

    data class Rejected(val reason: String) : AddStewIngredientResult
}

class WorldStewService(
    private val database: StewDatabase,
    private val config: WorldStewConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    fun getConfig(): WorldStewConfig = config

    fun currentEpochSeconds(): Long = clock.instant().epochSecond

    fun getCauldron(pos: CauldronPos): CauldronBatch? = database.getCauldron(pos)

    fun hasActiveCauldron(pos: CauldronPos): Boolean = database.getCauldron(pos) != null

    fun getAllCauldrons(): List<CauldronBatch> = database.loadAllCauldrons()

    fun getPlayerRecords(playerId: UUID): Map<String, PlayerStewRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): StewPlayerSummary =
        database.getPlayerSummary(playerId, config.fallbackRecipe.id)

    fun isReady(batch: CauldronBatch, nowEpochSec: Long = currentEpochSeconds()): Boolean =
        batch.status == CauldronBatchStatus.SIMMERING &&
            batch.readyAtEpochSec != null &&
            nowEpochSec >= batch.readyAtEpochSec

    fun addBowls(pos: CauldronPos, ownerId: UUID, fireType: StewFireType, amount: Int): AddBowlResult {
        if (amount <= 0) return AddBowlResult.Rejected("ボウルがありません。")
        val current = database.getCauldron(pos)
        if (current != null && current.status != CauldronBatchStatus.PREPARING) {
            return AddBowlResult.Rejected("煮込み中はボウルを追加できません。")
        }
        val currentBowls = current?.bowlCount ?: 0
        val space = (config.maxBowls - currentBowls).coerceAtLeast(0)
        if (space <= 0) {
            return AddBowlResult.Rejected("ボウルは最大 ${config.maxBowls} 個までです。")
        }
        val toAdd = minOf(amount, space)
        val updated =
            (
                current ?: CauldronBatch(
                    pos = pos,
                    ownerId = ownerId,
                    status = CauldronBatchStatus.PREPARING,
                    bowlCount = 0,
                    hasWaterBucket = false,
                    fireType = fireType,
                    ingredients = emptyMap(),
                    startedAtEpochSec = null,
                    readyAtEpochSec = null,
                )
                ).copy(bowlCount = currentBowls + toAdd, fireType = fireType)
        database.saveCauldron(updated)
        return AddBowlResult.Added(toAdd, updated.bowlCount)
    }

    fun setWaterBucket(pos: CauldronPos, ownerId: UUID, fireType: StewFireType): Boolean {
        val current = database.getCauldron(pos)
        if (current != null && current.status != CauldronBatchStatus.PREPARING) return false
        if (current?.hasWaterBucket == true) return false
        val updated =
            (
                current ?: CauldronBatch(
                    pos = pos,
                    ownerId = ownerId,
                    status = CauldronBatchStatus.PREPARING,
                    bowlCount = 0,
                    hasWaterBucket = false,
                    fireType = fireType,
                    ingredients = emptyMap(),
                    startedAtEpochSec = null,
                    readyAtEpochSec = null,
                )
                ).copy(hasWaterBucket = true, fireType = fireType)
        database.saveCauldron(updated)
        return true
    }

    fun addIngredient(
        pos: CauldronPos,
        ownerId: UUID,
        fireType: StewFireType,
        material: Material,
        amount: Int,
    ): AddStewIngredientResult {
        if (amount <= 0) return AddStewIngredientResult.Rejected("具材がありません。")
        if (config.getIngredientProfile(material) == null) {
            return AddStewIngredientResult.Rejected("シチューに使える具材ではありません。")
        }
        val current = database.getCauldron(pos)
        if (current != null && current.status != CauldronBatchStatus.PREPARING) {
            return AddStewIngredientResult.Rejected("煮込み中は具材を追加できません。")
        }
        val existing = current?.ingredients.orEmpty().toMutableMap()
        if (material !in existing && existing.size >= config.maxDistinctIngredients) {
            return AddStewIngredientResult.Rejected("具材は最大 ${config.maxDistinctIngredients} 種類までです。")
        }
        val currentTotal = existing.values.sumOf { it.toLong() }
        val remaining = (MAX_TOTAL_INGREDIENTS.toLong() - currentTotal).coerceAtLeast(0L).toInt()
        if (remaining <= 0) {
            return AddStewIngredientResult.Rejected("具材は合計最大 $MAX_TOTAL_INGREDIENTS 個までです。")
        }
        val toAdd = minOf(amount, remaining)
        existing[material] = (existing[material] ?: 0) + toAdd
        val updated =
            (
                current ?: CauldronBatch(
                    pos = pos,
                    ownerId = ownerId,
                    status = CauldronBatchStatus.PREPARING,
                    bowlCount = 0,
                    hasWaterBucket = false,
                    fireType = fireType,
                    ingredients = emptyMap(),
                    startedAtEpochSec = null,
                    readyAtEpochSec = null,
                )
                ).copy(ingredients = existing, fireType = fireType)
        database.saveCauldron(updated)
        return AddStewIngredientResult.Added(toAdd)
    }

    fun startSimmering(pos: CauldronPos, ownerId: UUID, fireType: StewFireType): CauldronBatch? {
        val current = database.getCauldron(pos) ?: return null
        if (current.status != CauldronBatchStatus.PREPARING) return null
        if (current.bowlCount <= 0 || current.ingredients.isEmpty()) return null
        val now = currentEpochSeconds()
        val updated =
            current.copy(
                ownerId = ownerId,
                status = CauldronBatchStatus.SIMMERING,
                fireType = fireType,
                hasWaterBucket = false,
                startedAtEpochSec = now,
                readyAtEpochSec = now + config.durationSeconds,
            )
        database.saveCauldron(updated)
        return updated
    }

    fun previewOutcome(batch: CauldronBatch): StewOutcome = StewRecipeCalculator.evaluate(
        ingredients = batch.ingredients,
        bowlCount = batch.bowlCount,
        fireType = batch.fireType,
        config = config,
    )

    fun claimCompleted(pos: CauldronPos, claimerId: UUID): ClaimedStewResult? {
        val batch = database.getCauldron(pos) ?: return null
        if (!isReady(batch)) return null
        val outcome = previewOutcome(batch)
        database.deleteCauldron(pos)
        val now = currentEpochSeconds()
        database.recordCooked(claimerId, outcome.recipe.id, batch.bowlCount, outcome.rank, now)

        unlockAchievement(claimerId, ACHIEVEMENT_FIRST_COOK)
        if (outcome.rank == StewRank.EXQUISITE) {
            unlockAchievement(claimerId, ACHIEVEMENT_EXQUISITE_COOK)
        }
        val summary = getPlayerSummary(claimerId)
        val specialtyTotal = config.specialtyRecipes.size
        if (specialtyTotal > 0 && summary.discoveredSpecialtyRecipes >= specialtyTotal) {
            unlockAchievement(claimerId, ACHIEVEMENT_COMPLETE_RECIPES)
        }
        return ClaimedStewResult(bowlCount = batch.bowlCount, outcome = outcome)
    }

    fun cancelOrDiscard(pos: CauldronPos): CauldronBatch? {
        val existing = database.getCauldron(pos) ?: return null
        database.deleteCauldron(pos)
        return existing
    }

    fun recordDelivery(playerId: UUID, recipeId: String, count: Int, rank: StewRank) {
        if (count <= 0) return
        database.recordDelivered(playerId, recipeId, count, rank, currentEpochSeconds())
        unlockAchievement(playerId, ACHIEVEMENT_FIRST_DELIVERY)
        if (rank == StewRank.EXQUISITE) {
            unlockAchievement(playerId, ACHIEVEMENT_EXQUISITE_DELIVERY)
        }
    }

    companion object {
        const val APPRAISER_ID = "worldstew:stews"
        const val SHORTCUT_ID = "worldstew:collection"
        const val MAX_TOTAL_INGREDIENTS = 576

        const val ACHIEVEMENT_FIRST_COOK = "worldstew:first_cook"
        const val ACHIEVEMENT_EXQUISITE_COOK = "worldstew:exquisite_cook"
        const val ACHIEVEMENT_FIRST_DELIVERY = "worldstew:first_delivery"
        const val ACHIEVEMENT_EXQUISITE_DELIVERY = "worldstew:exquisite_delivery"
        const val ACHIEVEMENT_COMPLETE_RECIPES = "worldstew:complete_recipes"

        fun defaultAchievements(): List<AchievementDefinition> = listOf(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_COOK,
                name = "初めての大釜料理",
                description = "初めて大釜で特製シチューを完成させる",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_COOK,
                name = "極上の料理人",
                description = "極上ランクのシチューを完成させる",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_DELIVERY,
                name = "王国の料理番",
                description = "初めて特製シチューを王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_EXQUISITE_DELIVERY,
                name = "至高の一皿",
                description = "極上ランクのシチューを王国に納品する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_COMPLETE_RECIPES,
                name = "全シチュー制覇",
                description = "闇鍋を除くすべての名物シチューを調理する",
            ),
        )
    }
}
