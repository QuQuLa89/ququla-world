package com.ququla89.ququlaworld.core

import org.bukkit.plugin.java.JavaPlugin

class WorldCorePlugin : JavaPlugin() {
    override fun onEnable() {
        logger.info(formatStartupBanner(name, pluginMeta.version))
    }

    override fun onDisable() {
        logger.info("WorldCore disabled.")
    }

    companion object {
        fun formatStartupBanner(
            pluginName: String,
            version: String,
        ): String = "$pluginName v$version initialized for ququla-world."
    }
}
