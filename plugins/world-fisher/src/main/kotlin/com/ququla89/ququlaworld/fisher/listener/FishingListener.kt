package com.ququla89.ququlaworld.fisher.listener

import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import com.ququla89.ququlaworld.fisher.service.WorldFisherService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.Sound
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerFishEvent

class FishingListener(private val service: WorldFisherService, private val customFishItem: CustomFishItem) : Listener {
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onPlayerFish(event: PlayerFishEvent) {
        if (event.state != PlayerFishEvent.State.CAUGHT_FISH) return

        val player = event.player
        val biomeKey =
            event.hook.location.block.biome
                .key()
                .value()
                .lowercase()

        val outcome = service.tryCatchCustomFish(player.uniqueId, biomeKey) ?: return
        val fish = outcome.fish
        val fishStack = customFishItem.create(fish)

        val leftover = player.inventory.addItem(fishStack)
        for (item in leftover.values) {
            player.world.dropItemNaturally(player.location, item)
        }

        val badges = mutableListOf<String>()
        if (outcome.update.isFirstDiscovery) badges.add("初発見!")
        if (outcome.update.isNewMaxSize) badges.add("最大記録!")
        if (outcome.update.isNewMinSize) badges.add("最小記録!")
        if (outcome.update.isNewBestAnomaly && fish.anomalyTier != AnomalyTier.NORMAL) {
            badges.add("最珍品記録!")
        }

        val tierPrefix =
            when (fish.anomalyTier) {
                AnomalyTier.NORMAL -> ""
                AnomalyTier.ODD -> "[珍品] "
                AnomalyTier.LEGENDARY_ODD -> "[激レア珍品] "
            }
        val color =
            when (fish.anomalyTier) {
                AnomalyTier.NORMAL -> NamedTextColor.AQUA
                AnomalyTier.ODD -> NamedTextColor.LIGHT_PURPLE
                AnomalyTier.LEGENDARY_ODD -> NamedTextColor.GOLD
            }
        val traitSuffix =
            CustomFishItem
                .describeTrait(fish.anomalyTier, fish.anomalyDirection)
                ?.let { " / $it" }
                .orEmpty()
        val badgeSuffix = if (badges.isNotEmpty()) " ${badges.joinToString(" ")}" else ""

        player.sendMessage(
            Component.text(
                "釣り上げた！ $tierPrefix${fish.species.name}" +
                    "（${CustomFishItem.formatSize(
                        fish.sizeCm,
                    )} / ${CustomFishItem.formatWeight(fish.weightKg)}$traitSuffix）$badgeSuffix",
                color,
            ),
        )
        if (leftover.isNotEmpty()) {
            player.sendMessage(
                Component.text("インベントリが満杯のため、足元に落としました。", NamedTextColor.YELLOW),
            )
        }

        val sound =
            if (fish.anomalyTier == AnomalyTier.NORMAL) {
                Sound.ENTITY_EXPERIENCE_ORB_PICKUP
            } else {
                Sound.ENTITY_PLAYER_LEVELUP
            }
        player.playSound(player.location, sound, 0.8f, 1.1f)
    }
}
