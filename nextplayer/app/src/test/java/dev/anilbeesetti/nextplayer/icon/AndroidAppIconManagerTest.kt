package dev.anilbeesetti.nextplayer.icon

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidAppIconManagerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = AndroidAppIconManager(context = context)

    @Test
    fun reportsDefaultIconAsAvailableActiveAndRenderable() {
        assertEquals(
            listOf(AppIconStyle.DEFAULT),
            manager.availableIcons(),
        )
        assertEquals(
            AppIconStyle.DEFAULT,
            manager.activeIcon(),
        )
        assertTrue(manager.applyIcon(style = AppIconStyle.DEFAULT))
        assertNotNull(manager.previewDrawable(style = AppIconStyle.DEFAULT))
    }
}
