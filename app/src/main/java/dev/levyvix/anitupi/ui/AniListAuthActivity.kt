package dev.levyvix.anitupi.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.levyvix.anitupi.data.repo.AniListRepository
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.ui.theme.AniTupiTheme
import dev.levyvix.anitupi.ui.theme.LocalAniColors

/**
 * AniList implicit-grant login in a WebView. AniList redirects to its pin page
 * with `#access_token=...`; we capture the token and return it to the caller.
 */
@SuppressLint("SetJavaScriptEnabled")
class AniListAuthActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AniTupiTheme(darkTheme = true) {
                val colors = LocalAniColors.current
                val view = androidx.compose.ui.platform.LocalView.current
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                }
                var loading by remember { mutableStateOf(true) }
                Column(Modifier.fillMaxSize().background(colors.canvas).statusBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.Rounded.Close, "Fechar", tint = colors.text)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Entrar no AniList", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                "Autorize o ani-tupi e aguarde o retorno automático",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        if (loading) {
                            CircularProgressIndicator(
                                color = colors.accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.padding(end = 10.dp).then(Modifier),
                            )
                        }
                    }
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                // The AniList OAuth page requires JavaScript; keep the WebView
                                // sandboxed from local files, mixed content and external hosts.
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.javaScriptCanOpenWindowsAutomatically = false
                                settings.setSupportMultipleWindows(false)
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.safeBrowsingEnabled = true
                                webViewClient =
                                    object : WebViewClient() {
                                        private fun handle(url: String?): Boolean {
                                            if (url != null && "access_token=" in url) {
                                                val token = AniListRules.parseToken(url)
                                                if (token.isNotBlank()) {
                                                    val data = Intent().putExtra(EXTRA_TOKEN, token)
                                                    setResult(RESULT_OK, data)
                                                    finish()
                                                    return true
                                                }
                                            }
                                            return false
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            url: String?,
                                            favicon: android.graphics.Bitmap?,
                                        ) {
                                            super.onPageStarted(view, url, favicon)
                                            if (!handle(url)) loading = true
                                        }

                                        override fun onPageFinished(
                                            view: WebView?,
                                            url: String?,
                                        ) {
                                            super.onPageFinished(view, url)
                                            loading = false
                                            handle(url)
                                        }

                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            val url = request?.url?.toString() ?: return false
                                            if (handle(url)) return true
                                            val host = request.url.host.orEmpty()
                                            return host != "anilist.co" && !host.endsWith(".anilist.co")
                                        }
                                    }
                                loadUrl(AniListRepository.AUTH_URL)
                            }
                        },
                        onRelease = { webView -> webView.destroy() },
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_TOKEN = "token"
    }
}
