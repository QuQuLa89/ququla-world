package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.fisher.command.FishCommand
import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import com.ququla89.ququlaworld.fisher.gui.FishCollectionGui
import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import com.ququla89.ququlaworld.fisher.listener.FishProtectionListener
import com.ququla89.ququlaworld.fisher.listener.FishingListener
import com.ququla89.ququlaworld.fisher.service.WorldFisherAppraiser
import com.ququla89.ququlaworld.fisher.service.WorldFisherService
import com.ququla89.ququlaworld.fisher.storage.FisherDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import java.io.File

class WorldFisherPlugin : JavaPlugin() {
    private var database: FisherDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldFisher.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig =
            WorldFisherConfig.from(config, logger) { material ->
                material.isItem && !material.isAir
            }
        val db = FisherDatabase(File(dataFolder, "worldfisher.db"))
        database = db

        val fisherService = WorldFisherService(database = db, config = parsedConfig)
        val customFishItem = CustomFishItem(this)
        val collectionGui = FishCollectionGui(this, fisherService, coreApi)
        val appraiser = WorldFisherAppraiser(fisherService, customFishItem)

        for (definition in WorldFisherService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldFisherService.SHORTCUT_ID,
                icon = Material.FISHING_ROD,
                title = Component.text("釣りコレクション", NamedTextColor.AQUA),
                loreProvider = { playerId ->
                    val summary = fisherService.getPlayerSummary(playerId)
                    val totalSpecies = fisherService.getSpeciesList().size
                    listOf(
                        Component.text(
                            "発見済み: ${summary.discoveredSpecies} / $totalSpecies 種",
                            NamedTextColor.AQUA,
                        ),
                        Component.text("累計釣獲数: ${summary.totalCatches} 匹", NamedTextColor.GREEN),
                        Component.text("珍品釣獲数: ${summary.totalOddCatches} 匹", NamedTextColor.LIGHT_PURPLE),
                        Component.empty(),
                        Component.text("▶ 左クリック: コレクションを開く", NamedTextColor.YELLOW),
                    )
                },
                onClick = { player -> collectionGui.open(player, 0) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "fish",
                "釣りコレクション GUI またはテキスト一覧を表示します。",
                listOf("wf"),
                FishCommand(fisherService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(FishingListener(fisherService, customFishItem), this)
        server.pluginManager.registerEvents(FishProtectionListener(customFishItem), this)
        server.pluginManager.registerEvents(collectionGui, this)

        logger.info(formatStartupBanner(name, pluginMeta.version, parsedConfig.fishes.size))
    }

    override fun onDisable() {
        worldCoreApi?.unregisterAppraiser(WorldFisherService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldFisherService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldFisher disabled.")
    }

    companion object {
        fun formatStartupBanner(
            pluginName: String,
            version: String,
            speciesCount: Int,
        ): String = "$pluginName v$version initialized ($speciesCount species loaded)."
    }
}
