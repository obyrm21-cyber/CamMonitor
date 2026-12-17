package com.a0soft.gphone.camonitor.data.update

/**
 * Semantic version representation and comparison.
 * Independent of Android SDK so it can be tested with standard JVM unit tests.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String? = null
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (this.major != other.major) return this.major.compareTo(other.major)
        if (this.minor != other.minor) return this.minor.compareTo(other.minor)
        if (this.patch != other.patch) return this.patch.compareTo(other.patch)
        
        // Stable release (null prerelease) is considered newer than a prerelease version.
        val thisPrerelease = this.prerelease
        val otherPrerelease = other.prerelease
        if (thisPrerelease == null && otherPrerelease != null) return 1
        if (thisPrerelease != null && otherPrerelease == null) return -1
        if (thisPrerelease == null || otherPrerelease == null) return 0

        return comparePrereleaseIdentifiers(thisPrerelease, otherPrerelease)
    }

    private fun comparePrereleaseIdentifiers(left: String, right: String): Int {
        val leftParts = left.split('.')
        val rightParts = right.split('.')
        for (index in 0 until minOf(leftParts.size, rightParts.size)) {
            val leftPart = leftParts[index]
            val rightPart = rightParts[index]
            val leftIsNumeric = leftPart.all { it in '0'..'9' }
            val rightIsNumeric = rightPart.all { it in '0'..'9' }
            val comparison = when {
                leftIsNumeric && rightIsNumeric -> compareNumericIdentifiers(leftPart, rightPart)
                leftIsNumeric -> -1
                rightIsNumeric -> 1
                else -> compareTextIdentifiers(leftPart, rightPart)
            }
            if (comparison != 0) return comparison
        }
        return leftParts.size.compareTo(rightParts.size)
    }

    private fun compareTextIdentifiers(left: String, right: String): Int {
        val leftMatch = NUMERIC_SUFFIX_REGEX.matchEntire(left)
        val rightMatch = NUMERIC_SUFFIX_REGEX.matchEntire(right)
        if (leftMatch != null && rightMatch != null && leftMatch.groupValues[1] == rightMatch.groupValues[1]) {
            return compareNumericIdentifiers(leftMatch.groupValues[2], rightMatch.groupValues[2])
        }
        return left.compareTo(right)
    }

    private fun compareNumericIdentifiers(left: String, right: String): Int {
        val normalizedLeft = left.trimStart('0').ifEmpty { "0" }
        val normalizedRight = right.trimStart('0').ifEmpty { "0" }
        return normalizedLeft.length.compareTo(normalizedRight.length)
            .takeIf { it != 0 } ?: normalizedLeft.compareTo(normalizedRight)
    }

    companion object {
        private val NUMERIC_SUFFIX_REGEX = Regex("""^(.*?)(\d+)$""")
        private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?""", RegexOption.IGNORE_CASE)

        fun parse(raw: String): SemVer? {
            val clean = raw.trim()
            val match = SEMVER_REGEX.find(clean) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            val prerelease = match.groupValues.getOrNull(4)?.takeIf { it.isNotEmpty() }
            return SemVer(major, minor, patch, prerelease)
        }
    }
}
