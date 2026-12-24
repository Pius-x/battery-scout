package com.batteryscout.app.data.update

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkDownloaderTest {
    @Test
    fun validatesEveryRedirectAndPreservesSignedQuery() {
        val base = apkUri("https://github.com/owner/repo/releases/download/v1/app.apk")
        assertEquals("github.com", apkUri("/other", base).host)
        val asset = apkUri("//release-assets.githubusercontent.com/a?sig=a%2Bb", base)
        assertEquals("sig=a%2Bb", asset.rawQuery)
        listOf(
            "http://github.com/a",
            "//github.com.example.org/a",
            "//other.githubusercontent.com/a",
            "https://github.com@other.org/a",
            "https://other.org@github.com/a",
            "https://github.com:8443/a",
            "file:///a",
            "",
        ).forEach { address ->
            assertThrows(IOException::class.java) { apkUri(address, asset) }
        }
    }

    @Test
    fun requiresStrictNumericVersionIncrease() {
        assertTrue(isNewerApkVersion("1.10", "1.9.9"))
        assertTrue(isNewerApkVersion("1.2.1", "1.2"))
        assertFalse(isNewerApkVersion("1.2", "1.2.0"))
        assertFalse(isNewerApkVersion("1.99.9", "2.0"))
        assertFalse(isNewerApkVersion("2.0-beta", "1.0"))
        assertFalse(isNewerApkVersion("2.0", null))
    }

    @Test
    fun checksDigestAndExactStreamLengthIndependently() {
        val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        fun check(size: Long, hash: String) = runBlocking {
            checkApkDigest("abc".byteInputStream(), size, hash)
        }
        check(3, sha.uppercase())
        assertThrows(IOException::class.java) { check(3, "0".repeat(64)) }
        assertThrows(IOException::class.java) { check(2, sha) }
        assertThrows(IOException::class.java) { check(4, sha) }
    }
}
