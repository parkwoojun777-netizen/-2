package app.seethrough.mobile.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.R
import app.seethrough.mobile.data.Settings

/**
 * The project's own demo page. It is the way in when the app cannot drive the demo directly: the
 * user signs in and works there, and a downloaded PSD opens in the app.
 */
@Composable
fun WebDemoScreen(model: AppViewModel) {
    val receiving by model.receiving.collectAsStateWithLifecycle()
    var web by remember { mutableStateOf<WebView?>(null) }
    var stopped by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(stringResource(R.string.web_demo), model::back) {
            TextButton({ web?.loadUrl(Settings.DEMO_LOGIN) }, enabled = !stopped) {
                Text(stringResource(R.string.web_demo_login))
            }
        }
        Text(
            stringResource(if (receiving) R.string.web_demo_receiving else R.string.web_demo_note),
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (stopped) {
            Stopped(onReopen = { stopped = false })
        } else {
            Page(receiving, onReady = { web = it }, onDownload = model::receiveFromWeb, onStopped = { stopped = true })
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ColumnScope.Page(
    receiving: Boolean,
    onReady: (WebView) -> Unit,
    onDownload: (url: String, userAgent: String, cookies: String?) -> Unit,
    onStopped: () -> Unit,
) {
    var loaded by remember { mutableIntStateOf(0) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var answerPage by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        answerPage?.onReceiveValue(uri?.let { arrayOf(it) })
        answerPage = null
    }

    BackHandler(enabled = canGoBack) { web?.goBack() }

    if (receiving) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (loaded < 100) {
        LinearProgressIndicator({ loaded / 100f }, Modifier.fillMaxWidth(), drawStopIndicator = {})
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds(), // a page still loading paints beyond its edges
        onRelease = WebView::destroy,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                // The demo runs in a frame on another domain and needs its own session there.
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                        request.url.scheme != "https"

                    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                        canGoBack = view.canGoBack()
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        onStopped()
                        return true // otherwise Android closes the app along with the page
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        loaded = newProgress
                    }

                    override fun onShowFileChooser(
                        view: WebView,
                        callback: ValueCallback<Array<Uri>>,
                        params: FileChooserParams,
                    ): Boolean {
                        answerPage?.onReceiveValue(null)
                        answerPage = callback
                        picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                        return true
                    }
                }
                setDownloadListener { url, userAgent, _, _, _ ->
                    onDownload(url, userAgent, CookieManager.getInstance().getCookie(url))
                }
                loadUrl(Settings.DEMO_PAGE)
                web = this
                onReady(this)
            }
        },
    )
}

/** Android ends a page's process when memory runs short. */
@Composable
private fun Stopped(onReopen: () -> Unit) = Column(
    Modifier.fillMaxSize().padding(24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Headline(stringResource(R.string.web_demo_stopped))
    Text(stringResource(R.string.web_demo_stopped_text), style = MaterialTheme.typography.bodyLarge)
    PrimaryButton(R.string.web_demo_reopen, onReopen, Modifier.fillMaxWidth().padding(top = 4.dp))
}
