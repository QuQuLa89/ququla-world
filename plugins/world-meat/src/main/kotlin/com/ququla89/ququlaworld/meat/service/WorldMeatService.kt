package com.ququla89.ququlaworld.meat.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.meat.config.MeatDefinition
import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
import com.ququla89.ququlaworld.meat.storage.BarrelPos
import com.ququla89.ququlaworld.meat.storage.MeatDatabase
import com.ququla89.ququlaworld.meat.storage.MeatRecord
import com.ququla89.ququlaworld.meat.storage.SmokingJob
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class JobSyncStatus {
    STARTED,
    UNCHANGED,
    RESET,
}

data class JobSyncResult(
    val status: JobSyncStatus,
    val job: SmokingJob,
)

data class PlayerMeatSummary(
    val discoveredMeats: Int,
    val totalSmoked: Long,
    val totalDelivered: Long,
    val hasExquisite: Boolean,
)

class WorldMeatService(
    private val database: MeatDatabase,
    private val config: WorldMeatConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    private val activeJobs = ConcurrentHashMap<BarrelPos, SmokingJob>()

    init {
        activeJobs.putAll(database.loadAllJobs())
    }

    fun getConfig(): WorldMeatConfig = config

    fun getMeatList(): List<MeatDefinition> = config.meatsById.values.toList()

    fun getMeatById(meatId: String): MeatDefinition? = config.meatsById[meatId]

    fun currentEpochSeconds(): Long = clock.instant().epochSecond

    fun getJob(pos: BarrelPos): SmokingJob? = activeJobs[pos]

    fun getAllJobs(): List<SmokingJob> = activeJobs.values.toList()

    fun hasActiveJob(pos: BarrelPos): Boolean = activeJobs.containsKey(pos)

    fun startOrKeepJob(
        pos: BarrelPos,
        ownerId: UUID,
        campfireKind: CampfireKind,
        fingerprint: String,
    ): JobSyncResult {
        val now = currentEpochSeconds()
        val existing = activeJobs[pos]
        if (existing != null && existing.fingerprint == fingerprint && existing.campfireKind == campfireKind) {
            return JobSyncResult(JobSyncStatus.UNCHANGED, existing)
        }
        val job =
            SmokingJob(
                pos = pos,
                ownerId = ownerId,
                campfireKind = campfireKind,
                fingerprint = fingerprint,
                startedAtEpochSec = now,
                readyAtEpochSec = now + config.durationSeconds,
            )
        database.upsertJob(job)
        activeJobs[pos] = job
        val status = if (existing == null) JobSyncStatus.STARTED else JobSyncStatus.RESET
        return JobSyncResult(status, job)
    }

    fun cancelJob(pos: BarrelPos): SmokingJob? {
        val removed = activeJobs.remove(pos)
        database.deleteJob(pos)
        return removed
    }

    fun recordSmokingCompleted(
        ownerId: UUID,
        producedByMeatId: Map<String, Int>,
        outcome: SmokingOutcome,
    ) {
        var totalProduced = 0
        for ((meatId, count) in producedByMeatId) {
            if (count <= 0) continue
            database.recordSmoked(ownerId, meatId, count, outcome)
            totalProduced += count
        }
        if (totalProduced <= 0) return

        unlockAchievement(ownerId, ACHIEVEMENT_FIRST_SMOKE)
        if (outcome.rank == SmokeRank.EXQUISITE) {
            unlockAchievement(ownerId, ACHIEVEMENT_EXQUISITE_SMOKE)
        }

        val activeIds = config.meatsById.keys
        if (activeIds.isNotEmpty()) {
            val records = database.getPlayerRecords(ownerId)
            val allSmoked = activeIds.all { (records[it]?.smokedCount ?: 0L) > 0L }
            if (allSmoked) {
                unlockAchievement(ownerId, ACHIEVEMENT_MEAT_MASTER)
            }
        }
    }

    fun appraiseSmokedMeat(
        meatId: String,
        rank: SmokeRank,
        amount: Int,
    ): DeliveryAppraisal {
        if (amount <= 0) {
            return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = INVALID_CATEGORY_KEY)
        }
        val meat =
            config.meatsById[meatId]
                ?: return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = INVALID_CATEGORY_KEY)
        val points = SmokingCalculator.calculateDeliveryPoints(meat.basePoints, rank, amount)
        if (points <= 0L) {
            return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = INVALID_CATEGORY_KEY)
        }
        return DeliveryAppraisal(
            points = points,
            itemCount = amount,
            categoryKey = "worldmeat:${meat.id}",
            achievementsToUnlock = setOf(ACHIEVEMENT_FIRST_MEAT_DELIVERY),
        )
    }

    fun recordMeatDelivered(
        playerId: UUID,
        meatId: String,
        amount: Int,
    ) {
        if (amount <= 0 || !config.meatsById.containsKey(meatId)) return
        database.recordDelivered(playerId, meatId, amount)
    }

    fun getPlayerRecords(playerId: UUID): Map<String, MeatRecord> = database.getPlayerRecords(playerId)

    fun getPlayerSummary(playerId: UUID): PlayerMeatSummary {
        val records = database.getPlayerRecords(playerId)
        var discovered = 0
        var totalSmoked = 0L
        var totalDelivered = 0L
        var hasExquisite = false
        for (meatId in config.meatsById.keys) {
            val record = records[meatId] ?: continue
            if (record.smokedCount > 0L) {
                discovered++
            }
            totalSmoked += record.smokedCount
            totalDelivered += record.deliveredCount
            if (record.bestRank == SmokeRank.EXQUISITE) {
                hasExquisite = true
            }
        }
        return PlayerMeatSummary(
            discoveredMeats = discovered,
            totalSmoked = totalSmoked,
            totalDelivered = totalDelivered,
            hasExquisite = hasExquisite,
        )
    }

    companion object {
        const val APPRAISER_ID = "worldmeat:smoked_meats"
        const val SHORTCUT_ID = "worldmeat:collection"
        const val INVALID_CATEGORY_KEY = "worldmeat:invalid"

        const val ACHIEVEMENT_FIRST_SMOKE = "worldmeat:first_smoke"
        const val ACHIEVEMENT_EXQUISITE_SMOKE = "worldmeat:exquisite_smoke"
        const val ACHIEVEMENT_FIRST_MEAT_DELIVERY = "worldmeat:first_meat_delivery"
        const val ACHIEVEMENT_MEAT_MASTER = "worldmeat:meat_master"

        fun defaultAchievements(): List<AchievementDefinition> =
            listOf(
                AchievementDefinition(
                    id = ACHIEVEMENT_FIRST_SMOKE,
                    name = "初めての燻製",
                    description = "初めて燻製肉を完成させる",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_EXQUISITE_SMOKE,
                    name = "極上の燻製師",
                    description = "極上ランクの燻製肉を完成させる",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_FIRST_MEAT_DELIVERY,
                    name = "王国の燻製納品人",
                    description = "初めて燻製肉を王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_MEAT_MASTER,
                    name = "全肉種制覇",
                    description = "すべての対象肉種で燻製肉を完成させる",
                ),
            )
    }
}
