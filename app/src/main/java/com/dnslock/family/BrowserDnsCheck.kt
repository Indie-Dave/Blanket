package com.dnslock.family

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.dnslock.family.HardDnsBlockManager.BrowserResult
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Goes through the installed browsers one by one and opens Cloudflare's resolver
 * check page in each. The accessibility service reads the page ([evaluatePage])
 * and reports back through [onPageTexts].
 *
 * The page resolves unique `*.is-cf / *.is-dot / *.is-doh` hostnames with the
 * browser's own resolver, so it shows which DNS path that browser really uses:
 * - Connected yes + DoH no: the browser uses the system Private DNS (the filter).
 * - DoH yes: the browser runs its own Secure DNS and skips the system filter.
 * - Connected no: the browser resolves somewhere else entirely (own DoH / VPN).
 *
 * Before the browsers, the app runs the same is-cf lookup itself. Only if the
 * system path is detected as Cloudflare is "Connected no" treated as a bypass,
 * so a resolver quirk can't mark every browser as bypassing.
 *
 * With a non-Cloudflare filter (CleanBrowsing) the expected result flips: a browser
 * on the system Private DNS shows "Connected no", and "Connected yes" means it
 * resolves through Cloudflare itself, i.e. around the filter. Third-party DoH
 * providers other than Cloudflare can't be told apart from the system path on this
 * page; browser Secure DNS settings screens are blocked so they can't be switched on.
 */
object BrowserDnsCheck {

    const val CHECK_URL = "https://one.one.one.one/help/"
    const val EXTRA_CHECK_FINISHED = "com.dnslock.family.BROWSER_DNS_CHECK_FINISHED"

    private const val PAGE_TIMEOUT_MS = 25_000L
    private const val NEXT_BROWSER_DELAY_MS = 600L
    private const val PROBE_TIMEOUT_MS = 6_000

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val queue = ArrayDeque<String>()
    private var appContext: Context? = null
    private var returnToApp = false
    private var systemPathDetectable = false
    private var filterIsCloudflare = true

    @Volatile
    private var running = false

    /** Browser currently showing the check page, or null between browsers. */
    @Volatile
    var currentPackage: String? = null
        private set

    private val timeoutRunnable = Runnable { finishCurrent(BrowserResult.UNVERIFIED) }

    fun isRunning(): Boolean = running

    /**
     * Starts checking [packages] (all installed browsers when null). Returns how many
     * browsers will be checked; 0 means nothing was started.
     */
    fun start(context: Context, packages: List<String>? = null, returnToApp: Boolean): Int {
        if (running) return 0
        val ctx = context.applicationContext
        val browsers = packages ?: HardDnsBlockManager.installedBrowsers(ctx)
        if (browsers.isEmpty()) return 0

        running = true
        appContext = ctx
        this.returnToApp = returnToApp
        queue.clear()
        queue.addAll(browsers)
        filterIsCloudflare = DnsPolicyManager.getProvider(ctx).isCloudflare

        Thread {
            val detectable = probeSystemResolverIsCloudflare()
            handler.post {
                systemPathDetectable = detectable
                launchNext()
            }
        }.start()
        return browsers.size
    }

    fun cancel() {
        handler.removeCallbacks(timeoutRunnable)
        queue.clear()
        currentPackage = null
        running = false
    }

    /** Called by the accessibility service with the texts of the browser's window. */
    fun onPageTexts(packageName: String, texts: List<String>) {
        if (!running || packageName != currentPackage) return
        val result = evaluatePage(texts, systemPathDetectable, filterIsCloudflare) ?: return
        finishCurrent(result)
    }

    private fun finishCurrent(result: BrowserResult) {
        val pkg = currentPackage ?: return
        val ctx = appContext ?: return
        handler.removeCallbacks(timeoutRunnable)
        currentPackage = null
        HardDnsBlockManager.setBrowserResult(ctx, pkg, result)
        handler.postDelayed({ launchNext() }, NEXT_BROWSER_DELAY_MS)
    }

    private fun launchNext() {
        if (!running) return
        val ctx = appContext ?: return
        val pkg = queue.removeFirstOrNull()
        if (pkg == null) {
            running = false
            if (returnToApp) openApp(ctx)
            return
        }

        currentPackage = pkg
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(CHECK_URL)).apply {
            setPackage(pkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val launched = try {
            ctx.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
        if (launched) {
            handler.postDelayed(timeoutRunnable, PAGE_TIMEOUT_MS)
        } else {
            finishCurrent(BrowserResult.UNVERIFIED)
        }
    }

    private fun openApp(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(EXTRA_CHECK_FINISHED, true)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /** Same lookup the check page does for "Connected to 1.1.1.1", via the system resolver. */
    private fun probeSystemResolverIsCloudflare(): Boolean {
        val url = URL("https://${UUID.randomUUID()}.is-cf.help.every1dns.net/cdn-cgi/trace")
        return try {
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = PROBE_TIMEOUT_MS
                connection.readTimeout = PROBE_TIMEOUT_MS
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            false
        }
    }

    private const val LABEL_CONNECTED = "connected to 1.1.1.1"
    private const val LABEL_DOT = "using dns over tls (dot)"
    private const val LABEL_DOH = "using dns over https (doh)"

    /**
     * Reads the check page's debug table. Returns null while the page is still
     * loading or its lookups have not finished.
     */
    fun evaluatePage(
        texts: List<String>,
        systemPathDetectable: Boolean,
        filterIsCloudflare: Boolean = true
    ): BrowserResult? {
        val normalized = texts.map { it.trim().replace(Regex("\\s+"), " ").lowercase() }
        val connected = readValue(normalized, LABEL_CONNECTED) ?: return null
        // The page resolves these in order (Connected, DoT, DoH): wait for the last.
        readValue(normalized, LABEL_DOT) ?: return null
        val doh = readValue(normalized, LABEL_DOH) ?: return null

        if (!filterIsCloudflare) {
            return if (doh || connected) BrowserResult.BYPASSING else BrowserResult.PASSED
        }

        return when {
            doh -> BrowserResult.BYPASSING
            connected -> BrowserResult.PASSED
            systemPathDetectable -> BrowserResult.BYPASSING
            else -> BrowserResult.UNVERIFIED
        }
    }

    private fun readValue(texts: List<String>, label: String): Boolean? {
        for ((index, text) in texts.withIndex()) {
            if (!text.startsWith(label)) continue

            // Whole table row exposed as one node: "connected to 1.1.1.1 yes".
            parseYesNo(text.removePrefix(label))?.let { return it }

            // Label and value cells exposed as separate nodes.
            for (next in texts.drop(index + 1).take(3)) {
                if (next.isEmpty()) continue
                return parseYesNo(next)
            }
        }
        return null
    }

    private fun parseYesNo(text: String): Boolean? = when (text.trim()) {
        "yes" -> true
        "no" -> false
        else -> null
    }
}
