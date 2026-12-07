package org.matrix.vector.manager.ui.screens.web

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.SslErrorHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.util.Locale
import org.matrix.vector.manager.R

/**
 * GitHub, inside Vector.
 *
 * Handing a link to an external browser is a jarring context switch, and doubly so parasitically:
 * the app the system knows about is the shell process, so the user leaves something that does not
 * look like an app and has no obvious way back. Keeping the page here means reviewing a pull
 * request or reading a discussion never costs them their place.
 *
 * Three things this has to get right, and the first is the one that is easy to get wrong:
 *
 * **The page must be in the app's theme, not the system's.** A `WebView` sets
 * `prefers-color-scheme` from the theme of the context it was constructed with, which resolves
 * through that context's configuration — so with the activity's own context, Vector in light mode
 * on a dark-themed phone renders a black GitHub page under a white app bar. The WebView is built
 * against a configuration context whose night bit is forced to match the Compose theme instead, and
 * algorithmic darkening is allowed so that sites with no dark mode of their own are darkened rather
 * than left glaring.
 *
 * **The seam must not show.** The bar, the Scaffold container and the WebView's own background are
 * all the same surface colour, and the WebView's is set before the page paints — so there is no
 * white flash on load and no hard line between chrome and content.
 *
 * **It should get out of the way.** The bar retracts as the page scrolls down and returns on the
 * way up, which is what makes a full-screen reading surface feel immersive rather than framed.
 */
@Composable
fun WebScreen(url: String, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.surface.luminanceIsDark()
    val surface = MaterialTheme.colorScheme.surface

    var progress by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf("") }
    var currentUrl by rememberSaveable(url) { mutableStateOf(url) }
    var host by remember { mutableStateOf(Uri.parse(url).host.orEmpty()) }
    var secure by remember { mutableStateOf(url.startsWith("https")) }
    var barVisible by remember { mutableStateOf(true) }
    var canGoBack by remember { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }

    // Only intercept system back when the WebView itself has history to walk back through; at the
    // top of history this stays disabled so Android 15+ predictive back animates the route exit.
    BackHandler(enabled = canGoBack) {
        val view = activeWebView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            canGoBack = false
            onNavigateBack()
        }
    }

    val topAndCutoutInsets =
        WindowInsets.statusBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

    Scaffold(
        containerColor = surface,
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            // Keep the status-bar and display-cutout insets outside AnimatedVisibility so
            // collapsing the toolbar never pulls page content up behind the status bar or cutout.
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .background(surface)
                        .windowInsetsPadding(topAndCutoutInsets)
            ) {
                AnimatedVisibility(
                    visible = barVisible,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    TopAppBar(
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        title = {
                            Column {
                                Text(
                                    text = title.ifBlank { host },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                // The origin, stated plainly. A browser inside another app should
                                // never leave any doubt about whose page is being shown.
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (secure) {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            contentDescription = null,
                                            modifier = Modifier.height(11.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = host,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    val view = activeWebView
                                    if (view != null && view.canGoBack()) view.goBack()
                                    else onNavigateBack()
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.back),
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    val current = activeWebView?.url ?: currentUrl
                                    try {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(current))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: ActivityNotFoundException) {
                                        // Nothing registered for http on this device. The page is
                                        // already open here, so there is nothing to tell the user.
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = stringResource(R.string.web_open_external),
                                )
                            }
                        },
                        // Matches the page's own surface so chrome and content read as one plane
                        // rather than two stacked rectangles.
                        colors =
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = surface,
                                scrolledContainerColor = surface,
                            ),
                    )
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().background(surface)) {
            // A hairline that only exists while loading; no permanent divider to break the plane.
            val shown by animateFloatAsState(
                targetValue = if (progress in 1..99) 1f else 0f,
                label = "webProgressAlpha",
            )
            val animatedProgress by animateFloatAsState(
                targetValue = (progress / 100f).coerceIn(0f, 1f),
                label = "webProgress",
            )
            if (shown > 0f) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(2.dp).alpha(shown),
                )
            }
            Box(Modifier.fillMaxSize()) {
                // Re-key the AndroidView when dark mode changes so the old WebView is properly
                // released via onRelease and a fresh one is built with the updated night bit.
                key(dark, url) {
                    AndroidView(
                        factory = {
                            val themedContext = context.forWebView(dark)
                            WebView(themedContext).apply {
                                layoutParams =
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                // Painted before the page arrives, so loading never flashes white
                                // on a dark theme.
                                setBackgroundColor(surface.toArgb())

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false

                                if (
                                    WebViewFeature.isFeatureSupported(
                                        WebViewFeature.ALGORITHMIC_DARKENING
                                    )
                                ) {
                                    // Only reaches content that defines no dark styles of its own;
                                    // GitHub does, and keeps using them.
                                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)
                                }

                                // Past the first 120px only, and with a 12px deadband either way,
                                // so the bar does not flicker on the small offsets a tap or a
                                // settling fling produces.
                                setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                                    val delta = scrollY - oldScrollY
                                    if (delta > 12 && scrollY > 120) barVisible = false
                                    else if (delta < -12) barVisible = true
                                }

                                webChromeClient =
                                    object : WebChromeClient() {
                                        override fun onProgressChanged(
                                            view: WebView?,
                                            newProgress: Int,
                                        ) {
                                            progress = newProgress.coerceIn(0, 100)
                                        }

                                        override fun onReceivedTitle(
                                            view: WebView?,
                                            pageTitle: String?,
                                        ) {
                                            if (!pageTitle.isNullOrBlank()) title = pageTitle
                                        }
                                    }

                                webViewClient =
                                    object : WebViewClient() {
                                        override fun onRenderProcessGone(
                                            view: WebView,
                                            detail: RenderProcessGoneDetail,
                                        ): Boolean = true

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): Boolean {
                                            val target = request.url ?: return false
                                            val scheme = target.scheme?.lowercase(Locale.ROOT)
                                            // Anything that is not web traffic — intent://,
                                            // market:// — has to leave, because a WebView cannot
                                            // render it.
                                            if (scheme != "http" && scheme != "https") {
                                                runCatching {
                                                    context.startActivity(
                                                        Intent(Intent.ACTION_VIEW, target)
                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    )
                                                }
                                                return true
                                            }
                                            return false
                                        }

                                        override fun onPageStarted(
                                            view: WebView,
                                            url: String?,
                                            favicon: Bitmap?,
                                        ) {
                                            progress = 5
                                            barVisible = true
                                            canGoBack = view.canGoBack()
                                            url?.let {
                                                currentUrl = it
                                                host = Uri.parse(it).host.orEmpty()
                                                secure = it.startsWith("https")
                                            }
                                        }

                                        override fun onPageFinished(view: WebView, url: String?) {
                                            progress = 100
                                            canGoBack = view.canGoBack()
                                            url?.let { currentUrl = it }
                                            title = view.title.orEmpty()
                                        }

                                        override fun doUpdateVisitedHistory(
                                            view: WebView,
                                            url: String?,
                                            isReload: Boolean,
                                        ) {
                                            canGoBack = view.canGoBack()
                                            url?.let {
                                                currentUrl = it
                                                host = Uri.parse(it).host.orEmpty()
                                                secure = it.startsWith("https")
                                            }
                                        }

                                        override fun onReceivedError(
                                            view: WebView,
                                            request: WebResourceRequest,
                                            error: WebResourceError,
                                        ) {
                                            if (request.isForMainFrame) {
                                                progress = 100
                                                canGoBack = view.canGoBack()
                                            }
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView,
                                            request: WebResourceRequest,
                                            errorResponse: WebResourceResponse,
                                        ) {
                                            if (request.isForMainFrame) {
                                                progress = 100
                                                canGoBack = view.canGoBack()
                                            }
                                        }

                                        override fun onReceivedSslError(
                                            view: WebView,
                                            handler: SslErrorHandler,
                                            error: SslError,
                                        ) {
                                            progress = 100
                                            canGoBack = view.canGoBack()
                                            super.onReceivedSslError(view, handler, error)
                                        }
                                    }

                                activeWebView = this
                                canGoBack = false
                                loadUrl(currentUrl)
                            }
                        },
                        update = { view -> view.setBackgroundColor(surface.toArgb()) },
                        modifier = Modifier.fillMaxSize(),
                        onRelease = { view ->
                            if (activeWebView === view) activeWebView = null
                            view.stopLoading()
                            view.destroy()
                        },
                    )
                }
            }
        }
    }
}

/** Whether a surface colour is dark enough that the page should render its own dark mode. */
private fun androidx.compose.ui.graphics.Color.luminanceIsDark(): Boolean =
    (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f
