package com.rgfs.chatui.ui.library

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.rgfs.chatui.R
import com.rgfs.chatui.kiwix.OfflineLibrary
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking

/** Articles are served from the ZIM file under this made-up host; nothing goes to the network. */
private const val HOST = "zim.invalid"

fun articleUrl(zimId: Long, path: String): String = "https://$HOST/$zimId/" + Uri.encode(path, "/")

/**
 * Reads an article from the offline library in a WebView. Every request (the page, its images,
 * its stylesheets, links to other articles) is answered from the ZIM file; anything else is refused.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ArticleScreen(library: OfflineLibrary, zimId: Long, path: String, title: String, onBack: () -> Unit) {
    var pageTitle by remember { mutableStateOf(title) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val missing = stringResource(R.string.article_missing)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(pageTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = { webView?.takeIf { it.canGoBack() }?.goBack() ?: onBack() }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(padding),
            factory = { context ->
                WebView(context).apply {
                    // Wikipedia's ZIMs use scripts for collapsible sections; they can't reach the network.
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) settings.isAlgorithmicDarkeningAllowed = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                            val url = request.url
                            if (url.host != HOST) return refuse()
                            val segments = url.pathSegments
                            val id = segments.firstOrNull()?.toLongOrNull() ?: return refuse()
                            val itemPath = segments.drop(1).joinToString("/")
                            val resource = runBlocking { library.resource(id, itemPath) }
                                ?: return WebResourceResponse("text/html", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream("<p>$missing</p>".toByteArray()))
                            val mime = resource.mimeType.substringBefore(';').trim()
                            return WebResourceResponse(mime, if (mime.startsWith("text/")) "utf-8" else null, ByteArrayInputStream(resource.data))
                        }

                        // Links to other articles stay in the reader; links out of the library do nothing.
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.url.host != HOST

                        override fun onPageFinished(view: WebView, url: String) {
                            view.title?.takeIf { it.isNotBlank() && !it.startsWith("https://") }?.let { pageTitle = it }
                        }
                    }
                    loadUrl(articleUrl(zimId, path))
                    webView = this
                }
            },
        )
    }
}

private fun refuse() = WebResourceResponse("text/plain", "utf-8", 403, "Offline", emptyMap(), ByteArrayInputStream(ByteArray(0)))
