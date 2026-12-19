package com.ququla89.ququlaworld.fisher

import com.ququla89.ququlaworld.fisher.item.CustomFishItem
import com.ququla89.ququlaworld.fisher.service.AnomalyDirection
import com.ququla89.ququlaworld.fisher.service.AnomalyTier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WorldFisherPluginTest {
    @Test
    fun `formatStartupBanner includes name version and species count`() {
        assertEquals(
            "WorldFisher v0.1.0 initialized (8 species loaded).",
            WorldFisherPlugin.formatStartupBanner("WorldFisher", "0.1.0", 8),
        )
    }

    @Test
    fun `item formatters and trait descriptions work without Bukkit server`() {
        assertEquals("20.5 cm", CustomFishItem.formatSize(20.5))
        assertEquals("1.25 kg", CustomFishItem.formatWeight(1.25))
        assertNull(CustomFishItem.describeTrait(AnomalyTier.NORMAL, AnomalyDirection.BALANCED))
        assertEquals("超軽量珍品", CustomFishItem.describeTrait(AnomalyTier.ODD, AnomalyDirection.LIGHT))
        assertEquals("超重力級の超高密度魚", CustomFishItem.describeTrait(AnomalyTier.LEGENDARY_ODD, AnomalyDirection.HEAVY))
    }
}
