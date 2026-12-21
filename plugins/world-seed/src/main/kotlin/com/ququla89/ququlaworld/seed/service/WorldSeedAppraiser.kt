package com.ququla89.ququlaworld.seed.service

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.seed.item.CraftedSeedItem
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldSeedAppraiser(private val service: WorldSeedService, private val craftedSeedItem: CraftedSeedItem) :
    DeliveryAppraiser {
    override val id: String = WorldSeedService.APPRAISER_ID

    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? {
        val meta = craftedSeedItem.readMetadata(item) ?: return null
        val seed = service.getConfig().seedById[meta.seedId] ?: return null
        val unitGold = SeedSelectorCalculator.calculateUnitGold(seed.baseGold, meta.rank)
        val achievements = buildSet {
            add(WorldSeedService.ACHIEVEMENT_FIRST_DELIVERY)
            if (meta.rank == SeedRank.EXQUISITE) {
                add(WorldSeedService.ACHIEVEMENT_EXQUISITE_DELIVERY)
            }
        }
        return DeliveryAppraisal(
            points = unitGold * item.amount.toLong(),
            itemCount = item.amount,
            categoryKey = "seed:${seed.id}:${meta.rank.name}",
            achievementsToUnlock = achievements,
        )
    }

    override fun onDelivered(playerId: UUID, item: ItemStack, appraisal: DeliveryAppraisal) {
        val meta = craftedSeedItem.readMetadata(item) ?: return
        service.recordDelivery(playerId, meta.seedId, item.amount, meta.rank)
    }
}
