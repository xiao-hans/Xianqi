package com.xianqi.music.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JioSaavnCipherTest {
    private val sampleVector =
        "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDywEJgms1+V9O7GRSgcBlXZNjsdwqLexJU6UzNjj0z7w075h9s5H3TuRw7tS9a8Gtq"

    @Test fun decryptsRealJioSaavnTokenToHttpsSaavnCdn() {
        val url160 = JioSaavnCipher.decryptUrl(sampleVector, prefer320 = false)
        assertNotNull(url160)
        assertTrue(url160.startsWith("https://aac.saavncdn.com/"), "Unexpected URL: $url160")
        assertTrue(url160.endsWith("_160.mp4"), "Expected _160.mp4: $url160")

        val url320 = JioSaavnCipher.decryptUrl(sampleVector, prefer320 = true)
        assertNotNull(url320)
        assertTrue(url320.startsWith("https://aac.saavncdn.com/"), "Unexpected URL: $url320")
        assertTrue(url320.endsWith("_320.mp4"), "Expected _320.mp4: $url320")
    }

    @Test fun rejectsMalformedTokensAndUntrustedHosts() {
        assertNull(JioSaavnCipher.decryptUrl(""))
        assertNull(JioSaavnCipher.decryptUrl("not-base64!"))
        assertNull(JioSaavnCipher.decryptUrl("AAAA"))
        assertNull(JioSaavnCipher.decryptUrl("AAAAAAAA"))
        assertNull(JioSaavnCipher.normalizeStreamUrl("https://evil.example.com/a_96.mp4", false))
        assertNull(JioSaavnCipher.normalizeStreamUrl("https://user@aac.saavncdn.com/a_96.mp4", false))
        assertEquals(
            "https://aac.saavncdn.com/123/abc_320.mp4",
            JioSaavnCipher.normalizeStreamUrl("http://aac.saavncdn.com/123/abc_96.mp4", true),
        )
    }
}
