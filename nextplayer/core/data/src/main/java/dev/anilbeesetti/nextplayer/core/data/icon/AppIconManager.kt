package dev.anilbeesetti.nextplayer.core.data.icon

import android.graphics.drawable.Drawable
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle

interface AppIconManager {
    fun availableIcons(): List<AppIconStyle>
    fun activeIcon(): AppIconStyle
    fun applyIcon(style: AppIconStyle): Boolean
    fun previewDrawable(style: AppIconStyle): Drawable?
}
