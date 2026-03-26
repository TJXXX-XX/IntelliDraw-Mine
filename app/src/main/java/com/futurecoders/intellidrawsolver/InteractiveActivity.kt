package com.futurecoders.intellidrawsolver

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.Log
import android.util.Base64
import android.webkit.WebView
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import org.json.JSONObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance

class InteractiveActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val isDebugMode = false // 【手动开关】设置为 true 开启手动输入测试模式

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_interactive)

        // 确保 Retrofit 调用能带上 Authorization header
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
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // 【新增适配设置】
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
        }

        // 在 webView.settings.apply 块之后添加
        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun showToast(message: String) {
                runOnUiThread {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "来自网页: $message",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }, "AndroidNative")

        webView.loadUrl("file:///android_asset/index.html")

        // 启用 WebView 调试，可以在 Logcat 看到 JavaScript 的 console.log
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage): Boolean {
                Log.d("WebViewConsole", "${consoleMessage.message()} -- From line ${consoleMessage.lineNumber()} of ${consoleMessage.sourceId()}")
                return true
            }

            // 这一步能让 JS 的 alert() 在 Android 上正常弹出对话框
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                return super.onJsAlert(view, url, message, result)
            }
        }

        // 底部导航按钮：解题步骤 / 实时交互
        findViewById<Button>(R.id.btnUpload).setOnClickListener {
            finish()
        }
        findViewById<Button>(R.id.btnCamera).setOnClickListener {
            // 当前页就是实时交互，不需要额外动作
        }

        if (!interactiveJson.isNullOrBlank()) {
            renderFromRawJson(interactiveJson)
        } else {
            renderInteractiveFromTaskId(interactiveTaskId!!)
        }
    }

    private fun renderInteractiveFromTaskId(interactiveTaskId: String) {
        lifecycleScope.launch {
            try {
                Toast.makeText(this@InteractiveActivity, "正在加载 3D 交互组件...", Toast.LENGTH_LONG).show()

                var rendered = false
                var retryCount = 0
                val maxRetries = 60 // 最多等待约 120s

                while (!rendered && retryCount < maxRetries) {
                    val status = RetrofitInstance.api.getInteractiveStatus(interactiveTaskId)
                    when (status.status) {
                        "ready" -> {
                            val json = status.interactiveJson
                            if (!json.isNullOrBlank()) {
                                renderFromRawJson(json)
                                rendered = true
                            } else {
                                Toast.makeText(this@InteractiveActivity, "3D 交互 JSON 为空", Toast.LENGTH_LONG).show()
                            }
                        }

                        "error" -> {
                            Toast.makeText(
                                this@InteractiveActivity,
                                "3D 交互生成失败: ${status.message}",
                                Toast.LENGTH_LONG
                            ).show()
                            rendered = true
                        }

                        else -> {
                            // rendering: 等待生成完成再渲染（不会再次触发 Dify，只是等结果就绪）
                            delay(2000)
                            retryCount++
                        }
                    }
                }

                if (!rendered) {
                    Toast.makeText(this@InteractiveActivity, "3D 交互生成超时，请稍后重试", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    this@InteractiveActivity,
                    "加载 3D 交互失败: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // 4. runWorkflowWithFile 已废弃：3D 交互不再由 App 直连 Dify

    /**
     * 【新增】Debug 模式专用的手动输入弹窗
     */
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

    /**
     * 核心渲染入口：将原始 JSON 字符串注入到对应的 HTML 模板中
     * 采用反引号注入法和轮询检查机制，确保 100% 渲染成功
     */
    private fun renderFromRawJson(llmJsonOutput: String) {
        try {
            val innerJson = JSONObject(llmJsonOutput)
            val modelType = innerJson.getJSONObject("model").getString("type")
            val targetHtml = if (modelType == "2D_FUNCTION") "2D.html" else "3D.html"

            // 【关键改动】：使用 Base64 编码原始字符串，彻底避开转义符、换行符冲突
            val base64Json = Base64.encodeToString(llmJsonOutput.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

            var hasInjected = false
            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

                    // 有些机型会触发多次 onPageFinished（尤其本地 asset 加载），
                    // 防止重复 evaluateJavascript 导致 renderModel 被调用多次。
                    if (hasInjected) return
                    hasInjected = true

                    // 【关键改动】：在 JS 端解码。decodeURIComponent(escape(...)) 用于完美处理中文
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
                        if (retryCount > 50) {
                            alert("错误：引擎加载超时");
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
            Toast.makeText(this, "JSON 解析出错: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}