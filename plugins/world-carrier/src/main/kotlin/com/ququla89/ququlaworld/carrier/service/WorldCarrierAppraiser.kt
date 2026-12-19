package com.ququla89.ququlaworld.carrier.service

import com.ququla89.ququlaworld.carrier.item.MobHeadItem
import com.ququla89.ququlaworld.core.api.DeliveryAppraisal
import com.ququla89.ququlaworld.core.api.DeliveryAppraiser
import org.bukkit.inventory.ItemStack
import java.util.UUID
import java.util.logging.Logger

class WorldCarrierAppraiser(
    private val service: WorldCarrierService,
    private val mobHeadItem: MobHeadItem,
    private val logger: Logger? = null,
) : DeliveryAppraiser {
    override val id: String = WorldCarrierService.APPRAISER_ID

    override fun dedupeKey(item: ItemStack): String? = mobHeadItem.readMetadata(item)?.carrierUid

    override fun appraise(
        playerId: UUID,
        item: ItemStack,
    ): DeliveryAppraisal? {
        val meta = mobHeadItem.readMetadata(item) ?: return null
        return service.appraiseCarriedMob(
            carrierUid = meta.carrierUid,
            entityType = meta.entityType,
            itemAmount = item.amount,
        )
    }

    override fun onDelivered(
        playerId: UUID,
        item: ItemStack,
        appraisal: DeliveryAppraisal,
    ) {
        val meta = mobHeadItem.readMetadata(item) ?: return
        val recorded =
            service.recordDeliveryCompleted(
                playerId = playerId,
                carrierUid = meta.carrierUid,
                points = appraisal.points,
            )
        if (!recorded) {
            logger?.warning(
                "WorldCarrier delivery callback skipped for uid=${meta.carrierUid} (player=$playerId, points=${appraisal.points}): record was not in STORED state.",
            )
        }
    }
}
