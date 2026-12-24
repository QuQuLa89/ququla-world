package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.command.BeerCommand
import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.gui.BeerCollectionGui
import com.ququla89.ququlaworld.beer.gui.StillGui
import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.listener.BeerConsumeListener
import com.ququla89.ququlaworld.beer.listener.BeerProtectionListener
import com.ququla89.ququlaworld.beer.listener.BrewingStillListener
import com.ququla89.ququlaworld.beer.service.WorldBeerAppraiser
import com.ququla89.ququlaworld.beer.service.WorldBeerService
import com.ququla89.ququlaworld.beer.storage.BeerDatabase
import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.io.File

class WorldBeerPlugin : JavaPlugin() {
    private var database: BeerDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null
    private var tickerTask: BukkitTask? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldBeer.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig =
            WorldBeerConfig.from(config, logger) { material ->
                !material.isLegacy && material.isItem && !material.isAir
            }
        val db = BeerDatabase(File(dataFolder, "worldbeer.db"))
        database = db

        val beerService =
            WorldBeerService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )
        val craftedBeerItem = CraftedBeerItem(this)
        val collectionGui = BeerCollectionGui(this, beerService, coreApi)
        lateinit var stillListener: BrewingStillListener
        val stillGui =
            StillGui(
                plugin = this,
                service = beerService,
                craftedBeerItem = craftedBeerItem,
                collectionGui = collectionGui,
                onReadyClaimed = { pos -> stillListener.clearReadyNotification(pos) },
            )
        stillListener = BrewingStillListener(beerService, stillGui, craftedBeerItem, server)
        val appraiser = WorldBeerAppraiser(beerService, craftedBeerItem)

        for (definition in WorldBeerService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldBeerService.SHORTCUT_ID,
                icon = Material.BREWING_STAND,
                title = Component.text("造酒コレクション", NamedTextColor.GOLD),
                loreProvider = { playerId ->
                    val summary = beerService.getPlayerSummary(playerId)
                    val totalRecipes = parsedConfig.sortedRecipes.size
                    listOf(
                        Component.text(
                            "醸造済み酒種: ${summary.discoveredRecipes} / $totalRecipes 種",
                            NamedTextColor.YELLOW,
                        ),
                        Component.text("累計醸造数: ${summary.totalBrewed} 本", NamedTextColor.GREEN),
                        Component.text("累計納品数: ${summary.totalDelivered} 本", NamedTextColor.AQUA),
                        Component.empty(),
                        Component.text("▶ 左クリック: コレクションを開く", NamedTextColor.YELLOW),
                    )
                },
                onClick = { player -> collectionGui.open(player, 0) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "beer",
                "造酒コレクション GUI またはテキスト一覧・対応素材一覧を表示します。",
                listOf("wb"),
                BeerCommand(beerService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(stillListener, this)
        server.pluginManager.registerEvents(BeerProtectionListener(craftedBeerItem), this)
        server.pluginManager.registerEvents(BeerConsumeListener(parsedConfig, craftedBeerItem), this)
        server.pluginManager.registerEvents(stillGui, this)
        server.pluginManager.registerEvents(collectionGui, this)

        tickerTask =
            server.scheduler.runTaskTimer(
                this,
                Runnable { stillListener.tickActiveStills() },
                TICK_INTERVAL_TICKS,
                TICK_INTERVAL_TICKS,
            )

        logger.info(
            formatStartupBanner(
                pluginName = name,
                version = pluginMeta.version,
                recipeCount = parsedConfig.sortedRecipes.size,
                ingredientCount = parsedConfig.ingredientsByMaterial.size,
            ),
        )
    }

    override fun onDisable() {
        tickerTask?.cancel()
        tickerTask = null
        worldCoreApi?.unregisterAppraiser(WorldBeerService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldBeerService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldBeer disabled.")
    }

    companion object {
        private const val TICK_INTERVAL_TICKS = 40L

        fun formatStartupBanner(pluginName: String, version: String, recipeCount: Int, ingredientCount: Int): String =
            "$pluginName v$version initialized ($recipeCount recipes / $ingredientCount ingredients loaded)."
    }
}
