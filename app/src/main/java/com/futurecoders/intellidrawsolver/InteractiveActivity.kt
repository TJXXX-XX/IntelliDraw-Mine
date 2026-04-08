package com.futurecoders.intellidrawsolver

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Base64
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

class InteractiveActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var loadingHint: TextView
    private val isDebugMode = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_interactive)

        TokenManager.init(this)
        InteractiveTaskManager.init(this)

        val taskIdFromIntent = intent.getStringExtra("interactiveTaskId")
        val interactiveTaskId = when {
            !taskIdFromIntent.isNullOrBlank() -> taskIdFromIntent
            !InteractiveTaskManager.taskId.isNullOrBlank() -> InteractiveTaskManager.taskId
            else -> null
        }

        val interactiveJsonFromIntent = intent.getStringExtra("interactiveJson")
        val interactiveJson = interactiveJsonFromIntent?.takeIf { it.isNotBlank() }
            ?: InteractiveTaskManager.interactiveJson?.takeIf { it.isNotBlank() }

        if (interactiveJson.isNullOrBlank() && interactiveTaskId.isNullOrBlank()) {
            Toast.makeText(this, "当前没有可用的3D交互 JSON，请先解题后再点击。", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        webView = findViewById(R.id.myWebView)
        loadingHint = findViewById(R.id.tvLoadingHint)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun showToast(message: String) {
                runOnUiThread {
                    Toast.makeText(this@InteractiveActivity, "来自网页: $message", Toast.LENGTH_SHORT).show()
                }
            }
        }, "AndroidNative")

        webView.loadUrl("file:///android_asset/index.html")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d(
                    "WebViewConsole",
                    "${consoleMessage.message()} -- From line ${consoleMessage.lineNumber()} of ${consoleMessage.sourceId()}",
                )
                return true
            }

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                return super.onJsAlert(view, url, message, result)
            }
        }

        findViewById<Button>(R.id.btnBackToResult).setOnClickListener {
            finish()
        }

        if (!interactiveJson.isNullOrBlank()) {
            hideLoadingHint()
            renderFromRawJson(interactiveJson)
        } else if (!interactiveTaskId.isNullOrBlank()) {
            showLoadingHint("模型正在渲染中，正在实时刷新...")
            pollInteractiveJson(interactiveTaskId)
        } else {
            Toast.makeText(this, "数据异常，未获取到完整 3D 数据", Toast.LENGTH_SHORT).show()
            finish()
        }

        if (isDebugMode) {
            showDebugInputDialog()
        }
    }

    private fun showDebugInputDialog() {
        val input = EditText(this)
        input.hint = "请粘贴 JSON 数据到这里..."
        input.maxLines = 10

        AlertDialog.Builder(this)
            .setTitle("Debug 手动输入模式")
            .setView(input)
            .setPositiveButton("立即渲染") { _, _ ->
                val rawJson = input.text.toString()
                if (rawJson.isNotEmpty()) {
                    renderFromRawJson(rawJson)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun renderFromRawJson(llmJsonOutput: String) {
        try {
            hideLoadingHint()
            val trimmedJson = llmJsonOutput.trim()
            Log.d("3D_DEBUG", "尝试解析 JSON，原始长度: ${llmJsonOutput.length}, trim后长度: ${trimmedJson.length}")
            Log.d("3D_DEBUG", "完整 JSON 内容: $trimmedJson")
            val innerJson = JSONObject(trimmedJson)
            val modelType = innerJson.getJSONObject("model").getString("type")
            val targetHtml = if (modelType == "2D") "2D.html" else "3D.html"
            val base64Json = Base64.encodeToString(llmJsonOutput.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

            var hasInjected = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (hasInjected) return
                    hasInjected = true

                    val jsCode = """
                        (function() {
                            var retryCount = 0;
                            var checkExist = setInterval(function() {
                                retryCount++;
                                if (typeof window.renderModel === 'function') {
                                    try {
                                        var rawData = decodeURIComponent(escape(window.atob('$base64Json')));
                                        window.renderModel(rawData);
                                        clearInterval(checkExist);
                                    } catch(e) {
                                        alert("渲染失败: " + e.message);
                                        clearInterval(checkExist);
                                    }
                                }
                                if (retryCount > 150) {
                                    alert("错误：引擎加载超时，请检查网络环境或重新进入");
                                    clearInterval(checkExist);
                                }
                            }, 100);
                        })();
                    """.trimIndent()

                    webView.evaluateJavascript(jsCode, null)
                }
            }

            webView.loadUrl("file:///android_asset/$targetHtml")
            Toast.makeText(this, "正在调用 $modelType 引擎...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e("3D_DEBUG", "JSON 语法错误内容: $llmJsonOutput")
            Log.e("3D_DEBUG", "JSON 解析错误: ${e.message}")
            Toast.makeText(this, "JSON 语法错误，请重试", Toast.LENGTH_LONG).show()
            showLoadingHint("模型渲染失败，请返回重试")
        }
    }

    private fun pollInteractiveJson(taskId: String) {
        lifecycleScope.launch {
            repeat(240) {
                try {
                    val response = RetrofitInstance.api.getInteractiveStatus(taskId)
                    when (response.status.lowercase()) {
                        "ready" -> {
                            val json = response.interactiveJson
                            if (!json.isNullOrBlank()) {
                                InteractiveTaskManager.interactiveJson = json
                                renderFromRawJson(json)
                                return@launch
                            }
                        }
                        "error" -> {
                            showLoadingHint(response.message.takeIf { it.isNotBlank() } ?: "模型渲染失败，请返回重试")
                            return@launch
                        }
                        else -> {
                            showLoadingHint(response.message.takeIf { it.isNotBlank() } ?: "模型正在渲染中，正在实时刷新...")
                        }
                    }
                } catch (e: Exception) {
                    Log.w("3D_DEBUG", "pollInteractiveJson failed: ${e.message}")
                }
                delay(1000)
            }
            showLoadingHint("模型渲染超时，请稍后再试")
        }
    }

    private fun showLoadingHint(message: String) {
        loadingHint.text = message
        loadingHint.visibility = View.VISIBLE
    }

    private fun hideLoadingHint() {
        loadingHint.visibility = View.GONE
    }
}
