package com.trabajo2.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : Activity() {

    private lateinit var web: WebView
    private var selector: ValueCallback<Array<Uri>>? = null

    // ---- Google Drive (carpeta privada de la app, scope drive.appdata)
    private val driveScope = "https://www.googleapis.com/auth/drive.appdata"
    private val driveUrl = "https://www.googleapis.com/drive/v3/files"
    private val uploadUrl = "https://www.googleapis.com/upload/drive/v3/files"
    private val nombreNube = "respaldo-trabajo2.json"
    private var descarga: String = ""
    private var pendienteOk: ((String) -> Unit)? = null
    private var pendienteFallo: ((String) -> Unit)? = null

    private fun conToken(silencioso: Boolean, fallo: (String) -> Unit, ok: (String) -> Unit) {
        val req = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(driveScope), Scope("https://www.googleapis.com/auth/userinfo.email")))
            .build()
        Identity.getAuthorizationClient(this).authorize(req)
            .addOnSuccessListener { r ->
                if (r.hasResolution()) {
                    if (silencioso) {
                        fallo("Falta autorizar Google Drive")
                    } else {
                        pendienteOk = ok
                        pendienteFallo = fallo
                        try {
                            startIntentSenderForResult(r.pendingIntent!!.intentSender, 2, null, 0, 0, 0)
                        } catch (e: Exception) {
                            fallo("No se pudo abrir el acceso a Google")
                        }
                    }
                } else {
                    val token = r.accessToken
                    if (token == null) fallo("Google no entregó permiso") else ok(token)
                }
            }
            .addOnFailureListener { e ->
                val codigo = (e as? ApiException)?.statusCode
                fallo(
                    if (codigo != null) "Error de Google ($codigo). Revisa la configuración de Google Cloud."
                    else (e.message ?: "Error de Google")
                )
            }
    }

    private fun http(token: String, metodo: String, url: String, cuerpo: ByteArray? = null, tipo: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = metodo
        c.connectTimeout = 20000
        c.readTimeout = 120000
        c.setRequestProperty("Authorization", "Bearer $token")
        if (cuerpo != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", tipo ?: "application/json")
            c.outputStream.use { it.write(cuerpo) }
        }
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val txt = stream?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return code to txt
    }

    private fun listarNube(token: String): JSONArray {
        val q = URLEncoder.encode("name='$nombreNube'", "UTF-8")
        val (code, txt) = http(
            token, "GET",
            "$driveUrl?spaces=appDataFolder&q=$q&orderBy=modifiedTime%20desc&fields=files(id,modifiedTime)"
        )
        if (code !in 200..299) throw Exception("Drive respondió $code. ¿Está activada la API de Drive?")
        return JSONObject(txt).getJSONArray("files")
    }

    private fun fin(op: String, ok: Boolean, msg: String, silencioso: Boolean) {
        runOnUiThread {
            web.evaluateJavascript(
                "nubeFin(${JSONObject.quote(op)},$ok,${JSONObject.quote(msg)},$silencioso)", null
            )
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        web = WebView(this)
        web.setBackgroundColor(Color.BLACK)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.addJavascriptInterface(Puente(), "Android")
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3)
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
            override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("2Job")
                    .setMessage(message)
                    .setPositiveButton("Aceptar") { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("2Job")
                    .setMessage(message)
                    .setPositiveButton("Aceptar") { _, _ -> result.confirm() }
                    .setNegativeButton("Cancelar") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }
                    .show()
                return true
            }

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
        if (requestCode == 2) {
            var detalle = "Acceso cancelado"
            var listo = false
            try {
                val r = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)
                val token = r.accessToken
                if (token != null) {
                    listo = true
                    pendienteOk?.invoke(token)
                } else {
                    detalle = "Google no entregó el permiso"
                }
            } catch (e: ApiException) {
                detalle = "Google respondió con el error ${e.statusCode}" +
                    (if (e.statusCode == 16) " (cancelado: cerraste la pantalla o Google la bloqueó)" else "") +
                    (if (e.statusCode == 10) " (revisa paquete y huella SHA-1 en Google Cloud)" else "")
            } catch (e: Exception) {
                detalle = "Acceso cancelado (${e.javaClass.simpleName}, código $resultCode)"
            }
            if (!listo) pendienteFallo?.invoke(detalle)
            pendienteOk = null
            pendienteFallo = null
        } else if (requestCode == 4) {
            web.evaluateJavascript("desbloq(${resultCode == RESULT_OK})", null)
        } else if (requestCode == 1) {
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

    private fun pedirAcceso() {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        @Suppress("DEPRECATION")
        val i = km.createConfirmDeviceCredentialIntent("2Job", "Desbloquea para entrar")
        if (i == null) { web.evaluateJavascript("desbloq(true)", null); return }
        @Suppress("DEPRECATION")
        startActivityForResult(i, 4)
    }

    inner class Puente {
        @JavascriptInterface
        fun programarAvisos(json: String) { Avisos.programar(applicationContext, json) }

        @JavascriptInterface
        fun puedeBloquear(): Boolean =
            (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure

        @JavascriptInterface
        fun autenticar() { runOnUiThread { pedirAcceso() } }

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
        fun nubeConectar() {
            runOnUiThread {
                conToken(false, { m -> fin("conectar", false, m, false) }) { token ->
                    Thread {
                        val correo = try {
                            val (code, txt) = http(token, "GET", "https://www.googleapis.com/oauth2/v3/userinfo")
                            if (code in 200..299) JSONObject(txt).optString("email", "") else ""
                        } catch (e: Exception) {
                            ""
                        }
                        fin("conectar", true, correo, false)
                    }.start()
                }
            }
        }

        @JavascriptInterface
        fun nubeSubir(contenido: String, silencioso: Boolean) {
            runOnUiThread {
                conToken(silencioso, { m -> fin("subir", false, m, silencioso) }) { token ->
                    Thread {
                        try {
                            val viejos = listarNube(token)
                            val limite = "trabajo2limite"
                            val meta = "{\"name\":\"$nombreNube\",\"parents\":[\"appDataFolder\"]}"
                            val cuerpo = ("--$limite\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                                "--$limite\r\nContent-Type: application/json\r\n\r\n$contenido\r\n--$limite--")
                                .toByteArray(Charsets.UTF_8)
                            val (code, _) = http(token, "POST", "$uploadUrl?uploadType=multipart", cuerpo, "multipart/related; boundary=$limite")
                            if (code !in 200..299) throw Exception("Drive respondió $code al guardar")
                            for (i in 0 until viejos.length()) {
                                http(token, "DELETE", "$driveUrl/${viejos.getJSONObject(i).getString("id")}")
                            }
                            fin("subir", true, "", silencioso)
                        } catch (e: Exception) {
                            fin("subir", false, e.message ?: "Error de red", silencioso)
                        }
                    }.start()
                }
            }
        }

        @JavascriptInterface
        fun nubeBajar() {
            runOnUiThread {
                conToken(false, { m -> fin("bajar", false, m, false) }) { token ->
                    Thread {
                        try {
                            val lista = listarNube(token)
                            if (lista.length() == 0) throw Exception("No hay respaldo en tu Google Drive")
                            val id = lista.getJSONObject(0).getString("id")
                            val (code, txt) = http(token, "GET", "$driveUrl/$id?alt=media")
                            if (code !in 200..299) throw Exception("Drive respondió $code al descargar")
                            descarga = txt
                            fin("bajar", true, "", false)
                        } catch (e: Exception) {
                            fin("bajar", false, e.message ?: "Error de red", false)
                        }
                    }.start()
                }
            }
        }

        @JavascriptInterface
        fun nubeLeer(): String {
            val d = descarga
            descarga = ""
            return d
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
