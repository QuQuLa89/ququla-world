package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.stew.command.StewCommand
import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.gui.CauldronGui
import com.ququla89.ququlaworld.stew.gui.StewCollectionGui
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.listener.CauldronListener
import com.ququla89.ququlaworld.stew.listener.StewConsumeListener
import com.ququla89.ququlaworld.stew.listener.StewProtectionListener
import com.ququla89.ququlaworld.stew.service.WorldStewAppraiser
import com.ququla89.ququlaworld.stew.service.WorldStewService
import com.ququla89.ququlaworld.stew.storage.StewDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.io.File
import kotlin.math.roundToInt

class WorldStewPlugin : JavaPlugin() {
    private var database: StewDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null
    private var tickerTask: BukkitTask? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldStew.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig = WorldStewConfig.from(config, logger)
        val db = StewDatabase(File(dataFolder, "worldstew.db"))
        database = db

        val stewService =
            WorldStewService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )
        val craftedStewItem = CraftedStewItem(this)
        val collectionGui = StewCollectionGui(this, stewService, coreApi)
        var cauldronListenerRef: CauldronListener? = null
        val cauldronGui =
            CauldronGui(
                plugin = this,
                service = stewService,
                craftedStewItem = craftedStewItem,
                collectionGui = collectionGui,
                onBatchCleared = { pos -> cauldronListenerRef?.clearReadyNotification(pos) },
            )
        val cauldronListener = CauldronListener(stewService, cauldronGui, craftedStewItem, server)
        cauldronListenerRef = cauldronListener
        val protectionListener = StewProtectionListener(craftedStewItem)
        val appraiser = WorldStewAppraiser(stewService, craftedStewItem)

        for (definition in WorldStewService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldStewService.SHORTCUT_ID,
                icon = Material.SUSPICIOUS_STEW,
                title = Component.text("大釜シチュー図鑑", NamedTextColor.GOLD),
                loreProvider = { playerId ->
                    val summary = stewService.getPlayerSummary(playerId)
                    val total = parsedConfig.specialtyRecipes.size
                    val percent =
                        if (total == 0) {
                            0
                        } else {
                            ((summary.discoveredSpecialtyRecipes.toDouble() / total.toDouble()) * 100.0).roundToInt()
                        }
                    listOf(
                        Component.text(
                            "名物発見: ${summary.discoveredSpecialtyRecipes} / $total ($percent%)",
                            NamedTextColor.YELLOW,
                        ),
                        Component.text(
                            "累計調理: ${summary.totalCooked} 皿 / 納品: ${summary.totalDelivered} 皿",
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
                "stew",
                "大釜シチュー図鑑 GUI またはテキスト一覧・具材一覧を表示します。",
                listOf("ws"),
                StewCommand(stewService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(cauldronGui, this)
        server.pluginManager.registerEvents(collectionGui, this)
        server.pluginManager.registerEvents(cauldronListener, this)
        server.pluginManager.registerEvents(protectionListener, this)
        server.pluginManager.registerEvents(StewConsumeListener(parsedConfig, craftedStewItem), this)

        tickerTask =
            server.scheduler.runTaskTimer(
                this,
                Runnable { cauldronListener.tickActiveCauldrons() },
                TICK_INTERVAL,
                TICK_INTERVAL,
            )

        logger.info(
            formatStartupBanner(name, pluginMeta.version, parsedConfig.ingredients.size, parsedConfig.recipes.size),
        )
    }

    override fun onDisable() {
        tickerTask?.cancel()
        tickerTask = null
        worldCoreApi?.unregisterAppraiser(WorldStewService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldStewService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldStew disabled.")
    }

    companion object {
        private const val TICK_INTERVAL = 40L

        fun formatStartupBanner(pluginName: String, version: String, ingredientCount: Int, recipeCount: Int): String =
            "$pluginName v$version initialized ($ingredientCount ingredients, $recipeCount recipes loaded)."
    }
}
