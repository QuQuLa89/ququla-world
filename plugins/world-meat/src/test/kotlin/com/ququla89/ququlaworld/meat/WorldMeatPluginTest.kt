package com.ququla89.ququlaworld.meat

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldMeatPluginTest {
    @Test
    fun `formatStartupBanner includes plugin name version and counts`() {
        assertEquals(
            "WorldMeat v0.1.0 initialized (7 meats / 12 woods loaded).",
            WorldMeatPlugin.formatStartupBanner("WorldMeat", "0.1.0", 7, 12),
        )
    }
}
