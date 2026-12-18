package com.ququla89.ququlaworld.core

import com.ququla89.ququlaworld.core.gui.GuiAction
import com.ququla89.ququlaworld.core.gui.GuiSound
import com.ququla89.ququlaworld.core.gui.ProfileGuiState
import com.ququla89.ququlaworld.core.gui.ProfileScreen
import kotlin.test.Test
import kotlin.test.assertEquals

class ProfileGuiStateTest {
    @Test
    fun `navigation flow moves between main, achievements, deliverables, and close`() {
        // Main -> Achievements
        assertEquals(
            GuiAction.Open(ProfileScreen.Achievements(0), GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_ACHIEVEMENTS, 0),
        )

        // Achievements -> Back to Main
        assertEquals(
            GuiAction.Open(ProfileScreen.Main, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Achievements(0), ProfileGuiState.LIST_SLOT_BACK, 3),
        )

        // Main -> Deliverables
        assertEquals(
            GuiAction.Open(ProfileScreen.Deliverables(0), GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_DELIVERABLES, 0),
        )

        // Deliverables -> Close
        assertEquals(
            GuiAction.Close,
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(0), ProfileGuiState.LIST_SLOT_CLOSE, 13),
        )

        // Main -> Close
        assertEquals(
            GuiAction.Close,
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_CLOSE, 0),
        )
    }

    @Test
    fun `pagination calculations and pageSlice handle boundary counts`() {
        assertEquals(1, ProfileGuiState.totalPages(0))
        assertEquals(1, ProfileGuiState.totalPages(1))
        assertEquals(1, ProfileGuiState.totalPages(27))
        assertEquals(2, ProfileGuiState.totalPages(28))
        assertEquals(3, ProfileGuiState.totalPages(55))

        assertEquals(0, ProfileGuiState.clampPage(-3, 2))
        assertEquals(1, ProfileGuiState.clampPage(99, 2))

        val items = (1..30).toList()
        assertEquals((1..27).toList(), ProfileGuiState.pageSlice(items, 0))
        assertEquals((28..30).toList(), ProfileGuiState.pageSlice(items, 1))
        assertEquals((28..30).toList(), ProfileGuiState.pageSlice(items, 99))
        assertEquals(emptyList(), ProfileGuiState.pageSlice(emptyList<Int>(), 0))
    }

    @Test
    fun `page edge buttons return Deny and multi-page buttons navigate`() {
        // Single page: both prev and next deny
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(0), ProfileGuiState.LIST_SLOT_PREV, 13),
        )
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(0), ProfileGuiState.LIST_SLOT_NEXT, 13),
        )

        // Multi-page (30 items = 2 pages): page 0 next -> page 1, page 1 prev -> page 0, page 1 next -> deny
        assertEquals(
            GuiAction.Open(ProfileScreen.Deliverables(1), GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(0), ProfileGuiState.LIST_SLOT_NEXT, 30),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Deliverables(0), GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(1), ProfileGuiState.LIST_SLOT_PREV, 30),
        )
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(ProfileScreen.Deliverables(1), ProfileGuiState.LIST_SLOT_NEXT, 30),
        )
    }

    @Test
    fun `out-of-bounds and background slots return Ignore`() {
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, -1, 0),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SIZE, 0),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_PROFILE, 0),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Achievements(0), ProfileGuiState.LIST_SIZE, 3),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Achievements(0), 0, 3),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Achievements(0), ProfileGuiState.LIST_SLOT_INFO, 3),
        )
    }
}
