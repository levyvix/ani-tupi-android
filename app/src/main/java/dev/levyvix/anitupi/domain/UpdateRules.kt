package dev.levyvix.anitupi.domain

/** Pure release/update version comparison rules shared by the in-app updater and tests. */
object UpdateRules {
    private val buildRegex = Regex("-build\\.(\\d+)$")

    private fun compareSemver(
        a: String,
        b: String,
    ): Int {
        val left = a.split('.').map { it.toIntOrNull() ?: 0 }
        val right = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(left.size, right.size)) {
            val diff = (left.getOrNull(i) ?: 0) - (right.getOrNull(i) ?: 0)
            if (diff != 0) return diff
        }
        return 0
    }

    /** True when [remoteTag] (e.g. `v0.1.0-build.12`) is newer than [localVersion]. */
    fun isNewer(
        remoteTag: String,
        localVersion: String,
    ): Boolean {
        val remote = remoteTag.removePrefix("v").trim()
        val local = localVersion.removePrefix("v").trim()
        if (remote == local) return false
        val remoteBuild =
            buildRegex
                .find(remote)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull()
        val localBuild =
            buildRegex
                .find(local)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull()
        val remoteBase = remote.substringBefore("-")
        val localBase = local.substringBefore("-")
        val semverDiff = compareSemver(remoteBase, localBase)
        if (semverDiff != 0) return semverDiff > 0
        // Same base version: a local dev build without build number counts as 0.
        return (remoteBuild ?: 0) > (localBuild ?: 0)
    }
}
