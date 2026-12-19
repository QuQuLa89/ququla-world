package com.ququla89.ququlaworld.fisher.service

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldFisherAppraiser(
    private val service: WorldFisherService,
    private val customFishItem: CustomFishItem,
) : DeliveryAppraiser {
    override val id: String = WorldFisherService.APPRAISER_ID

    override fun appraise(
        playerId: UUID,
        item: ItemStack,
    ): DeliveryAppraisal? {
        val data = customFishItem.readCustomFish(item) ?: return null
        return service.appraiseCustomFish(data, item.amount)
    }
}
