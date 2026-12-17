package com.a0soft.gphone.camonitor.update

import com.a0soft.gphone.camonitor.config.AppConfig
import com.a0soft.gphone.camonitor.data.update.ReleaseCheckResult
import com.a0soft.gphone.camonitor.data.update.ReleaseChecker
import com.a0soft.gphone.camonitor.data.update.ReleaseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream

class ReleaseCheckerTest {

    private val sampleJson = """
        {
          "tag_name": "v2.0.0",
          "name": "CamMonitor v2.0.0",
          "html_url": "https://github.com/samlu/CamMonitor/releases/tag/v2.0.0",
          "body": "### Changes\n- Protocol v2 security hardening"
        }
    """.trimIndent()

    private fun nextReleaseJson(
        tag: String,
        prerelease: Boolean = true,
        assetName: String = "Camonitor-next-$tag.apk"
    ): String {
        val repoBase = "https://github.com/${AppConfig.GITHUB_OWNER}/${AppConfig.GITHUB_REPO}"
        return """
            {
              "tag_name":"$tag",
              "name":"CamMonitor .next $tag",
              "html_url":"$repoBase/releases/tag/$tag",
              "body":".next test release",
              "draft":false,
              "prerelease":$prerelease,
              "assets":[{
                "name":"$assetName",
                "browser_download_url":"$repoBase/releases/download/$tag/$assetName",
                "digest":"sha256:0123456789abcdef"
              }]
            }
        """.trimIndent()
    }

    @Test
    fun testParseValidReleaseJson() {
        val release = ReleaseChecker.parseReleaseJson(sampleJson)
        assertNotNull(release)
        assertEquals("2.0.0", release!!.versionName)
        assertEquals("v2.0.0", release.tag)
        assertEquals("CamMonitor v2.0.0", release.title)
        assertEquals("https://github.com/samlu/CamMonitor/releases/tag/v2.0.0", release.releaseUrl)
        assertTrue(release.releaseNotes.contains("Protocol v2"))
    }

    @Test
    fun testNextVariantUsesPrereleaseListingEndpoint() {
        assertEquals(
            "https://api.github.com/repos/${AppConfig.GITHUB_OWNER}/${AppConfig.GITHUB_REPO}/releases?per_page=100",
            ReleaseChecker.NEXT_GITHUB_RELEASES_API_URL
        )
        assertEquals(
            ReleaseChecker.NEXT_GITHUB_RELEASES_API_URL,
            ReleaseChecker.defaultEndpointForCurrentVariant()
        )
    }

    @Test
    fun testParseNextReleasesJsonFiltersStableAndWrongAssetThenSortsNumerically() {
        val payload = listOf(
            nextReleaseJson("v3.0.1-next10"),
            nextReleaseJson("v3.0.1", prerelease = false, assetName = "Camonitor-v3.0.1.apk"),
            nextReleaseJson("v3.0.1-next9", assetName = "Camonitor-v3.0.1-next9.apk"),
            nextReleaseJson("v3.0.1-next2")
        ).joinToString(prefix = "[", postfix = "]")

        val releases = ReleaseChecker.parseNextReleasesJson(payload)
        assertNotNull(releases)
        assertEquals(
            listOf("3.0.1-next2", "3.0.1-next10"),
            releases!!.map { it.versionName }
        )
        assertEquals(
            "https://github.com/${AppConfig.GITHUB_OWNER}/${AppConfig.GITHUB_REPO}/releases/download/v3.0.1-next10/Camonitor-next-v3.0.1-next10.apk",
            releases.last().apkDownloadUrl
        )
        assertEquals("sha256:0123456789abcdef", releases.last().apkDigest)
        assertTrue(
            ReleaseChecker.evaluateRelease(releases.first(), "2.0.16") is ReleaseCheckResult.UpdateAvailable
        )
    }

    @Test
    fun testParseNextReleasesJsonDistinguishesInvalidFromNoMatchingRelease() {
        assertNull(ReleaseChecker.parseNextReleasesJson("not json"))
        assertEquals(
            emptyList<ReleaseInfo>(),
            ReleaseChecker.parseNextReleasesJson(
                """[{"tag_name":"v3.0.1","prerelease":false,"assets":[]}]"""
            )
        )
    }

    @Test
    fun testSanitizeReleaseUrlEnforcesStrictGitHubRepoAllowlist() {
        val validUrl = "https://github.com/samlu/CamMonitor/releases/tag/v2.0.0"
        assertEquals(validUrl, ReleaseChecker.sanitizeReleaseUrl(validUrl))

        val untrustedUrls = listOf(
            "https://evil.example.com/samlu/CamMonitor/releases",
            "https://github.com.evil.com/samlu/CamMonitor/releases",
            "https://github.com/attacker/CamMonitor/releases/tag/v9.9.9",
            "https://github.com/samlu/CamMonitor/../attacker/CamMonitor/releases",
            "https://github.com/samlu/CamMonitor/%2e%2e/attacker/CamMonitor/releases",
            "https://github.com:8443/samlu/CamMonitor/releases/tag/v2.0.0",
            "http://github.com/samlu/CamMonitor/releases/tag/v2.0.0",
            "https://user:pass@github.com/samlu/CamMonitor/releases",
            "javascript:alert(1)",
            "intent://scan/#Intent;end",
            ""
        )
        for (bad in untrustedUrls) {
            assertEquals(
                "Untrusted URL must fall back to canonical releases URL: $bad",
                AppConfig.GITHUB_RELEASES_URL,
                ReleaseChecker.sanitizeReleaseUrl(bad)
            )
        }

        // Malicious html_url inside JSON is sanitized on parse
        val poisonedJson = """{"tag_name":"v2.0.1","html_url":"https://evil.example.com/apk"}"""
        val parsed = ReleaseChecker.parseReleaseJson(poisonedJson)
        assertNotNull(parsed)
        assertEquals(AppConfig.GITHUB_RELEASES_URL, parsed!!.releaseUrl)
    }

    @Test
    fun testReadBoundedUtf8RejectsOversizedPayload() {
        val small = "ok-payload"
        assertEquals(small, ReleaseChecker.readBoundedUtf8(ByteArrayInputStream(small.toByteArray()), maxBytes = 64))

        val huge = ByteArray(ReleaseChecker.MAX_RESPONSE_BYTES + 1) { 'A'.code.toByte() }
        try {
            ReleaseChecker.readBoundedUtf8(ByteArrayInputStream(huge))
            fail("Expected IllegalStateException when HTTP body exceeds 256 KB")
        } catch (_: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun testParseInvalidJsonReturnsNull() {
        assertNull(ReleaseChecker.parseReleaseJson("{ invalid json }"))
        assertNull(ReleaseChecker.parseReleaseJson("""{ "name": "Missing tag" }"""))
        assertNull(ReleaseChecker.parseReleaseJson("""{ "tag_name": "" }"""))
    }

    @Test
    fun testEvaluateReleaseWhenNewerVersionAvailable() {
        val release = ReleaseInfo(
            versionName = "2.1.0",
            tag = "v2.1.0",
            title = "v2.1.0",
            releaseUrl = "https://github.com/samlu/CamMonitor/releases/tag/v2.1.0",
            releaseNotes = "Release notes"
        )
        val result = ReleaseChecker.evaluateRelease(release, currentVersionName = "2.0.0")
        assertTrue(result is ReleaseCheckResult.UpdateAvailable)
        assertEquals("2.1.0", (result as ReleaseCheckResult.UpdateAvailable).release.versionName)
    }

    @Test
    fun testEvaluateReleaseWhenUpToDateOrOlder() {
        val same = ReleaseInfo("2.0.0", "v2.0.0", "v2.0.0", AppConfig.GITHUB_RELEASES_URL, "")
        assertEquals(ReleaseCheckResult.UpToDate, ReleaseChecker.evaluateRelease(same, currentVersionName = "2.0.0"))
        val older = ReleaseInfo("1.9.0", "v1.9.0", "v1.9.0", AppConfig.GITHUB_RELEASES_URL, "")
        assertEquals(ReleaseCheckResult.UpToDate, ReleaseChecker.evaluateRelease(older, currentVersionName = "2.0.0"))
    }
}
