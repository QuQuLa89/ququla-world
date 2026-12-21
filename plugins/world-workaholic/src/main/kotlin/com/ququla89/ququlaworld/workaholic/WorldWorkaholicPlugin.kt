package com.ququla89.ququlaworld.workaholic

import com.ququla89.ququlaworld.core.api.DeliverablesGuiProvider
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.workaholic.command.WorkaholicCommand
import com.ququla89.ququlaworld.workaholic.config.WorkaholicConfig
import com.ququla89.ququlaworld.workaholic.gui.WorkaholicGui
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicAppraiser
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicDeliveryObserver
import com.ququla89.ququlaworld.workaholic.service.WorldWorkaholicService
import com.ququla89.ququlaworld.workaholic.storage.WorkaholicDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Sound
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import kotlin.math.roundToInt

class WorldWorkaholicPlugin : JavaPlugin() {
    private var database: WorkaholicDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldWorkaholic.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig =
            WorkaholicConfig.from(config, logger) { material ->
                !material.isLegacy && material.isItem && !material.isAir
            }
        val db = WorkaholicDatabase(File(dataFolder, "worldworkaholic.db"))
        database = db

        val workaholicService =
            WorldWorkaholicService(
                database = db,
                config = parsedConfig,
                worldCoreVanillaPrices = coreApi.getVanillaDeliveryPrices(),
                addGold = { playerId, amount, reason ->
                    coreApi.addPoints(playerId, amount, reason)
                },
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
                onItemCompleted = { event ->
                    val player = server.getPlayer(event.playerId) ?: return@WorldWorkaholicService
                    val tierName = parsedConfig.getTierSettings(event.entry.tier).displayName
                    player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.2f)
                    player.sendMessage(
                        Component.text(
                            "開拓任務達成！ [${event.entry.material.name}] ($tierName) " +
                                "${event.entry.targetCount} 個の納品を達成しました！（達成ボーナス: +${event.bonusGold} G）",
                            NamedTextColor.GOLD,
                        ),
                    )
                },
            )

        val gui = WorkaholicGui(this, workaholicService, coreApi)
        val appraiser = WorldWorkaholicAppraiser(workaholicService)
        val observer = WorldWorkaholicDeliveryObserver(workaholicService)

        for (definition in WorldWorkaholicService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerDeliveryObserver(observer)
        coreApi.registerDeliverablesGuiProvider(
            DeliverablesGuiProvider(
                id = WorldWorkaholicService.DELIVERABLES_PROVIDER_ID,
                buttonTitleProvider = { playerId ->
                    val summary = workaholicService.getPlayerSummary(playerId)
                    val catalogSize = parsedConfig.sortedCatalog.size
                    Component.text(
                        "王国納品図鑑 (${summary.completedMaterials}/$catalogSize)",
                        NamedTextColor.GREEN,
                    )
                },
                buttonLoreProvider = { playerId ->
                    val summary = workaholicService.getPlayerSummary(playerId)
                    val catalogSize = parsedConfig.sortedCatalog.size
                    val percent =
                        if (catalogSize == 0) {
                            0
                        } else {
                            ((summary.completedMaterials.toDouble() / catalogSize.toDouble()) * 100.0).roundToInt()
                        }
                    val lore =
                        mutableListOf(
                            Component.text("全品目の納品を命じられたパイオニアの図鑑です。", NamedTextColor.GRAY),
                            Component.text(
                                "達成品目: ${summary.completedMaterials} / $catalogSize ($percent%)",
                                NamedTextColor.YELLOW,
                            ),
                            Component.text(
                                "累計納品数: ${summary.totalDeliveredItems} 個 / ボーナス: ${summary.totalBonusGold} G",
                                NamedTextColor.AQUA,
                            ),
                        )
                    val rules = coreApi.getDeliveryRuleSummary()
                    if (rules != null) {
                        val minDuration = WorkaholicGui.formatDuration(rules.minDelaySeconds)
                        val maxDuration = WorkaholicGui.formatDuration(rules.maxDelaySeconds)
                        lore.add(
                            Component.text(
                                "チェスト閉鎖後、約 $minDuration 〜 $maxDuration で報酬が反映されます。",
                                NamedTextColor.GRAY,
                            ),
                        )
                    }
                    lore.add(Component.empty())
                    lore.add(Component.text("▶ 左クリック: 王国納品図鑑を開く", NamedTextColor.YELLOW))
                    lore
                },
                onOpen = { player -> gui.open(player) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "workaholic",
                "王国納品図鑑 GUI（パイオニア開拓記録）またはテキスト一覧・手持ちアイテム判定を実行します。",
                listOf("ww"),
                WorkaholicCommand(workaholicService, gui),
            )
        }

        server.pluginManager.registerEvents(gui, this)

        logger.info(formatStartupBanner(name, pluginMeta.version, parsedConfig.sortedCatalog.size))
    }

    override fun onDisable() {
        worldCoreApi?.unregisterAppraiser(WorldWorkaholicService.APPRAISER_ID)
        worldCoreApi?.unregisterDeliveryObserver(WorldWorkaholicService.OBSERVER_ID)
        worldCoreApi?.unregisterDeliverablesGuiProvider(WorldWorkaholicService.DELIVERABLES_PROVIDER_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldWorkaholic disabled.")
    }

    companion object {
        fun formatStartupBanner(pluginName: String, version: String, catalogSize: Int): String =
            "$pluginName v$version initialized ($catalogSize deliverable items loaded)."
    }
}
