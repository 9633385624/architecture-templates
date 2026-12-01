package com.example.rbfreshmartpos

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val targetUrl = "https://rbfreshmart.m.frappe.cloud/desk/selling/point-of-sale"

    // Standard Windows 10 Desktop Chrome User-Agent
    private val desktopUserAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)

        // Enable cookies so your Frappe login session stays saved
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true // Essential for Frappe Desk & POS offline cache
            databaseEnabled = true

            // Force desktop mode
            userAgentString = desktopUserAgent
            useWideViewPort = true
            loadWithOverviewMode = true

            // Allow pinch-to-zoom on smaller phone screens
            builtInZoomControls = true
            displayZoomControls = false
        }

        webView.setInitialScale(100)

        // Expose Android print bridge to JavaScript
        webView.addJavascriptInterface(PrintBridge(), "AndroidPrint")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // Override window.print() in Frappe so it triggers Android's native PrintManager
                view?.evaluateJavascript(
                    "window.print = function() { AndroidPrint.printPage(); };",
                    null
                )
            }
        }

        // Handle PDF receipt and report downloads
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            // Ignore blob URLs if triggered; Frappe standard PDF downloads use /api/method/frappe.utils.print_format.download_pdf
            if (url.startsWith("blob:")) {
                Toast.makeText(this, "Use the Print button to save as PDF", Toast.LENGTH_SHORT).show()
                return@setDownloadListener
            }

            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                // Pass session cookies so Frappe authorizes the PDF download
                val cookies = CookieManager.getInstance().getCookie(url)
                addRequestHeader("cookie", cookies)
                addRequestHeader("User-Agent", userAgent)
                setDescription("Downloading receipt...")
                setTitle(fileName)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }

            val downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadManager.enqueue(request)
            Toast.makeText(this, "Downloading $fileName...", Toast.LENGTH_SHORT).show()
        }

        webView.loadUrl(targetUrl)

        // Handle Android back button to go back in POS history
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    // Bridge class called by window.print()
    inner class PrintBridge {
        @JavascriptInterface
        fun printPage() {
            runOnUiThread {
                val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
                val jobName = "RB_Fresh_Mart_POS_Receipt"
                val printAdapter = webView.createPrintDocumentAdapter(jobName)
                printManager.print(
                    jobName,
                    printAdapter,
                    PrintAttributes.Builder().build()
                )
            }
        }
    }
}
