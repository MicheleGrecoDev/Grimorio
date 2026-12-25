package com.grimorio.core.updater

/**
 * Semantic Versioning 2.0 parser & comparator (`vX.Y.Z[-prerelease][+build]`).
 *
 * - Strips leading `v`/`V` and local Gradle build-type suffixes (`-debug`) before comparison.
 * - Follows SemVer 2.0 pre-release precedence: a stable release (`1.0.0`) is strictly newer
 *   than a pre-release of the same triple (`1.0.0-mvp`, `1.0.0-rc.1`).
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        // Both stable
        if (preRelease == null && other.preRelease == null) return 0
        // Stable > Pre-release
        if (preRelease == null) return 1
        if (other.preRelease == null) return -1

        val thisParts = preRelease.split('.', '-')
        val otherParts = other.preRelease.split('.', '-')
        val maxLen = maxOf(thisParts.size, otherParts.size)
        for (i in 0 until maxLen) {
            val a = thisParts.getOrNull(i) ?: return -1
            val b = otherParts.getOrNull(i) ?: return 1
            val aNum = a.toIntOrNull()
            val bNum = b.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1 // Numeric identifiers have lower precedence than alphanumeric
                bNum != null -> 1
                else -> a.compareTo(b, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    override fun toString(): String = buildString {
        append(major).append('.').append(minor).append('.').append(patch)
        if (!preRelease.isNullOrBlank()) append('-').append(preRelease)
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            """^[vV]?(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""",
        )

        fun parseOrNull(raw: String): SemanticVersion? {
            val cleaned = raw.trim()
                .removeSuffix("-debug")
                .removeSuffix(".debug")
            val match = SEMVER_REGEX.matchEntire(cleaned) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val pre = match.groupValues[4].takeIf { it.isNotBlank() }
            return SemanticVersion(major, minor, patch, pre)
        }
    }
}
