package com.ququla89.ququlaworld.core.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.core.api.DeliverablesGuiProvider
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.core.api.DeliveryObserver
import com.ququla89.ququlaworld.core.api.DeliveryRuleSummary
import com.ququla89.ququlaworld.core.api.PlayerProfile
import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.core.config.MedalConfig
import com.ququla89.ququlaworld.core.config.NobilityRankConfig
import com.ququla89.ququlaworld.core.config.WorldCoreConfig
import com.ququla89.ququlaworld.core.storage.ChestPos
import com.ququla89.ququlaworld.core.storage.DonationDbResult
import com.ququla89.ququlaworld.core.storage.DonorRankingEntry
import com.ququla89.ququlaworld.core.storage.MedalPurchaseDbResult
import com.ququla89.ququlaworld.core.storage.RankUpgradeDbResult
import com.ququla89.ququlaworld.core.storage.SettledBatch
import com.ququla89.ququlaworld.core.storage.WorldCoreDatabase
import org.bukkit.Material
import org.bukkit.block.BrushableBlock
import org.bukkit.block.EntityBlockStorage
import org.bukkit.entity.Player
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ArmorMeta
import org.bukkit.inventory.meta.BlockStateMeta
import org.bukkit.inventory.meta.BundleMeta
import org.bukkit.inventory.meta.Damageable
import org.bukkit.inventory.meta.EnchantmentStorageMeta
import org.bukkit.inventory.meta.ItemMeta
import java.time.Clock
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.math.floor
import kotlin.random.Random

data class MatchedAppraisal(val appraisal: DeliveryAppraisal, val appraiser: DeliveryAppraiser?)

data class DeliverySubmissionResult(
    val deliveryId: Long,
    val totalPoints: Long,
    val totalItems: Int,
    val delaySeconds: Long,
    val deliverAtEpochSec: Long,
    val bonusPoints: Long = 0L,
)

data class ReviveFeeResult(
    val feeDeducted: Long,
    val newBalance: Long,
    val discountRate: Double = 0.0,
    val rankName: String? = null,
)

data class PlayerDisplayBadge(val rank: NobilityRankConfig, val equippedMedal: MedalConfig?)

data class KingdomFundStatus(
    val currentPool: Long,
    val goalPoints: Long,
    val lifetimeTotal: Long,
    val isEventActive: Boolean,
    val eventName: String,
    val eventRemainingSeconds: Long,
    val deliveryBonusRate: Double,
)

sealed interface RankUpgradeResult {
    data class Success(val rank: NobilityRankConfig, val newBalance: Long) : RankUpgradeResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : RankUpgradeResult

    data object AlreadyMaxRank : RankUpgradeResult

    data object RetryNeeded : RankUpgradeResult
}

sealed interface MedalPurchaseResult {
    data class Success(val medal: MedalConfig, val newBalance: Long) : MedalPurchaseResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : MedalPurchaseResult

    data object AlreadyOwned : MedalPurchaseResult

    data object NotFound : MedalPurchaseResult
}

sealed interface DonationResult {
    data class Success(
        val donatedAmount: Long,
        val newBalance: Long,
        val playerTotalDonated: Long,
        val currentPool: Long,
        val goalPoints: Long,
        val eventTriggeredCount: Int,
        val eventRemainingSeconds: Long,
        val eventName: String,
    ) : DonationResult

    data class InsufficientPoints(val currentBalance: Long, val required: Long) : DonationResult

    data object InvalidAmount : DonationResult
}

data class CompassConsumptionPlan(val convertCount: Int, val deductionsBySlot: Map<Int, Int>)

class WorldCoreService(
    private val database: WorldCoreDatabase,
    private val config: WorldCoreConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val random: Random = Random.Default,
    private val onAchievementUnlocked: (UUID, AchievementDefinition) -> Unit = { _, _ -> },
) : WorldCoreApi {
    private val chestIndex = ConcurrentHashMap<ChestPos, UUID>()
    private val displayBadgeCache = ConcurrentHashMap<UUID, PlayerDisplayBadge>()
    private val appraisers = CopyOnWriteArrayList<DeliveryAppraiser>()
    private val deliveryObservers = CopyOnWriteArrayList<DeliveryObserver>()
    private val achievements = Collections.synchronizedMap(LinkedHashMap<String, AchievementDefinition>())
    private val profileShortcuts = Collections.synchronizedMap(LinkedHashMap<String, ProfileShortcut>())
    private val deliverablesProviderLock = Any()
    private var deliverablesGuiProvider: DeliverablesGuiProvider? = null

    @Volatile
    private var profileGuiOpener: (Player) -> Unit = {}

    init {
        chestIndex.putAll(database.loadAllDeliveryChests())
        registerDefaultAchievements()
    }

    private fun registerDefaultAchievements() {
        registerAchievement(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_DELIVERY,
                name = "初納品",
                description = "初めて王国にアイテムを納品する",
            ),
        )
        registerAchievement(
            AchievementDefinition(
                id = ACHIEVEMENT_COBBLESTONE_64,
                name = "石材運搬人",
                description = "丸石を累計64個以上納品する",
            ),
        )
        registerAchievement(
            AchievementDefinition(
                id = ACHIEVEMENT_DELIVERY_100,
                name = "王国の働き手",
                description = "累計100個以上のアイテムを納品する",
            ),
        )
    }

    override fun getPoints(playerId: UUID): Long = database.getPoints(playerId)

    override fun addPoints(playerId: UUID, amount: Long, reason: String): Long {
        require(amount >= 0L) { "amount must be non-negative: $amount" }
        return database.addPoints(playerId, amount)
    }

    override fun deductPoints(playerId: UUID, amount: Long, reason: String): Long {
        require(amount >= 0L) { "amount must be non-negative: $amount" }
        return database.deductPoints(playerId, amount)
    }

    override fun registerAppraiser(appraiser: DeliveryAppraiser) {
        appraisers.removeIf { it.id == appraiser.id }
        appraisers.add(appraiser)
    }

    override fun unregisterAppraiser(id: String) {
        appraisers.removeIf { it.id == id }
    }

    override fun getVanillaDeliveryMaterials(): Set<Material> = config.vanillaItemPoints.keys

    override fun getVanillaDeliveryPrices(): Map<Material, Long> = config.vanillaItemPoints

    override fun getDeliveryRuleSummary(): DeliveryRuleSummary = DeliveryRuleSummary(
        minDelaySeconds = config.minDelaySeconds,
        maxDelaySeconds = config.maxDelaySeconds,
        reviveFeeRate = config.reviveFeeRate,
    )

    override fun registerDeliverablesGuiProvider(provider: DeliverablesGuiProvider) {
        synchronized(deliverablesProviderLock) {
            deliverablesGuiProvider = provider
        }
    }

    override fun unregisterDeliverablesGuiProvider(id: String) {
        synchronized(deliverablesProviderLock) {
            if (deliverablesGuiProvider?.id == id) {
                deliverablesGuiProvider = null
            }
        }
    }

    override fun getDeliverablesGuiProvider(): DeliverablesGuiProvider? = synchronized(deliverablesProviderLock) {
        deliverablesGuiProvider
    }

    override fun registerDeliveryObserver(observer: DeliveryObserver) {
        deliveryObservers.removeIf { it.id == observer.id }
        deliveryObservers.add(observer)
    }

    override fun unregisterDeliveryObserver(id: String) {
        deliveryObservers.removeIf { it.id == id }
    }

    fun notifyVanillaDelivered(
        playerId: UUID,
        material: Material,
        itemCount: Int,
        points: Long,
        logger: Logger? = null,
    ) {
        for (observer in deliveryObservers) {
            try {
                observer.onVanillaDelivered(playerId, material, itemCount, points)
            } catch (e: Exception) {
                logger?.log(
                    Level.WARNING,
                    "Failed to run onVanillaDelivered observer '${observer.id}'",
                    e,
                )
            }
        }
    }

    override fun registerAchievement(definition: AchievementDefinition) {
        achievements[definition.id] = definition
    }

    override fun getAchievementDefinitions(): Map<String, AchievementDefinition> = synchronized(achievements) {
        LinkedHashMap(achievements)
    }

    override fun unlockAchievement(playerId: UUID, achievementId: String): Boolean {
        val now = clock.instant().epochSecond
        val newlyUnlocked = database.unlockAchievement(playerId, achievementId, now)
        if (newlyUnlocked) {
            val definition =
                achievements[achievementId]
                    ?: AchievementDefinition(achievementId, achievementId, "")
            onAchievementUnlocked(playerId, definition)
        }
        return newlyUnlocked
    }

    override fun getUnlockedAchievements(playerId: UUID): Set<String> = database.getUnlockedAchievements(playerId)

    override fun getProfile(playerId: UUID): PlayerProfile {
        val points = database.getPoints(playerId)
        val totalDelivered = database.getTotalDeliveredItems(playerId)
        val pending = database.getPendingSummary(playerId)
        val unlocked = database.getUnlockedAchievements(playerId)
        return PlayerProfile(
            playerId = playerId,
            points = points,
            totalDeliveredItems = totalDelivered,
            pendingDeliveriesCount = pending.count,
            pendingPointsTotal = pending.totalPoints,
            nextDeliveryAtEpochSec = pending.nextDeliveryAtEpochSec,
            unlockedAchievements = unlocked,
        )
    }

    override fun registerProfileShortcut(shortcut: ProfileShortcut) {
        profileShortcuts[shortcut.id] = shortcut
    }

    override fun unregisterProfileShortcut(id: String) {
        profileShortcuts.remove(id)
    }

    override fun getProfileShortcuts(): List<ProfileShortcut> = synchronized(profileShortcuts) {
        profileShortcuts.values.toList()
    }

    override fun openProfileGui(player: Player) {
        profileGuiOpener(player)
    }

    fun setProfileGuiOpener(opener: (Player) -> Unit) {
        profileGuiOpener = opener
    }

    fun getConfig(): WorldCoreConfig = config

    fun recordPlayerJoin(playerId: UUID, playerName: String) {
        database.updatePlayerName(playerId, playerName, clock.instant().epochSecond)
        refreshDisplayBadgeCache(playerId)
    }

    fun getDisplayBadge(playerId: UUID): PlayerDisplayBadge = displayBadgeCache.computeIfAbsent(playerId) {
        loadDisplayBadgeFromDb(it)
    }

    fun refreshDisplayBadgeCache(playerId: UUID): PlayerDisplayBadge {
        val badge = loadDisplayBadgeFromDb(playerId)
        displayBadgeCache[playerId] = badge
        return badge
    }

    private fun loadDisplayBadgeFromDb(playerId: UUID): PlayerDisplayBadge {
        val record = database.getPlayerNobility(playerId)
        val rank = resolveRank(record.rankLevel)
        val medal = record.equippedMedalId?.let { id -> config.medals.firstOrNull { it.id == id } }
        return PlayerDisplayBadge(rank = rank, equippedMedal = medal)
    }

    fun getNobilityRank(playerId: UUID): NobilityRankConfig = getDisplayBadge(playerId).rank

    fun getNextNobilityRank(playerId: UUID): NobilityRankConfig? {
        val current = getNobilityRank(playerId)
        return config.nobilityRanks.firstOrNull { it.level > current.level }
    }

    fun upgradeNobilityRank(playerId: UUID, playerName: String): RankUpgradeResult {
        val current = loadDisplayBadgeFromDb(playerId).rank
        val next =
            config.nobilityRanks.firstOrNull { it.level > current.level } ?: return RankUpgradeResult.AlreadyMaxRank
        return when (
            val res =
                database.upgradeNobilityRank(
                    playerId = playerId,
                    expectedCurrentLevel = current.level,
                    nextLevel = next.level,
                    cost = next.cost,
                    playerName = playerName,
                    nowEpochSec = clock.instant().epochSecond,
                )
        ) {
            is RankUpgradeDbResult.Success -> {
                refreshDisplayBadgeCache(playerId)
                RankUpgradeResult.Success(next, res.newBalance)
            }

            is RankUpgradeDbResult.InsufficientPoints ->
                RankUpgradeResult.InsufficientPoints(res.currentBalance, res.required)

            is RankUpgradeDbResult.RankMismatch -> RankUpgradeResult.RetryNeeded
        }
    }

    fun getOwnedMedals(playerId: UUID): Set<String> = database.getOwnedMedals(playerId)

    fun getEquippedMedal(playerId: UUID): MedalConfig? = getDisplayBadge(playerId).equippedMedal

    fun purchaseMedal(playerId: UUID, medalId: String, playerName: String): MedalPurchaseResult {
        val medal = config.medals.firstOrNull { it.id == medalId } ?: return MedalPurchaseResult.NotFound
        return when (
            val res =
                database.purchaseMedal(
                    playerId = playerId,
                    medalId = medalId,
                    cost = medal.cost,
                    playerName = playerName,
                    nowEpochSec = clock.instant().epochSecond,
                )
        ) {
            is MedalPurchaseDbResult.Success -> MedalPurchaseResult.Success(medal, res.newBalance)

            is MedalPurchaseDbResult.InsufficientPoints ->
                MedalPurchaseResult.InsufficientPoints(res.currentBalance, res.required)

            MedalPurchaseDbResult.AlreadyOwned -> MedalPurchaseResult.AlreadyOwned
        }
    }

    fun equipMedal(playerId: UUID, medalId: String?): Boolean {
        if (medalId != null && config.medals.none { it.id == medalId }) {
            return false
        }
        val ok = database.setEquippedMedal(playerId, medalId, clock.instant().epochSecond)
        if (ok) {
            refreshDisplayBadgeCache(playerId)
        }
        return ok
    }

    fun getPlayerTotalDonated(playerId: UUID): Long = database.getPlayerNobility(playerId).totalDonated

    fun getKingdomFundStatus(): KingdomFundStatus {
        val record = database.getKingdomFund()
        val now = clock.instant().epochSecond
        val remaining = (record.eventEndsAtEpochSec - now).coerceAtLeast(0L)
        val active = remaining > 0L && record.activeEventId != null
        return KingdomFundStatus(
            currentPool = record.currentPool,
            goalPoints = config.donation.goalPoints,
            lifetimeTotal = record.lifetimeTotal,
            isEventActive = active,
            eventName = config.donation.eventName,
            eventRemainingSeconds = remaining,
            deliveryBonusRate = config.donation.deliveryBonusRate,
        )
    }

    fun donateToKingdom(playerId: UUID, playerName: String, amount: Long): DonationResult {
        if (amount <= 0L) return DonationResult.InvalidAmount
        val now = clock.instant().epochSecond
        return when (
            val res =
                database.donateToKingdom(
                    playerId = playerId,
                    playerName = playerName,
                    amount = amount,
                    goalPoints = config.donation.goalPoints,
                    eventDurationSeconds = config.donation.eventDurationSeconds,
                    eventId = DONATION_EVENT_THANKSGIVING,
                    nowEpochSec = now,
                )
        ) {
            is DonationDbResult.Success ->
                DonationResult.Success(
                    donatedAmount = res.donatedAmount,
                    newBalance = res.newBalance,
                    playerTotalDonated = res.playerTotalDonated,
                    currentPool = res.currentPool,
                    goalPoints = config.donation.goalPoints,
                    eventTriggeredCount = res.eventTriggeredCount,
                    eventRemainingSeconds = (res.eventEndsAtEpochSec - now).coerceAtLeast(0L),
                    eventName = config.donation.eventName,
                )

            is DonationDbResult.InsufficientPoints ->
                DonationResult.InsufficientPoints(res.currentBalance, res.required)
        }
    }

    fun getTopDonors(limit: Int = 5): List<DonorRankingEntry> = database.getTopDonors(limit)

    private fun resolveRank(level: Int): NobilityRankConfig {
        val ranks = config.nobilityRanks
        if (ranks.isEmpty()) {
            return NobilityRankConfig(0, "commoner", "平民", 0L, "gray", 0.0)
        }
        return ranks.firstOrNull { it.level == level }
            ?: ranks.lastOrNull { it.level < level }
            ?: ranks.first()
    }

    fun claimStarterChestGrant(playerId: UUID): Boolean = database.claimStarterChestGrant(playerId)

    fun isDeliveryChest(pos: ChestPos): Boolean = chestIndex.containsKey(pos)

    fun getChestOwner(pos: ChestPos): UUID? = chestIndex[pos]

    fun registerChest(pos: ChestPos, ownerId: UUID) {
        val now = clock.instant().epochSecond
        database.saveDeliveryChest(pos, ownerId, now)
        chestIndex[pos] = ownerId
    }

    fun unregisterChest(pos: ChestPos): Boolean {
        chestIndex.remove(pos)
        return database.deleteDeliveryChest(pos)
    }

    fun appraiseVanilla(material: Material, amount: Int): DeliveryAppraisal? {
        if (amount <= 0) return null
        val unitPoints = config.vanillaItemPoints[material] ?: return null
        if (unitPoints <= 0L) return null
        return DeliveryAppraisal(
            points = unitPoints * amount.toLong(),
            itemCount = amount,
            categoryKey = material.name,
        )
    }

    fun appraiseItem(playerId: UUID, item: ItemStack): DeliveryAppraisal? =
        appraiseItemWithSource(playerId, item)?.appraisal

    fun appraiseItemWithSource(playerId: UUID, item: ItemStack): MatchedAppraisal? = appraiseWithSource(
        material = item.type,
        amount = item.amount,
        allowVanillaFallback = { isPlainVanillaItem(item) },
    ) { appraiser ->
        appraiser.appraise(playerId, item)
    }

    internal fun appraiseWith(
        material: Material,
        amount: Int,
        customEvaluator: (DeliveryAppraiser) -> DeliveryAppraisal?,
    ): DeliveryAppraisal? = appraiseWithSource(material, amount, customEvaluator = customEvaluator)?.appraisal

    internal fun appraiseWithSource(
        material: Material,
        amount: Int,
        allowVanillaFallback: () -> Boolean = { true },
        customEvaluator: (DeliveryAppraiser) -> DeliveryAppraisal?,
    ): MatchedAppraisal? {
        if (isAirMaterial(material) || amount <= 0) return null
        for (appraiser in appraisers) {
            val result = customEvaluator(appraiser)
            if (result != null) {
                return if (result.points > 0L && result.itemCount > 0) {
                    MatchedAppraisal(appraisal = result, appraiser = appraiser)
                } else {
                    null
                }
            }
        }
        if (!allowVanillaFallback()) return null
        val vanilla = appraiseVanilla(material, amount) ?: return null
        return MatchedAppraisal(appraisal = vanilla, appraiser = null)
    }

    fun submitDelivery(playerId: UUID, appraisals: List<DeliveryAppraisal>): DeliverySubmissionResult? {
        val valid = appraisals.filter { it.points > 0L && it.itemCount > 0 }
        if (valid.isEmpty()) return null

        val basePoints = valid.sumOf { it.points }
        val fundStatus = getKingdomFundStatus()
        val bonusPoints =
            if (fundStatus.isEventActive && fundStatus.deliveryBonusRate > 0.0) {
                floor(basePoints.toDouble() * fundStatus.deliveryBonusRate).toLong().coerceAtLeast(0L)
            } else {
                0L
            }
        val totalPoints = basePoints + bonusPoints
        val totalItems = valid.sumOf { it.itemCount }
        val categoryCounts = linkedMapOf<String, Long>()
        val requestedAchievements = linkedSetOf<String>()

        for (entry in valid) {
            categoryCounts[entry.categoryKey] =
                (categoryCounts[entry.categoryKey] ?: 0L) + entry.itemCount.toLong()
            requestedAchievements.addAll(entry.achievementsToUnlock)
        }

        val summary = categoryCounts.entries.joinToString(", ") { "${it.key}x${it.value}" }
        val now = clock.instant().epochSecond
        val delay = pickDelaySeconds()
        val deliverAt = now + delay

        val deliveryId =
            database.createPendingDeliveryAndRecordStats(
                playerId = playerId,
                points = totalPoints,
                itemCount = totalItems,
                summary = summary,
                createdAt = now,
                deliverAt = deliverAt,
                categoryCounts = categoryCounts,
            )

        requestedAchievements.add(ACHIEVEMENT_FIRST_DELIVERY)
        if (database.getDeliveryStat(playerId, Material.COBBLESTONE.name) >= 64L) {
            requestedAchievements.add(ACHIEVEMENT_COBBLESTONE_64)
        }
        if (database.getTotalDeliveredItems(playerId) >= 100L) {
            requestedAchievements.add(ACHIEVEMENT_DELIVERY_100)
        }
        for (achievementId in requestedAchievements) {
            unlockAchievement(playerId, achievementId)
        }

        return DeliverySubmissionResult(
            deliveryId = deliveryId,
            totalPoints = totalPoints,
            totalItems = totalItems,
            delaySeconds = delay,
            deliverAtEpochSec = deliverAt,
            bonusPoints = bonusPoints,
        )
    }

    fun settleDueDeliveries(playerId: UUID): SettledBatch? =
        database.settleDueDeliveriesForPlayer(playerId, clock.instant().epochSecond)

    fun applyReviveFee(playerId: UUID): ReviveFeeResult {
        val current = database.getPoints(playerId)
        val rank = getNobilityRank(playerId)
        val discount = rank.reviveFeeDiscount.coerceIn(0.0, 1.0)
        val effectiveRate = (config.reviveFeeRate - discount).coerceIn(0.0, 1.0)
        val fee = calculateReviveFee(current, effectiveRate)
        val newBalance =
            if (fee > 0L) {
                deductPoints(playerId, fee, "revive_fee")
            } else {
                current
            }
        return ReviveFeeResult(
            feeDeducted = fee,
            newBalance = newBalance,
            discountRate = if (discount > 0.0) discount else 0.0,
            rankName = if (discount > 0.0) rank.name else null,
        )
    }

    fun currentEpochSeconds(): Long = clock.instant().epochSecond

    internal fun pickDelaySeconds(): Long {
        val min = config.minDelaySeconds
        val max = config.maxDelaySeconds
        if (min >= max) return min
        return random.nextLong(min, max + 1L)
    }

    companion object {
        const val ACHIEVEMENT_FIRST_DELIVERY = "worldcore:first_delivery"
        const val ACHIEVEMENT_COBBLESTONE_64 = "worldcore:cobblestone_64"
        const val ACHIEVEMENT_DELIVERY_100 = "worldcore:delivery_100"
        const val DONATION_EVENT_THANKSGIVING = "worldcore:kingdom_thanksgiving"

        fun isAirMaterial(material: Material): Boolean =
            material == Material.AIR || material == Material.CAVE_AIR || material == Material.VOID_AIR

        fun isPlainVanillaItem(item: ItemStack): Boolean {
            if (!item.hasItemMeta()) return true
            return !hasNonVanillaMeta(item.itemMeta)
        }

        fun hasNonVanillaMeta(meta: ItemMeta?): Boolean {
            if (meta == null) return false
            if (!meta.persistentDataContainer.isEmpty) return true
            if (meta.hasDisplayName()) return true
            if (meta.hasItemName()) return true
            if (meta.hasLore()) return true
            if (meta.hasEnchants()) return true
            if (meta is Damageable && meta.hasDamage()) return true
            if (meta is ArmorMeta && meta.hasTrim()) return true
            if (meta is EnchantmentStorageMeta && meta.hasStoredEnchants()) return true
            if (hasNonEmptyContainerContents(meta)) return true
            return false
        }

        private fun hasNonEmptyContainerContents(meta: ItemMeta): Boolean {
            if (meta is BundleMeta && meta.hasItems()) {
                return true
            }
            if (meta is BlockStateMeta && meta.hasBlockState()) {
                val state = meta.blockState
                if (state is InventoryHolder &&
                    state.inventory.contents.any { it != null && !isAirMaterial(it.type) && it.amount > 0 }
                ) {
                    return true
                }
                if (state is EntityBlockStorage<*> && state.entityCount > 0) {
                    return true
                }
                if (state is BrushableBlock) {
                    val brushItem: ItemStack? = state.item
                    if (brushItem != null && !isAirMaterial(brushItem.type) && brushItem.amount > 0) {
                        return true
                    }
                }
            }
            return false
        }

        fun calculateReviveFee(currentPoints: Long, feeRate: Double): Long {
            if (currentPoints <= 0L || feeRate <= 0.0 || feeRate.isNaN()) return 0L
            return floor(currentPoints.toDouble() * feeRate.coerceIn(0.0, 1.0))
                .toLong()
                .coerceIn(0L, currentPoints)
        }

        fun planCompassConsumption(chestCountInMainHand: Int, compassCountsBySlot: List<Int>): CompassConsumptionPlan {
            val safeChests = chestCountInMainHand.coerceAtLeast(0)
            val totalCompasses = compassCountsBySlot.sumOf { it.coerceAtLeast(0) }
            val convertCount = minOf(safeChests, totalCompasses)
            if (convertCount <= 0) {
                return CompassConsumptionPlan(0, emptyMap())
            }

            var remaining = convertCount
            val deductions = linkedMapOf<Int, Int>()
            for ((slotIndex, slotCount) in compassCountsBySlot.withIndex()) {
                if (remaining <= 0) break
                val available = slotCount.coerceAtLeast(0)
                if (available <= 0) continue
                val take = minOf(available, remaining)
                deductions[slotIndex] = take
                remaining -= take
            }
            return CompassConsumptionPlan(convertCount, deductions)
        }

        fun formatRemainingDuration(remainingSeconds: Long): String {
            val clamped = remainingSeconds.coerceAtLeast(0L)
            if (clamped == 0L) return "まもなく"
            val days = clamped / 86_400L
            val hours = (clamped % 86_400L) / 3_600L
            val minutes = (clamped % 3_600L) / 60L
            val seconds = clamped % 60L
            return when {
                days > 0L -> "${days}日${hours}時間${minutes}分"
                hours > 0L -> "${hours}時間${minutes}分"
                minutes > 0L -> "${minutes}分${seconds}秒"
                else -> "${seconds}秒"
            }
        }
    }
}
