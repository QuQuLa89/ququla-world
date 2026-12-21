package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.gui.SeedCollectionAction
import com.ququla89.ququlaworld.seed.gui.SeedCollectionGuiState
import com.ququla89.ququlaworld.seed.gui.SieveAction
import com.ququla89.ququlaworld.seed.gui.SieveGuiState
import com.ququla89.ququlaworld.seed.listener.SieveListener
import org.bukkit.Material
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SeedGuiStateTest {
    @Test
    fun `isSieveTower validates composter iron bars and catch container`() {
        assertTrue(SieveListener.isSieveTower(Material.COMPOSTER, Material.IRON_BARS, Material.BARREL))
        assertTrue(SieveListener.isSieveTower(Material.COMPOSTER, Material.IRON_BARS, Material.CHEST))
        assertTrue(SieveListener.isSieveTower(Material.COMPOSTER, Material.IRON_BARS, Material.TRAPPED_CHEST))
        assertFalse(SieveListener.isSieveTower(Material.COMPOSTER, Material.AIR, Material.BARREL))
        assertFalse(SieveListener.isSieveTower(Material.BARREL, Material.IRON_BARS, Material.CHEST))
        assertFalse(SieveListener.isSieveTower(Material.COMPOSTER, Material.IRON_BARS, Material.STONE))
    }

    @Test
    fun `sieve gui and collection gui resolve actions cleanly`() {
        assertIs<SieveAction.OpenCollection>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_COLLECTION, 0))
        assertIs<SieveAction.Close>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_CLOSE, 0))
        assertIs<SieveAction.Ignore>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_REFUND, 0))
        assertIs<SieveAction.RefundStaged>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_REFUND, 12))
        assertIs<SieveAction.Deny>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_EXECUTE, 0))
        assertIs<SieveAction.ExecuteSieve>(SieveGuiState.resolveTopClick(SieveGuiState.SLOT_EXECUTE, 12))

        assertEquals(1, SeedCollectionGuiState.totalPages(0))
        assertEquals(2, SeedCollectionGuiState.totalPages(28))
        assertIs<SeedCollectionAction.BackToProfile>(
            SeedCollectionGuiState.resolveClick(SeedCollectionGuiState.SLOT_BACK, 0, 6),
        )
        assertIs<SeedCollectionAction.Close>(
            SeedCollectionGuiState.resolveClick(SeedCollectionGuiState.SLOT_CLOSE, 0, 6),
        )
        assertIs<SeedCollectionAction.Deny>(
            SeedCollectionGuiState.resolveClick(SeedCollectionGuiState.SLOT_PREV, 0, 30),
        )
        assertEquals(
            SeedCollectionAction.OpenPage(1),
            SeedCollectionGuiState.resolveClick(SeedCollectionGuiState.SLOT_NEXT, 0, 30),
        )
    }
}
