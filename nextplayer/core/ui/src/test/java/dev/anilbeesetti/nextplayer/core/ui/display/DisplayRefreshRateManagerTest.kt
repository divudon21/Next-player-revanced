package dev.anilbeesetti.nextplayer.core.ui.display

import dev.anilbeesetti.nextplayer.core.model.DisplayRefreshRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayRefreshRateManagerTest {

    @Test
    fun standardSixtyHzPanelSupportsOnlyAutoAndSixty() {
        val snapshot = DisplaySnapshot(
            activeMode = DisplayModeDescriptor(
                modeId = 1,
                physicalWidth = 1080,
                physicalHeight = 2400,
                refreshRate = 59.94f,
            ),
            supportedModes = listOf(
                DisplayModeDescriptor(
                    modeId = 1,
                    physicalWidth = 1080,
                    physicalHeight = 2400,
                    refreshRate = 59.94f,
                ),
            ),
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            60,
            capabilities.maxSupportedHz,
        )
        assertEquals(
            setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
            ),
            capabilities.supportedRates,
        )
        assertEquals(
            WindowRefreshRateRequest(
                preferredDisplayModeId = 0,
                preferredRefreshRate = 0f,
                powerSavingsBalanced = true,
            ),
            DisplayRefreshRateManager.resolveWindowRequest(
                snapshot = snapshot,
                target = DisplayRefreshRate.HZ_120,
            ),
        )
    }

    @Test
    fun ninetyHzPanelSupportsAutoSixtyAndNinety() {
        val snapshot = DisplaySnapshot(
            activeMode = DisplayModeDescriptor(
                modeId = 1,
                physicalWidth = 1080,
                physicalHeight = 2400,
                refreshRate = 60.0f,
            ),
            supportedModes = listOf(
                DisplayModeDescriptor(
                    modeId = 1,
                    physicalWidth = 1080,
                    physicalHeight = 2400,
                    refreshRate = 60.0f,
                ),
                DisplayModeDescriptor(
                    modeId = 2,
                    physicalWidth = 1080,
                    physicalHeight = 2400,
                    refreshRate = 89.97f,
                ),
            ),
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            90,
            capabilities.maxSupportedHz,
        )
        assertEquals(
            setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
                DisplayRefreshRate.HZ_90,
            ),
            capabilities.supportedRates,
        )
        val request = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = snapshot,
            target = DisplayRefreshRate.HZ_90,
        )
        assertEquals(
            2,
            request.preferredDisplayModeId,
        )
        assertFalse(request.powerSavingsBalanced)
    }

    @Test
    fun oneTwentyHzPanelWithoutNinetyModeDetectsDiscreteModesAccurately() {
        val snapshot = DisplaySnapshot(
            activeMode = DisplayModeDescriptor(
                modeId = 1,
                physicalWidth = 1080,
                physicalHeight = 2340,
                refreshRate = 60.0f,
            ),
            supportedModes = listOf(
                DisplayModeDescriptor(
                    modeId = 1,
                    physicalWidth = 1080,
                    physicalHeight = 2340,
                    refreshRate = 60.0f,
                ),
                DisplayModeDescriptor(
                    modeId = 2,
                    physicalWidth = 1080,
                    physicalHeight = 2340,
                    refreshRate = 120.00001f,
                ),
            ),
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            120,
            capabilities.maxSupportedHz,
        )
        assertEquals(
            setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
                DisplayRefreshRate.HZ_120,
            ),
            capabilities.supportedRates,
        )
        val request120 = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = snapshot,
            target = DisplayRefreshRate.HZ_120,
        )
        assertEquals(
            2,
            request120.preferredDisplayModeId,
        )
        assertFalse(request120.powerSavingsBalanced)
    }

    @Test
    fun ltpoAlternativeRefreshRatesAndApi36RenderRatesAreDetected() {
        val active = DisplayModeDescriptor(
            modeId = 1,
            physicalWidth = 1080,
            physicalHeight = 2400,
            refreshRate = 60.0f,
            alternativeRefreshRates = listOf(
                90.0f,
                120.0f,
            ),
        )
        val snapshot = DisplaySnapshot(
            activeMode = active,
            supportedModes = listOf(active),
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
                DisplayRefreshRate.HZ_90,
                DisplayRefreshRate.HZ_120,
            ),
            capabilities.supportedRates,
        )
        val altRequest = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = snapshot,
            target = DisplayRefreshRate.HZ_120,
        )
        assertEquals(
            0,
            altRequest.preferredDisplayModeId,
        )
        assertEquals(
            120f,
            altRequest.preferredRefreshRate,
            0.01f,
        )
        assertFalse(altRequest.powerSavingsBalanced)

        val arrSnapshot = snapshot.copy(
            reportedRefreshRates = listOf(
                60f,
                90f,
                120f,
                144f,
            ),
        )
        val arrCapabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = arrSnapshot)
        assertEquals(
            144,
            arrCapabilities.maxSupportedHz,
        )
        assertTrue(DisplayRefreshRate.HZ_144 in arrCapabilities.supportedRates)
    }

    @Test
    fun multiResolutionDisplaySelectsModeMatchingActiveResolutionOnly() {
        val qhd60 = DisplayModeDescriptor(
            modeId = 1,
            physicalWidth = 1440,
            physicalHeight = 3200,
            refreshRate = 60.0f,
        )
        val fhd60 = DisplayModeDescriptor(
            modeId = 2,
            physicalWidth = 1080,
            physicalHeight = 2400,
            refreshRate = 60.0f,
        )
        val fhd120 = DisplayModeDescriptor(
            modeId = 3,
            physicalWidth = 1080,
            physicalHeight = 2400,
            refreshRate = 120.0f,
        )
        val allModes = listOf(
            qhd60,
            fhd60,
            fhd120,
        )

        val qhdSnapshot = DisplaySnapshot(
            activeMode = qhd60,
            supportedModes = allModes,
        )
        val qhdCapabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = qhdSnapshot)
        assertEquals(
            60,
            qhdCapabilities.maxSupportedHz,
        )
        assertFalse(DisplayRefreshRate.HZ_120 in qhdCapabilities.supportedRates)

        val fhdSnapshot = DisplaySnapshot(
            activeMode = fhd60,
            supportedModes = allModes,
        )
        val fhdRequest = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = fhdSnapshot,
            target = DisplayRefreshRate.HZ_120,
        )
        assertEquals(
            3,
            fhdRequest.preferredDisplayModeId,
        )
    }

    @Test
    fun oneFortyFourHzPanelSupportsAllOptionsAndAutoResetsRequest() {
        val modes = listOf(
            DisplayModeDescriptor(
                modeId = 1,
                physicalWidth = 1220,
                physicalHeight = 2712,
                refreshRate = 60.0f,
            ),
            DisplayModeDescriptor(
                modeId = 2,
                physicalWidth = 1220,
                physicalHeight = 2712,
                refreshRate = 90.0f,
            ),
            DisplayModeDescriptor(
                modeId = 3,
                physicalWidth = 1220,
                physicalHeight = 2712,
                refreshRate = 120.0f,
            ),
            DisplayModeDescriptor(
                modeId = 4,
                physicalWidth = 1220,
                physicalHeight = 2712,
                refreshRate = 143.92f,
            ),
        )
        val snapshot = DisplaySnapshot(
            activeMode = modes.first(),
            supportedModes = modes,
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            144,
            capabilities.maxSupportedHz,
        )
        assertEquals(
            DisplayRefreshRate.entries.toSet(),
            capabilities.supportedRates,
        )
        val request144 = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = snapshot,
            target = DisplayRefreshRate.HZ_144,
        )
        assertEquals(
            4,
            request144.preferredDisplayModeId,
        )
        assertFalse(request144.powerSavingsBalanced)

        val autoRequest = DisplayRefreshRateManager.resolveWindowRequest(
            snapshot = snapshot,
            target = DisplayRefreshRate.AUTO,
        )
        assertEquals(
            WindowRefreshRateRequest(
                preferredDisplayModeId = 0,
                preferredRefreshRate = 0f,
                powerSavingsBalanced = true,
            ),
            autoRequest,
        )
    }

    @Test
    fun emptyModesFallsBackSafelyToDisplayRefreshRate() {
        val snapshot = DisplaySnapshot(
            activeMode = null,
            supportedModes = emptyList(),
            fallbackRefreshRate = 60.0f,
        )

        val capabilities = DisplayRefreshRateManager.detectCapabilities(snapshot = snapshot)

        assertEquals(
            60,
            capabilities.maxSupportedHz,
        )
        assertEquals(
            setOf(
                DisplayRefreshRate.AUTO,
                DisplayRefreshRate.HZ_60,
            ),
            capabilities.supportedRates,
        )
    }
}
