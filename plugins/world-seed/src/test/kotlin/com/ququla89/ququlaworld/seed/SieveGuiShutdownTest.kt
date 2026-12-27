package com.ququla89.ququlaworld.seed

import com.ququla89.ququlaworld.seed.gui.SieveGui
import com.ququla89.ququlaworld.seed.gui.SieveGuiHolder
import com.ququla89.ququlaworld.seed.gui.TowerPos
import org.bukkit.Material
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SieveGuiShutdownTest {
    @Test
    fun `flushOnlinePlayersOnDisable refunds clears and closes without double refund`() {
        val pos = TowerPos("world", 1, 64, 2)
        val holderA =
            SieveGuiHolder(
                pos = pos,
                stagedSeeds =
                linkedMapOf(
                    Material.WHEAT_SEEDS to 320,
                    Material.MELON_SEEDS to 256,
                ),
            )
        val holderB = SieveGuiHolder(pos = pos, stagedSeeds = linkedMapOf())
        val holders = mapOf("alice" to holderA, "bob" to holderB)

        val refunded = mutableMapOf<String, MutableMap<Material, Int>>()
        val closed = mutableListOf<String>()

        fun refundFor(player: String, holder: SieveGuiHolder) {
            SieveGui.drainStagedSeeds(holder) { material, count ->
                val bag = refunded.getOrPut(player) { linkedMapOf() }
                bag[material] = (bag[material] ?: 0) + count
            }
        }

        val flushedCount =
            SieveGui.flushOnlinePlayersOnDisable(
                players = listOf("alice", "bob", "charlie"),
                holderOf = { holders[it] },
                refund = ::refundFor,
                closeInventory = { player ->
                    closed.add(player)
                    // Simulate InventoryCloseEvent firing synchronously during closeInventory()
                    holders[player]?.let { refundFor(player, it) }
                },
            )

        assertEquals(2, flushedCount)
        assertEquals(listOf("alice", "bob"), closed)
        assertEquals(
            mapOf(Material.WHEAT_SEEDS to 320, Material.MELON_SEEDS to 256),
            refunded.getValue("alice").toMap(),
        )
        assertNull(refunded["bob"])
        assertNull(refunded["charlie"])
        assertTrue(holderA.stagedSeeds.isEmpty())
        assertTrue(holderB.stagedSeeds.isEmpty())

        // Second flush must not double-refund
        SieveGui.flushOnlinePlayersOnDisable(
            players = listOf("alice", "bob"),
            holderOf = { holders[it] },
            refund = ::refundFor,
            closeInventory = {},
        )
        assertEquals(
            mapOf(Material.WHEAT_SEEDS to 320, Material.MELON_SEEDS to 256),
            refunded.getValue("alice").toMap(),
        )
    }

    @Test
    fun `flushOnlinePlayersOnDisable isolates per-player errors and continues flushing`() {
        val pos = TowerPos("world", 1, 64, 2)
        val holderA = SieveGuiHolder(pos = pos, stagedSeeds = linkedMapOf(Material.WHEAT_SEEDS to 64))
        val holderB = SieveGuiHolder(pos = pos, stagedSeeds = linkedMapOf(Material.BEETROOT_SEEDS to 32))
        val holders = mapOf("broken" to holderA, "healthy" to holderB)

        val refunded = mutableMapOf<Material, Int>()
        val closed = mutableListOf<String>()
        val errors = mutableListOf<String>()

        val flushedCount =
            SieveGui.flushOnlinePlayersOnDisable(
                players = listOf("broken", "healthy"),
                holderOf = { holders[it] },
                refund = { player, holder ->
                    if (player == "broken") error("simulated failure")
                    SieveGui.drainStagedSeeds(holder) { material, count ->
                        refunded[material] = (refunded[material] ?: 0) + count
                    }
                },
                closeInventory = { closed.add(it) },
                onError = { player, _ -> errors.add(player) },
            )

        assertEquals(1, flushedCount)
        assertEquals(listOf("broken"), errors)
        assertEquals(listOf("healthy"), closed)
        assertEquals(mapOf(Material.BEETROOT_SEEDS to 32), refunded.toMap())
        assertTrue(holderB.stagedSeeds.isEmpty())
    }
}
