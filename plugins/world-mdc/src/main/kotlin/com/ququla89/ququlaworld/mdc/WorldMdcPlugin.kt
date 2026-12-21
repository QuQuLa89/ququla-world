package com.ququla89.ququlaworld.mdc

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.mdc.command.MdcCommand
import com.ququla89.ququlaworld.mdc.config.WorldMdcConfig
import com.ququla89.ququlaworld.mdc.listener.CropHarvestListener
import com.ququla89.ququlaworld.mdc.listener.VeinBreakListener
import com.ququla89.ququlaworld.mdc.service.WorldMdcService
import com.ququla89.ququlaworld.mdc.storage.MdcDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import org.bukkit.plugin.java.JavaPlugin
import java.io.File

class WorldMdcPlugin : JavaPlugin() {
    private var database: MdcDatabase? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldMDC.")
            server.pluginManager.disablePlugin(this)
            return
        }

        saveDefaultConfig()
        val parsedConfig =
            WorldMdcConfig.from(config, logger) { material ->
                material.isBlock && !material.isAir
            }
        val db = MdcDatabase(File(dataFolder, "worldmdc.db"))
        database = db

        val mdcService =
            WorldMdcService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )

        for (definition in WorldMdcService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "mdc",
                "一括破壊・作物自動収穫の ON/OFF 切替と統計を確認します。",
                listOf("vein"),
                MdcCommand(mdcService),
            )
        }

        server.pluginManager.registerEvents(VeinBreakListener(mdcService), this)
        server.pluginManager.registerEvents(CropHarvestListener(mdcService), this)

        logger.info(
            formatStartupBanner(
                pluginName = name,
                version = pluginMeta.version,
                mineCount = parsedConfig.mineBlocks.size,
                digCount = parsedConfig.digBlocks.size,
                cutCount = parsedConfig.cutLogs.size,
                cropCount = parsedConfig.cropBlocks.size,
            ),
        )
    }

    override fun onDisable() {
        database?.close()
        database = null
        logger.info("WorldMDC disabled.")
    }

    companion object {
        fun formatStartupBanner(
            pluginName: String,
            version: String,
            mineCount: Int,
            digCount: Int,
            cutCount: Int,
            cropCount: Int,
        ): String =
            "$pluginName v$version initialized (mine=$mineCount, dig=$digCount, cut=$cutCount, crop=$cropCount)."
    }
}
