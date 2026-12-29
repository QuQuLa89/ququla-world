package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.listener.CarrierCaptureListener
import com.ququla89.ququlaworld.carrier.listener.CarrierPlaceListener
import org.bukkit.Material
import org.bukkit.entity.EntityType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CarrierMustFixTest {
    @Test
    fun `cargoStartSlot handles donkey mule slot 1 and llama slot 2`() {
        assertEquals(1, CarrierCaptureListener.cargoStartSlot(isLlama = false))
        assertEquals(2, CarrierCaptureListener.cargoStartSlot(isLlama = true))
    }

    @Test
    fun `isHazardousMaterial flags lava fire and other lethal blocks`() {
        assertTrue(CarrierPlaceListener.isHazardousMaterial(Material.LAVA))
        assertTrue(CarrierPlaceListener.isHazardousMaterial(Material.FIRE))
        assertTrue(CarrierPlaceListener.isHazardousMaterial(Material.SOUL_FIRE))
        assertTrue(CarrierPlaceListener.isHazardousMaterial(Material.POWDER_SNOW))
        assertTrue(CarrierPlaceListener.isHazardousMaterial(Material.MAGMA_BLOCK))
        assertFalse(CarrierPlaceListener.isHazardousMaterial(Material.AIR))
        assertFalse(CarrierPlaceListener.isHazardousMaterial(Material.WATER))
    }

    @Test
    fun `occupiedBlockOffsets expands horizontally for wide mobs`() {
        val snifferDims = CarrierPlaceListener.mobDimensions(EntityType.SNIFFER)
        val snifferOffsets = CarrierPlaceListener.occupiedBlockOffsets(snifferDims.halfWidth, snifferDims.height)
        assertTrue(snifferOffsets.any { it.first != 0 || it.third != 0 })

        val ghastDims = CarrierPlaceListener.mobDimensions(EntityType.HAPPY_GHAST)
        val ghastOffsets = CarrierPlaceListener.occupiedBlockOffsets(ghastDims.halfWidth, ghastDims.height)
        assertTrue(ghastOffsets.any { it.second == 3 })

        val horseDims = CarrierPlaceListener.mobDimensions(EntityType.HORSE)
        val horseOffsets = CarrierPlaceListener.occupiedBlockOffsets(horseDims.halfWidth, horseDims.height)
        assertTrue(horseOffsets.any { it.first != 0 || it.third != 0 })
    }
}
