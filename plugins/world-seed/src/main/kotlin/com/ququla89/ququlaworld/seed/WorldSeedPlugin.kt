package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.seed.command.SeedCommand
import com.ququla89.ququlaworld.seed.config.WorldSeedConfig
import com.ququla89.ququlaworld.seed.gui.SeedCollectionGui
import com.ququla89.ququlaworld.seed.gui.SieveGui
import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
import com.ququla89.ququlaworld.seed.listener.SeedProtectionListener
import com.ququla89.ququlaworld.seed.listener.SieveListener
import com.ququla89.ququlaworld.seed.service.WorldSeedAppraiser
import com.ququla89.ququlaworld.seed.service.WorldSeedService
import com.ququla89.ququlaworld.seed.storage.SeedDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import kotlin.math.roundToInt

class WorldSeedPlugin : JavaPlugin() {
    private var database: SeedDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null
    private var sieveGui: SieveGui? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldSeed.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig = WorldSeedConfig.from(config, logger)
        val db = SeedDatabase(File(dataFolder, "worldseed.db"))
        database = db

        val seedService =
            WorldSeedService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )
        val craftedSeedItem = CraftedSeedItem(this)
        val collectionGui = SeedCollectionGui(this, seedService, coreApi)
        val sieveGui = SieveGui(this, seedService, craftedSeedItem, collectionGui)
        this.sieveGui = sieveGui
        val sieveListener = SieveListener(sieveGui)
        val protectionListener = SeedProtectionListener(craftedSeedItem)
        val appraiser = WorldSeedAppraiser(seedService, craftedSeedItem)

        for (definition in WorldSeedService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldSeedService.SHORTCUT_ID,
                icon = Material.WHEAT_SEEDS,
                title = Component.text("厳選の種図鑑", NamedTextColor.GOLD),
                loreProvider = { playerId ->
                    val summary = seedService.getPlayerSummary(playerId)
                    val total = parsedConfig.seedList.size
                    val percent =
                        if (total == 0) {
                            0
                        } else {
                            ((summary.discoveredSeeds.toDouble() / total.toDouble()) * 100.0).roundToInt()
                        }
                    listOf(
                        Component.text("発見種: ${summary.discoveredSeeds} / $total ($percent%)", NamedTextColor.YELLOW),
                        Component.text(
                            "累計選別: ${summary.totalSieved} 個 / 当選: ${summary.totalFound} 粒",
                            NamedTextColor.AQUA,
                        ),
                        Component.empty(),
                        Component.text("▶ 左クリック: 図鑑を開く", NamedTextColor.YELLOW),
                    )
                },
                onClick = { player -> collectionGui.open(player) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "seed",
                "厳選の種図鑑 GUI またはテキスト一覧・対応種一覧を表示します。",
                listOf("wseed"),
                SeedCommand(seedService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(sieveGui, this)
        server.pluginManager.registerEvents(collectionGui, this)
        server.pluginManager.registerEvents(sieveListener, this)
        server.pluginManager.registerEvents(protectionListener, this)

        logger.info(formatStartupBanner(name, pluginMeta.version, parsedConfig.seedList.size))
    }

    override fun onDisable() {
        runCatching {
            sieveGui?.returnAllStagedSeedsOnDisable()
        }.onFailure { error ->
            logger.warning("Failed to return staged sieve seeds on disable: ${error.message}")
        }
        sieveGui = null
        worldCoreApi?.unregisterAppraiser(WorldSeedService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldSeedService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldSeed disabled.")
    }

    companion object {
        fun formatStartupBanner(pluginName: String, version: String, seedCount: Int): String =
            "$pluginName v$version initialized ($seedCount seeds loaded)."
    }
}
