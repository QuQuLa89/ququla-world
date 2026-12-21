package com.ququla89.ququlaworld.seed.gui

enum class SieveGuiSound {
    CLICK,
    DENY,
}

sealed interface SieveAction {
    data object OpenCollection : SieveAction

    data object RefundStaged : SieveAction

    data object ExecuteSieve : SieveAction

    data object Close : SieveAction

    data class Deny(val message: String? = null) : SieveAction

    data object Ignore : SieveAction
}

object SieveGuiState {
    const val SIZE = 27
    const val SLOT_STATUS = 4
    const val SLOT_SEED_START = 10
    const val SLOT_SEED_END = 15
    const val SLOT_ODDS_INFO = 16
    const val SLOT_COLLECTION = 18
    const val SLOT_REFUND = 21
    const val SLOT_EXECUTE = 22
    const val SLOT_CLOSE = 26

    fun resolveTopClick(rawSlot: Int, totalStagedSeeds: Int): SieveAction {
        if (rawSlot !in 0 until SIZE) return SieveAction.Ignore
        return when (rawSlot) {
            SLOT_COLLECTION -> SieveAction.OpenCollection

            SLOT_CLOSE -> SieveAction.Close

            SLOT_REFUND ->
                if (totalStagedSeeds > 0) {
                    SieveAction.RefundStaged
                } else {
                    SieveAction.Ignore
                }

            SLOT_EXECUTE ->
                if (totalStagedSeeds > 0) {
                    SieveAction.ExecuteSieve
                } else {
                    SieveAction.Deny("インベントリの対応する種をクリックして投入してください。")
                }

            else -> SieveAction.Ignore
        }
    }
}
