package com.zcode.shell

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var configPanel: View
    private lateinit var urlInput: EditText
    private lateinit var errorText: TextView

    private var lastUrl: String? = null
    private var internalSuffix: String? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var chromeColor = 0

    private val prefs by lazy { getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyEdgeToEdge()

        root = findViewById(R.id.root)
        webView = findViewById(R.id.webView)
        configPanel = findViewById(R.id.configPanel)
        urlInput = findViewById(R.id.urlInput)
        errorText = findViewById(R.id.errorText)

        root.setOnApplyWindowInsetsListener { view, insets ->
            val left: Int
            val top: Int
            val right: Int
            val bottom: Int
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val ime = insets.getInsets(WindowInsets.Type.ime())
                left = bars.left
                top = bars.top
                right = bars.right
                bottom = maxOf(bars.bottom, ime.bottom)
            } else {
                @Suppress("DEPRECATION")
                left = insets.systemWindowInsetLeft
                @Suppress("DEPRECATION")
                top = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                right = insets.systemWindowInsetRight
                @Suppress("DEPRECATION")
                bottom = insets.systemWindowInsetBottom
            }
            view.setPadding(left, top, right, bottom)
            insets
        }

        configureWebView()
        findViewById<View>(R.id.openButton).setOnClickListener { submitUrl() }
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                submitUrl()
                true
            } else {
                false
            }
        }

        lastUrl = prefs.getString(KEY_URL, null)
        if (lastUrl.isNullOrBlank()) {
            showConfig()
        } else {
            loadUrl(lastUrl!!)
        }
    }

    @Suppress("DEPRECATION")
    private fun applyEdgeToEdge() {
        val w = window
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            w.setDecorFitsSystemWindows(false)
            w.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
            w.isNavigationBarContrastEnforced = false
            w.isStatusBarContrastEnforced = false
        } else {
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            w.statusBarColor = Color.TRANSPARENT
            w.navigationBarColor = Color.TRANSPARENT
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        webView.setBackgroundColor(getColor(R.color.bg))
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        webView.isVerticalScrollBarEnabled = false
        webView.isHorizontalScrollBarEnabled = false
        webView.overScrollMode = View.OVER_SCROLL_NEVER

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }

        webView.webViewClient = ShellWebViewClient()
        webView.webChromeClient = ShellChromeClient()
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            handleDownload(url, userAgent, contentDisposition, mimetype)
        }
    }

    private fun submitUrl() {
        val normalized = normalizeUrl(urlInput.text.toString())
        if (normalized == null) {
            errorText.text = "请输入有效的 http(s) 链接"
            errorText.visibility = View.VISIBLE
            return
        }
        prefs.edit().putString(KEY_URL, normalized).apply()
        hideKeyboard()
        loadUrl(normalized)
    }

    private fun loadUrl(url: String) {
        lastUrl = url
        internalSuffix = Uri.parse(url).host?.let(::hostSuffix)
        errorText.visibility = View.GONE
        configPanel.visibility = View.GONE
        webView.visibility = View.VISIBLE
        updateChromeColor(getColor(R.color.bg))
        webView.loadUrl(url)
    }

    private fun updateChromeColor(color: Int) {
        if (color == chromeColor) return
        chromeColor = color
        root.setBackgroundColor(color)
        webView.setBackgroundColor(color)
        val lightBars = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000 > 150
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(if (lightBars) mask else 0, mask)
        } else {
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            flags = if (lightBars) flags or lightFlags else flags and lightFlags.inv()
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun parseCssColor(raw: String): Int? {
        val text = raw.trim().trim('"')
        if (text.isEmpty()) return null
        if (text.startsWith("#")) {
            return try {
                Color.parseColor(text)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
        val match = Regex("rgba?\\(\\s*([\\d.]+)[,\\s]+([\\d.]+)[,\\s]+([\\d.]+)")
            .find(text) ?: return null
        val r = match.groupValues[1].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: return null
        val g = match.groupValues[2].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: return null
        val b = match.groupValues[3].toFloatOrNull()?.toInt()?.coerceIn(0, 255) ?: return null
        return Color.rgb(r, g, b)
    }

    private fun syncChromeColorFromPage() {
        val js = """
            (function () {
              function norm(c) {
                return c && c !== 'transparent' && c !== 'rgba(0, 0, 0, 0)' ? c : '';
              }
              var meta = document.querySelector('meta[name="theme-color"]');
              var c = meta ? norm(meta.content) : '';
              if (!c && document.body) c = norm(getComputedStyle(document.body).backgroundColor);
              if (!c && document.documentElement) c = norm(getComputedStyle(document.documentElement).backgroundColor);
              return c || '';
            })()
        """.trimIndent()
        webView.evaluateJavascript(js) { value ->
            val color = parseCssColor(value ?: return@evaluateJavascript) ?: return@evaluateJavascript
            updateChromeColor(color)
        }
    }

    private fun showConfig(message: String? = null) {
        errorText.text = message.orEmpty()
        errorText.visibility = if (message.isNullOrBlank()) View.GONE else View.VISIBLE
        urlInput.setText(lastUrl.orEmpty())
        configPanel.visibility = View.VISIBLE
        urlInput.requestFocus()
        urlInput.post {
            urlInput.setSelection(urlInput.text.length)
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(urlInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
        urlInput.clearFocus()
    }

    private fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim().replace(Regex("\\s+"), "")
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val uri = Uri.parse(withScheme)
        if (uri.host.isNullOrBlank()) return null
        return withScheme
    }

    private fun hostSuffix(host: String): String {
        val h = host.lowercase()
        if (h.matches(Regex("^\\d+(\\.\\d+){3}$")) || h.contains(':')) return h
        val labels = h.split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return h
        return labels.takeLast(2).joinToString(".")
    }

    private fun isInternalHost(host: String?): Boolean {
        val h = host?.lowercase() ?: return false
        val suffix = internalSuffix ?: return false
        return h == suffix || h.endsWith(".$suffix")
    }

    private fun openExternally(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }

    private fun handleDownload(url: String, userAgent: String, contentDisposition: String, mimetype: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            openExternally(Uri.parse(url))
            return
        }
        try {
            val request = DownloadManager.Request(Uri.parse(url))
            request.setMimeType(mimetype)
            request.addRequestHeader("User-Agent", userAgent)
            val cookies = CookieManager.getInstance().getCookie(url)
            if (!cookies.isNullOrEmpty()) request.addRequestHeader("Cookie", cookies)
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
        } catch (_: Exception) {
            openExternally(Uri.parse(url))
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (configPanel.visibility == View.VISIBLE) {
            hideKeyboard()
            finish()
            return
        }
        if (webView.canGoBack()) {
            webView.goBack()
            return
        }
        // 已在根页面：退到桌面，保留 WebView 与登录会话，再点图标秒回原页面
        moveTaskToBack(true)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_FILE_CHOOSER) return
        val result = if (resultCode == RESULT_OK && data != null) {
            WebChromeClient.FileChooserParams.parseResult(resultCode, data)
        } else {
            null
        }
        fileCallback?.onReceiveValue(result)
        fileCallback = null
    }

    private inner class ShellWebViewClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()
            if (scheme == "about" || scheme == "blob" || scheme == "data" || scheme == "javascript") {
                return false
            }
            if (scheme != "http" && scheme != "https") {
                openExternally(uri)
                return true
            }
            if (isInternalHost(uri.host)) return false
            openExternally(uri)
            return true
        }

        override fun onPageFinished(view: WebView, url: String) {
            syncChromeColorFromPage()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) {
                showConfig("加载失败：${error.description}")
            }
        }
    }

    private inner class ShellChromeClient : WebChromeClient() {
        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean {
            fileCallback?.onReceiveValue(null)
            fileCallback = filePathCallback
            return try {
                @Suppress("DEPRECATION")
                startActivityForResult(fileChooserParams.createIntent(), REQ_FILE_CHOOSER)
                true
            } catch (_: Exception) {
                fileCallback = null
                false
            }
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            request.grant(request.resources)
        }
    }

    companion object {
        private const val PREFS_NAME = "zcode_shell"
        private const val KEY_URL = "url"
        private const val REQ_FILE_CHOOSER = 1001
    }
}
