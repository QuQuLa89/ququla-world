package com.ququla89.ququlaworld.meat

import com.ququla89.ququlaworld.meat.gui.MeatCollectionAction
import com.ququla89.ququlaworld.meat.gui.MeatCollectionGuiState
import kotlin.test.Test
import kotlin.test.assertEquals

class MeatCollectionGuiStateTest {
    @Test
    fun `pagination and navigation clicks behave consistently`() {
        assertEquals(1, MeatCollectionGuiState.totalPages(0))
        assertEquals(1, MeatCollectionGuiState.totalPages(7))
        assertEquals(2, MeatCollectionGuiState.totalPages(28))

        assertEquals(MeatCollectionAction.BackToProfile, MeatCollectionGuiState.resolveClick(0, 27, 28))
        assertEquals(MeatCollectionAction.Close, MeatCollectionGuiState.resolveClick(0, 31, 28))
        assertEquals(MeatCollectionAction.Deny, MeatCollectionGuiState.resolveClick(0, 30, 28))
        assertEquals(MeatCollectionAction.OpenPage(1), MeatCollectionGuiState.resolveClick(0, 32, 28))
        assertEquals(MeatCollectionAction.OpenPage(0), MeatCollectionGuiState.resolveClick(1, 30, 28))
        assertEquals(MeatCollectionAction.Deny, MeatCollectionGuiState.resolveClick(1, 32, 28))
        assertEquals(MeatCollectionAction.Ignore, MeatCollectionGuiState.resolveClick(0, 5, 28))
        assertEquals(MeatCollectionAction.Ignore, MeatCollectionGuiState.resolveClick(0, 99, 28))
    }
}
