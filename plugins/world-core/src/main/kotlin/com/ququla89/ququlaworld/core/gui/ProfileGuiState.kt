package com.ququla89.ququlaworld.core.gui

sealed interface ProfileScreen {
    data object Main : ProfileScreen

    data class Achievements(
        val page: Int = 0,
    ) : ProfileScreen

    data class Deliverables(
        val page: Int = 0,
    ) : ProfileScreen
}

enum class GuiSound {
    CLICK,
    DENY,
}

sealed interface GuiAction {
    data class Open(
        val screen: ProfileScreen,
        val sound: GuiSound = GuiSound.CLICK,
    ) : GuiAction

    data object Close : GuiAction

    data object Deny : GuiAction

    data object Ignore : GuiAction
}

object ProfileGuiState {
    const val MAIN_SIZE = 27
    const val MAIN_SLOT_ACHIEVEMENTS = 11
    const val MAIN_SLOT_PROFILE = 13
    const val MAIN_SLOT_DELIVERABLES = 15
    const val MAIN_SLOT_CLOSE = 22

    const val LIST_SIZE = 36
    const val LIST_PAGE_SIZE = 27
    const val LIST_EMPTY_SLOT = 13
    const val LIST_SLOT_BACK = 27
    const val LIST_SLOT_PREV = 30
    const val LIST_SLOT_CLOSE = 31
    const val LIST_SLOT_NEXT = 32
    const val LIST_SLOT_INFO = 35

    fun totalPages(
        itemCount: Int,
        pageSize: Int = LIST_PAGE_SIZE,
    ): Int {
        require(pageSize > 0) { "pageSize must be positive: $pageSize" }
        if (itemCount <= 0) return 1
        return (itemCount + pageSize - 1) / pageSize
    }

    fun clampPage(
        page: Int,
        totalPages: Int,
    ): Int = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))

    fun <T> pageSlice(
        items: List<T>,
        page: Int,
        pageSize: Int = LIST_PAGE_SIZE,
    ): List<T> {
        if (items.isEmpty()) return emptyList()
        val pages = totalPages(items.size, pageSize)
        val clamped = clampPage(page, pages)
        val fromIndex = clamped * pageSize
        val toIndex = minOf(fromIndex + pageSize, items.size)
        return items.subList(fromIndex, toIndex)
    }

    fun resolveClick(
        screen: ProfileScreen,
        rawSlot: Int,
        totalItemsForList: Int,
    ): GuiAction =
        when (screen) {
            ProfileScreen.Main -> resolveMainClick(rawSlot)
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
        }

    private fun resolveMainClick(rawSlot: Int): GuiAction {
        if (rawSlot !in 0 until MAIN_SIZE) return GuiAction.Ignore
        return when (rawSlot) {
            MAIN_SLOT_ACHIEVEMENTS -> GuiAction.Open(ProfileScreen.Achievements(0))
            MAIN_SLOT_DELIVERABLES -> GuiAction.Open(ProfileScreen.Deliverables(0))
            MAIN_SLOT_CLOSE -> GuiAction.Close
            else -> GuiAction.Ignore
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
