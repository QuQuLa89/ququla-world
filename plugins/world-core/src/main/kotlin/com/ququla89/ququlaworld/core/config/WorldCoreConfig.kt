package com.ququla89.ququlaworld.core.config

import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

data class WorldCoreConfig(
    val minDelaySeconds: Long,
    val maxDelaySeconds: Long,
    val checkIntervalSeconds: Long,
    val reviveFeeRate: Double,
    val vanillaItemPoints: Map<Material, Long>,
) {
    companion object {
        private const val DEFAULT_MIN_DELAY_SECONDS = 86_400L
        private const val DEFAULT_MAX_DELAY_SECONDS = 345_600L
        private const val DEFAULT_CHECK_INTERVAL_SECONDS = 10L
        private const val DEFAULT_REVIVE_FEE_RATE = 0.10

        fun from(
            config: FileConfiguration,
            logger: Logger,
            isDeliverableMaterial: (Material) -> Boolean = { it.isItem },
        ): WorldCoreConfig {
            var minDelay = config.getLong("delivery.min-delay-seconds", DEFAULT_MIN_DELAY_SECONDS).coerceAtLeast(0L)
            var maxDelay = config.getLong("delivery.max-delay-seconds", DEFAULT_MAX_DELAY_SECONDS).coerceAtLeast(0L)
            if (minDelay > maxDelay) {
                logger.warning(
                    "delivery.min-delay-seconds ($minDelay) exceeds max-delay-seconds ($maxDelay); swapping values.",
                )
                val tmp = minDelay
                minDelay = maxDelay
                maxDelay = tmp
            }

            val checkInterval =
                config
                    .getLong("delivery.check-interval-seconds", DEFAULT_CHECK_INTERVAL_SECONDS)
                    .coerceAtLeast(1L)

            val rawFeeRate = config.getDouble("revive.fee-rate", DEFAULT_REVIVE_FEE_RATE)
            val feeRate =
                if (rawFeeRate.isNaN()) {
                    logger.warning("revive.fee-rate is NaN; falling back to $DEFAULT_REVIVE_FEE_RATE.")
                    DEFAULT_REVIVE_FEE_RATE
                } else {
                    rawFeeRate.coerceIn(0.0, 1.0)
                }

            val itemsMap = linkedMapOf<Material, Long>()
            val itemsSection = config.getConfigurationSection("delivery.items")
            if (itemsSection != null) {
                for (key in itemsSection.getKeys(false)) {
                    val material = Material.matchMaterial(key)
                    if (material == null || !isDeliverableMaterial(material)) {
                        logger.warning("Unknown or non-item material in delivery.items: '$key'. Skipping.")
                        continue
                    }
                    val points = itemsSection.getLong(key, 0L)
                    if (points <= 0L) {
                        logger.warning("Non-positive point value ($points) for '$key' in delivery.items. Skipping.")
                        continue
                    }
                    itemsMap[material] = points
                }
            }

            return WorldCoreConfig(
                minDelaySeconds = minDelay,
                maxDelaySeconds = maxDelay,
                checkIntervalSeconds = checkInterval,
                reviveFeeRate = feeRate,
                vanillaItemPoints = itemsMap.toMap(),
            )
        }
    }
}
