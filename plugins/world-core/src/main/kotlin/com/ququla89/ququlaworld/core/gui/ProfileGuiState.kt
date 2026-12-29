package com.ququla89.ququlaworld.core.gui

sealed interface ProfileScreen {
    data object Main : ProfileScreen

    data class Achievements(val page: Int = 0) : ProfileScreen

    data class Deliverables(val page: Int = 0) : ProfileScreen

    data class Nobility(val confirmUpgrade: Boolean = false) : ProfileScreen

    data class Medals(val page: Int = 0, val confirmingMedalId: String? = null) : ProfileScreen

    data class Donation(val confirmAmount: Long? = null) : ProfileScreen
}

enum class GuiSound {
    CLICK,
    DENY,
}

sealed interface GuiAction {
    data class Open(val screen: ProfileScreen, val sound: GuiSound = GuiSound.CLICK) : GuiAction

    data class TriggerShortcut(val index: Int, val sound: GuiSound = GuiSound.CLICK) : GuiAction

    data object UpgradeNobility : GuiAction

    data class PurchaseMedal(val medalId: String) : GuiAction

    data class EquipMedal(val medalId: String?) : GuiAction

    data class Donate(val amount: Long) : GuiAction

    data object Close : GuiAction

    data object Deny : GuiAction

    data object Ignore : GuiAction
}

object ProfileGuiState {
    const val MAIN_SIZE = 36
    const val MAIN_EXTENDED_SIZE = 45
    const val MAIN_SLOT_ACHIEVEMENTS = 11
    const val MAIN_SLOT_PROFILE = 13
    const val MAIN_SLOT_DELIVERABLES = 15
    const val MAIN_SLOT_NOBILITY = 20
    const val MAIN_SLOT_MEDALS = 22
    const val MAIN_SLOT_DONATION = 24
    const val MAIN_SLOT_CLOSE = 31
    const val MAIN_EXTENDED_SLOT_CLOSE = 40
    const val MAX_SHORTCUTS = 7

    const val LIST_SIZE = 36
    const val LIST_PAGE_SIZE = 27
    const val LIST_EMPTY_SLOT = 13
    const val LIST_SLOT_BACK = 27
    const val LIST_SLOT_UNEQUIP_MEDAL = 29
    const val LIST_SLOT_PREV = 30
    const val LIST_SLOT_CLOSE = 31
    const val LIST_SLOT_NEXT = 32
    const val LIST_SLOT_INFO = 35

    const val NOBILITY_SLOT_CURRENT = 20
    const val NOBILITY_SLOT_UPGRADE = 22
    const val NOBILITY_SLOT_NEXT = 24

    const val DONATION_SLOT_FUND = 4
    val DONATION_PRESET_SLOTS = listOf(10, 12, 14, 16)
    const val DONATION_SLOT_SELF = 20
    const val DONATION_SLOT_RANKING = 22
    const val DONATION_SLOT_EVENT = 24

    fun totalPages(itemCount: Int, pageSize: Int = LIST_PAGE_SIZE): Int {
        require(pageSize > 0) { "pageSize must be positive: $pageSize" }
        if (itemCount <= 0) return 1
        return (itemCount + pageSize - 1) / pageSize
    }

    fun clampPage(page: Int, totalPages: Int): Int = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))

    fun <T> pageSlice(items: List<T>, page: Int, pageSize: Int = LIST_PAGE_SIZE): List<T> {
        if (items.isEmpty()) return emptyList()
        val pages = totalPages(items.size, pageSize)
        val clamped = clampPage(page, pages)
        val fromIndex = clamped * pageSize
        val toIndex = minOf(fromIndex + pageSize, items.size)
        return items.subList(fromIndex, toIndex)
    }

    fun mainSize(shortcutCount: Int): Int = if (shortcutCount > 0) MAIN_EXTENDED_SIZE else MAIN_SIZE

    fun mainCloseSlot(shortcutCount: Int): Int = if (shortcutCount > 0) MAIN_EXTENDED_SLOT_CLOSE else MAIN_SLOT_CLOSE

    fun shortcutSlots(shortcutCount: Int): List<Int> = when (shortcutCount) {
        in Int.MIN_VALUE..0 -> emptyList()
        1 -> listOf(31)
        2 -> listOf(30, 32)
        3 -> listOf(29, 31, 33)
        4 -> listOf(28, 30, 32, 34)
        5 -> listOf(29, 30, 31, 32, 33)
        6 -> listOf(28, 29, 30, 32, 33, 34)
        else -> listOf(28, 29, 30, 31, 32, 33, 34)
    }

    fun resolveClick(
        screen: ProfileScreen,
        rawSlot: Int,
        totalItemsForList: Int,
        shortcutCount: Int = 0,
        medalIdsOnPage: List<String> = emptyList(),
        ownedMedals: Set<String> = emptySet(),
        equippedMedalId: String? = null,
        canUpgradeNobility: Boolean = false,
        donationPresetAmounts: List<Long> = emptyList(),
        playerPoints: Long = Long.MAX_VALUE,
        medalCostsById: Map<String, Long> = emptyMap(),
    ): GuiAction = when (screen) {
        ProfileScreen.Main -> resolveMainClick(rawSlot, shortcutCount)

        is ProfileScreen.Achievements ->
            resolveListClick(
                page = screen.page,
                rawSlot = rawSlot,
                totalItemsForList = totalItemsForList,
                pageBuilder = { ProfileScreen.Achievements(it) },
            )

        is ProfileScreen.Deliverables ->
            resolveListClick(
                page = screen.page,
                rawSlot = rawSlot,
                totalItemsForList = totalItemsForList,
                pageBuilder = { ProfileScreen.Deliverables(it) },
            )

        is ProfileScreen.Nobility -> resolveNobilityClick(screen, rawSlot, canUpgradeNobility)

        is ProfileScreen.Medals ->
            resolveMedalsClick(
                screen = screen,
                rawSlot = rawSlot,
                totalItemsForList = totalItemsForList,
                medalIdsOnPage = medalIdsOnPage,
                ownedMedals = ownedMedals,
                equippedMedalId = equippedMedalId,
                playerPoints = playerPoints,
                medalCostsById = medalCostsById,
            )

        is ProfileScreen.Donation -> resolveDonationClick(screen, rawSlot, donationPresetAmounts, playerPoints)
    }

    private fun resolveMainClick(rawSlot: Int, shortcutCount: Int): GuiAction {
        val size = mainSize(shortcutCount)
        if (rawSlot !in 0 until size) return GuiAction.Ignore
        val shortcutIndex = shortcutSlots(shortcutCount).indexOf(rawSlot)
        return when {
            rawSlot == MAIN_SLOT_ACHIEVEMENTS -> GuiAction.Open(ProfileScreen.Achievements(0))
            rawSlot == MAIN_SLOT_DELIVERABLES -> GuiAction.Open(ProfileScreen.Deliverables(0))
            rawSlot == MAIN_SLOT_NOBILITY -> GuiAction.Open(ProfileScreen.Nobility(false))
            rawSlot == MAIN_SLOT_MEDALS -> GuiAction.Open(ProfileScreen.Medals(0, null))
            rawSlot == MAIN_SLOT_DONATION -> GuiAction.Open(ProfileScreen.Donation(null))
            rawSlot == mainCloseSlot(shortcutCount) -> GuiAction.Close
            shortcutIndex >= 0 -> GuiAction.TriggerShortcut(shortcutIndex)
            else -> GuiAction.Ignore
        }
    }

    private fun resolveNobilityClick(screen: ProfileScreen.Nobility, rawSlot: Int, canUpgrade: Boolean): GuiAction {
        if (rawSlot !in 0 until LIST_SIZE) return GuiAction.Ignore
        return when (rawSlot) {
            LIST_SLOT_BACK -> GuiAction.Open(ProfileScreen.Main)

            LIST_SLOT_CLOSE -> GuiAction.Close

            NOBILITY_SLOT_UPGRADE ->
                when {
                    !canUpgrade -> GuiAction.Deny
                    screen.confirmUpgrade -> GuiAction.UpgradeNobility
                    else -> GuiAction.Open(ProfileScreen.Nobility(confirmUpgrade = true))
                }

            else ->
                if (screen.confirmUpgrade) {
                    GuiAction.Open(ProfileScreen.Nobility(confirmUpgrade = false))
                } else {
                    GuiAction.Ignore
                }
        }
    }

    private fun resolveMedalsClick(
        screen: ProfileScreen.Medals,
        rawSlot: Int,
        totalItemsForList: Int,
        medalIdsOnPage: List<String>,
        ownedMedals: Set<String>,
        equippedMedalId: String?,
        playerPoints: Long,
        medalCostsById: Map<String, Long>,
    ): GuiAction {
        if (rawSlot !in 0 until LIST_SIZE) return GuiAction.Ignore
        val pages = totalPages(totalItemsForList)
        val clamped = clampPage(screen.page, pages)
        return when (rawSlot) {
            LIST_SLOT_BACK -> GuiAction.Open(ProfileScreen.Main)

            LIST_SLOT_CLOSE -> GuiAction.Close

            LIST_SLOT_UNEQUIP_MEDAL ->
                if (equippedMedalId != null) {
                    GuiAction.EquipMedal(null)
                } else {
                    GuiAction.Deny
                }

            LIST_SLOT_PREV ->
                if (clamped > 0) {
                    GuiAction.Open(ProfileScreen.Medals(clamped - 1, null))
                } else {
                    GuiAction.Deny
                }

            LIST_SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    GuiAction.Open(ProfileScreen.Medals(clamped + 1, null))
                } else {
                    GuiAction.Deny
                }

            in 0 until LIST_PAGE_SIZE -> {
                val medalId = medalIdsOnPage.getOrNull(rawSlot) ?: return GuiAction.Ignore
                when {
                    medalId == equippedMedalId -> GuiAction.EquipMedal(null)
                    ownedMedals.contains(medalId) -> GuiAction.EquipMedal(medalId)
                    screen.confirmingMedalId == medalId -> GuiAction.PurchaseMedal(medalId)
                    medalCostsById[medalId]?.let { playerPoints < it } == true -> GuiAction.Deny
                    else -> GuiAction.Open(ProfileScreen.Medals(clamped, confirmingMedalId = medalId))
                }
            }

            else -> GuiAction.Ignore
        }
    }

    private fun resolveDonationClick(
        screen: ProfileScreen.Donation,
        rawSlot: Int,
        presetAmounts: List<Long>,
        playerPoints: Long,
    ): GuiAction {
        if (rawSlot !in 0 until LIST_SIZE) return GuiAction.Ignore
        return when (rawSlot) {
            LIST_SLOT_BACK -> GuiAction.Open(ProfileScreen.Main)

            LIST_SLOT_CLOSE -> GuiAction.Close

            else -> {
                val presetIndex = DONATION_PRESET_SLOTS.indexOf(rawSlot)
                if (presetIndex >= 0) {
                    val amount = presetAmounts.getOrNull(presetIndex) ?: return GuiAction.Ignore
                    if (playerPoints < amount) {
                        GuiAction.Deny
                    } else if (screen.confirmAmount == amount) {
                        GuiAction.Donate(amount)
                    } else {
                        GuiAction.Open(ProfileScreen.Donation(confirmAmount = amount))
                    }
                } else if (screen.confirmAmount != null) {
                    GuiAction.Open(ProfileScreen.Donation(confirmAmount = null))
                } else {
                    GuiAction.Ignore
                }
            }
        }
    }

    private inline fun resolveListClick(
        page: Int,
        rawSlot: Int,
        totalItemsForList: Int,
        pageBuilder: (Int) -> ProfileScreen,
    ): GuiAction {
        if (rawSlot !in 0 until LIST_SIZE) return GuiAction.Ignore
        val pages = totalPages(totalItemsForList)
        val clamped = clampPage(page, pages)
        return when (rawSlot) {
            LIST_SLOT_BACK -> GuiAction.Open(ProfileScreen.Main)

            LIST_SLOT_CLOSE -> GuiAction.Close

            LIST_SLOT_PREV ->
                if (clamped > 0) {
                    GuiAction.Open(pageBuilder(clamped - 1))
                } else {
                    GuiAction.Deny
                }

            LIST_SLOT_NEXT ->
                if (clamped + 1 < pages) {
                    GuiAction.Open(pageBuilder(clamped + 1))
                } else {
                    GuiAction.Deny
                }

            else -> GuiAction.Ignore
        }
    }
}
