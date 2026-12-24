package com.ququla89.ququlaworld.meat.listener

import com.ququla89.ququlaworld.meat.config.WorldMeatConfig
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import com.ququla89.ququlaworld.meat.service.MeatBuffCalculator
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.potion.PotionEffect

class SmokedMeatConsumeListener(private val config: WorldMeatConfig, private val smokedMeatItem: SmokedMeatItem) :
    Listener {
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onConsume(event: PlayerItemConsumeEvent) {
        val meta = smokedMeatItem.readMetadata(event.item) ?: return
        val meat = config.meatsById[meta.meatId] ?: return
        val computedBuffs =
            MeatBuffCalculator.compute(
                buff = meat.buff,
                rank = meta.rank,
                overSmoked = meta.overSmoked,
                overSmokedHungerSeconds = config.overSmokedHungerSeconds,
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
                "[${meta.rank.displayName}] ${meat.displayName} を食べ、燻製の効果を得ました。",
                NamedTextColor.GREEN,
            ),
        )
        if (meta.overSmoked && config.overSmokedHungerSeconds > 0) {
            event.player.sendMessage(
                Component.text("燻しすぎのえぐみで少しお腹がすいた…。", NamedTextColor.RED),
            )
        }
    }
}
