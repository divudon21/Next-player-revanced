package dev.anilbeesetti.nextplayer.core.model

data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
    val buildNumber: Long? = null,
    val raw: String,
) : Comparable<AppVersion> {

    val isPreRelease: Boolean
        get() = !preRelease.isNullOrBlank()

    val formatted: String
        get() = buildString {
            append(major)
            append('.')
            append(minor)
            append('.')
            append(patch)
            if (!preRelease.isNullOrBlank()) {
                append('-')
                append(preRelease)
            }
        }

    override fun compareTo(other: AppVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val preCompare = comparePreRelease(
            left = preRelease,
            right = other.preRelease,
        )
        if (preCompare != 0) return preCompare

        if (buildNumber != null && other.buildNumber != null) {
            return buildNumber.compareTo(other.buildNumber)
        }
        return 0
    }

    companion object {
        private val VERSION_PATTERN = Regex(
            pattern =
                """^(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+([0-9A-Za-z.-]+))?$""",
        )
        private val TOKEN_SPLIT_PATTERN = Regex(pattern = """(?<=\D)(?=\d)|(?<=\d)(?=\D)""")

        fun parse(raw: String): AppVersion? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val candidate = trimmed
                .substringAfterLast(delimiter = ' ')
                .removePrefix(prefix = "v")
                .removePrefix(prefix = "V")
                .trim()

            val match = VERSION_PATTERN.matchEntire(input = candidate) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].ifEmpty { "0" }.toIntOrNull() ?: return null
            val patch = match.groupValues[3].ifEmpty { "0" }.toIntOrNull() ?: return null
            val preRelease = match.groupValues[4].takeIf { it.isNotBlank() }
            val buildMetadata = match.groupValues[5].takeIf { it.isNotBlank() }
            val buildNumber = buildMetadata
                ?.split('.')
                ?.firstOrNull()
                ?.toLongOrNull()

            return AppVersion(
                major = major,
                minor = minor,
                patch = patch,
                preRelease = preRelease,
                buildNumber = buildNumber,
                raw = trimmed,
            )
        }

        private fun comparePreRelease(left: String?, right: String?): Int {
            if (left.isNullOrBlank() && right.isNullOrBlank()) return 0
            if (left.isNullOrBlank()) return 1
            if (right.isNullOrBlank()) return -1

            val leftParts = left.split('.')
            val rightParts = right.split('.')
            val maxLen = maxOf(
                leftParts.size,
                rightParts.size,
            )

            for (i in 0 until maxLen) {
                val a = leftParts.getOrNull(index = i) ?: return -1
                val b = rightParts.getOrNull(index = i) ?: return 1
                val cmp = compareIdentifier(
                    left = a,
                    right = b,
                )
                if (cmp != 0) return cmp
            }
            return 0
        }

        private fun compareIdentifier(left: String, right: String): Int {
            val leftNum = left.toLongOrNull()
            val rightNum = right.toLongOrNull()
            if (leftNum != null && rightNum != null) {
                return leftNum.compareTo(rightNum)
            }
            if (leftNum != null) return -1
            if (rightNum != null) return 1

            val leftTokens = TOKEN_SPLIT_PATTERN.split(input = left)
            val rightTokens = TOKEN_SPLIT_PATTERN.split(input = right)
            val maxTokens = maxOf(
                leftTokens.size,
                rightTokens.size,
            )
            for (i in 0 until maxTokens) {
                val lt = leftTokens.getOrNull(index = i) ?: return -1
                val rt = rightTokens.getOrNull(index = i) ?: return 1
                val ln = lt.toLongOrNull()
                val rn = rt.toLongOrNull()
                val cmp = when {
                    ln != null && rn != null -> ln.compareTo(rn)

                    else -> lt.compareTo(
                        other = rt,
                        ignoreCase = true,
                    )
                }
                if (cmp != 0) return cmp
            }
            return 0
        }
    }
}

data class InstalledAppVersion(
    val versionName: String,
    val versionCode: Long,
    val parsedVersion: AppVersion? = AppVersion.parse(raw = versionName),
) {
    val displayLabel: String
        get() = "$versionName (build $versionCode)"

    fun isOlderThan(remoteVersion: AppVersion): Boolean {
        val current = parsedVersion
        if (current != null) {
            val cmp = remoteVersion.compareTo(current)
            if (cmp != 0) return cmp > 0
            val remoteBuild = remoteVersion.buildNumber
            if (remoteBuild != null) return remoteBuild > versionCode
            return false
        }
        val normalizedCurrent = versionName.trim()
            .removePrefix(prefix = "v")
            .removePrefix(prefix = "V")
        val normalizedRemote = remoteVersion.formatted
        return normalizedRemote != normalizedCurrent
    }
}

data class AppUpdateRelease(
    val tagName: String,
    val name: String,
    val version: AppVersion,
    val isPreRelease: Boolean,
    val releaseNotes: String,
    val releaseUrl: String,
    val downloadUrl: String,
    val publishedAt: String,
)

sealed interface UpdateCheckResult {
    val installedVersion: InstalledAppVersion

    data class UpToDate(
        override val installedVersion: InstalledAppVersion,
        val latestVersion: AppVersion? = null,
    ) : UpdateCheckResult

    data class UpdateAvailable(
        override val installedVersion: InstalledAppVersion,
        val release: AppUpdateRelease,
    ) : UpdateCheckResult

    data class Error(override val installedVersion: InstalledAppVersion, val message: String) :
        UpdateCheckResult
}
