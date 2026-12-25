package com.grimorio.core.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterAndSemVerTest {

    @Test
    fun `semver compares stable, prerelease and v-prefixed tags accurately`() {
        val installed = SemanticVersion.parseOrNull("0.1.0-mvp-debug")
        val sameMvp = SemanticVersion.parseOrNull("v0.1.0-mvp")
        val stable010 = SemanticVersion.parseOrNull("v0.1.0")
        val rc120 = SemanticVersion.parseOrNull("v1.2.0-rc.1")
        val stable120 = SemanticVersion.parseOrNull("v1.2.0")

        assertNotNull(installed)
        assertEquals(installed, sameMvp)
        assertTrue(stable010!! > installed!!)
        assertTrue(rc120!! > stable010)
        assertTrue(stable120!! > rc120)
    }

    @Test
    fun `selectBestApkAsset prefers arm64-v8a and falls back to universal`() {
        val assets = listOf(
            GitHubAssetDto("checksums.txt", "https://example.com/sums.txt", 256),
            GitHubAssetDto("grimorio-v1.2.0-universal.apk", "https://example.com/univ.apk", 22_000_000),
            GitHubAssetDto("grimorio-v1.2.0-armeabi-v7a.apk", "https://example.com/v7a.apk", 14_000_000),
            GitHubAssetDto("grimorio-v1.2.0-arm64-v8a.apk", "https://example.com/arm64.apk", 15_500_000),
        )

        val arm64Pick = GitHubUpdaterRepository.selectBestApkAsset(
            assets = assets,
            supportedAbis = arrayOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("grimorio-v1.2.0-arm64-v8a.apk", arm64Pick?.first?.name)
        assertEquals("arm64-v8a", arm64Pick?.second)

        val x86Fallback = GitHubUpdaterRepository.selectBestApkAsset(
            assets = assets,
            supportedAbis = arrayOf("x86_64"),
        )
        assertEquals("grimorio-v1.2.0-universal.apk", x86Fallback?.first?.name)
        assertEquals("universal", x86Fallback?.second)
    }
}
