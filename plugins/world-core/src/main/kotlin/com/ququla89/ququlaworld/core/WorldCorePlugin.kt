package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.api.WorldCoreApi
import com.ququla89.ququlaworld.core.chest.DeliveryChestItem
import com.ququla89.ququlaworld.core.command.DeliveryChestCommand
import com.ququla89.ququlaworld.core.command.ProfileCommand
import com.ququla89.ququlaworld.core.config.WorldCoreConfig
import com.ququla89.ququlaworld.core.gui.ProfileGui
import com.ququla89.ququlaworld.core.listener.ChatDisplayListener
import com.ququla89.ququlaworld.core.listener.DeliveryChestListener
import com.ququla89.ququlaworld.core.listener.PlayerLifecycleListener
import com.ququla89.ququlaworld.core.service.WorldCoreService
import com.ququla89.ququlaworld.core.storage.WorldCoreDatabase
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.io.File

class WorldCorePlugin : JavaPlugin() {
    private var database: WorldCoreDatabase? = null
    private var settlementTask: BukkitTask? = null

    override fun onEnable() {
        saveDefaultConfig()
        val parsedConfig = WorldCoreConfig.from(config, logger)
        val db = WorldCoreDatabase(File(dataFolder, "worldcore.db"))
        database = db

        val coreService =
            WorldCoreService(
                database = db,
                config = parsedConfig,
                onAchievementUnlocked = { playerId, achievement ->
                    server.getPlayer(playerId)?.sendMessage(
                        Component.text(
                            "実績解除: 「${achievement.name}」 — ${achievement.description}",
                            NamedTextColor.LIGHT_PURPLE,
                        ),
                    )
                },
            )
        val deliveryChestItem = DeliveryChestItem(this)
        val chatDisplayListener = ChatDisplayListener(coreService)
        val profileGui =
            ProfileGui(
                plugin = this,
                service = coreService,
                onBadgeChanged = { player -> chatDisplayListener.applyTabListName(player) },
            )
        coreService.setProfileGuiOpener { profileGui.open(it) }

        server.servicesManager.register(
            WorldCoreApi::class.java,
            coreService,
            this,
            ServicePriority.Normal,
        )

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            val commands = event.registrar()
            commands.register(
                "deliverychest",
                "手持ちの通常チェストとコンパスを王国納品用チェストに変換します。",
                listOf("deliv"),
                DeliveryChestCommand(deliveryChestItem),
            )
            commands.register(
                "profile",
                "王国プロフィールと納品状況・実績を表示します。",
                listOf("pf"),
                ProfileCommand(coreService, profileGui),
            )
        }

        server.pluginManager.registerEvents(DeliveryChestListener(coreService, deliveryChestItem, logger), this)
        server.pluginManager.registerEvents(
            PlayerLifecycleListener(coreService, deliveryChestItem, chatDisplayListener),
            this,
        )
        server.pluginManager.registerEvents(chatDisplayListener, this)
        server.pluginManager.registerEvents(profileGui, this)

        val intervalTicks = parsedConfig.checkIntervalSeconds * TICKS_PER_SECOND
        settlementTask =
            server.scheduler.runTaskTimer(
                this,
                Runnable {
                    for (player in server.onlinePlayers) {
                        val settled = coreService.settleDueDeliveries(player.uniqueId) ?: continue
                        player.sendMessage(
                            Component.text(
                                "王国からの納品報酬が反映されました！（+${settled.totalPoints} G / 現在: ${settled.newBalance} G）",
                                NamedTextColor.GOLD,
                            ),
                        )
                    }
                },
                intervalTicks,
                intervalTicks,
            )

        logger.info(formatStartupBanner(name, pluginMeta.version))
    }

    override fun onDisable() {
        settlementTask?.cancel()
        settlementTask = null
        server.servicesManager.unregisterAll(this)
        database?.close()
        database = null
        logger.info("WorldCore disabled.")
    }

    companion object {
        private const val TICKS_PER_SECOND = 20L

        fun formatStartupBanner(pluginName: String, version: String): String =
            "$pluginName v$version initialized for ququla-world."
    }
}
