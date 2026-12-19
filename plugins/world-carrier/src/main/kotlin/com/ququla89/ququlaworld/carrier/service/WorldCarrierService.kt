package com.ququla89.ququlaworld.carrier.service

import com.ququla89.ququlaworld.carrier.config.WorldCarrierConfig
import com.ququla89.ququlaworld.carrier.storage.CapturedMobRecord
import com.ququla89.ququlaworld.carrier.storage.CapturedMobStatus
import com.ququla89.ququlaworld.carrier.storage.CarrierDatabase
import com.ququla89.ququlaworld.carrier.storage.MobDeliveryRecord
import com.ququla89.ququlaworld.carrier.storage.PlayerCarrierSummary
import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import org.bukkit.Material
import org.bukkit.entity.EntityType
import java.time.Clock
import java.util.UUID

data class MobCollectionEntry(
    val entityType: EntityType,
    val displayName: String,
    val deliveryPoints: Long,
    val icon: Material,
    val textureBase64: String?,
    val isCatalogMob: Boolean,
    val record: MobDeliveryRecord?,
)

class WorldCarrierService(
    private val database: CarrierDatabase,
    private val config: WorldCarrierConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    fun getConfig(): WorldCarrierConfig = config

    fun isCapturable(
        entityType: EntityType,
        isMob: Boolean,
        isEnemy: Boolean,
        isBoss: Boolean,
    ): Boolean = config.isCapturable(entityType, isMob, isEnemy, isBoss)

    fun registerCapturedMob(
        playerId: UUID,
        entityType: EntityType,
        snapshotSnbt: String,
    ): CapturedMobRecord {
        val now = clock.instant().epochSecond
        val record =
            CapturedMobRecord(
                carrierUid = UUID.randomUUID().toString(),
                entityType = entityType,
                snapshotSnbt = snapshotSnbt,
                capturedBy = playerId,
                capturedAtEpochSec = now,
                status = CapturedMobStatus.STORED,
                updatedAtEpochSec = now,
            )
        database.saveCapturedMob(record)
        return record
    }

    fun claimForRelease(carrierUid: String): CapturedMobRecord? = database.claimForRelease(carrierUid, clock.instant().epochSecond)

    fun revertRelease(carrierUid: String): Boolean = database.revertRelease(carrierUid, clock.instant().epochSecond)

    fun appraiseCarriedMob(
        carrierUid: String,
        entityType: EntityType,
        itemAmount: Int,
    ): DeliveryAppraisal {
        if (itemAmount != 1) {
            return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = INVALID_CATEGORY_KEY)
        }
        val stored =
            database.findStoredMob(carrierUid)
                ?: return DeliveryAppraisal(points = 0L, itemCount = 0, categoryKey = INVALID_CATEGORY_KEY)

        val authoritativeType = stored.entityType
        val points = config.resolvePoints(authoritativeType)
        val achievements = linkedSetOf(ACHIEVEMENT_FIRST_MOB_DELIVERY)
        if (authoritativeType == EntityType.VILLAGER) {
            achievements.add(ACHIEVEMENT_VILLAGER_DELIVERY)
        }
        return DeliveryAppraisal(
            points = points,
            itemCount = 1,
            categoryKey = "worldcarrier:${authoritativeType.name.lowercase()}",
            achievementsToUnlock = achievements,
        )
    }

    fun recordDeliveryCompleted(
        playerId: UUID,
        carrierUid: String,
        points: Long,
    ): Boolean {
        database.markDeliveredAndRecordStats(
            carrierUid = carrierUid,
            playerId = playerId,
            points = points,
            nowEpochSec = clock.instant().epochSecond,
        ) ?: return false

        val speciesCount = database.getPlayerSummary(playerId).deliveredSpeciesCount
        if (speciesCount >= 5) {
            unlockAchievement(playerId, ACHIEVEMENT_COLLECTOR_5)
        }
        if (speciesCount >= 10) {
            unlockAchievement(playerId, ACHIEVEMENT_COLLECTOR_10)
        }
        return true
    }

    fun getPlayerSummary(playerId: UUID): PlayerCarrierSummary = database.getPlayerSummary(playerId)

    fun getCollectionEntries(playerId: UUID): List<MobCollectionEntry> {
        val records = database.getPlayerDeliveries(playerId)
        val entries = mutableListOf<MobCollectionEntry>()
        val includedTypes = hashSetOf<EntityType>()

        for ((entityType, catalog) in config.mobCatalog) {
            includedTypes.add(entityType)
            entries.add(
                MobCollectionEntry(
                    entityType = entityType,
                    displayName = catalog.displayName,
                    deliveryPoints = catalog.points,
                    icon = catalog.icon,
                    textureBase64 = catalog.textureBase64,
                    isCatalogMob = true,
                    record = records[entityType],
                ),
            )
        }

        for ((entityType, record) in records) {
            if (entityType in includedTypes) continue
            entries.add(
                MobCollectionEntry(
                    entityType = entityType,
                    displayName = config.resolveDisplayName(entityType),
                    deliveryPoints = config.resolvePoints(entityType),
                    icon = config.resolveIcon(entityType),
                    textureBase64 = config.resolveTexture(entityType),
                    isCatalogMob = false,
                    record = record,
                ),
            )
        }
        return entries
    }

    companion object {
        const val APPRAISER_ID = "worldcarrier:mobs"
        const val SHORTCUT_ID = "worldcarrier:collection"
        const val INVALID_CATEGORY_KEY = "worldcarrier:invalid"

        const val ACHIEVEMENT_FIRST_MOB_DELIVERY = "worldcarrier:first_mob_delivery"
        const val ACHIEVEMENT_VILLAGER_DELIVERY = "worldcarrier:villager_delivery"
        const val ACHIEVEMENT_COLLECTOR_5 = "worldcarrier:mob_collector_5"
        const val ACHIEVEMENT_COLLECTOR_10 = "worldcarrier:mob_collector_10"

        fun defaultAchievements(): List<AchievementDefinition> =
            listOf(
                AchievementDefinition(
                    id = ACHIEVEMENT_FIRST_MOB_DELIVERY,
                    name = "初めての生体納品",
                    description = "初めてMOBを王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_VILLAGER_DELIVERY,
                    name = "王国への人材紹介",
                    description = "村人を王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_COLLECTOR_5,
                    name = "生体収集家",
                    description = "5種類以上のMOBを王国に納品する",
                ),
                AchievementDefinition(
                    id = ACHIEVEMENT_COLLECTOR_10,
                    name = "王国の博物学者",
                    description = "10種類以上のMOBを王国に納品する",
                ),
            )
    }
}
