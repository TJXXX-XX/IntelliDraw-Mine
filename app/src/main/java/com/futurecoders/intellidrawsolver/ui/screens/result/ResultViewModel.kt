package com.futurecoders.intellidrawsolver.ui.screens.result

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue import androidx.compose.runtime.mutableStateOf import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.model.SolutionStep
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlinx.coroutines.isActive

class ResultViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
    var uiState by mutableStateOf<ResultUiState>(ResultUiState.Loading("正在启动 AI 引擎..."))
        private set
    var videoState by mutableStateOf<VideoLoadState>(VideoLoadState.Idle)
        private set

    init {
        val encodedUri = savedStateHandle.get<String>("imageUri")
        val historyIdString = savedStateHandle.get<String>("historyId")
        if (historyIdString != null && historyIdString.toIntOrNull() != null && historyIdString != "-1" && historyIdString != "{historyId}") {
            loadHistoryDetail(historyIdString.toInt())
        } else if (encodedUri != null && encodedUri != "{imageUri}") {
            val imageUri = Uri.parse(URLDecoder.decode(encodedUri, StandardCharsets.UTF_8.name()))
            solveProblem(imageUri)
        } else {
            uiState = ResultUiState.Error("图片地址不存在或无效")
        }
    }

    private fun loadHistoryDetail(historyId: Int) {
        viewModelScope.launch {
            uiState = ResultUiState.Loading("正在加载历史记录...")
            try {
                InteractiveTaskManager.clearAll()
                val detail = RetrofitInstance.api.getHistoryDetail(historyId)
                val normalizedVideoUrl = normalizeVideoUrl(detail.solutionVideoUrl)
                if (!detail.interactiveJson.isNullOrBlank()) {
                    InteractiveTaskManager.interactiveJson = detail.interactiveJson
                }
                val response = normalizeSolutionResponse(
                    SolutionResponse(
                        problemTitle = detail.problemTitle,
                        solutionSteps = detail.solutionSteps,
                        solutionVideoUrl = normalizedVideoUrl,
                        videoTaskId = null,
                        videoStatus = if (normalizedVideoUrl.isNullOrEmpty()) "error" else "ready",
                        interactiveJson = detail.interactiveJson,
                        interactiveTaskId = null,
                        interactiveStatus = if (!detail.interactiveJson.isNullOrBlank()) "ready" else "rendering",
                        imageUrl = detail.imageUrl
                    )
                )
                uiState = ResultUiState.Success(response)
                if (!normalizedVideoUrl.isNullOrEmpty()) {
                    videoState = VideoLoadState.Ready(normalizedVideoUrl)
                }
            } catch (e: Exception) {
                uiState = ResultUiState.Error(e.message ?: "加载历史记录失败")
            }
        }
    }

    private fun solveProblem(imageUri: Uri) {
        viewModelScope.launch {
            InteractiveTaskManager.clearAll()
            uiState = ResultUiState.Loading("正在上传题目并唤醒 AI...")
            try {
                val context = getApplication<Application>().applicationContext
                val inputStream = context.contentResolver.openInputStream(imageUri)
                val imageBytes = inputStream?.readBytes()
                inputStream?.close()
                if (imageBytes == null) {
                    uiState = ResultUiState.Error("无法读取图片文件")
                    return@launch
                }
                val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", "photo.jpg", requestBody)
                val response = RetrofitInstance.api.solveProblem(image = imagePart)

                val normalizedResponse = normalizeSolutionResponse(response)

                // 设置 Loading 状态消息
                val initialStatusMsg = normalizedResponse.problemTitle.takeIf { it.isNotBlank() && it != "AI 正在思考..." } ?: "题目上传成功，正在处理..."
                uiState = ResultUiState.Loading(initialStatusMsg)

                if (!normalizedResponse.interactiveJson.isNullOrBlank()) {
                    InteractiveTaskManager.interactiveJson = normalizedResponse.interactiveJson
                } else if (!normalizedResponse.interactiveTaskId.isNullOrBlank()) {
                    InteractiveTaskManager.taskId = normalizedResponse.interactiveTaskId
                }

                if (normalizedResponse.videoStatus == "rendering" && normalizedResponse.videoTaskId != null) {
                    pollVideoStatus(normalizedResponse.videoTaskId)
                } else if (!normalizedResponse.solutionVideoUrl.isNullOrBlank()) {
                    videoState = VideoLoadState.Ready(normalizeVideoUrl(normalizedResponse.solutionVideoUrl)!!)
                    if (normalizedResponse.solutionSteps.isNotEmpty()) {
                        uiState = ResultUiState.Success(normalizedResponse)
                    }
                }
            } catch (e: Exception) {
                uiState = ResultUiState.Error("网络连接超时，请重试")
            }
        }
    }

    private fun pollVideoStatus(taskId: String) {
        videoState = VideoLoadState.Loading(0)
        viewModelScope.launch {
            var retryCount = 0
            val maxRetries = 600
            while (retryCount < maxRetries && isActive) {
                try {
                    val currentDelay = if (uiState is ResultUiState.Loading) 1000L else 5000L
                    delay(currentDelay)

                    val response = RetrofitInstance.api.getVideoStatus(taskId)
                    val normalized = normalizeSolutionResponse(response)

                    if (normalized.solutionSteps.isNotEmpty()) {
                        if (uiState is ResultUiState.Loading) {
                            uiState = ResultUiState.Success(normalized)
                        } else {
                            updateSolutionSteps(normalized)
                        }
                    } else if (uiState is ResultUiState.Loading) {
                        uiState = ResultUiState.Loading(normalized.problemTitle)
                    }

                    when (response.videoStatus) {
                        "ready" -> {
                            val url = normalizeVideoUrl(response.solutionVideoUrl)
                            if (url != null) {
                                videoState = VideoLoadState.Ready(url)
                                updateVideoUrl(url)
                            }
                            return@launch
                        }
                        "error" -> {
                            videoState = VideoLoadState.Error("视频渲染失败")
                            return@launch
                        }
                        "rendering" -> {
                            videoState = VideoLoadState.Loading(retryCount % 99)
                        }
                    }
                    retryCount++
                } catch (e: Exception) {
                    delay(3000)
                    retryCount++
                }
            }
        }
    }

    // --- 核心修复：恢复缺失的解题步骤清洗和符号转换逻辑 ---
    private fun cleanupStepText(raw: String): String {
        // 1. 修复乱码 (Mojibake Fix)
        var text = fixPossibleMojibakePerLine(unescapeJsonLikeText(raw))
            .replace(Regex("^解题步骤\\s*\\d+\\s*"), "")
            .replace(Regex("\"(analysis|steps|title|content|final_answer)\"\\s*:\\s*"), "")
            .replace(Regex("\\$\\$(.*?)\\$\\$", RegexOption.DOT_MATCHES_ALL), "$1")
            .replace("\\left", "").replace("\\right", "")
            .replace("\\\"", "\"").replace("\\\\", "\n")

        // 2. 转换 LaTeX 关键字为 Unicode 符号 (与队友代码同步)
        text = normalizeMathKeywords(text)

        // 3. 转换上下标 (与队友代码同步)
        text = normalizeDisplayMath(text)

        return text.replace(Regex("[ \t]+"), " ").trim()
    }

    private fun normalizeMathKeywords(input: String): String {
        var text = input
        // 使用 LinkedHashMap 保证顺序：长词在前，短词在后
        val map = linkedMapOf(
            // --- 复合几何术语 (长词优先) ---
            "rttriangle" to "Rt△", "rt" to "Rt",
            "isosceles" to "等腰△", "equilateral" to "等边△",
            "parallelogram" to "▱", "quadrilateral" to "四边形",
            "extangle" to "外角∠", "intangle" to "内角∠",

            // --- 基础几何 & 形状 ---
            "triangle" to "△", "angle" to "∠", "perp" to "⊥", "parallel" to "∥",
            "square" to "□", "rect" to "▭", "diamond" to "◇",
            "circle" to "○", "odot" to "⊙", "circ" to "∘", "arc" to "⌒",
            "sector" to "⌔", "degree" to "°", "prime" to "′",

            // --- 相似、全等与逻辑 ---
            "sim" to "∽", "cong" to "≅", "equiv" to "≡", "approx" to "≈",
            "neq" to "≠", "propto" to "∝", "infty" to "∞", "because" to "∵",
            "therefore" to "∴", "forall" to "∀", "exists" to "∃",

            // --- 希腊字母 (高中全集) ---
            "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "Delta" to "Δ",
            "epsilon" to "ε", "zeta" to "ζ", "eta" to "η", "theta" to "θ", "Theta" to "Θ",
            "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "Lambda" to "Λ", "mu" to "μ",
            "nu" to "ν", "xi" to "ξ", "pi" to "π", "Pi" to "Π", "rho" to "ρ",
            "sigma" to "σ", "Sigma" to "Σ", "tau" to "τ", "phi" to "φ", "Phi" to "Φ",
            "chi" to "χ", "psi" to "ψ", "omega" to "ω", "Omega" to "Ω",

            // --- 运算、集合与向量 ---
            "times" to "×", "div" to "÷", "cdot" to "·", "pm" to "±", "mp" to "∓",
            "in" to "∈", "notin" to "∉", "subset" to "⊂", "supset" to "⊃",
            "subseteq" to "⊆", "supseteq" to "⊇", "cup" to "∪", "cap" to "∩",
            "sqrt" to "√", "vec" to "→", "to" to "→", "implies" to "⇒"
        )

        map.forEach { (name, symbol) ->
            // (?i) 忽略大小写, 匹配 \name 或单词边界 \bname\b
            val pattern = "(?i)(\\\\$name|\\b$name\\b)".toRegex()
            text = text.replace(pattern, symbol)
        }

        // 修正向量常见格式 \vec{AB} -> AB→
        text = text.replace("\\\\vec\\{(\\w+)\\}".toRegex(), "$1→")

        return text.replace("*", "×")
    }

    private fun normalizeDisplayMath(input: String): String {
        val supers = mapOf('0' to '\u2070', '1' to '\u00B9', '2' to '\u00B2', '3' to '\u00B3', '4' to '\u2074', '5' to '\u2075', '6' to '\u2076', '7' to '\u2077', '8' to '\u2078', '9' to '\u2079')
        var text = input.replace(Regex("([A-Za-z0-9])\\^\\{?(\\d+)\\}?")) { m ->
            m.groupValues[1] + m.groupValues[2].map { supers[it] ?: it }.joinToString("")
        }
        return text
    }

    private fun fixPossibleMojibake(input: String): String {
        if (input.isBlank()) return input
        return try {
            val bytes = input.toByteArray(Charset.forName("ISO-8859-1"))
            val repaired = String(bytes, Charsets.UTF_8)
            if (repaired.contains("的") || repaired.contains("是")) repaired else input
        } catch (e: Exception) { input }
    }

    private fun fixPossibleMojibakePerLine(input: String) = input.lineSequence().map { fixPossibleMojibake(it) }.joinToString("\n")

    // --- 以下保持你现有的工具函数 ---
    private fun updateSolutionSteps(response: SolutionResponse) {
        val currentState = uiState
        if (currentState is ResultUiState.Success) {
            uiState = ResultUiState.Success(normalizeSolutionResponse(response))
        }
    }

    private fun updateVideoUrl(videoUrl: String) {
        val currentState = uiState
        if (currentState is ResultUiState.Success) {
            if (currentState.solution.solutionVideoUrl == videoUrl) return
            uiState = ResultUiState.Success(currentState.solution.copy(solutionVideoUrl = videoUrl, videoStatus = "ready"))
        }
    }

    private fun normalizeVideoUrl(videoUrl: String?): String? {
        if (videoUrl.isNullOrBlank()) return videoUrl
        return try {
            val sourceUri = Uri.parse(videoUrl)
            val apiBaseUrl = TokenManager.serverUrl.toHttpUrlOrNull() ?: RetrofitInstance.baseHttpUrl
            sourceUri.buildUpon()
                .scheme(apiBaseUrl.scheme)
                .encodedAuthority("${apiBaseUrl.host}:${apiBaseUrl.port}")
                .build().toString()
        } catch (e: Exception) { videoUrl }
    }

    private fun normalizeSolutionResponse(response: SolutionResponse): SolutionResponse {
        val normalizedSteps = normalizeSolutionSteps(response.solutionSteps)
        val normalizedTitle = response.problemTitle.trim().ifBlank {
            normalizedSteps.firstOrNull()?.stepText?.lineSequence()?.firstOrNull()?.take(32) ?: "题目解析"
        }
        return response.copy(problemTitle = normalizedTitle, solutionSteps = normalizedSteps)
    }

    private fun normalizeSolutionSteps(steps: List<SolutionStep>): List<SolutionStep> {
        return steps.mapIndexed { index, step ->
            step.copy(stepNumber = index + 1, stepText = cleanupStepText(step.stepText))
        }
    }

    private fun unescapeJsonLikeText(raw: String): String = raw.replace("\\n", "\n").replace("\\\"", "\"").trim()

    override fun onCleared() {
        super.onCleared()
        InteractiveTaskManager.clearAll()
    }
}

sealed interface ResultUiState {
    data class Loading(val message: String = "正在启动 AI 引擎...") : ResultUiState
    data class Success(val solution: SolutionResponse) : ResultUiState
    data class Error(val message: String) : ResultUiState
}

sealed interface VideoLoadState {
    object Idle : VideoLoadState
    data class Loading(val progress: Int) : VideoLoadState
    data class Ready(val videoUrl: String) : VideoLoadState
    data class Error(val message: String) : VideoLoadState
}