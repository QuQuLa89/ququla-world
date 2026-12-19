package com.ququla89.ququlaworld.meat.service

import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import com.ququla89.ququlaworld.meat.item.SmokedMeatItem
import org.bukkit.inventory.ItemStack
import java.util.UUID

class WorldMeatAppraiser(
    private val service: WorldMeatService,
    private val smokedMeatItem: SmokedMeatItem,
) : DeliveryAppraiser {
    override val id: String = WorldMeatService.APPRAISER_ID

    override fun appraise(
        playerId: UUID,
        item: ItemStack,
    ): DeliveryAppraisal? {
        val meta = smokedMeatItem.readMetadata(item) ?: return null
        return service.appraiseSmokedMeat(meta.meatId, meta.rank, item.amount)
    }

    override fun onDelivered(
        playerId: UUID,
        item: ItemStack,
        appraisal: DeliveryAppraisal,
    ) {
        val meta = smokedMeatItem.readMetadata(item) ?: return
        service.recordMeatDelivered(playerId, meta.meatId, appraisal.itemCount)
    }
}
