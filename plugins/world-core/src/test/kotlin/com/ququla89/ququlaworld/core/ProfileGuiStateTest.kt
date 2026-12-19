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

    @Test
    fun `main screen expands cleanly and resolves centered shortcut slots`() {
        assertEquals(ProfileGuiState.MAIN_SIZE, ProfileGuiState.mainSize(0))
        assertEquals(ProfileGuiState.MAIN_SLOT_CLOSE, ProfileGuiState.mainCloseSlot(0))
        assertEquals(emptyList(), ProfileGuiState.shortcutSlots(0))

        assertEquals(ProfileGuiState.MAIN_EXTENDED_SIZE, ProfileGuiState.mainSize(1))
        assertEquals(ProfileGuiState.MAIN_EXTENDED_SLOT_CLOSE, ProfileGuiState.mainCloseSlot(1))
        assertEquals(listOf(22), ProfileGuiState.shortcutSlots(1))
        assertEquals(listOf(21, 23), ProfileGuiState.shortcutSlots(2))
        assertEquals(listOf(20, 22, 24), ProfileGuiState.shortcutSlots(3))
        assertEquals(listOf(19, 21, 23, 25), ProfileGuiState.shortcutSlots(4))
        assertEquals(listOf(20, 21, 22, 23, 24), ProfileGuiState.shortcutSlots(5))
        assertEquals(listOf(19, 20, 21, 23, 24, 25), ProfileGuiState.shortcutSlots(6))
        assertEquals(listOf(19, 20, 21, 22, 23, 24, 25), ProfileGuiState.shortcutSlots(7))
        assertEquals(listOf(19, 20, 21, 22, 23, 24, 25), ProfileGuiState.shortcutSlots(9))

        // With 1 shortcut: slot 22 triggers shortcut 0, slot 31 closes, slot 36 ignores
        assertEquals(
            GuiAction.TriggerShortcut(0, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 22, 0, shortcutCount = 1),
        )
        assertEquals(
            GuiAction.Close,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 31, 0, shortcutCount = 1),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 36, 0, shortcutCount = 1),
        )

        // With 3 shortcuts: slots 20, 22, 24 map to indices 0, 1, 2
        assertEquals(
            GuiAction.TriggerShortcut(0, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 20, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.TriggerShortcut(1, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 22, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.TriggerShortcut(2, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 24, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 21, 0, shortcutCount = 3),
        )
    }
}
