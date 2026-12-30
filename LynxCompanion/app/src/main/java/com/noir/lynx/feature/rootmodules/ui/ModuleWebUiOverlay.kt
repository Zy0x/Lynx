package com.noir.lynx.feature.rootmodules.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.noir.lynx.core.shell.ShellEscape
import com.noir.lynx.designsystem.controls.LynxFullScreenOverlay
import com.noir.lynx.feature.rootmodules.data.RootModulesRepository
import com.noir.lynx.feature.rootmodules.model.RootModuleEntry
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.concurrent.Executors

private const val WEBUI_VIRTUAL_HOST = "mui.kernelsu.org"
private const val WEBUI_BASE_URL = "https://$WEBUI_VIRTUAL_HOST/index.html"
private val CALLBACK_NAME_REGEX = Regex("^[a-zA-Z0-9_$.]{1,96}$")

/**
 * Embedded KernelSU/APatch-compatible Module WebUI viewer.
 *
 * - Stages `/data/adb/modules/<id>/webroot/` into app-private cache once per session so
 *   binary assets (PNG, WOFF2, SVG), ES modules, and `fetch()` work cleanly over virtual
 *   origin `https://mui.kernelsu.org/` without `file://` CORS failures.
 * - Exposes `window.ksu` (`exec`, `toast`, `fullScreen`, `moduleInfo`) strictly to the
 *   local virtual origin; external URLs are opened outside the WebView so remote pages
 *   never gain access to root commands.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun ModuleWebUiOverlay(
    module: RootModuleEntry,
    en: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    fun t(id: String, english: String) = if (en) english else id

    var stagedRoot by remember(module.id) { mutableStateOf<File?>(null) }
    var stageError by remember(module.id) { mutableStateOf<String?>(null) }
    var isPageLoading by remember(module.id) { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val bridgeExecutor = remember { Executors.newCachedThreadPool() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val webBgColor = cs.background.toArgb()
    val isBusyRefresh = (stagedRoot == null && stageError == null) || isPageLoading
    val refreshRotation = if (isBusyRefresh) {
        val transition = rememberInfiniteTransition(label = "webUiRefreshSpin")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing)),
            label = "webUiRefreshAngle"
        ).value
    } else 0f

    LaunchedEffect(module.id) {
        if (!ShellEscape.isSafeModuleId(module.id)) {
            stageError = t("ID modul tidak valid.", "Invalid module ID.")
            return@LaunchedEffect
        }
        val res = withContext(Dispatchers.IO) {
            if (Shell.isAppGrantedRoot() == false) {
                return@withContext null to t("Akses root diperlukan untuk membuka WebUI.", "Root access is required to open WebUI.")
            }
            val stageDir = File(context.cacheDir, "webui_stage/${module.id}")
            if (stageDir.exists()) stageDir.deleteRecursively()
            stageDir.mkdirs()

            val src = "${RootModulesRepository.MODULES_DIR}/${module.id}/webroot"
            val qSrc = ShellEscape.quote("$src/.")
            val qDst = ShellEscape.quote(stageDir.absolutePath)
            val appUid = context.applicationInfo.uid
            val ok = Shell.cmd(
                "[ -d ${ShellEscape.quote(src)} ] && [ -f ${ShellEscape.quote("$src/index.html")} ] && " +
                    "cp -rf $qSrc $qDst/ && chown -R $appUid:$appUid $qDst && chmod -R u+rwX $qDst"
            ).exec().isSuccess
            if (ok && File(stageDir, "index.html").isFile) {
                stageDir to null
            } else {
                stageDir.deleteRecursively()
                null to t("webroot/index.html tidak ditemukan atau gagal dibaca.", "webroot/index.html not found or unreadable.")
            }
        }
        stagedRoot = res.first
        stageError = res.second
    }

    DisposableEffect(module.id) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.removeJavascriptInterface("_lynxKsu")
                webViewRef?.destroy()
                webViewRef = null
            }
            bridgeExecutor.shutdownNow()
            runCatching { File(context.cacheDir, "webui_stage/${module.id}").deleteRecursively() }
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
    }

    LynxFullScreenOverlay(
        title = module.name,
        subtitle = "WebUI · ${module.id}",
        showBackArrow = true,
        onDismiss = onDismiss,
        actions = {
            IconButton(
                onClick = {
                    webViewRef?.let { wv ->
                        isPageLoading = true
                        wv.reload()
                    }
                },
                enabled = stagedRoot != null && !isPageLoading,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    Icons.Rounded.Refresh,
                    t("Muat ulang", "Reload"),
                    modifier = Modifier.graphicsLayer { rotationZ = refreshRotation }
                )
            }
        }
    ) {
        when {
            stageError != null -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(stageError.orEmpty(), color = cs.error, fontSize = 13.sp)
                }
            }
            stagedRoot == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            t("Menyiapkan WebUI ${module.name}…", "Preparing ${module.name} WebUI…"),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
            else -> {
                val rootDir = stagedRoot!!
                val canonicalRoot = remember(rootDir) { rootDir.canonicalFile }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    update = { it.setBackgroundColor(webBgColor) },
                    factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(webBgColor)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = WebSettings.LOAD_NO_CACHE
                                setSupportZoom(false)
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(cm: ConsoleMessage?): Boolean = true

                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    if (newProgress >= 100) isPageLoading = false
                                }
                            }
                            val wv = this
                            val bridge = object {
                                @JavascriptInterface
                                fun exec(command: String, optionsJson: String?, callbackFunc: String?) {
                                    val cb = callbackFunc?.trim().orEmpty()
                                    if (!CALLBACK_NAME_REGEX.matches(cb)) return
                                    bridgeExecutor.execute {
                                        val (errno, stdout, stderr) = runKsuExec(command, optionsJson, module.id)
                                        val js = "try{window.$cb($errno,${JSONObject.quote(stdout)},${JSONObject.quote(stderr)});}catch(e){}"
                                        mainHandler.post {
                                            runCatching { wv.evaluateJavascript(js, null) }
                                        }
                                    }
                                }

                                @JavascriptInterface
                                fun toast(msg: String?) {
                                    val safe = msg?.take(240).orEmpty()
                                    if (safe.isEmpty()) return
                                    mainHandler.post {
                                        Toast.makeText(ctx, safe, Toast.LENGTH_SHORT).show()
                                    }
                                }

                                @JavascriptInterface
                                fun fullScreen(@Suppress("UNUSED_PARAMETER") enable: Boolean) {
                                    // Full-screen overlay container is already active in Lynx.
                                }

                                @JavascriptInterface
                                fun moduleInfo(): String = JSONObject()
                                    .put("moduleDir", "${RootModulesRepository.MODULES_DIR}/${module.id}")
                                    .put("id", module.id)
                                    .put("version", module.version)
                                    .toString()
                            }
                            addJavascriptInterface(bridge, "_lynxKsu")

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    isPageLoading = true
                                    if (url != null && Uri.parse(url).host == WEBUI_VIRTUAL_HOST) {
                                        view?.evaluateJavascript(KSU_SHIM_JS, null)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isPageLoading = false
                                }

                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        isPageLoading = false
                                    }
                                }

                                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                                    val uri = request?.url ?: return null
                                    if (uri.host != WEBUI_VIRTUAL_HOST) {
                                        return null
                                    }
                                    val rawPath = uri.path.orEmpty().trimStart('/').ifEmpty { "index.html" }
                                    if (rawPath.contains("..") || rawPath.contains('\\') || rawPath.contains('\u0000')) {
                                        return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                                    }
                                    val target = runCatching { File(canonicalRoot, rawPath).canonicalFile }.getOrNull() ?: return null
                                    val rootPrefix = canonicalRoot.path.trimEnd(File.separatorChar) + File.separator
                                    if (!target.path.startsWith(rootPrefix) && target.path != canonicalRoot.path) {
                                        return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                                    }
                                    if (!target.isFile) {
                                        return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                                    }
                                    val mime = resolveMimeType(target.name)
                                    // Inject ksu shim inline before scripts run on HTML pages so module boot scripts always see window.ksu
                                    if (mime == "text/html") {
                                        val html = runCatching { target.readText(Charsets.UTF_8) }.getOrDefault("")
                                        val injected = injectShimIntoHtml(html)
                                        return WebResourceResponse(mime, "utf-8", ByteArrayInputStream(injected.toByteArray(Charsets.UTF_8)))
                                    }
                                    val encoding = if (mime.startsWith("text/") || mime.contains("json") || mime.contains("javascript") || mime.contains("xml")) "utf-8" else null
                                    return WebResourceResponse(mime, encoding, FileInputStream(target))
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val uri = request?.url ?: return true
                                    if (uri.host == WEBUI_VIRTUAL_HOST) return false
                                    // Never load external sites inside the root-bridged WebView.
                                    if (uri.scheme == "https" || uri.scheme == "http") {
                                        runCatching {
                                            ctx.startActivity(
                                                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                    return true
                                }
                            }
                            webViewRef = wv
                            loadUrl(WEBUI_BASE_URL)
                        }
                    }
                )
            }
        }
    }
}

private fun runKsuExec(command: String, optionsJson: String?, moduleId: String): Triple<Int, String, String> {
    if (command.isBlank() || Shell.isAppGrantedRoot() == false) {
        return Triple(1, "", "Root unavailable")
    }
    var cwd = "${RootModulesRepository.MODULES_DIR}/$moduleId"
    val envPrefix = StringBuilder()
    if (!optionsJson.isNullOrBlank()) {
        runCatching {
            val opts = JSONObject(optionsJson)
            val optCwd = opts.optString("cwd", "").trim()
            if (optCwd.startsWith('/') && !optCwd.contains('\u0000') && !optCwd.contains('\n')) {
                cwd = optCwd
            }
            val envObj = opts.optJSONObject("env")
            if (envObj != null) {
                val keys = envObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$"))) {
                        val v = envObj.optString(k, "")
                        envPrefix.append("export ").append(k).append('=').append(ShellEscape.quote(v)).append("; ")
                    }
                }
            }
        }
    }
    val stdout = mutableListOf<String>()
    val stderr = mutableListOf<String>()
    val fullCmd = "${envPrefix}cd ${ShellEscape.quote(cwd)} 2>/dev/null; $command"
    val res = Shell.cmd(fullCmd).to(stdout, stderr).exec()
    return Triple(res.code, stdout.joinToString("\n"), stderr.joinToString("\n"))
}

private fun resolveMimeType(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when (ext) {
        "html", "htm" -> "text/html"
        "js", "mjs", "cjs" -> "application/javascript"
        "css" -> "text/css"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "ico" -> "image/x-icon"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "txt", "md", "log" -> "text/plain"
        "xml" -> "application/xml"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

private fun injectShimIntoHtml(html: String): String {
    val tag = "<script>$KSU_SHIM_JS</script>"
    val headIdx = html.indexOf("<head", ignoreCase = true)
    if (headIdx >= 0) {
        val close = html.indexOf('>', startIndex = headIdx)
        if (close >= 0) {
            return html.substring(0, close + 1) + tag + html.substring(close + 1)
        }
    }
    return tag + html
}

/**
 * Supports both official `kernelsu` npm API (`ksu.exec(cmd, optsJson, callbackNameString)`)
 * and inline callback callers (`ksu.exec(cmd, optsJson, fn)`).
 */
private const val KSU_SHIM_JS = """
(function(){
  if(window.ksu && window.ksu.__lynxReady) return;
  var seq = 0;
  window.ksu = {
    __lynxReady: true,
    exec: function(cmd, options, cb){
      var opts = (typeof options === 'string') ? options : JSON.stringify(options || {});
      var bridge = window._lynxKsu;
      if(!bridge) return;
      if(typeof cb === 'function'){
        var name = '__lynx_ksu_cb_' + (++seq);
        window[name] = function(errno, stdout, stderr){
          try { delete window[name]; } catch(e){}
          cb(errno, stdout, stderr);
        };
        bridge.exec(String(cmd || ''), opts, name);
      } else if(typeof cb === 'string' && cb.length > 0){
        bridge.exec(String(cmd || ''), opts, cb);
      }
    },
    toast: function(msg){ window._lynxKsu && window._lynxKsu.toast(String(msg || '')); },
    fullScreen: function(enable){ window._lynxKsu && window._lynxKsu.fullScreen(!!enable); },
    moduleInfo: function(){ return window._lynxKsu ? window._lynxKsu.moduleInfo() : '{}'; }
  };
})();
"""
