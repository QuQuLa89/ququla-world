package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.meat.command.MeatCommand
import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
import com.ququla89.ququlaworld.meat.gui.MeatCollectionGui
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.listener.SmokedMeatConsumeListener
import com.ququla89.ququlaworld.meat.listener.SmokedMeatProtectionListener
import com.ququla89.ququlaworld.meat.listener.SmokerBarrelListener
import com.ququla89.ququlaworld.meat.service.WorldMeatAppraiser
import com.ququla89.ququlaworld.meat.service.WorldMeatService
import com.ququla89.ququlaworld.meat.storage.MeatDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.io.File

class WorldMeatPlugin : JavaPlugin() {
    private var database: MeatDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null
    private var tickerTask: BukkitTask? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldMeat.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig =
            WorldMeatConfig.from(config, logger) { material ->
                material.isItem && !material.isAir
            }
        val db = MeatDatabase(File(dataFolder, "worldmeat.db"))
        database = db

        val meatService =
            WorldMeatService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )
        val smokedMeatItem = SmokedMeatItem(this)
        val collectionGui = MeatCollectionGui(this, meatService, coreApi)
        val appraiser = WorldMeatAppraiser(meatService, smokedMeatItem)
        val barrelListener = SmokerBarrelListener(meatService, smokedMeatItem, server)

        for (definition in WorldMeatService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldMeatService.SHORTCUT_ID,
                icon = Material.CAMPFIRE,
                title = Component.text("燻製肉コレクション", NamedTextColor.GOLD),
                loreProvider = { playerId ->
                    val summary = meatService.getPlayerSummary(playerId)
                    val totalMeats = parsedConfig.meatsById.size
                    listOf(
                        Component.text(
                            "作成済み肉種: ${summary.discoveredMeats} / $totalMeats 種",
                            NamedTextColor.YELLOW,
                        ),
                        Component.text("累計作成数: ${summary.totalSmoked} 個", NamedTextColor.GREEN),
                        Component.text("累計納品数: ${summary.totalDelivered} 個", NamedTextColor.AQUA),
                        Component.empty(),
                        Component.text("▶ 左クリック: コレクションを開く", NamedTextColor.YELLOW),
                    )
                },
                onClick = { player -> collectionGui.open(player, 0) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "meat",
                "燻製肉コレクション GUI またはテキスト一覧を表示します。",
                listOf("wm"),
                MeatCommand(meatService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(barrelListener, this)
        server.pluginManager.registerEvents(SmokedMeatProtectionListener(smokedMeatItem), this)
        server.pluginManager.registerEvents(SmokedMeatConsumeListener(parsedConfig, smokedMeatItem), this)
        server.pluginManager.registerEvents(collectionGui, this)

        tickerTask =
            server.scheduler.runTaskTimer(
                this,
                Runnable { barrelListener.tickActiveJobs() },
                TICK_INTERVAL_TICKS,
                TICK_INTERVAL_TICKS,
            )

        logger.info(
            formatStartupBanner(
                pluginName = name,
                version = pluginMeta.version,
                meatCount = parsedConfig.meatsById.size,
                woodCount = parsedConfig.woodsByMaterial.size,
            ),
        )
    }

    override fun onDisable() {
        tickerTask?.cancel()
        tickerTask = null
        worldCoreApi?.unregisterAppraiser(WorldMeatService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldMeatService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldMeat disabled.")
    }

    companion object {
        private const val TICK_INTERVAL_TICKS = 40L

        fun formatStartupBanner(pluginName: String, version: String, meatCount: Int, woodCount: Int): String =
            "$pluginName v$version initialized ($meatCount meats / $woodCount woods loaded)."
    }
}
