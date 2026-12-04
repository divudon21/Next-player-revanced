package dev.anilbeesetti.nextplayer.core.data.update

import android.content.Context
import android.os.Build
import dev.anilbeesetti.nextplayer.core.model.InstalledAppVersion
import org.koin.core.annotation.Single

interface InstalledAppInfoProvider {
    fun getInstalledVersion(): InstalledAppVersion
    fun supportedAbis(): List<String>
}

@Single
class AndroidInstalledAppInfoProvider(private val context: Context) : InstalledAppInfoProvider {

    override fun getInstalledVersion(): InstalledAppVersion {
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            0,
        )

        @Suppress("DEPRECATION")
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            packageInfo.versionCode.toLong()
        }
        val versionName = packageInfo.versionName ?: "0.0.0"

        return InstalledAppVersion(
            versionName = versionName,
            versionCode = versionCode,
        )
    }

    override fun supportedAbis(): List<String> = Build.SUPPORTED_ABIS.toList()
}
