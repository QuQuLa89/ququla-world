package com.ququla89.ququlaworld.mdch

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.mdch.command.MdchCommand
import com.ququla89.ququlaworld.mdch.config.WorldMdchConfig
import com.ququla89.ququlaworld.mdch.listener.CropActionListener
import com.ququla89.ququlaworld.mdch.listener.VeinBreakListener
import com.ququla89.ququlaworld.mdch.service.WorldMdchService
import com.ququla89.ququlaworld.mdch.storage.MdchDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import org.bukkit.plugin.java.JavaPlugin
import java.io.File

class WorldMdchPlugin : JavaPlugin() {
    private var database: MdchDatabase? = null

    override fun onEnable() {
        val coreApi = server.servicesManager.load(WorldCoreApi::class.java)
        if (coreApi == null) {
            logger.severe("WorldCoreApi is not registered. Disabling WorldMDCH.")
            server.pluginManager.disablePlugin(this)
            return
        }

        saveDefaultConfig()
        val parsedConfig =
            WorldMdchConfig.from(config, logger) { material ->
                material.isBlock && !material.isAir
            }
        val db = MdchDatabase(File(dataFolder, "worldmdch.db"))
        database = db

        val mdchService =
            WorldMdchService(
                database = db,
                config = parsedConfig,
                unlockAchievement = { playerId, achievementId ->
                    coreApi.unlockAchievement(playerId, achievementId)
                },
            )

        for (definition in WorldMdchService.defaultAchievements()) {
            coreApi.registerAchievement(definition)
        }

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            event.registrar().register(
                "mdch",
                "一括破壊・作物一括操作（収穫/種植え/骨粉）の ON/OFF 切替と統計を確認します。",
                listOf("vein"),
                MdchCommand(mdchService),
            )
        }

        server.pluginManager.registerEvents(VeinBreakListener(mdchService), this)
        server.pluginManager.registerEvents(CropActionListener(mdchService), this)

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
        logger.info("WorldMDCH disabled.")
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
