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
        assertEquals(listOf(31), ProfileGuiState.shortcutSlots(1))
        assertEquals(listOf(30, 32), ProfileGuiState.shortcutSlots(2))
        assertEquals(listOf(29, 31, 33), ProfileGuiState.shortcutSlots(3))
        assertEquals(listOf(28, 30, 32, 34), ProfileGuiState.shortcutSlots(4))
        assertEquals(listOf(29, 30, 31, 32, 33), ProfileGuiState.shortcutSlots(5))
        assertEquals(listOf(28, 29, 30, 32, 33, 34), ProfileGuiState.shortcutSlots(6))
        assertEquals(listOf(28, 29, 30, 31, 32, 33, 34), ProfileGuiState.shortcutSlots(7))
        assertEquals(listOf(28, 29, 30, 31, 32, 33, 34), ProfileGuiState.shortcutSlots(9))

        // With 1 shortcut: slot 31 triggers shortcut 0, slot 40 closes, slot 45 ignores
        assertEquals(
            GuiAction.TriggerShortcut(0, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 31, 0, shortcutCount = 1),
        )
        assertEquals(
            GuiAction.Close,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 40, 0, shortcutCount = 1),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 45, 0, shortcutCount = 1),
        )

        // With 3 shortcuts: slots 29, 31, 33 map to indices 0, 1, 2
        assertEquals(
            GuiAction.TriggerShortcut(0, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 29, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.TriggerShortcut(1, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 31, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.TriggerShortcut(2, GuiSound.CLICK),
            ProfileGuiState.resolveClick(ProfileScreen.Main, 33, 0, shortcutCount = 3),
        )
        assertEquals(
            GuiAction.Ignore,
            ProfileGuiState.resolveClick(ProfileScreen.Main, 30, 0, shortcutCount = 3),
        )
    }

    @Test
    fun `main screen opens nobility medals and donation screens with two-step confirmations`() {
        assertEquals(
            GuiAction.Open(ProfileScreen.Nobility(false)),
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_NOBILITY, 0),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Medals(0, null)),
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_MEDALS, 0),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Donation(null)),
            ProfileGuiState.resolveClick(ProfileScreen.Main, ProfileGuiState.MAIN_SLOT_DONATION, 0),
        )

        // Nobility two-step confirm & cancel
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(
                ProfileScreen.Nobility(false),
                ProfileGuiState.NOBILITY_SLOT_UPGRADE,
                8,
                canUpgradeNobility = false,
            ),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Nobility(true)),
            ProfileGuiState.resolveClick(
                ProfileScreen.Nobility(false),
                ProfileGuiState.NOBILITY_SLOT_UPGRADE,
                8,
                canUpgradeNobility = true,
            ),
        )
        assertEquals(
            GuiAction.UpgradeNobility,
            ProfileGuiState.resolveClick(
                ProfileScreen.Nobility(true),
                ProfileGuiState.NOBILITY_SLOT_UPGRADE,
                8,
                canUpgradeNobility = true,
            ),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Nobility(false)),
            ProfileGuiState.resolveClick(
                ProfileScreen.Nobility(true),
                0,
                8,
                canUpgradeNobility = true,
            ),
        )

        // Medals two-step purchase, equip, unequip
        val medals = listOf("m1", "m2")
        assertEquals(
            GuiAction.Open(ProfileScreen.Medals(0, "m1")),
            ProfileGuiState.resolveClick(ProfileScreen.Medals(0, null), 0, 2, medalIdsOnPage = medals),
        )
        assertEquals(
            GuiAction.PurchaseMedal("m1"),
            ProfileGuiState.resolveClick(ProfileScreen.Medals(0, "m1"), 0, 2, medalIdsOnPage = medals),
        )
        assertEquals(
            GuiAction.EquipMedal("m1"),
            ProfileGuiState.resolveClick(
                ProfileScreen.Medals(0, null),
                0,
                2,
                medalIdsOnPage = medals,
                ownedMedals = setOf("m1"),
            ),
        )
        assertEquals(
            GuiAction.EquipMedal(null),
            ProfileGuiState.resolveClick(
                ProfileScreen.Medals(0, null),
                ProfileGuiState.LIST_SLOT_UNEQUIP_MEDAL,
                2,
                medalIdsOnPage = medals,
                ownedMedals = setOf("m1"),
                equippedMedalId = "m1",
            ),
        )

        // Donation two-step confirm & cancel
        val presets = listOf(100L, 500L, 1_000L, 5_000L)
        assertEquals(
            GuiAction.Open(ProfileScreen.Donation(500L)),
            ProfileGuiState.resolveClick(
                ProfileScreen.Donation(null),
                ProfileGuiState.DONATION_PRESET_SLOTS[1],
                4,
                donationPresetAmounts = presets,
            ),
        )
        assertEquals(
            GuiAction.Donate(500L),
            ProfileGuiState.resolveClick(
                ProfileScreen.Donation(500L),
                ProfileGuiState.DONATION_PRESET_SLOTS[1],
                4,
                donationPresetAmounts = presets,
            ),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Donation(null)),
            ProfileGuiState.resolveClick(
                ProfileScreen.Donation(500L),
                0,
                4,
                donationPresetAmounts = presets,
            ),
        )
    }

    @Test
    fun `insufficient balance denies medal purchase and donation on first click`() {
        val medals = listOf("m1")
        val medalCosts = mapOf("m1" to 1_000L)
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(
                ProfileScreen.Medals(0, null),
                0,
                1,
                medalIdsOnPage = medals,
                playerPoints = 999L,
                medalCostsById = medalCosts,
            ),
        )
        assertEquals(
            GuiAction.Open(ProfileScreen.Medals(0, "m1")),
            ProfileGuiState.resolveClick(
                ProfileScreen.Medals(0, null),
                0,
                1,
                medalIdsOnPage = medals,
                playerPoints = 1_000L,
                medalCostsById = medalCosts,
            ),
        )

        val presets = listOf(100L, 500L)
        assertEquals(
            GuiAction.Deny,
            ProfileGuiState.resolveClick(
                ProfileScreen.Donation(null),
                ProfileGuiState.DONATION_PRESET_SLOTS[1],
                2,
                donationPresetAmounts = presets,
                playerPoints = 499L,
            ),
        )
    }
}
