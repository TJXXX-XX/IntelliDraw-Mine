package com.futurecoders.intellidrawsolver

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import android.view.View
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import androidx.core.content.FileProvider
import java.io.File
import android.util.Base64
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance

class InteractiveActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val isDebugMode = false // 【手动开关】设置为 true 开启手动输入测试模式

    // 用于保存拍出来的照片的临时 Uri
    private var cameraImageUri: Uri? = null

    // 【新增】注册真实的拍照启动器
    private val takePictureLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            cameraImageUri?.let { uri ->
                Toast.makeText(this, "正在分析照片，请稍候...", Toast.LENGTH_LONG).show()
                processAndSendImage(uri)
            }
        } else {
            Toast.makeText(this, "拍照取消", Toast.LENGTH_SHORT).show()
        }
    }

    // 1. 注册“相册选图”
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            Toast.makeText(this, "正在上传图片并分析，请稍候...", Toast.LENGTH_LONG).show()
            processAndSendImage(uri)
        }
    }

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
        if (interactiveTaskId.isNullOrBlank()) {
            Toast.makeText(this, "当前没有可用的3D交互结果，请先解题后再点击。", Toast.LENGTH_LONG).show()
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

        // 隐藏拍照/选图入口：直接基于解题步骤里产出的 JSON 渲染交互组件
        findViewById<Button>(R.id.btnUpload).visibility = View.GONE
        findViewById<Button>(R.id.btnCamera).visibility = View.GONE

        renderInteractiveFromTaskId(interactiveTaskId)
    }

    // 2. 将图片转为普通的 Byte 数组 (抛弃 Base64)
    private fun processAndSendImage(uri: Uri) {
        Thread {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                val scaledBitmap = scaleBitmap(originalBitmap, 800)

                val outputStream = ByteArrayOutputStream()
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 80, outputStream)
                val imageBytes = outputStream.toByteArray()

                // 启动两步走的 Dify 交互
                uploadImageAndRunDify(imageBytes)

            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "图片处理失败",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }.start()
    }

    // 3. 第一步：先上传图片拿 ID
    private fun uploadImageAndRunDify(imageBytes: ByteArray) {
        // 直接把图片上传给后端，由后端在同一个 Dify workflow 内拿到 JSON_GENERATOR 输出并返回 taskId
        lifecycleScope.launch {
            try {
                runOnUiThread {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "正在上传图片并生成 3D 交互，请稍候...",
                        Toast.LENGTH_LONG
                    ).show()
                }

                val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", "photo.jpg", requestBody)

                val solveResponse = RetrofitInstance.api.solveProblem(imagePart)
                val interactiveTaskId = solveResponse.interactiveTaskId

                if (interactiveTaskId.isNullOrEmpty()) {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "当前解题命中了缓存，3D 交互需要重新生成（请删除历史或重试）",
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                // 轮询等待 JSON_GENERATOR 生成完成
                var retryCount = 0
                val maxRetries = 60
                while (retryCount < maxRetries) {
                    val status = RetrofitInstance.api.getInteractiveStatus(interactiveTaskId)
                    when (status.status) {
                        "ready" -> {
                            val json = status.interactiveJson
                            if (!json.isNullOrBlank()) {
                                renderFromRawJson(json)
                                return@launch
                            } else {
                                Toast.makeText(
                                    this@InteractiveActivity,
                                    "3D 交互 JSON 为空",
                                    Toast.LENGTH_LONG
                                ).show()
                                return@launch
                            }
                        }

                        "error" -> {
                            Toast.makeText(
                                this@InteractiveActivity,
                                "3D 交互生成失败: ${status.message}",
                                Toast.LENGTH_LONG
                            ).show()
                            return@launch
                        }

                        else -> {
                            delay(2000)
                            retryCount++
                        }
                    }
                }

                Toast.makeText(
                    this@InteractiveActivity,
                    "3D 交互生成超时，请稍后重试",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(
                    this@InteractiveActivity,
                    "生成 3D 交互失败: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun renderInteractiveFromTaskId(interactiveTaskId: String) {
        lifecycleScope.launch {
            try {
                Toast.makeText(this@InteractiveActivity, "正在加载 3D 交互组件...", Toast.LENGTH_LONG).show()

                var retryCount = 0
                val maxRetries = 60

                while (retryCount < maxRetries) {
                    val status = RetrofitInstance.api.getInteractiveStatus(interactiveTaskId)
                    when (status.status) {
                        "ready" -> {
                            val json = status.interactiveJson
                            if (!json.isNullOrBlank()) {
                                renderFromRawJson(json)
                            } else {
                                Toast.makeText(
                                    this@InteractiveActivity,
                                    "3D 交互 JSON 为空",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            return@launch
                        }

                        "error" -> {
                            Toast.makeText(
                                this@InteractiveActivity,
                                "3D 交互生成失败: ${status.message}",
                                Toast.LENGTH_LONG
                            ).show()
                            return@launch
                        }

                        else -> {
                            delay(2000)
                            retryCount++
                        }
                    }
                }

                Toast.makeText(
                    this@InteractiveActivity,
                    "3D 交互生成超时，请稍后重试",
                    Toast.LENGTH_LONG
                ).show()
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

    // 辅助工具：压缩图片
    private fun scaleBitmap(bitmap: Bitmap, maxSideLength: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxSideLength && height <= maxSideLength) return bitmap
        val ratio = width.toFloat() / height.toFloat()
        val finalWidth = if (ratio > 1) maxSideLength else (maxSideLength * ratio).toInt()
        val finalHeight = if (ratio > 1) (maxSideLength / ratio).toInt() else maxSideLength
        return Bitmap.createScaledBitmap(bitmap, finalWidth, finalHeight, true)
    }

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

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)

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