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

        val btnUpload = findViewById<Button>(R.id.btnUpload)
        btnUpload.setOnClickListener {
            if (isDebugMode) {
                showDebugInputDialog() // Debug 模式：弹窗手动输入
            } else {
                pickImageLauncher.launch("image/*") // 正常模式：相册选图
            }
        }

        // 【新增】拍照搜题按钮
        val btnCamera = findViewById<Button>(R.id.btnCamera)
        btnCamera.setOnClickListener {
            if (isDebugMode) {
                showDebugInputDialog() // Debug 模式
            } else {
                // 正常拍照逻辑
                val tempFile = File(cacheDir, "temp_math_problem.jpg")
                cameraImageUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", tempFile)
                cameraImageUri?.let { takePictureLauncher.launch(it) }
            }
        }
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
        // 重新配置网络客户端，给 AI 充足的思考时间（120秒）
        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS) // 连接超时 60秒
            .readTimeout(120, TimeUnit.SECONDS)  // 读取（等待大模型思考）超时 120秒
            .writeTimeout(60, TimeUnit.SECONDS)   // 上传图片超时 60秒
            .build()

        // 【注意！！！这里必须填入你的 Dify API 密钥】
        val apiKey = "app-eexAltSLEdBZpE5ywkrjP4Ar"

        val uploadUrl = "https://api.dify.ai/v1/files/upload"

        // 构建文件上传的表单
        val requestBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("user", "android-student-01")
            .addFormDataPart(
                "file",
                "math_problem.jpg",
                imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
            )
            .build()

        val uploadRequest = Request.Builder()
            .url(uploadUrl)
            .post(requestBody)
            .addHeader("Authorization", "Bearer $apiKey")
            .build()

        client.newCall(uploadRequest).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "图片上传断网了",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val responseData = response.body?.string()
                if (response.isSuccessful && responseData != null) {
                    // 解析上传成功后拿到的文件 ID
                    val resJson = JSONObject(responseData)
                    val fileId = resJson.getString("id")
                    Log.d("DifyResponse", "图片上传成功，拿到ID: $fileId")

                    // 第一步成功后，紧接着进行第二步：带着 ID 找大模型做题
                    runWorkflowWithFile(client, apiKey, fileId)
                } else {
                    Log.e("DifyResponse", "上传图片报错: $responseData")
                    runOnUiThread {
                        Toast.makeText(
                            this@InteractiveActivity,
                            "图片传不上去",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        })
    }

    // 4. 第二步：执行工作流推理
    private fun runWorkflowWithFile(client: OkHttpClient, apiKey: String, fileId: String) {
        val url = "https://api.dify.ai/v1/workflows/run"

        // 构建文件对象
        val fileObj = JSONObject()
        fileObj.put("type", "image")
        fileObj.put("transfer_method", "local_file")
        fileObj.put("upload_file_id", fileId)

        // 将文件对象放入 inputs 的 question 字段
        val inputsObj = JSONObject()
        inputsObj.put("question", fileObj)

        val jsonBody = JSONObject()
        jsonBody.put("inputs", inputsObj)
        jsonBody.put("response_mode", "blocking")
        jsonBody.put("user", "android-student-01")

        val filesArray = JSONArray()
        filesArray.put(fileObj)
        jsonBody.put("files", filesArray)

        val requestBody = jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())

        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .addHeader("Authorization", "Bearer $apiKey")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    Toast.makeText(
                        this@InteractiveActivity,
                        "大模型分析断网了",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val responseData = response.body?.string()
                Log.d("DifyResponse", "大模型返回了: $responseData")

                if (response.isSuccessful && responseData != null) {
                    try {
                        val resJson = JSONObject(responseData)
                        val outputs = resJson.getJSONObject("data").getJSONObject("outputs")
                        val llmJsonOutput = outputs.getString("result") // 获取 Dify 返回的原始 JSON 字符串

                        runOnUiThread {
                            renderFromRawJson(llmJsonOutput)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        runOnUiThread {
                            Toast.makeText(
                                this@InteractiveActivity,
                                "数据解析或页面切换失败",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(
                            this@InteractiveActivity,
                            "大模型 API 报错了",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        })
    }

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