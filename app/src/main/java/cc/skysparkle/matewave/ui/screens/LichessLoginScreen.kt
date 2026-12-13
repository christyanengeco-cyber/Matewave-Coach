package cc.skysparkle.matewave.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessAuth
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.LichessLogo
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Log in with Lichess" inside the app: Lichess's own sign-in and consent pages in a web view.
 * The redirect back to the app is caught here, so the player never leaves Matewave. Pages other
 * than lichess.org open in the browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LichessLoginScreen(onDone: (signedIn: Boolean) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    var progress by remember { mutableIntStateOf(0) }
    var finishing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    // Closed once: the sign-in may finish after the player already left this screen.
    val closed = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    fun close(signedIn: Boolean) {
        if (closed.compareAndSet(false, true)) onDone(signedIn)
    }

    fun finish(uri: Uri) {
        if (finishing) return
        // "Cancel" on Lichess's page comes back as an error: simply close.
        if (uri.getQueryParameter("error") != null) {
            close(false)
            return
        }
        finishing = true
        LichessAccount.launch {
            val name = LichessAuth.handleRedirect(app, uri)
            if (name != null) LichessAccount.onSignedIn(app, name)
            withContext(Dispatchers.Main) {
                if (name != null) {
                    close(true)
                } else {
                    finishing = false
                    failed = true
                }
            }
        }
    }

    BackHandler {
        val w = webView
        if (w != null && w.canGoBack() && !finishing && !failed) w.goBack() else close(false)
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Box(modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier.align(Alignment.CenterStart).clip(CircleShape)
                    .clickable { close(false) }.padding(10.dp)
            ) { AppIcon(R.drawable.ic_close, size = 22.dp, tint = ink) }
            LichessLogo(size = 26.dp)
        }
        if (progress in 1..99) {
            LinearProgressIndicator(progress = { progress / 100f }, color = ChessGreen, modifier = Modifier.fillMaxWidth())
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (failed) {
                Text(
                    stringResource(R.string.lichess_action_failed),
                    color = ink,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp)
                )
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webChromeClient = object : android.webkit.WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val url = request.url
                                    if (LichessAuth.isRedirect(url)) {
                                        finish(url)
                                        return true
                                    }
                                    val host = url.host ?: return true
                                    if (host == "lichess.org" || host.endsWith(".lichess.org")) return false
                                    // Anything else (help pages, other sites) opens in the browser.
                                    runCatching {
                                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, url))
                                    }
                                    return true
                                }

                                override fun onReceivedError(
                                    view: WebView,
                                    request: WebResourceRequest,
                                    error: android.webkit.WebResourceError
                                ) {
                                    // A redirect to the app's own address may only show up as a failed load.
                                    if (request.isForMainFrame && LichessAuth.isRedirect(request.url)) finish(request.url)
                                }

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    // Some redirects are not offered to shouldOverrideUrlLoading.
                                    val uri = url?.let(Uri::parse)
                                    if (uri != null && LichessAuth.isRedirect(uri)) {
                                        view.stopLoading()
                                        finish(uri)
                                    }
                                }
                            }
                            loadUrl(LichessAuth.authorizeUri(app).toString())
                            webView = this
                        }
                    },
                    onRelease = { it.destroy() }
                )
            }
            if (finishing) CircularProgressIndicator(color = ChessGreen)
        }
    }
}
