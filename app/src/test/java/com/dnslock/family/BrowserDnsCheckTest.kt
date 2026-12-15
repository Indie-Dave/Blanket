package com.dnslock.family

import com.dnslock.family.HardDnsBlockManager.BrowserResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserDnsCheckTest {

    private fun page(connected: String, dot: String, doh: String) = listOf(
        "Debug Information",
        "Connected to 1.1.1.1", connected,
        "Using DNS over TLS (DoT)", dot,
        "Using DNS over HTTPS (DoH)", doh,
        "AS Name"
    )

    @Test
    fun systemPrivateDnsPasses() {
        assertEquals(BrowserResult.PASSED, BrowserDnsCheck.evaluatePage(page("Yes", "Yes", "No"), true))
    }

    @Test
    fun ownSecureDnsBypasses() {
        assertEquals(BrowserResult.BYPASSING, BrowserDnsCheck.evaluatePage(page("Yes", "No", "Yes"), true))
    }

    @Test
    fun otherResolverBypassesOnlyWhenSystemPathIsDetectable() {
        assertEquals(BrowserResult.BYPASSING, BrowserDnsCheck.evaluatePage(page("No", "No", "No"), true))
        assertEquals(BrowserResult.UNVERIFIED, BrowserDnsCheck.evaluatePage(page("No", "No", "No"), false))
    }

    @Test
    fun waitsUntilAllLookupsFinished() {
        assertNull(BrowserDnsCheck.evaluatePage(page("Yes", "Yes", ""), true))
        assertNull(BrowserDnsCheck.evaluatePage(page("Yes", "❌ Unable to check...", "No"), true))
        assertNull(BrowserDnsCheck.evaluatePage(listOf("Loading"), true))
    }

    @Test
    fun readsRowsExposedAsOneNode() {
        val texts = listOf(
            "Connected to 1.1.1.1 Yes",
            "Using DNS over TLS (DoT) Yes",
            "Using DNS over HTTPS (DoH) No"
        )
        assertEquals(BrowserResult.PASSED, BrowserDnsCheck.evaluatePage(texts, true))
    }

    @Test
    fun nonCloudflareFilterExpectsOtherResolver() {
        assertEquals(BrowserResult.PASSED, BrowserDnsCheck.evaluatePage(page("No", "No", "No"), false, filterIsCloudflare = false))
        assertEquals(BrowserResult.BYPASSING, BrowserDnsCheck.evaluatePage(page("Yes", "Yes", "No"), false, filterIsCloudflare = false))
        assertEquals(BrowserResult.BYPASSING, BrowserDnsCheck.evaluatePage(page("Yes", "No", "Yes"), false, filterIsCloudflare = false))
    }
}
