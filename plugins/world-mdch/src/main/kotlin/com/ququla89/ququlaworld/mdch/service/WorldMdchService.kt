package com.ququla89.ququlaworld.mdch.service

import com.ququla89.ququlaworld.core.api.AchievementDefinition
import com.ququla89.ququlaworld.mdch.config.MdchMode
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.storage.MdchDatabase
import com.ququla89.ququlaworld.mdch.storage.MdchPlayerSettings
import com.ququla89.ququlaworld.mdch.storage.MdchPlayerStats
import java.time.Clock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class WorldMdchService(
    private val database: MdchDatabase,
    val config: WorldMdchConfig,
    private val clock: Clock = Clock.systemUTC(),
    private val unlockAchievement: (UUID, String) -> Unit = { _, _ -> },
) {
    private val settingsCache = ConcurrentHashMap<UUID, MdchPlayerSettings>()
    private val unlockedCache: MutableSet<Pair<UUID, String>> = ConcurrentHashMap.newKeySet()

    fun getSettings(playerId: UUID): MdchPlayerSettings = settingsCache.computeIfAbsent(playerId) {
        database.getSettings(it)
    }

    fun setMode(playerId: UUID, mode: MdchMode, enabled: Boolean): MdchPlayerSettings {
        val updated = getSettings(playerId).withMode(mode, enabled)
        database.saveSettings(playerId, updated, clock.instant().epochSecond)
        settingsCache[playerId] = updated
        return updated
    }

    fun toggleMode(playerId: UUID, mode: MdchMode): MdchPlayerSettings {
        val current = getSettings(playerId)
        return setMode(playerId, mode, !current.isEnabled(mode))
    }

    fun setAll(playerId: UUID, enabled: Boolean): MdchPlayerSettings {
        val updated = MdchPlayerSettings.all(enabled)
        database.saveSettings(playerId, updated, clock.instant().epochSecond)
        settingsCache[playerId] = updated
        return updated
    }

    fun toggleAll(playerId: UUID): MdchPlayerSettings {
        val current = getSettings(playerId)
        // 1 つでも ON なら全 OFF、すべて OFF なら全 ON
        return setAll(playerId, !current.anyEnabled())
    }

    fun getStats(playerId: UUID): MdchPlayerStats = database.getStats(playerId)

    fun recordAction(playerId: UUID, mode: MdchMode, count: Int): MdchPlayerStats {
        if (count <= 0) return getStats(playerId)
        val (_, after) = database.addStats(playerId, mode, count.toLong(), clock.instant().epochSecond)

        if (mode in VEIN_MODES && after.totalVeinBlocks() >= 1L) {
            unlockOnce(playerId, ACHIEVEMENT_FIRST_VEIN)
        }
        if (mode == MdchMode.MINE && after.veinMinedBlocks >= MILESTONE_COUNT) {
            unlockOnce(playerId, ACHIEVEMENT_MINER_100)
        }
        if (mode == MdchMode.CUT && after.veinCutLogs >= MILESTONE_COUNT) {
            unlockOnce(playerId, ACHIEVEMENT_LUMBERJACK_100)
        }
        if (mode == MdchMode.CROP && after.cropsHarvested >= MILESTONE_COUNT) {
            unlockOnce(playerId, ACHIEVEMENT_HARVESTER_100)
        }
        return after
    }

    private fun unlockOnce(playerId: UUID, achievementId: String) {
        if (unlockedCache.add(playerId to achievementId)) {
            unlockAchievement(playerId, achievementId)
        }
    }

    companion object {
        const val ACHIEVEMENT_FIRST_VEIN = "worldmdch:first_vein"
        const val ACHIEVEMENT_MINER_100 = "worldmdch:miner_100"
        const val ACHIEVEMENT_LUMBERJACK_100 = "worldmdch:lumberjack_100"
        const val ACHIEVEMENT_HARVESTER_100 = "worldmdch:harvester_100"
        private const val MILESTONE_COUNT = 100L

        private val VEIN_MODES = setOf(MdchMode.MINE, MdchMode.DIG, MdchMode.CUT, MdchMode.MELON)

        fun defaultAchievements(): List<AchievementDefinition> = listOf(
            AchievementDefinition(
                id = ACHIEVEMENT_FIRST_VEIN,
                name = "一括破壊デビュー",
                description = "初めて一括破壊（MineAll・DigAll・CutAll・カボチャ/スイカ）を発動する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_MINER_100,
                name = "鉱脈の採掘者",
                description = "MineAllで鉱石を累計100ブロック一括破壊する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_LUMBERJACK_100,
                name = "森の伐採者",
                description = "CutAllで原木を累計100ブロック一括破壊する",
            ),
            AchievementDefinition(
                id = ACHIEVEMENT_HARVESTER_100,
                name = "大農園の収穫者",
                description = "作物の自動収穫で累計100マス収穫する",
            ),
        )
    }
}
