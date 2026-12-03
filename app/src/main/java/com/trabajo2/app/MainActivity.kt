package com.trabajo2.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

class MainActivity : Activity() {

    private lateinit var web: WebView
    private var selector: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Puente(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.scheme == "file") return false
                // Enlaces externos (WhatsApp, llamadas) se abren fuera de la app
                startActivity(Intent(Intent.ACTION_VIEW, request.url))
                return true
            }
        }
        // Selector de imágenes para adjuntar el QR de la eSIM
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                selector?.onReceiveValue(null)
                selector = callback
                return try {
                    startActivityForResult(params.createIntent(), 1)
                    true
                } catch (e: Exception) {
                    selector = null
                    false
                }
            }
        }
        web.loadUrl("file:///android_asset/index.html")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == 1) {
            selector?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
            selector = null
        } else {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    // Botón Atrás: primero cierra menú, visor o formulario; al final sale de la app
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        web.evaluateJavascript("atras()") { r ->
            if (r != "true") {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    inner class Puente {
        @JavascriptInterface
        fun compartir(nombre: String, texto: String) {
            runOnUiThread {
                val i = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, nombre)
                    putExtra(Intent.EXTRA_TEXT, texto)
                }
                startActivity(Intent.createChooser(i, "Compartir"))
            }
        }

        @JavascriptInterface
        fun compartirArchivo(nombre: String, contenido: String) {
            runOnUiThread {
                try {
                    val limpio = nombre.replace(Regex("[^A-Za-z0-9_-]"), "_")
                    val archivo = File(cacheDir, "$limpio.json")
                    archivo.writeText(contenido)
                    val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fp", archivo)
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(i, "Guardar respaldo"))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "No se pudo crear el respaldo", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun compartirImagen(nombre: String, dataUrl: String) {
            runOnUiThread {
                try {
                    val bytes = Base64.decode(dataUrl.substringAfter(","), Base64.DEFAULT)
                    val limpio = nombre.replace(Regex("[^A-Za-z0-9_-]"), "_")
                    val archivo = File(cacheDir, "$limpio.jpg")
                    archivo.writeBytes(bytes)
                    val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.fp", archivo)
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(i, "Enviar imagen"))
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "No se pudo compartir la imagen", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
