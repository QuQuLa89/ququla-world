package com.ququla89.ququlaworld.workaholic.service

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldWorkaholicAppraiser(private val service: WorldWorkaholicService) : DeliveryAppraiser {
    override val id: String = WorldWorkaholicService.APPRAISER_ID

    override fun appraise(playerId: UUID, item: ItemStack): DeliveryAppraisal? = service.appraiseForWorkaholic(item)

    override fun onDelivered(playerId: UUID, item: ItemStack, appraisal: DeliveryAppraisal) {
        service.recordDelivery(playerId, item.type, appraisal.itemCount)
    }
}
