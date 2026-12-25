package com.webseitenblockierer.app

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Watches supported browsers, extracts the currently shown URL from the address
 * bar, and shows the blocking overlay when the host is on the block list and is
 * not inside an active free window.
 */
class BlockerAccessibilityService : AccessibilityService() {

    private lateinit var store: BlockStore
    private lateinit var overlay: OverlayManager

    /** Packages we treat as browsers (must match accessibility_service_config.xml). */
    private val browserPackages = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "com.brave.browser",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.opera.browser",
        "com.opera.mini.native",
        "org.mozilla.firefox",
        "com.kiwibrowser.browser",
        "com.duckduckgo.mobile.android",
        "com.vivaldi.browser",
        "com.yandex.browser"
    )

    /**
     * Apps that are blocked like a website: the app counts as its host, so
     * blocking youtube.com also blocks the YouTube app, with the same credit and
     * free window. Must also be listed in accessibility_service_config.xml.
     */
    private val appHosts = mapOf(
        "com.google.android.youtube" to "youtube.com",
        "com.instagram.android" to "instagram.com"
    )

    /** Known address-bar view ids per browser package. */
    private val urlBarIds = listOf(
        "com.android.chrome:id/url_bar",
        "com.chrome.beta:id/url_bar",
        "com.chrome.dev:id/url_bar",
        "com.chrome.canary:id/url_bar",
        "com.brave.browser:id/url_bar",
        "com.microsoft.emmx:id/url_bar",
        "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.opera.browser:id/url_field",
        "com.opera.mini.native:id/url_field",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "com.kiwibrowser.browser:id/url_bar",
        "com.duckduckgo.mobile.android:id/omnibarTextInput",
        "com.vivaldi.browser:id/url_bar",
        "com.yandex.browser:id/bro_omnibar_address_title_text"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        store = BlockStore(this)
        overlay = OverlayManager(this)
        overlay.onExpired = ::onFreeWindowExpired
        ReminderScheduler.schedule(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return

        // Ignore events from our own overlay/app — otherwise showing the overlay
        // would trigger events that we react to, causing a show/remove flicker.
        if (pkg == packageName) return

        appHosts[pkg]?.let { host ->
            handleHost(host, pkg, isApp = true)
            return
        }

        // Left every supported browser (home screen, another app, launcher):
        // the browser is no longer in front, so take everything down.
        if (pkg !in browserPackages) {
            overlay.removeAll()
            return
        }

        val root = rootInActiveWindow ?: return

        // While the user is editing the address bar (typing, or picking an
        // autocomplete suggestion) the URL bar has input focus. That is NOT a real
        // navigation — merely seeing a blocked URL as a suggestion must not trigger
        // the block. Leave whatever is currently shown untouched and wait for an
        // actual page load.
        if (isAddressBarBeingEdited(root, pkg)) return

        val url = extractUrl(root, pkg)
        val host = url?.let { hostFromText(it) }

        // Could not read a URL this time (transient: page loading, or the overlay
        // itself is the active window). Do NOT touch the overlay — removing it here
        // and re-adding it on the next event is exactly what caused the flicker.
        if (host == null) return

        handleHost(host, pkg, isApp = false)
    }

    /**
     * The free window ran out. During a full-screen video there may be no event
     * for minutes, so look at the screen now instead of waiting for the next one.
     */
    private fun onFreeWindowExpired(site: String) {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        val appHost = appHosts[pkg]
        if (appHost != null) {
            handleHost(appHost, pkg, isApp = true)
        } else if (pkg in browserPackages && !isAddressBarBeingEdited(root, pkg)) {
            val host = extractUrl(root, pkg)?.let { hostFromText(it) }
            // No address bar at all (full-screen video): still the same page.
            if (host != null) handleHost(host, pkg, isApp = false)
            else if (!hasAddressBar(root, pkg)) handleHost(site, pkg, isApp = false)
        }
    }

    private fun hasAddressBar(root: AccessibilityNodeInfo, pkg: String): Boolean {
        val id = urlBarIds.firstOrNull { it.startsWith("$pkg:") } ?: return true
        return !root.findAccessibilityNodeInfosByViewId(id).isNullOrEmpty()
    }

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Only browsers and blocked apps send events to this service (see
     * accessibility_service_config.xml), so leaving them is not announced. While
     * something is shown, check once a second whether another app is in front.
     */
    private val watchFront = object : Runnable {
        override fun run() {
            if (!overlay.isShowing && !overlay.isCountingDown) return
            val front = rootInActiveWindow?.packageName?.toString()
            if (front != null && front != packageName && front != "com.android.systemui" &&
                front !in browserPackages && front !in appHosts
            ) {
                overlay.removeAll()
                return
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(watchFront)
        if (::overlay.isInitialized) overlay.removeAll()
        super.onDestroy()
    }

    /** Show the block, the countdown or nothing for [shownHost], shown in [pkg]. */
    private fun handleHost(shownHost: String, pkg: String, isApp: Boolean) {
        val site = store.blockedSiteFor(shownHost)
        val host = site ?: shownHost
        val blocked = site != null
        val allowed = store.isCurrentlyAllowed(host)

        when {
            blocked && allowed -> {
                // Timed free window is running: no block, show the live countdown.
                if (overlay.isShowing) overlay.remove()
                overlay.showCountdown(host)
            }
            blocked -> {
                // Blocked and no free window: keep the block up whenever the blocked
                // page is in front. show() is idempotent while already showing this
                // host, so this does not flicker. The user leaves via "Andere Seite
                // öffnen" (navigates the browser to a neutral page) or, as an
                // emergency, the Back key — the block re-appears on the next real
                // event, which is exactly what closes the old "reopen the browser and
                // the blocked page is visible" hole.
                overlay.show(host, pkg, isApp)
            }
            else -> {
                // A positively-read, non-blocked page → clear everything.
                overlay.hideCountdown()
                if (overlay.isShowing) overlay.remove()
            }
        }
        handler.removeCallbacks(watchFront)
        if (overlay.isShowing || overlay.isCountingDown) handler.postDelayed(watchFront, 1000L)
    }

    override fun onInterrupt() {}

    /**
     * True while the user is actively editing the address bar (typing a URL or
     * choosing from autocomplete). In that state the URL bar view holds input focus.
     * We must not block on the text shown then — it is a draft/suggestion, not a
     * loaded page. The block is only meant to fire on a real navigation.
     */
    private fun isAddressBarBeingEdited(root: AccessibilityNodeInfo, pkg: String?): Boolean {
        val ids = buildList {
            if (pkg != null) urlBarIds.firstOrNull { it.startsWith("$pkg:") }?.let { add(it) }
            addAll(urlBarIds)
        }
        for (id in ids) {
            val nodes = root.findAccessibilityNodeInfosByViewId(id) ?: continue
            for (node in nodes) {
                if (node.isFocused) return true
            }
        }
        return false
    }

    /** Try the known id for this package first, then any known id, then a scan. */
    private fun extractUrl(root: AccessibilityNodeInfo, pkg: String?): String? {
        if (pkg != null) {
            urlBarIds.firstOrNull { it.startsWith("$pkg:") }?.let { id ->
                textFromNodeId(root, id)?.let { return it }
            }
        }
        for (id in urlBarIds) {
            textFromNodeId(root, id)?.let { return it }
        }
        return null
    }

    private fun textFromNodeId(root: AccessibilityNodeInfo, viewId: String): String? {
        val nodes = root.findAccessibilityNodeInfosByViewId(viewId) ?: return null
        for (node in nodes) {
            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty() && looksLikeUrlOrHost(text)) return text
        }
        return null
    }

    private fun looksLikeUrlOrHost(text: String): Boolean {
        if (text.contains(' ')) return false
        return text.contains('.') || text.startsWith("http")
    }

    /** Derive a bare hostname from an address-bar value. */
    private fun hostFromText(text: String): String? {
        var s = text.trim().lowercase()
        if (s.isEmpty() || s.contains(' ')) return null
        s = s.substringAfter("://", s)
        s = s.substringBefore("/")
        s = s.substringBefore("?")
        s = s.substringBefore(":")
        s = s.removePrefix("www.")
        if (!s.contains('.')) return null
        return s
    }
}
