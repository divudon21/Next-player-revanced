package dev.anilbeesetti.nextplayer.icon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import dev.anilbeesetti.nextplayer.MainActivity
import dev.anilbeesetti.nextplayer.R
import dev.anilbeesetti.nextplayer.core.data.icon.AppIconManager
import dev.anilbeesetti.nextplayer.core.model.AppIconStyle

class AndroidAppIconManager(private val context: Context) : AppIconManager {

    override fun availableIcons(): List<AppIconStyle> = AppIconStyle.entries

    override fun activeIcon(): AppIconStyle {
        val entries = AppIconStyle.entries
        if (entries.size <= 1) return AppIconStyle.DEFAULT

        val pm = context.packageManager
        for (style in entries) {
            val component = aliasComponentName(style = style)
            val exists = componentExists(
                pm = pm,
                component = component,
            )
            if (!exists) continue
            val state = pm.getComponentEnabledSetting(component)
            val isEnabled = state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            val isDefaultFallback =
                state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT &&
                    style == AppIconStyle.DEFAULT
            if (isEnabled || isDefaultFallback) {
                return style
            }
        }
        return AppIconStyle.DEFAULT
    }

    override fun applyIcon(style: AppIconStyle): Boolean {
        val entries = availableIcons()
        if (style !in entries) return false
        if (entries.size <= 1) return true

        val pm = context.packageManager
        val targetComponent = aliasComponentName(style = style)
        val hasTarget = componentExists(
            pm = pm,
            component = targetComponent,
        )
        if (!hasTarget) return false

        // Enable target alias first, then reset non-target aliases so one entry always exists.
        pm.setComponentEnabledSetting(
            targetComponent,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        entries.filter { it != style }.forEach { other ->
            val otherComponent = aliasComponentName(style = other)
            val hasOther = componentExists(
                pm = pm,
                component = otherComponent,
            )
            if (hasOther) {
                val resetState = if (other == AppIconStyle.DEFAULT) {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                }
                pm.setComponentEnabledSetting(
                    otherComponent,
                    resetState,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        return true
    }

    override fun previewDrawable(style: AppIconStyle): Drawable? = ContextCompat.getDrawable(
        context,
        drawableResFor(style = style),
    )

    @DrawableRes
    private fun drawableResFor(style: AppIconStyle): Int = when (style) {
        AppIconStyle.DEFAULT -> R.mipmap.ic_launcher
    }

    private fun aliasComponentName(style: AppIconStyle): ComponentName {
        val namespace = MainActivity::class.java.packageName
        val className = when (style) {
            AppIconStyle.DEFAULT -> "$namespace.MainActivityDefaultIcon"
        }
        return ComponentName(
            context.packageName,
            className,
        )
    }

    private fun componentExists(pm: PackageManager, component: ComponentName): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getActivityInfo(
                component,
                PackageManager.ComponentInfoFlags.of(
                    PackageManager.MATCH_DISABLED_COMPONENTS.toLong(),
                ),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getActivityInfo(
                component,
                PackageManager.MATCH_DISABLED_COMPONENTS,
            )
        }
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }
}
