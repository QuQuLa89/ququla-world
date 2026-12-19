package com.ququla89.ququlaworld.carrier

import com.ququla89.ququlaworld.carrier.gui.CarrierCollectionAction
import com.ququla89.ququlaworld.carrier.gui.CarrierCollectionGuiState
import com.ququla89.ququlaworld.carrier.listener.CarrierPlaceListener
import org.bukkit.entity.EntityType
import kotlin.test.Test
import kotlin.test.assertEquals

class CarrierCollectionGuiStateTest {
    @Test
    fun `pagination and navigation clicks behave consistently`() {
        assertEquals(1, CarrierCollectionGuiState.totalPages(0))
        assertEquals(1, CarrierCollectionGuiState.totalPages(27))
        assertEquals(2, CarrierCollectionGuiState.totalPages(30))

        assertEquals(CarrierCollectionAction.BackToProfile, CarrierCollectionGuiState.resolveClick(0, 27, 30))
        assertEquals(CarrierCollectionAction.Close, CarrierCollectionGuiState.resolveClick(0, 31, 30))
        assertEquals(CarrierCollectionAction.Deny, CarrierCollectionGuiState.resolveClick(0, 30, 30))
        assertEquals(CarrierCollectionAction.OpenPage(1), CarrierCollectionGuiState.resolveClick(0, 32, 30))
        assertEquals(CarrierCollectionAction.OpenPage(0), CarrierCollectionGuiState.resolveClick(1, 30, 30))
        assertEquals(CarrierCollectionAction.Deny, CarrierCollectionGuiState.resolveClick(1, 32, 30))
        assertEquals(CarrierCollectionAction.Ignore, CarrierCollectionGuiState.resolveClick(0, 10, 30))
        assertEquals(CarrierCollectionAction.Ignore, CarrierCollectionGuiState.resolveClick(0, -1, 30))

        val items = (1..30).toList()
        assertEquals(27, CarrierCollectionGuiState.pageSlice(items, 0).size)
        assertEquals(listOf(28, 29, 30), CarrierCollectionGuiState.pageSlice(items, 1))
    }

    @Test
    fun `requiredHeadroomBlocks matches mob height tiers`() {
        assertEquals(0, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.CHICKEN))
        assertEquals(0, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.WOLF))
        assertEquals(1, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.VILLAGER))
        assertEquals(1, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.COW))
        assertEquals(2, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.IRON_GOLEM))
        assertEquals(2, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.CAMEL))
        assertEquals(2, CarrierPlaceListener.requiredHeadroomBlocks(EntityType.SNIFFER))
    }
}
