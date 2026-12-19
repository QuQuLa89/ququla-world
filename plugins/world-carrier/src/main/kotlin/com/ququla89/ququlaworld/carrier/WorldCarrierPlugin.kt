package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.command.CarrierCommand
import com.ququla89.ququlaworld.carrier.config.WorldCarrierConfig
import com.ququla89.ququlaworld.carrier.gui.CarrierCollectionGui
import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.carrier.listener.CarrierCaptureListener
import com.ququla89.ququlaworld.carrier.listener.CarrierPlaceListener
import com.ququla89.ququlaworld.carrier.listener.CarrierProtectionListener
import com.ququla89.ququlaworld.carrier.service.WorldCarrierAppraiser
import com.ququla89.ququlaworld.carrier.service.WorldCarrierService
import com.ququla89.ququlaworld.carrier.storage.CarrierDatabase
import com.ququla89.ququlaworld.core.api.ProfileShortcut
import com.ququla89.ququlaworld.core.api.WorldCoreApi
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.plugin.java.JavaPlugin
import java.io.File

class WorldCarrierPlugin : JavaPlugin() {
    private var database: CarrierDatabase? = null
    private var worldCoreApi: WorldCoreApi? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldCarrier.")
            server.pluginManager.disablePlugin(this)
            return
        }
        worldCoreApi = coreApi

        saveDefaultConfig()
        val parsedConfig =
            WorldCarrierConfig.from(config, logger) { material ->
                material.isItem && !material.isAir
            }
        val db = CarrierDatabase(File(dataFolder, "worldcarrier.db"))
        database = db

        val carrierService =
            WorldCarrierService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )
        val mobHeadItem = MobHeadItem(this)
        val collectionGui = CarrierCollectionGui(this, carrierService, coreApi)
        val appraiser = WorldCarrierAppraiser(carrierService, mobHeadItem, logger)

        for (definition in WorldCarrierService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }
        coreApi.registerAppraiser(appraiser)
        coreApi.registerProfileShortcut(
            ProfileShortcut(
                id = WorldCarrierService.SHORTCUT_ID,
                icon = Material.PLAYER_HEAD,
                title = Component.text("MOB納品コレクション", NamedTextColor.GOLD),
                loreProvider = { playerId ->
                    val summary = carrierService.getPlayerSummary(playerId)
                    val catalogSize = parsedConfig.mobCatalog.size
                    val deliveredCatalog =
                        carrierService.getCollectionEntries(playerId).count { it.isCatalogMob && it.record != null }
                    listOf(
                        Component.text(
                            "カタログ納品済み: $deliveredCatalog / $catalogSize 種",
                            NamedTextColor.YELLOW,
                        ),
                        Component.text("累計納品数: ${summary.totalDeliveredMobs} 体", NamedTextColor.GREEN),
                        Component.text("累計獲得ポイント: ${summary.totalEarnedPoints} pt", NamedTextColor.GOLD),
                        Component.empty(),
                        Component.text("▶ 左クリック: コレクションを開く", NamedTextColor.YELLOW),
                    )
                },
                onClick = { player -> collectionGui.open(player, 0) },
            ),
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "carrier",
                "MOB納品コレクション GUI またはテキスト一覧を表示します。",
                listOf("wc"),
                CarrierCommand(carrierService, collectionGui),
            )
        }

        server.pluginManager.registerEvents(CarrierCaptureListener(carrierService, mobHeadItem), this)
        server.pluginManager.registerEvents(CarrierPlaceListener(carrierService, mobHeadItem, logger), this)
        server.pluginManager.registerEvents(CarrierProtectionListener(mobHeadItem), this)
        server.pluginManager.registerEvents(collectionGui, this)

        logger.info(formatStartupBanner(name, pluginMeta.version, parsedConfig.mobCatalog.size))
    }

    override fun onDisable() {
        worldCoreApi?.unregisterAppraiser(WorldCarrierService.APPRAISER_ID)
        worldCoreApi?.unregisterProfileShortcut(WorldCarrierService.SHORTCUT_ID)
        worldCoreApi = null
        database?.close()
        database = null
        logger.info("WorldCarrier disabled.")
    }

    companion object {
        fun formatStartupBanner(
            pluginName: String,
            version: String,
            catalogSize: Int,
        ): String = "$pluginName v$version initialized ($catalogSize catalog mobs loaded)."
    }
}
