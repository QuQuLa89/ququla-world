package com.ququla89.ququlaworld.mdc

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldMdcPluginTest {
    @Test
    fun `formatStartupBanner formats expected summary`() {
        assertEquals(
            "WorldMDC v0.1.0 initialized (mine=19, dig=9, cut=12, crop=5).",
            WorldMdcPlugin.formatStartupBanner(
                pluginName = "WorldMDC",
                version = "0.1.0",
                mineCount = 19,
                digCount = 9,
                cutCount = 12,
                cropCount = 5,
            ),
        )
    }
}
