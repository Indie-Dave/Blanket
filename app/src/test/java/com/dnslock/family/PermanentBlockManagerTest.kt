package com.dnslock.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Permanent entries can't be undone, so only unambiguous domains are accepted. */
class PermanentBlockManagerTest {

    @Test
    fun acceptsFullDomainsAndUrls() {
        assertEquals("youtube.com", PermanentBlockManager.normalizeSite("https://www.YouTube.com/watch?v=1"))
        assertEquals("old.reddit.com", PermanentBlockManager.normalizeSite("old.reddit.com"))
        assertEquals("müller.de", PermanentBlockManager.normalizeSite("müller.de"))
    }

    @Test
    fun rejectsEntriesThatWouldBlockEverything() {
        for (input in listOf("com", ".com", "www", "reddit", "", "  ", "a..b")) {
            assertNull(input, PermanentBlockManager.normalizeSite(input))
        }
    }

    @Test
    fun rejectsTheRedirectTarget() {
        assertNull(PermanentBlockManager.normalizeSite("https://www.google.com"))
    }

    @Test
    fun storedDomainBlocksItsPagesAndSubdomainsOnly() {
        val blocked = setOf(PermanentBlockManager.normalizeSite("https://www.example.com/x")!!)
        fun match(text: String) = BlockedSitesManager.findMatchingDomain(blocked, text)

        assertEquals("example.com", match("example.com"))
        assertEquals("example.com", match("https://m.example.com/page?q=1"))
        assertNull(match("notexample.com"))
        assertNull(match("https://www.google.com/search?q=example.com"))
    }
}
