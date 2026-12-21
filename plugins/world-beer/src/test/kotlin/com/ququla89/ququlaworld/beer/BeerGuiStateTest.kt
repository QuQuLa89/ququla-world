package com.ququla89.ququlaworld.beer

import com.ququla89.ququlaworld.beer.gui.BeerCollectionAction
import com.ququla89.ququlaworld.beer.gui.BeerCollectionGuiState
import com.ququla89.ququlaworld.beer.gui.StillGuiAction
import com.ququla89.ququlaworld.beer.gui.StillGuiState
import com.ququla89.ququlaworld.beer.gui.StillViewMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BeerGuiStateTest {
    @Test
    fun `still gui state enforces two-step discard and action guards`() {
        assertEquals(StillViewMode.EMPTY, StillGuiState.resolveViewMode(false, false, false))
        assertEquals(StillViewMode.PREPARING, StillGuiState.resolveViewMode(true, false, false))
        assertEquals(StillViewMode.BREWING, StillGuiState.resolveViewMode(true, true, false))
        assertEquals(StillViewMode.READY, StillGuiState.resolveViewMode(true, true, true))

        assertIs<StillGuiAction.PlayerInventoryClick>(
            StillGuiState.resolveClick(StillViewMode.EMPTY, 27, false, false, false, false),
        )
        assertIs<StillGuiAction.Deny>(
            StillGuiState.resolveClick(
                StillViewMode.PREPARING,
                StillGuiState.SLOT_PRIMARY_ACTION,
                false,
                true,
                false,
                false,
            ),
        )
        assertIs<StillGuiAction.StartBrewing>(
            StillGuiState.resolveClick(
                StillViewMode.PREPARING,
                StillGuiState.SLOT_PRIMARY_ACTION,
                false,
                true,
                true,
                false,
            ),
        )
        assertIs<StillGuiAction.RemoveBottles>(
            StillGuiState.resolveClick(StillViewMode.PREPARING, StillGuiState.SLOT_BOTTLES, true, true, false, false),
        )
        assertIs<StillGuiAction.RequestDiscardConfirm>(
            StillGuiState.resolveClick(
                StillViewMode.BREWING,
                StillGuiState.SLOT_CANCEL_OR_DISCARD,
                false,
                true,
                true,
                false,
            ),
        )
        assertIs<StillGuiAction.ConfirmDiscard>(
            StillGuiState.resolveClick(
                StillViewMode.BREWING,
                StillGuiState.SLOT_CANCEL_OR_DISCARD,
                false,
                true,
                true,
                true,
            ),
        )
        assertIs<StillGuiAction.ClaimBeer>(
            StillGuiState.resolveClick(
                StillViewMode.READY,
                StillGuiState.SLOT_PRIMARY_ACTION,
                false,
                true,
                true,
                false,
            ),
        )
        assertIs<StillGuiAction.OpenCollection>(
            StillGuiState.resolveClick(StillViewMode.EMPTY, StillGuiState.SLOT_COLLECTION, false, false, false, false),
        )
        assertIs<StillGuiAction.Close>(
            StillGuiState.resolveClick(StillViewMode.EMPTY, StillGuiState.SLOT_CLOSE, false, false, false, false),
        )
    }

    @Test
    fun `collection gui state handles pagination bounds back and close`() {
        assertEquals(1, BeerCollectionGuiState.totalPages(0))
        assertEquals(2, BeerCollectionGuiState.totalPages(30))
        assertEquals(emptyList(), BeerCollectionGuiState.pageSlice(emptyList<Int>(), 0))

        assertIs<BeerCollectionAction.BackToProfile>(
            BeerCollectionGuiState.resolveClick(0, BeerCollectionGuiState.LIST_SLOT_BACK, 10),
        )
        assertIs<BeerCollectionAction.Close>(
            BeerCollectionGuiState.resolveClick(0, BeerCollectionGuiState.LIST_SLOT_CLOSE, 10),
        )
        assertIs<BeerCollectionAction.Deny>(
            BeerCollectionGuiState.resolveClick(0, BeerCollectionGuiState.LIST_SLOT_PREV, 30),
        )
        assertIs<BeerCollectionAction.Deny>(
            BeerCollectionGuiState.resolveClick(1, BeerCollectionGuiState.LIST_SLOT_NEXT, 30),
        )
        val next =
            assertIs<BeerCollectionAction.OpenPage>(
                BeerCollectionGuiState.resolveClick(0, BeerCollectionGuiState.LIST_SLOT_NEXT, 30),
            )
        assertEquals(1, next.page)
    }
}
