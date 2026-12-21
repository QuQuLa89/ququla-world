package com.ququla89.ququlaworld.stew

import com.ququla89.ququlaworld.stew.gui.CauldronAction
import com.ququla89.ququlaworld.stew.gui.CauldronGuiState
import com.ququla89.ququlaworld.stew.gui.StewCollectionAction
import com.ququla89.ququlaworld.stew.gui.StewCollectionGuiState
import com.ququla89.ququlaworld.stew.storage.CauldronBatchStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class StewGuiStateTest {
    @Test
    fun `cauldron gui resolves start claim deny cancel and navigation actions`() {
        assertIs<CauldronAction.OpenCollection>(
            CauldronGuiState.resolveTopClick(CauldronGuiState.SLOT_COLLECTION, null, false, 0, 0, false, true),
        )
        assertIs<CauldronAction.Close>(
            CauldronGuiState.resolveTopClick(CauldronGuiState.SLOT_CLOSE, null, false, 0, 0, false, true),
        )
        assertIs<CauldronAction.Deny>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.PREPARING,
                false,
                1,
                1,
                true,
                false,
            ),
        )
        assertIs<CauldronAction.Deny>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.PREPARING,
                false,
                0,
                1,
                true,
                true,
            ),
        )
        assertIs<CauldronAction.Deny>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.PREPARING,
                false,
                1,
                0,
                true,
                true,
            ),
        )
        assertIs<CauldronAction.Deny>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.PREPARING,
                false,
                1,
                1,
                false,
                true,
            ),
        )
        assertIs<CauldronAction.StartSimmering>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.PREPARING,
                false,
                1,
                1,
                true,
                true,
            ),
        )
        assertIs<CauldronAction.Deny>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.SIMMERING,
                false,
                1,
                1,
                false,
                true,
            ),
        )
        assertIs<CauldronAction.ClaimStew>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_ACTION,
                CauldronBatchStatus.SIMMERING,
                true,
                1,
                1,
                false,
                true,
            ),
        )
        assertIs<CauldronAction.CancelOrDiscard>(
            CauldronGuiState.resolveTopClick(
                CauldronGuiState.SLOT_CANCEL,
                CauldronBatchStatus.PREPARING,
                false,
                1,
                1,
                false,
                true,
            ),
        )
        assertIs<CauldronAction.Ignore>(
            CauldronGuiState.resolveTopClick(CauldronGuiState.SLOT_CANCEL, null, false, 0, 0, false, true),
        )
    }

    @Test
    fun `collection gui handles pagination and bounds`() {
        assertEquals(1, StewCollectionGuiState.totalPages(0))
        assertEquals(2, StewCollectionGuiState.totalPages(28))
        assertIs<StewCollectionAction.BackToProfile>(
            StewCollectionGuiState.resolveClick(StewCollectionGuiState.SLOT_BACK, 0, 10),
        )
        assertIs<StewCollectionAction.Close>(
            StewCollectionGuiState.resolveClick(StewCollectionGuiState.SLOT_CLOSE, 0, 10),
        )
        assertIs<StewCollectionAction.Deny>(
            StewCollectionGuiState.resolveClick(StewCollectionGuiState.SLOT_PREV, 0, 30),
        )
        assertEquals(
            StewCollectionAction.OpenPage(1),
            StewCollectionGuiState.resolveClick(StewCollectionGuiState.SLOT_NEXT, 0, 30),
        )
        assertEquals(
            StewCollectionAction.OpenPage(0),
            StewCollectionGuiState.resolveClick(StewCollectionGuiState.SLOT_PREV, 1, 30),
        )
    }
}
