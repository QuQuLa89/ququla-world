package com.ququla89.ququlaworld.stew.listener

import com.ququla89.ququlaworld.stew.config.WorldStewConfig
import com.ququla89.ququlaworld.stew.item.CraftedStewItem
import com.ququla89.ququlaworld.stew.service.StewBuffCalculator
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.potion.PotionEffect

class StewConsumeListener(private val config: WorldStewConfig, private val craftedStewItem: CraftedStewItem) :
    Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onConsume(event: PlayerItemConsumeEvent) {
        val meta = craftedStewItem.readMetadata(event.item) ?: return
        val recipe = config.recipeById[meta.recipeId] ?: return
        val computedBuffs =
            StewBuffCalculator.compute(
                buffs = recipe.buffs,
                rank = meta.rank,
                overStuffed = meta.overStuffed,
                overStuffedHungerSeconds = config.overStuffedHungerSeconds,
                overStuffedSlownessSeconds = config.overStuffedSlownessSeconds,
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
                "[${meta.rank.displayName}] ${recipe.displayName} を食べ、煮込みの効果を得ました。",
                NamedTextColor.GREEN,
            ),
        )
        if (meta.overStuffed && (config.overStuffedHungerSeconds > 0 || config.overStuffedSlownessSeconds > 0)) {
            event.player.sendMessage(
                Component.text("具材を入れすぎて煮詰まったせいで、少し胃が重い…。", NamedTextColor.RED),
            )
        }
    }
}
