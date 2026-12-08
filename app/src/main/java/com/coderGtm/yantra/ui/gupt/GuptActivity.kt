package com.coderGtm.yantra.ui.gupt

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.coderGtm.yantra.databinding.ActivityGuptBinding
import java.net.URLEncoder
import java.util.Locale

/**
 * SCR-09: G.U.P.T. Privacy-Hardened Ephemeral Incognito Browser.
 * Disables cookies/form storage/cache and wipes WebView state completely on exit.
 */
class GuptActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGuptBinding

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivityGuptBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarInsets()

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(false)
        cookieManager.setAcceptThirdPartyCookies(binding.guptWebView, false)

        binding.guptWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            setGeolocationEnabled(false)
            @Suppress("DEPRECATION")
            databaseEnabled = false
            @Suppress("DEPRECATION")
            saveFormData = false
            @Suppress("DEPRECATION")
            savePassword = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
        }

        binding.guptWebView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                return !isAllowedScheme(url)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank()) {
                    binding.guptUrlInput.setText(url)
                }
            }
        }

        binding.guptUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                loadUserInput(binding.guptUrlInput.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        binding.guptBackBtn.setOnClickListener {
            if (binding.guptWebView.canGoBack()) {
                binding.guptWebView.goBack()
            } else {
                wipeAndFinish()
            }
        }

        binding.guptWipeExitBtn.setOnClickListener { wipeAndFinish() }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (binding.guptWebView.canGoBack()) {
                        binding.guptWebView.goBack()
                    } else {
                        wipeAndFinish()
                    }
                }
            },
        )

        val initial = intent.getStringExtra(EXTRA_URL).orEmpty()
        loadUserInput(initial.ifEmpty { DEFAULT_HOME_URL })
    }

    private fun loadUserInput(raw: String) {
        val target = resolveTargetUrl(raw)
        binding.guptUrlInput.setText(target)
        binding.guptWebView.loadUrl(target)
    }

    private fun wipeAndFinish() {
        wipeBrowserSession()
        finish()
    }

    private fun wipeBrowserSession() {
        runCatching {
            binding.guptWebView.stopLoading()
            binding.guptWebView.clearHistory()
            binding.guptWebView.clearCache(true)
            binding.guptWebView.clearFormData()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
        }
    }

    private fun applySystemBarInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.guptRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.guptRoot)
    }

    override fun onStop() {
        val prefs = (application as? com.coderGtm.yantra.YantraApplication)?.prefs
        if (prefs?.privacyShieldEnabled == true && !isChangingConfigurations) {
            wipeBrowserSession()
        }
        super.onStop()
    }

    override fun onDestroy() {
        wipeBrowserSession()
        runCatching { binding.guptWebView.destroy() }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "gupt_url"
        const val DEFAULT_HOME_URL = "https://duckduckgo.com/"

        fun createIntent(context: Context, initialUrl: String? = null): Intent =
            Intent(context, GuptActivity::class.java).apply {
                if (!initialUrl.isNullOrBlank()) {
                    putExtra(EXTRA_URL, initialUrl)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        fun isAllowedScheme(url: String): Boolean {
            val scheme = runCatching { Uri.parse(url.trim()).scheme?.lowercase(Locale.ROOT) }.getOrNull()
            return scheme == "https" || scheme == "http"
        }

        fun resolveTargetUrl(rawInput: String): String {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return DEFAULT_HOME_URL
            val lower = trimmed.lowercase(Locale.ROOT)
            if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("content:") || lower.startsWith("data:")) {
                return DEFAULT_HOME_URL
            }
            if (lower.startsWith("https://") || lower.startsWith("http://")) {
                return trimmed
            }
            if (!trimmed.contains(' ') && trimmed.contains('.')) {
                return "https://$trimmed"
            }
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            return "https://duckduckgo.com/?q=$encoded"
        }
    }
}
