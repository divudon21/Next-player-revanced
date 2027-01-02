package dev.anilbeesetti.nextplayer.core.data.repository.fake

import android.graphics.drawable.Drawable
import dev.anilbeesetti.nextplayer.core.data.icon.AppIconManager
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle

class FakeAppIconManager(
    var currentIcon: AppIconStyle = AppIconStyle.DEFAULT,
    var supportedIcons: List<AppIconStyle> = AppIconStyle.entries,
    var applyResult: Boolean = true,
) : AppIconManager {

    val appliedIcons = mutableListOf<AppIconStyle>()

    override fun availableIcons(): List<AppIconStyle> = supportedIcons

    override fun activeIcon(): AppIconStyle = currentIcon

    override fun applyIcon(style: AppIconStyle): Boolean {
        appliedIcons.add(style)
        if (applyResult) {
            currentIcon = style
        }
        return applyResult
    }

    override fun previewDrawable(style: AppIconStyle): Drawable? = null
}
