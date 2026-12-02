package io.github.aedev.flow.ui.screens.account

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.YouTubeAccountSession
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Isolated WebView sign-in flow for Google/YouTube accounts. Captures the YouTube session cookie
 * (`SAPISID`/`__Secure-3PAPISID`) plus `DELEGATED_SESSION_ID`/`VISITOR_DATA`, then wipes the
 * WebView cookie store so separate Flow profiles stay isolated.
 */
class YouTubeLoginActivity : ComponentActivity() {
    private var completed = false
    private var cleanupStarted = false
    private var webView: WebView? = null
    private var loadProgress by mutableIntStateOf(0)
    private var webViewUnavailable by mutableStateOf(false)

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        clearBrowserState {
            if (!isFinishing && !isDestroyed) {
                initLoginUi()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @SuppressLint("SetJavaScriptEnabled")
    private fun initLoginUi() {
        setContent {
            val colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colorScheme) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text(stringResource(R.string.yt_account_sign_in_title)) },
                            navigationIcon = {
                                IconButton(onClick = { finishCancelled() }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.close),
                                    )
                                }
                            },
                        )
                    },
                ) { padding ->
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .padding(padding),
                    ) {
                        if (webViewUnavailable) {
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.yt_account_webview_unavailable),
                                        textAlign = TextAlign.Center,
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Button(onClick = { finishCancelled() }) {
                                        Text(stringResource(R.string.close))
                                    }
                                }
                            }
                        } else {
                            if (loadProgress in 1..99) {
                                LinearProgressIndicator(
                                    progress = { loadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            AndroidView(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                factory = { ctx ->
                                    runCatching {
                                        WebView(ctx).apply {
                                            webView = this
                                            CookieManager.getInstance().setAcceptCookie(true)
                                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.allowFileAccess = false
                                            settings.allowContentAccess = false
                                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                            settings.userAgentString = settings.userAgentString.replace("; wv", "")
                                            webChromeClient =
                                                object : WebChromeClient() {
                                                    override fun onProgressChanged(
                                                        view: WebView?,
                                                        newProgress: Int,
                                                    ) {
                                                        loadProgress = newProgress
                                                    }
                                                }
                                            webViewClient =
                                                object : WebViewClient() {
                                                    override fun shouldOverrideUrlLoading(
                                                        view: WebView,
                                                        request: WebResourceRequest,
                                                    ): Boolean =
                                                        if (!request.isForMainFrame) {
                                                            false
                                                        } else {
                                                            !isAllowedUrl(request.url)
                                                        }

                                                    override fun onPageFinished(
                                                        view: WebView,
                                                        url: String,
                                                    ) {
                                                        super.onPageFinished(view, url)
                                                        maybeExtractSession(view, url)
                                                    }
                                                }
                                            loadUrl(SIGN_IN_URL)
                                        }
                                    }.getOrElse {
                                        webViewUnavailable = true
                                        View(ctx)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        clearBrowserState()
        super.onDestroy()
    }

    private fun finishCancelled() {
        setResult(RESULT_CANCELED)
        clearBrowserState(onComplete = ::finish)
    }

    private fun isYouTubeHost(host: String): Boolean = host == "youtube.com" || host.endsWith(".youtube.com")

    private fun isAllowedUrl(uri: Uri?): Boolean {
        if (uri?.scheme?.lowercase() != "https") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "accounts.google.com" ||
            host.endsWith(".accounts.google.com") ||
            host == "accounts.youtube.com" ||
            isYouTubeHost(host) ||
            host.endsWith(".google.com")
    }

    private fun maybeExtractSession(
        view: WebView,
        url: String,
    ) {
        if (completed) return
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val host = uri.host?.lowercase() ?: return
        if (uri.scheme?.lowercase() != "https" || !isYouTubeHost(host)) return

        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull() ?: return
        val cookie =
            listOf(
                cookieManager.getCookie("https://www.youtube.com"),
                cookieManager.getCookie(url),
            ).firstOrNull { YouTubeAccountSession.hasAuthCookie(it) } ?: return

        view.evaluateJavascript(YTCFG_SCRIPT) { rawJson ->
            if (completed) return@evaluateJavascript
            completed = true
            val (dataSyncId, visitorData) = parseYtCfg(rawJson)
            val result =
                Intent().apply {
                    putExtra(EXTRA_COOKIE, cookie)
                    putExtra(EXTRA_DATA_SYNC_ID, dataSyncId)
                    putExtra(EXTRA_VISITOR_DATA, visitorData)
                }
            setResult(RESULT_OK, result)
            clearBrowserState(onComplete = ::finish)
        }
    }

    private fun parseYtCfg(rawResult: String?): Pair<String?, String?> {
        if (rawResult.isNullOrBlank() || rawResult == "null") return null to null
        return runCatching {
            val decoded = Json.decodeFromString<String>(rawResult)
            val obj = Json.parseToJsonElement(decoded).jsonObject
            val ds = obj["ds"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            val vd = obj["vd"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ds to vd
        }.getOrDefault(null to null)
    }

    private fun clearBrowserState(onComplete: (() -> Unit)? = null) {
        if (cleanupStarted && onComplete == null) return
        if (onComplete != null && cleanupStarted) {
            onComplete()
            return
        }
        if (isFinishing || completed) {
            cleanupStarted = true
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.clearFormData()
                wv.clearHistory()
            }
            if (cleanupStarted) {
                runCatching {
                    wv.removeAllViews()
                    wv.destroy()
                }
                webView = null
            }
        }
        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
        if (cookieManager == null) {
            onComplete?.invoke()
            return
        }
        cookieManager.removeAllCookies {
            cookieManager.flush()
            onComplete?.invoke()
        }
    }

    companion object {
        const val EXTRA_COOKIE = "extra_cookie"
        const val EXTRA_DATA_SYNC_ID = "extra_data_sync_id"
        const val EXTRA_VISITOR_DATA = "extra_visitor_data"

        private const val SIGN_IN_URL =
            "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F"

        private const val YTCFG_SCRIPT =
            "(function(){try{if(window.ytcfg){return JSON.stringify({ds:ytcfg.get('DELEGATED_SESSION_ID')||ytcfg.get('DATASYNC_ID')||'',vd:ytcfg.get('VISITOR_DATA')||''});}}catch(e){}return '';})()"
    }
}
