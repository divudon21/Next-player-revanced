package dev.anilbeesetti.nextplayer.core.data.update

import dev.anilbeesetti.nextplayer.core.model.AppUpdateRelease

interface AppUpdateNotifier {
    fun notifyUpdateAvailable(release: AppUpdateRelease)
}
