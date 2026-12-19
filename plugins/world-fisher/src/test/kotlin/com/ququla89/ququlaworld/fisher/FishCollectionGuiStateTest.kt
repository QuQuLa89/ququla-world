package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.fisher.gui.FishCollectionAction
import com.ququla89.ququlaworld.fisher.gui.FishCollectionGuiState
import com.ququla89.ququlaworld.fisher.gui.FisherGuiSound
import kotlin.test.Test
import kotlin.test.assertEquals

class FishCollectionGuiStateTest {
    @Test
    fun `navigation flow handles back close paging and bounds`() {
        assertEquals(
            FishCollectionAction.BackToProfile,
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SLOT_BACK, 8),
        )
        assertEquals(
            FishCollectionAction.Close,
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SLOT_CLOSE, 8),
        )
        assertEquals(
            FishCollectionAction.Deny,
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SLOT_PREV, 8),
        )
        assertEquals(
            FishCollectionAction.Deny,
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SLOT_NEXT, 8),
        )
        assertEquals(
            FishCollectionAction.OpenPage(1, FisherGuiSound.CLICK),
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SLOT_NEXT, 30),
        )
        assertEquals(
            FishCollectionAction.OpenPage(0, FisherGuiSound.CLICK),
            FishCollectionGuiState.resolveClick(1, FishCollectionGuiState.LIST_SLOT_PREV, 30),
        )
        assertEquals(
            FishCollectionAction.Ignore,
            FishCollectionGuiState.resolveClick(0, -1, 8),
        )
        assertEquals(
            FishCollectionAction.Ignore,
            FishCollectionGuiState.resolveClick(0, FishCollectionGuiState.LIST_SIZE, 8),
        )
        assertEquals(
            FishCollectionAction.Ignore,
            FishCollectionGuiState.resolveClick(0, 0, 8),
        )
    }

    @Test
    fun `pagination math handles empty and multi-page lists`() {
        assertEquals(1, FishCollectionGuiState.totalPages(0))
        assertEquals(1, FishCollectionGuiState.totalPages(27))
        assertEquals(2, FishCollectionGuiState.totalPages(28))
        assertEquals(emptyList(), FishCollectionGuiState.pageSlice(emptyList<Int>(), 0))
        assertEquals((1..27).toList(), FishCollectionGuiState.pageSlice((1..30).toList(), 0))
        assertEquals((28..30).toList(), FishCollectionGuiState.pageSlice((1..30).toList(), 1))
    }
}
