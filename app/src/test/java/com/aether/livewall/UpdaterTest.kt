package com.aether.livewall

import com.aether.livewall.update.Updater
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterTest {

    private val sha = "0123456789abcdef".repeat(4)

    private fun release(
        tag: String = "v1.2.0",
        name: String = "Aether-1.2.0.apk",
        size: Long = 3_000_000L,
        digest: String? = "sha256:$sha"
    ) = JSONObject(
        """
        {"tag_name": "$tag", "assets": [
            {"name": "notes.txt", "size": 10, "digest": "sha256:$sha"},
            {"name": "$name", "size": $size, "digest": ${digest?.let { "\"$it\"" }},
             "browser_download_url": "https://example.com/elsewhere.apk"}
        ]}
        """
    )

    @Test
    fun readsTheApkFromTheLatestRelease() {
        val offer = Updater.parseRelease(release(digest = "sha256:${sha.uppercase()}"))!!
        assertEquals("1.2.0", offer.version)
        assertEquals("Aether-1.2.0.apk", offer.file)
        assertEquals(3_000_000L, offer.size)
        assertEquals(sha, offer.sha256)
        // Always this project's own release, whatever address the answer carries.
        assertEquals(
            "https://github.com/bmanzzs/aether-wallpaper/releases/download/v1.2.0/Aether-1.2.0.apk",
            offer.url
        )
    }

    @Test
    fun ignoresReleasesThatCannotBeVerified() {
        assertNull(Updater.parseRelease(JSONObject("{}")))
        assertNull(Updater.parseRelease(release(tag = "nightly")))
        assertNull(Updater.parseRelease(release(tag = "v1.2.0/../../x")))
        assertNull(Updater.parseRelease(release(name = "Aether-1.1.0.apk")))
        assertNull(Updater.parseRelease(release(size = 0L)))
        assertNull(Updater.parseRelease(release(digest = null)))
        assertNull(Updater.parseRelease(release(digest = "md5:$sha")))
        assertNull(Updater.parseRelease(release(digest = "sha256:abc")))
    }
}
