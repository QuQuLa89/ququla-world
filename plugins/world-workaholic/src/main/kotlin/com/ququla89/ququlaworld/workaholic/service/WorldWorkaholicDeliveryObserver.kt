package com.ququla89.ququlaworld.workaholic.service

import com.ququla89.ququlaworld.core.api.DeliveryObserver
import org.bukkit.Material
import java.util.UUID

class WorldWorkaholicDeliveryObserver(private val service: WorldWorkaholicService) : DeliveryObserver {
    override val id: String = WorldWorkaholicService.OBSERVER_ID

    override fun onVanillaDelivered(playerId: UUID, material: Material, itemCount: Int, points: Long) {
        service.recordDelivery(playerId, material, itemCount)
    }
}
