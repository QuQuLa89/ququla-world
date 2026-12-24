package com.ququla89.ququlaworld.core.config

import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Material
import org.bukkit.configuration.file.FileConfiguration
import java.util.logging.Logger

data class NobilityRankConfig(
    val level: Int,
    val id: String,
    val name: String,
    val cost: Long,
    val colorName: String,
    val reviveFeeDiscount: Double,
) {
    val textColor: NamedTextColor
        get() = WorldCoreConfig.parseNamedTextColor(colorName)
}

data class MedalConfig(
    val id: String,
    val name: String,
    val symbol: String,
    val colorName: String,
    val icon: Material,
    val cost: Long,
    val description: String,
) {
    val textColor: NamedTextColor
        get() = WorldCoreConfig.parseNamedTextColor(colorName)
}

data class DonationConfig(
    val goalPoints: Long,
    val eventDurationSeconds: Long,
    val deliveryBonusRate: Double,
    val eventName: String,
    val presetAmounts: List<Long>,
)

data class WorldCoreConfig(
    val minDelaySeconds: Long,
    val maxDelaySeconds: Long,
    val checkIntervalSeconds: Long,
    val reviveFeeRate: Double,
    val vanillaItemPoints: Map<Material, Long>,
    val nobilityRanks: List<NobilityRankConfig> = defaultNobilityRanks(),
    val medals: List<MedalConfig> = defaultMedals(),
    val donation: DonationConfig = defaultDonationConfig(),
) {
    companion object {
        private const val DEFAULT_MIN_DELAY_SECONDS = 1_200L
        private const val DEFAULT_MAX_DELAY_SECONDS = 4_800L
        private const val DEFAULT_CHECK_INTERVAL_SECONDS = 10L
        private const val DEFAULT_REVIVE_FEE_RATE = 0.10
        private const val DEFAULT_DONATION_GOAL = 50_000L
        private const val DEFAULT_EVENT_DURATION_SECONDS = 7_200L
        private const val DEFAULT_DELIVERY_BONUS_RATE = 0.10
        private const val DEFAULT_EVENT_NAME = "王国大感謝祭"
        private val DEFAULT_PRESET_AMOUNTS = listOf(100L, 500L, 1_000L, 5_000L)

        fun defaultNobilityRanks(): List<NobilityRankConfig> = listOf(
            NobilityRankConfig(0, "commoner", "平民", 0L, "gray", 0.0),
            NobilityRankConfig(1, "squire", "郷士", 500L, "gray", 0.0),
            NobilityRankConfig(2, "knight", "騎士", 2_000L, "white", 0.005),
            NobilityRankConfig(3, "baron", "男爵", 6_000L, "aqua", 0.010),
            NobilityRankConfig(4, "viscount", "子爵", 15_000L, "blue", 0.015),
            NobilityRankConfig(5, "count", "伯爵", 35_000L, "light_purple", 0.020),
            NobilityRankConfig(6, "marquis", "侯爵", 80_000L, "gold", 0.025),
            NobilityRankConfig(7, "duke", "公爵", 200_000L, "red", 0.030),
        )

        fun defaultMedals(): List<MedalConfig> = listOf(
            MedalConfig("bronze_crest", "銅の徽章", "✦", "gold", Material.COPPER_INGOT, 1_000L, "王国市民としての誇りを示す銅の徽章"),
            MedalConfig("silver_lion", "銀の獅子章", "❖", "white", Material.IRON_INGOT, 5_000L, "王国の発展に貢献した者に贈られる銀章"),
            MedalConfig("golden_crown", "黄金の王冠章", "★", "gold", Material.GOLD_INGOT, 20_000L, "王室が認めた格式高き黄金の勲章"),
            MedalConfig("emerald_laurel", "翠玉の月桂章", "✿", "green", Material.EMERALD, 50_000L, "大地の恵みと豊穣を象徴する翠玉の勲章"),
            MedalConfig("diamond_star", "金剛の星章", "✧", "aqua", Material.DIAMOND, 100_000L, "不朽の功績を称える最高位の星章"),
            MedalConfig(
                "royal_patron",
                "王室大庇護章",
                "♛",
                "light_purple",
                Material.NETHER_STAR,
                250_000L,
                "王国の歴史に名を刻む伝説の王室勲章",
            ),
        )

        fun defaultDonationConfig(): DonationConfig = DonationConfig(
            goalPoints = DEFAULT_DONATION_GOAL,
            eventDurationSeconds = DEFAULT_EVENT_DURATION_SECONDS,
            deliveryBonusRate = DEFAULT_DELIVERY_BONUS_RATE,
            eventName = DEFAULT_EVENT_NAME,
            presetAmounts = DEFAULT_PRESET_AMOUNTS,
        )

        fun parseNamedTextColor(colorName: String): NamedTextColor =
            NamedTextColor.NAMES.value(colorName.trim().lowercase()) ?: NamedTextColor.WHITE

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

            val nobilityRanks = parseNobilityRanks(config, logger)
            val medals = parseMedals(config, logger, isDeliverableMaterial)
            val donation = parseDonationConfig(config, logger)

            return WorldCoreConfig(
                minDelaySeconds = minDelay,
                maxDelaySeconds = maxDelay,
                checkIntervalSeconds = checkInterval,
                reviveFeeRate = feeRate,
                vanillaItemPoints = itemsMap.toMap(),
                nobilityRanks = nobilityRanks,
                medals = medals,
                donation = donation,
            )
        }

        private fun parseNobilityRanks(config: FileConfiguration, logger: Logger): List<NobilityRankConfig> {
            val rawList = config.getMapList("nobility.ranks")
            if (rawList.isEmpty()) {
                return defaultNobilityRanks()
            }
            val parsed = mutableListOf<NobilityRankConfig>()
            for (entry in rawList) {
                val level = (entry["level"] as? Number)?.toInt() ?: continue
                val id = (entry["id"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val name = (entry["name"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: id
                val cost = ((entry["cost"] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
                val colorName = (entry["color"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "white"
                val rawDiscount = (entry["revive-fee-discount"] as? Number)?.toDouble() ?: 0.0
                val discount = if (rawDiscount.isNaN()) 0.0 else rawDiscount.coerceIn(0.0, 1.0)
                parsed.add(
                    NobilityRankConfig(
                        level = level,
                        id = id,
                        name = name,
                        cost = cost,
                        colorName = colorName,
                        reviveFeeDiscount = discount,
                    ),
                )
            }
            if (parsed.isEmpty()) {
                logger.warning("nobility.ranks contained no valid entries; falling back to defaults.")
                return defaultNobilityRanks()
            }
            return parsed.sortedBy { it.level }.distinctBy { it.level }
        }

        private fun parseMedals(
            config: FileConfiguration,
            logger: Logger,
            isDeliverableMaterial: (Material) -> Boolean,
        ): List<MedalConfig> {
            val section = config.getConfigurationSection("medals") ?: return defaultMedals()
            val parsed = mutableListOf<MedalConfig>()
            for (id in section.getKeys(false)) {
                val sub = section.getConfigurationSection(id) ?: continue
                val name = sub.getString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: id
                val symbol = sub.getString("symbol")?.trim()?.takeIf { it.isNotEmpty() } ?: "★"
                val colorName = sub.getString("color")?.trim()?.takeIf { it.isNotEmpty() } ?: "gold"
                val iconName = sub.getString("icon")?.trim()
                val iconMaterial =
                    iconName?.let { Material.matchMaterial(it) }?.takeIf { isDeliverableMaterial(it) }
                        ?: run {
                            logger.warning("Unknown icon '$iconName' for medal '$id'; falling back to GOLD_INGOT.")
                            Material.GOLD_INGOT
                        }
                val cost = sub.getLong("cost", 0L).coerceAtLeast(0L)
                val description = sub.getString("description")?.trim().orEmpty()
                parsed.add(
                    MedalConfig(
                        id = id,
                        name = name,
                        symbol = symbol,
                        colorName = colorName,
                        icon = iconMaterial,
                        cost = cost,
                        description = description,
                    ),
                )
            }
            return parsed.ifEmpty { defaultMedals() }
        }

        private fun parseDonationConfig(config: FileConfiguration, logger: Logger): DonationConfig {
            val goal = config.getLong("donation.goal-points", DEFAULT_DONATION_GOAL).coerceAtLeast(1L)
            val duration =
                config
                    .getLong("donation.event-duration-seconds", DEFAULT_EVENT_DURATION_SECONDS)
                    .coerceAtLeast(60L)
            val rawBonus = config.getDouble("donation.delivery-bonus-rate", DEFAULT_DELIVERY_BONUS_RATE)
            val bonusRate =
                if (rawBonus.isNaN()) {
                    logger.warning("donation.delivery-bonus-rate is NaN; falling back to $DEFAULT_DELIVERY_BONUS_RATE.")
                    DEFAULT_DELIVERY_BONUS_RATE
                } else {
                    rawBonus.coerceIn(0.0, 2.0)
                }
            val eventName =
                config.getString("donation.event-name")?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_EVENT_NAME
            val presetAmounts =
                config
                    .getLongList("donation.preset-amounts")
                    .filter { it > 0L }
                    .distinct()
                    .take(4)
                    .ifEmpty { DEFAULT_PRESET_AMOUNTS }
            return DonationConfig(
                goalPoints = goal,
                eventDurationSeconds = duration,
                deliveryBonusRate = bonusRate,
                eventName = eventName,
                presetAmounts = presetAmounts,
            )
        }
    }
}
