package com.ququla89.ququlaworld.beer.service

import com.ququla89.ququlaworld.beer.item.CraftedBeerItem
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldBeerAppraiser(private val service: WorldBeerService, private val craftedBeerItem: CraftedBeerItem) :
    DeliveryAppraiser {
    override val id: String = WorldBeerService.APPRAISER_ID

    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? {
        val meta = craftedBeerItem.readMetadata(item) ?: return null
        return service.appraiseBeer(meta.recipeId, meta.rank, item.amount)
    }

    override fun onDelivered(playerId: UUID, item: ItemStack, appraisal: DeliveryAppraisal) {
        val meta = craftedBeerItem.readMetadata(item) ?: return
        service.recordBeerDelivered(playerId, meta.recipeId, meta.rank, appraisal.itemCount)
    }
}
