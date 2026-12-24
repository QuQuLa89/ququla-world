package com.ququla89.ququlaworld.beer.listener

import com.ququla89.ququlaworld.beer.config.WorldBeerConfig
import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.beer.service.BeerBuffCalculator
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.potion.PotionEffect

class BeerConsumeListener(private val config: WorldBeerConfig, private val craftedBeerItem: CraftedBeerItem) :
    Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onConsume(event: PlayerItemConsumeEvent) {
        val meta = craftedBeerItem.readMetadata(event.item) ?: return
        val recipe = config.recipesById[meta.recipeId] ?: return
        val computedBuffs =
            BeerBuffCalculator.compute(
                buffs = recipe.buffs,
                rank = meta.rank,
                abv = meta.abv,
                overBrewed = meta.overBrewed,
                highAbvThreshold = config.highAbvThreshold,
                highAbvNauseaBaseSeconds = config.highAbvNauseaBaseSeconds,
                highAbvNauseaMaxSeconds = config.highAbvNauseaMaxSeconds,
                overBrewedNauseaSeconds = config.overBrewedNauseaSeconds,
                overBrewedHungerSeconds = config.overBrewedHungerSeconds,
            )
        if (computedBuffs.isEmpty()) return

        for (computed in computedBuffs) {
            val effectType = Registry.EFFECT.get(NamespacedKey.minecraft(computed.effectKey)) ?: continue
            event.player.addPotionEffect(
                PotionEffect(effectType, computed.durationTicks, computed.amplifier, false, true, true),
            )
        }

        event.player.sendMessage(
            Component.text(
                "[${meta.rank.displayName}] ${recipe.displayName} を飲み、醸造酒の効果を得ました。",
                NamedTextColor.GREEN,
            ),
        )
        if (meta.abv >= config.highAbvThreshold && config.highAbvNauseaMaxSeconds > 0) {
            event.player.sendMessage(
                Component.text("度数が高くて少し酔いが回ってきた…。", NamedTextColor.RED),
            )
        }
        if (meta.overBrewed && (config.overBrewedNauseaSeconds > 0 || config.overBrewedHungerSeconds > 0)) {
            event.player.sendMessage(
                Component.text("入れすぎたえぐみで胃がムカムカする…。", NamedTextColor.RED),
            )
        }
    }
}
