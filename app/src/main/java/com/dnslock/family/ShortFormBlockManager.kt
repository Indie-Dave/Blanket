package com.dnslock.family

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Optional blocks for YouTube Shorts and Instagram Reels, both in the native
 * apps and when those URLs are opened in a browser.
 */
object ShortFormBlockManager {

    enum class Kind { YOUTUBE_SHORTS, INSTAGRAM_REELS }

    private const val PREFS_NAME = "short_form_block"
    private const val KEY_YOUTUBE_SHORTS = "block_youtube_shorts"
    private const val KEY_INSTAGRAM_REELS = "block_instagram_reels"

    /** The Shorts player fills the screen; shelves, thumbnails and the miniplayer don't. */
    private const val PLAYER_MIN_SCREEN_FRACTION = 0.6f

    /** The Shorts tab only counts when it is selected in the bottom navigation bar. */
    private const val BOTTOM_NAV_MIN_TOP_FRACTION = 0.8f

    val YOUTUBE_PACKAGES = setOf(
        "com.google.android.youtube",
        "com.vanced.android.youtube",
        "app.revanced.android.youtube"
    )

    val INSTAGRAM_PACKAGES = setOf(
        "com.instagram.android",
        "com.instagram.lite"
    )

    // Views of the Shorts player itself, not of Shorts shelves or links in the feed.
    private val youtubeShortsPlayerViewIdHints = listOf(
        "reel_player_page_container",
        "reel_player_underlay",
        "reel_recycler",
        "reel_watch_fragment",
        "reel_foreground_overlay"
    )

    private val instagramReelsPlayerViewIdHints = listOf(
        "clips_viewer_view_pager",
        "clips_video_container",
        "clips_viewer_media_layout"
    )

    fun isYoutubeShortsBlocked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_YOUTUBE_SHORTS, false)

    fun setYoutubeShortsBlocked(context: Context, blocked: Boolean) {
        prefs(context).edit().putBoolean(KEY_YOUTUBE_SHORTS, blocked).apply()
    }

    fun isInstagramReelsBlocked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INSTAGRAM_REELS, false)

    fun setInstagramReelsBlocked(context: Context, blocked: Boolean) {
        prefs(context).edit().putBoolean(KEY_INSTAGRAM_REELS, blocked).apply()
    }

    fun isAnyEnabled(context: Context): Boolean =
        isYoutubeShortsBlocked(context) || isInstagramReelsBlocked(context)

    fun isYoutubePackage(packageName: String): Boolean = packageName in YOUTUBE_PACKAGES

    fun isInstagramPackage(packageName: String): Boolean = packageName in INSTAGRAM_PACKAGES

    /** True when the URL itself is a Shorts page (host is YouTube, path is /shorts). */
    fun urlLooksLikeYoutubeShorts(value: String): Boolean {
        val (host, path) = splitUrl(value) ?: return false
        val isYoutubeHost = host == "youtube.com" || host.endsWith(".youtube.com")
        return isYoutubeHost && (path == "/shorts" || path.startsWith("/shorts/"))
    }

    /** True when the URL itself is a Reels page (host is Instagram, path is /reel(s)). */
    fun urlLooksLikeInstagramReels(value: String): Boolean {
        val (host, path) = splitUrl(value) ?: return false
        val isInstagramHost = host == "instagram.com" || host.endsWith(".instagram.com")
        return isInstagramHost && (path == "/reels" || path.startsWith("/reels/") ||
            path.startsWith("/reel/"))
    }

    /**
     * Checks the browser's address-bar text, i.e. the page that is actually loaded.
     * Links to Shorts/Reels shown inside a page are never passed here.
     */
    fun detectInAddressBar(
        addressBarTexts: Collection<String>,
        youtubeEnabled: Boolean,
        instagramEnabled: Boolean
    ): Kind? {
        if (youtubeEnabled && addressBarTexts.any { urlLooksLikeYoutubeShorts(it) }) {
            return Kind.YOUTUBE_SHORTS
        }
        if (instagramEnabled && addressBarTexts.any { urlLooksLikeInstagramReels(it) }) {
            return Kind.INSTAGRAM_REELS
        }
        return null
    }

    /**
     * Looks for the on-screen Shorts/Reels player in the native app. Text that
     * merely links to a Short (descriptions, comments, shelves) is ignored.
     */
    fun detectInApp(
        root: AccessibilityNodeInfo?,
        packageName: String,
        youtubeEnabled: Boolean,
        instagramEnabled: Boolean,
        screenWidth: Int,
        screenHeight: Int
    ): Kind? {
        if (root == null) return null

        val scanYoutube = youtubeEnabled && isYoutubePackage(packageName)
        val scanInstagram = instagramEnabled && isInstagramPackage(packageName)
        if (!scanYoutube && !scanInstagram) return null

        return scanNode(
            node = root,
            youtubeEnabled = scanYoutube,
            instagramEnabled = scanInstagram,
            screenWidth = screenWidth.coerceAtLeast(1),
            screenHeight = screenHeight.coerceAtLeast(1),
            depth = 0
        )
    }

    private fun scanNode(
        node: AccessibilityNodeInfo?,
        youtubeEnabled: Boolean,
        instagramEnabled: Boolean,
        screenWidth: Int,
        screenHeight: Int,
        depth: Int
    ): Kind? {
        if (node == null || depth > 22) return null
        // Fragments kept in the back stack stay in the tree but aren't on screen.
        if (!node.isVisibleToUser) return null

        val viewId = node.viewIdResourceName.orEmpty()
        val text = node.text?.toString()?.trim().orEmpty()
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        val selected = node.isSelected

        if (youtubeEnabled) {
            if (youtubeShortsPlayerViewIdHints.any { viewIdMatches(viewId, it) } &&
                coversScreen(node, screenWidth, screenHeight)
            ) {
                return Kind.YOUTUBE_SHORTS
            }
            if (selected && isShortsTabLabel(text, desc) && isInBottomNav(node, screenHeight)) {
                return Kind.YOUTUBE_SHORTS
            }
        }

        if (instagramEnabled) {
            if (instagramReelsPlayerViewIdHints.any { viewIdMatches(viewId, it) }) {
                return Kind.INSTAGRAM_REELS
            }
            if (selected && isReelsTabLabel(text, desc)) {
                return Kind.INSTAGRAM_REELS
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = scanNode(
                child, youtubeEnabled, instagramEnabled, screenWidth, screenHeight, depth + 1
            )
            child.recycle()
            if (found != null) return found
        }
        return null
    }

    private fun viewIdMatches(viewId: String, hint: String): Boolean =
        viewId.endsWith(hint) || viewId.contains("/$hint")

    private fun coversScreen(node: AccessibilityNodeInfo, screenWidth: Int, screenHeight: Int): Boolean {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        return bounds.width() >= screenWidth * PLAYER_MIN_SCREEN_FRACTION &&
            bounds.height() >= screenHeight * PLAYER_MIN_SCREEN_FRACTION
    }

    private fun isInBottomNav(node: AccessibilityNodeInfo, screenHeight: Int): Boolean {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        return bounds.top >= screenHeight * BOTTOM_NAV_MIN_TOP_FRACTION
    }

    /** Splits URL-like text into a lowercase host (without "www."/"m.") and path. */
    private fun splitUrl(value: String): Pair<String, String>? {
        var v = value.trim().lowercase()
        if (v.isEmpty() || v.contains(' ')) return null

        val schemeIndex = v.indexOf("://")
        if (schemeIndex >= 0) v = v.substring(schemeIndex + 3)

        val hostEnd = v.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val host = (if (hostEnd >= 0) v.substring(0, hostEnd) else v)
            .substringBefore(':')
            .removePrefix("www.")
            .removePrefix("m.")
            .trim('.')
        if (host.isEmpty()) return null

        val path = if (hostEnd >= 0 && v[hostEnd] == '/') {
            v.substring(hostEnd).substringBefore('?').substringBefore('#').trimEnd('/')
        } else {
            ""
        }
        return host to path
    }

    private fun isShortsTabLabel(text: String, desc: String): Boolean {
        val labels = listOf(text, desc).map { it.lowercase() }
        return labels.any { it == "shorts" || it == "short" || it.contains("shorts tab") }
    }

    private fun isReelsTabLabel(text: String, desc: String): Boolean {
        val labels = listOf(text, desc).map { it.lowercase() }
        return labels.any {
            it == "reels" || it == "reel" || it == "clips" ||
                it.contains("reels tab") || it.contains("reel tab")
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
