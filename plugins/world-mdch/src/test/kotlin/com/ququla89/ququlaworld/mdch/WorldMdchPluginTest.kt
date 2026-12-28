package com.ququla89.ququlaworld.mdch

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldMdchPluginTest {
    @Test
    fun `formatStartupBanner formats expected summary`() {
        assertEquals(
            "WorldMDCH v0.1.0 initialized (mine=19, dig=9, cut=12, crop=5).",
            WorldMdchPlugin.formatStartupBanner(
                pluginName = "WorldMDCH",
                version = "0.1.0",
                mineCount = 19,
                digCount = 9,
                cutCount = 12,
                cropCount = 5,
            ),
        )
    }
}
