package io.github.newtonh725.irismobile

import io.github.newtonh725.irismobile.updater.GitHubUpdater
import io.github.newtonh725.irismobile.updater.ReleaseAsset
import io.github.newtonh725.irismobile.updater.SemVer
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GitHubUpdaterTest {
    @Test
    fun semVerParsingAndComparisonWorksCorrectly() {
        assertEquals(SemVer(1, 0, 0), GitHubUpdater.parseSemVer("v1.0.0"))
        assertEquals(SemVer(1, 2, 0), GitHubUpdater.parseSemVer("V1.2"))
        assertEquals(SemVer(2, 1, 3), GitHubUpdater.parseSemVer("2.1.3-rc1+build4"))
        assertNull(GitHubUpdater.parseSemVer("invalid"))
        assertNull(GitHubUpdater.parseSemVer("1"))

        assertTrue(GitHubUpdater.isRemoteNewer("1.0.0", "v1.0.1"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.0.9", "1.1.0"))
        assertTrue(GitHubUpdater.isRemoteNewer("1.9.9", "2.0.0"))
        assertFalse(GitHubUpdater.isRemoteNewer("1.0.0", "v1.0.0"))
        assertFalse(GitHubUpdater.isRemoteNewer("1.2.0", "v1.1.9"))
    }

    @Test
    fun sha256ParserRejectsInvalidFormatsAndNormalizesValidHex() {
        val validUpper = "A".repeat(64)
        assertEquals("a".repeat(64), GitHubUpdater.parseSha256File("$validUpper  iris-mobile-1.0.2-release.apk\n"))
        assertNull(GitHubUpdater.parseSha256File("abc123  iris-mobile-1.0.2-release.apk"))
        assertNull(GitHubUpdater.parseSha256File("z".repeat(64)))
        assertNull(GitHubUpdater.parseSha256File(""))
    }

    @Test
    fun verifyFileSha256DetectsMatchAndMismatch() {
        val tmpFile = File.createTempFile("iris_updater_test", ".apk")
        try {
            val payload = "Iris Mobile Synthetic APK Payload v1.0.0".encodeToByteArray()
            tmpFile.writeBytes(payload)

            val expectedHex = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            assertNotNull(GitHubUpdater.computeSha256(tmpFile))
            assertTrue(GitHubUpdater.verifyFileSha256(tmpFile, expectedHex))
            assertTrue(GitHubUpdater.verifyFileSha256(tmpFile, expectedHex.uppercase()))

            // Corrupt 1 character in expected checksum -> mismatch
            val wrongHex = (if (expectedHex[0] == '0') '1' else '0') + expectedHex.substring(1)
            assertFalse(GitHubUpdater.verifyFileSha256(tmpFile, wrongHex))
            assertFalse(GitHubUpdater.verifyFileSha256(tmpFile, "not-a-sha256"))
        } finally {
            tmpFile.delete()
        }
    }

    @Test
    fun selectReleaseAssetsMatchesVersionedAndLegacyApks() {
        assertEquals("iris-mobile-1.0.2-release.apk", GitHubUpdater.expectedApkAssetName("1.0.2"))
        assertEquals("iris-mobile-1.0.2-release.apk", GitHubUpdater.expectedApkAssetName("v1.0.2"))

        val versionedAssets = listOf(
            ReleaseAsset("iris-mobile-1.0.2-debug.apk", "https://example.com/debug.apk", 10L),
            ReleaseAsset("iris-mobile-1.0.2-debug.apk.sha256", "https://example.com/debug.sha256", 90L),
            ReleaseAsset("iris-mobile-1.0.2-release.apk", "https://example.com/1.0.2.apk", 42_000L),
            ReleaseAsset("iris-mobile-1.0.2-release.apk.sha256", "https://example.com/1.0.2.sha256", 90L),
        )
        val selectedVersioned = GitHubUpdater.selectReleaseAssets(versionedAssets, "1.0.2")
        assertNotNull(selectedVersioned)
        assertEquals("iris-mobile-1.0.2-release.apk", selectedVersioned.apkName)
        assertEquals("https://example.com/1.0.2.apk", selectedVersioned.apkUrl)
        assertEquals("https://example.com/1.0.2.sha256", selectedVersioned.checksumUrl)
        assertEquals(42_000L, selectedVersioned.apkSizeBytes)

        val legacyAssets = listOf(
            ReleaseAsset("iris-mobile-release.apk", "https://example.com/legacy.apk", 40_000L),
            ReleaseAsset("iris-mobile-release.apk.sha256", "https://example.com/legacy.sha256", 90L),
        )
        val selectedLegacy = GitHubUpdater.selectReleaseAssets(legacyAssets, "1.0.1")
        assertNotNull(selectedLegacy)
        assertEquals("iris-mobile-release.apk", selectedLegacy.apkName)

        val missingSha = listOf(
            ReleaseAsset("iris-mobile-1.0.2-release.apk", "https://example.com/1.0.2.apk", 42_000L),
        )
        assertNull(GitHubUpdater.selectReleaseAssets(missingSha, "1.0.2"))
    }

    @Test
    fun isAllowedDownloadUrlAcceptsOnlyOfficialGitHubHttpsHosts() {
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://api.github.com/repos/NewtonH725/iris-mobile/releases/latest"))
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://github.com/NewtonH725/iris-mobile/releases/download/v1.5.0/iris-mobile-1.5.0-release.apk"))
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset-2e65be/123"))
        assertTrue(GitHubUpdater.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/asset"))

        assertFalse(GitHubUpdater.isAllowedDownloadUrl("http://github.com/NewtonH725/iris-mobile"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("https://github.com.evil.com/payload.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("https://evil.com/payload.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("https://github.com@evil.com/payload.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl("file:///sdcard/payload.apk"))
        assertFalse(GitHubUpdater.isAllowedDownloadUrl(""))
    }
}
