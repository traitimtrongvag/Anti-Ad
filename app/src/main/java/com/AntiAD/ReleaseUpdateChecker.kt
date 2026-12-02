package com.AntiAD

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal data class GitHubRelease(
    val tagName: String,
    val url: String
)

internal object ReleaseUpdateChecker {
    private const val TAG = "ReleaseUpdateChecker"
    private const val PREFERENCES_NAME = "AntiAdPrefs"
    private const val LAST_CHECK_KEY = "LastReleaseUpdateCheck"
    private const val LAST_ATTEMPT_KEY = "LastReleaseUpdateAttempt"
    private const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L
    private const val RETRY_INTERVAL_MS = 60 * 60 * 1000L
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/traitimtrongvag/Anti-Ad/releases?per_page=1"
    private val versionPattern =
        Regex("^[vV]?(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$")

    fun checkForUpdate(
        context: Context,
        currentVersion: String,
        onUpdateAvailable: (String) -> Unit
    ) {
        val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastCheck = preferences.getLong(LAST_CHECK_KEY, 0)
        if (now - lastCheck in 0 until CHECK_INTERVAL_MS) return
        val lastAttempt = preferences.getLong(LAST_ATTEMPT_KEY, 0)
        if (now - lastAttempt in 0 until RETRY_INTERVAL_MS) return
        preferences.edit().putLong(LAST_ATTEMPT_KEY, now).apply()

        Thread({
            try {
                val release = getLatestRelease()
                preferences.edit().putLong(LAST_CHECK_KEY, System.currentTimeMillis()).apply()
                if (release != null && isNewerVersion(release.tagName, currentVersion)) {
                    Handler(Looper.getMainLooper()).post { onUpdateAvailable(release.url) }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to check for updates", e)
            }
        }, "release-update-check").apply {
            isDaemon = true
            start()
        }
    }

    private fun getLatestRelease(): GitHubRelease? {
        val connection = URL(RELEASES_API_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 5_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Anti-Ad")

        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("GitHub releases request returned HTTP ${connection.responseCode}")
            }
            val response = connection.inputStream.bufferedReader().use { it.readText() }
            val releases = JSONArray(response)
            for (index in 0 until releases.length()) {
                val release = releases.getJSONObject(index)
                if (release.optBoolean("draft") || release.isNull("published_at")) continue
                val tagName = release.optString("tag_name")
                val url = release.optString("html_url")
                if (tagName.isNotBlank() && url.isNotBlank()) {
                    return GitHubRelease(tagName, url)
                }
            }
            return null
        } finally {
            connection.disconnect()
        }
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val latestVersion = parseVersion(latest) ?: return false
        val currentVersion = parseVersion(current) ?: return false

        for (index in latestVersion.numbers.indices) {
            val comparison = latestVersion.numbers[index].compareTo(currentVersion.numbers[index])
            if (comparison != 0) return comparison > 0
        }

        val latestPrerelease = latestVersion.prerelease
        val currentPrerelease = currentVersion.prerelease
        if (latestPrerelease == null) return currentPrerelease != null
        if (currentPrerelease == null) return false

        for (index in 0 until maxOf(latestPrerelease.size, currentPrerelease.size)) {
            if (index >= latestPrerelease.size) return false
            if (index >= currentPrerelease.size) return true

            val comparison = comparePrereleaseIdentifier(
                latestPrerelease[index],
                currentPrerelease[index]
            )
            if (comparison != 0) return comparison > 0
        }
        return false
    }

    private fun parseVersion(value: String): ParsedVersion? {
        val match = versionPattern.matchEntire(value) ?: return null
        val numbers = (1..3).map { match.groupValues[it].toLongOrNull() ?: return null }
        val prerelease = match.groupValues[4].takeIf { it.isNotEmpty() }?.split(".")
        return ParsedVersion(numbers, prerelease)
    }

    private fun comparePrereleaseIdentifier(first: String, second: String): Int {
        val firstIsNumeric = first.all { it.isDigit() }
        val secondIsNumeric = second.all { it.isDigit() }
        if (firstIsNumeric && secondIsNumeric) {
            if (first.length != second.length) return first.length.compareTo(second.length)
            return first.compareTo(second)
        }
        if (firstIsNumeric != secondIsNumeric) return if (firstIsNumeric) -1 else 1
        return first.compareTo(second)
    }

    private data class ParsedVersion(
        val numbers: List<Long>,
        val prerelease: List<String>?
    )
}
