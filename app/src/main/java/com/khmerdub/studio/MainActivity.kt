package com.khmerdub.studio

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var urlInput: EditText
    private var filePathCallback: ValueCallback<Array<Uri>>? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uris = when {
                data?.clipData != null -> Array(data.clipData!!.itemCount) { i ->
                    data.clipData!!.getItemAt(i).uri
                }
                data?.data != null -> arrayOf(data.data!!)
                else -> null
            }
            filePathCallback?.onReceiveValue(uris)
        } else {
            filePathCallback?.onReceiveValue(null)
        }
        filePathCallback = null
    }

    inner class KhmerBridge {
        @JavascriptInterface
        fun translateKm(text: String): String {
            return try {
                val q = URLEncoder.encode(text, "UTF-8")
                val api = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=km&dt=t&q=$q"
                val conn = URL(api).openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                val body = conn.inputStream.bufferedReader().readText()
                val arr = JSONArray(body).getJSONArray(0)
                val sb = StringBuilder()
                for (i in 0 until arr.length()) {
                    sb.append(arr.getJSONArray(i).getString(0))
                }
                sb.toString().trim()
            } catch (_: Exception) {
                text
            }
        }

        @JavascriptInterface
        fun ttsKmBase64(text: String): String {
            return try {
                val q = URLEncoder.encode(text.take(200), "UTF-8")
                val api = "https://translate.google.com/translate_tts?ie=UTF-8&tl=km&client=tw-ob&q=$q"
                val conn = URL(api).openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                val bytes = conn.inputStream.readBytes()
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } catch (_: Exception) {
                ""
            }
        }

        @JavascriptInterface
        fun openLocalService(localUrl: String) {
            runOnUiThread {
                urlInput.setText(localUrl)
                webView.loadUrl(localUrl)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("khmerdub_prefs", Context.MODE_PRIVATE)
        val defaultUrl = "file:///android_asset/index.html"
        val savedUrl = prefs.getString("server_url", defaultUrl) ?: defaultUrl

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF070A11.toInt())
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(16, 10, 16, 10)
            setBackgroundColor(0xFF0E131F.toInt())
        }

        urlInput = EditText(this).apply {
            setText(savedUrl)
            hint = "http://127.0.0.1:8765"
            setTextColor(0xFFF1F5F9.toInt())
            setHintTextColor(0xFF94A3B8.toInt())
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val homeBtn = Button(this).apply {
            text = "App"
            setBackgroundColor(0xFF1E293B.toInt())
            setTextColor(0xFFF1F5F9.toInt())
        }

        val connectBtn = Button(this).apply {
            text = "Go"
            setBackgroundColor(0xFF10B981.toInt())
            setTextColor(0xFF041510.toInt())
        }

        bar.addView(homeBtn)
        bar.addView(urlInput)
        bar.addView(connectBtn)

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            setBackgroundColor(0xFF070A11.toInt())
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }

        webView.addJavascriptInterface(KhmerBridge(), "KhmerBridge")
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                fileChooserLauncher.launch(intent)
                return true
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "កំពុងទាញយកទៅ Downloads...", Toast.LENGTH_SHORT).show()
        }

        homeBtn.setOnClickListener {
            urlInput.setText(defaultUrl)
            prefs.edit().putString("server_url", defaultUrl).apply()
            webView.loadUrl(defaultUrl)
        }

        connectBtn.setOnClickListener {
            val target = urlInput.text.toString().trim()
            prefs.edit().putString("server_url", target).apply()
            webView.loadUrl(target)
        }

        root.addView(bar)
        root.addView(webView)
        setContentView(root)

        webView.loadUrl(savedUrl)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }
}
