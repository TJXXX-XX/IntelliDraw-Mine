package com.futurecoders.intellidrawsolver.ui.screens.result

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.model.SolutionStep
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.math.max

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

        if (
            historyIdString != null &&
            historyIdString.toIntOrNull() != null &&
            historyIdString != "-1" &&
            historyIdString != "{historyId}"
        ) {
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
                // 从历史记录进入：先清空旧缓存，避免误用其它题目的 interactiveJson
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
            uiState = ResultUiState.Loading("正在上传题目...")
            try {
                // 新的解题开始前清理旧的 3D 状态，避免主界面按钮复用到错误 JSON
                InteractiveTaskManager.clearAll()

                val context = getApplication<Application>().applicationContext
                val inputStream = context.contentResolver.openInputStream(imageUri)
                val imageBytes = inputStream?.readBytes()
                inputStream?.close()

                if (imageBytes == null) {
                    uiState = ResultUiState.Error("无法读取图片文件")
                    return@launch
                }

                val imageSizeKB = imageBytes.size / 1024
                Log.d("ResultViewModel", "图片大小: ${imageSizeKB}KB")
                if (imageSizeKB < 10) {
                    uiState = ResultUiState.Error("图片太小(${imageSizeKB}KB)，请重新选择更清晰的图片")
                    return@launch
                }

                val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", "photo.jpg", requestBody)
                val response = RetrofitInstance.api.solveProblem(image = imagePart)
                val normalizedResponse = normalizeSolutionResponse(
                    response.copy(solutionVideoUrl = normalizeVideoUrl(response.solutionVideoUrl))
                )

                // ====== 核心修改区 1：强制保持 Loading 直到拿到步骤 ======
                if (normalizedResponse.solutionSteps.isEmpty()) {
                    val statusMsg = normalizedResponse.problemTitle.takeIf { it.isNotBlank() && it != "AI 正在思考..." } 
                        ?: "题目上传成功，正在排队处理..."
                    uiState = ResultUiState.Loading(statusMsg)
                } else {
                    uiState = ResultUiState.Success(normalizedResponse)
                }
                // =======================================================

                // 缓存最近一次的 3D 数据：优先 interactiveJson，其次才是 interactiveTaskId（轮询）
                if (!normalizedResponse.interactiveJson.isNullOrBlank()) {
                    InteractiveTaskManager.interactiveJson = normalizedResponse.interactiveJson
                } else {
                    normalizedResponse.interactiveTaskId?.let { taskId ->
                        if (taskId.isNotBlank()) {
                            InteractiveTaskManager.taskId = taskId
                        }
                    }
                }

                if (normalizedResponse.videoStatus == "rendering" && normalizedResponse.videoTaskId != null) {
                    pollVideoStatus(normalizedResponse.videoTaskId)
                } else if (!normalizedResponse.solutionVideoUrl.isNullOrBlank()) {
                    videoState = VideoLoadState.Ready(normalizedResponse.solutionVideoUrl)
                }
            } catch (e: Exception) {
                uiState = ResultUiState.Error(e.message ?: "未知网络错误")
            }
        }
    }

    private fun pollVideoStatus(taskId: String) {
        videoState = VideoLoadState.Loading(0)

        viewModelScope.launch {
            var retryCount = 0
            // 极大增加重试次数，确保至少能等 3~5 分钟
            val maxRetries = 300  

            while (retryCount < maxRetries) {
                try {
                    // 动态退避策略：
                    // 如果还没拿到解题步骤，说明 Dify 还在推流，轮询快一点（800ms）
                    // 如果已经拿到了解题步骤（进入了 Success 页面），说明目前纯在等后台的视频渲染，轮询慢一点（3秒），减轻服务器压力并延长总等待时间
                    val currentDelay = if (uiState is ResultUiState.Loading) 800L else 3000L
                    delay(currentDelay)
                    
                    val response = RetrofitInstance.api.getVideoStatus(taskId)
                    Log.d("ResultViewModel", "轮询结果: 视频状态=${response.videoStatus}, 步骤数量=${response.solutionSteps.size}")
                    
                    // 1. 更新 UI 上的步骤列表 (流式感来源)
                    if (response.solutionSteps.isNotEmpty()) {
                        val currentState = uiState
                        if (currentState is ResultUiState.Loading) {
                            // 【修复关键】：如果之前是 Loading，说明这是第一次拿到步骤，立马切入真正的答题界面！
                            uiState = ResultUiState.Success(normalizeSolutionResponse(response))
                        } else {
                            // 如果已经是 Success，就静默更新步骤内容
                            updateSolutionSteps(response)
                        }
                    } else {
                        // 如果步骤还是空的，说明后端还在走节点，把后端的 message（存在 problemTitle 里）拿出来展示
                        if (uiState is ResultUiState.Loading) {
                            uiState = ResultUiState.Loading(response.problemTitle)
                        }
                    }
                    
                    // 2. 更新标题
                    updateProblemTitle(response.problemTitle)
                    
                    // 3. 检查 3D 组件是否就绪
                    if (response.interactiveStatus == "ready" && !response.interactiveJson.isNullOrBlank()) {
                        InteractiveTaskManager.interactiveJson = response.interactiveJson
                    }
                    
                    // 4. 检查视频是否完成
                    when (response.videoStatus) {
                        "ready" -> {
                            val normalizedVideoUrl = normalizeVideoUrl(response.solutionVideoUrl)
                            if (normalizedVideoUrl != null) {
                                videoState = VideoLoadState.Ready(normalizedVideoUrl)
                                updateVideoUrl(normalizedVideoUrl)
                            } else {
                                videoState = VideoLoadState.Error("视频地址为空")
                            }
                            return@launch
                        }

                        "error" -> {
                            videoState = VideoLoadState.Error("视频加载失败")
                            return@launch
                        }

                        "rendering" -> {
                            // 保持视频加载状态，如果是 3 秒一跳，用户至少可以等 15 分钟不超时
                            videoState = VideoLoadState.Loading(50)  
                        }
                    }

                    retryCount++
                } catch (e: Exception) {
                    Log.e("ResultViewModel", "轮询失败: ${e.message}", e)
                    // 出错时慢一点重试
                    delay(2000)
                    retryCount++
                }
            }

            videoState = VideoLoadState.Error("视频加载超时，请稍后刷新重试")
        }
    }
    
    private fun updateSolutionSteps(response: SolutionResponse) {
        val currentState = uiState
        if (currentState is ResultUiState.Success) {
            val normalizedResponse = normalizeSolutionResponse(response)
            uiState = ResultUiState.Success(normalizedResponse)
        }
    }
    
    private fun updateProblemTitle(title: String) {
        val currentState = uiState
        if (currentState is ResultUiState.Success) {
            val updatedSolution = currentState.solution.copy(problemTitle = title)
            uiState = ResultUiState.Success(updatedSolution)
        }
    }

    // 交互 JSON 按你的需求：不在 Result 页轮询，进入 InteractiveActivity 时只拉取一次。

    private fun updateVideoUrl(videoUrl: String) {
        val currentState = uiState
        if (currentState is ResultUiState.Success) {
            uiState = ResultUiState.Success(
                currentState.solution.copy(
                    solutionVideoUrl = videoUrl,
                    videoStatus = "ready",
                )
            )
        }
    }

    private fun normalizeVideoUrl(videoUrl: String?): String? {
        if (videoUrl.isNullOrBlank()) {
            return videoUrl
        }

        return try {
            val sourceUri = Uri.parse(videoUrl)
            val baseUrl = RetrofitInstance.baseHttpUrl

            val host = sourceUri.host.orEmpty()
            val shouldRewriteHost = host == "localhost" || host == "127.0.0.1" || host.startsWith("192.168.") || host.startsWith("10.") || host.startsWith("172.")

            if (!shouldRewriteHost) {
                videoUrl
            } else {
                sourceUri.buildUpon()
                    .scheme(baseUrl.scheme)
                    .encodedAuthority(baseUrl.host + if (baseUrl.port != 80 && baseUrl.port != 443) ":${baseUrl.port}" else "")
                    .build()
                    .toString()
            }
        } catch (e: Exception) {
            Log.w("ResultViewModel", "视频 URL 归一化失败: $videoUrl", e)
            videoUrl
        }
    }

    private fun normalizeSolutionResponse(response: SolutionResponse): SolutionResponse {
        val normalizedSteps = normalizeSolutionSteps(response.solutionSteps)
        val fallbackTitle = normalizedSteps.firstOrNull()
            ?.stepText
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            .orEmpty()

        val normalizedTitle = response.problemTitle
            .trim()
            .ifBlank { if (fallbackTitle.isNotBlank()) fallbackTitle.take(32) else "题目解析" }

        return response.copy(
            problemTitle = normalizedTitle,
            solutionSteps = normalizedSteps,
        )
    }

    private fun normalizeSolutionSteps(steps: List<SolutionStep>): List<SolutionStep> {
        val normalized = mutableListOf<SolutionStep>()

        steps.forEachIndexed { index, step ->
            val expanded = extractLegacyStructuredSteps(step.stepText, step.videoTimestamp)
            if (expanded.isNotEmpty()) {
                normalized += expanded
            } else {
                val cleanedText = cleanupStepText(step.stepText)
                if (cleanedText.isNotBlank()) {
                    normalized += step.copy(stepText = cleanedText)
                } else if (index == 0) {
                    normalized += step.copy(stepText = "暂无可展示的解题步骤")
                }
            }
        }

        return normalized.mapIndexed { index, step ->
            step.copy(
                stepNumber = index + 1,
                videoTimestamp = max(step.videoTimestamp, 0L),
            )
        }
    }

    private fun extractLegacyStructuredSteps(raw: String, defaultTimestamp: Long): List<SolutionStep> {
        val normalized = raw
            .replace("\r\n", "\n")
            .replace("\\n", "\n")
            .trim()

        val markers = listOf("\"analysis\"", "\"steps\"", "\"title\"", "\"content\"")
        if (markers.none { normalized.contains(it) }) {
            return emptyList()
        }

        val extracted = mutableListOf<String>()

        Regex(
            "\"analysis\"\\s*:\\s*\"([\\s\\S]*?)\"(?=,\\s*\"steps\"|,\\s*\"title\"|$)",
            setOf(RegexOption.DOT_MATCHES_ALL),
        ).find(normalized)?.groupValues?.getOrNull(1)?.let { analysis ->
            val cleaned = cleanupStepText(unescapeJsonLikeText(analysis))
            if (cleaned.isNotBlank()) {
                extracted += "题目分析\n$cleaned"
            }
        }

        val titleContentRegex = Regex(
            "\"title\"\\s*:\\s*\"([\\s\\S]*?)\"\\s*,\\s*\"content\"\\s*:\\s*\"([\\s\\S]*?)\"(?=\\s*,\\s*\\{|\\s*\\]|$)",
            setOf(RegexOption.DOT_MATCHES_ALL),
        )
        titleContentRegex.findAll(normalized).forEach { match ->
            val title = cleanupStepText(unescapeJsonLikeText(match.groupValues[1]))
            val content = cleanupStepText(unescapeJsonLikeText(match.groupValues[2]))
            val merged = listOf(title, content).filter { it.isNotBlank() }.joinToString("\n")
            if (merged.isNotBlank()) {
                extracted += merged
            }
        }

        if (extracted.isEmpty()) {
            val cleaned = cleanupStepText(
                normalized
                    .replace(Regex("^解题步骤\\s*\\d+\\s*"), "")
                    .replace(Regex("\"(analysis|steps|title|content|final_answer)\"\\s*:\\s*"), "")
            )
            if (cleaned.isNotBlank()) {
                extracted += cleaned
            }
        }

        return extracted.mapIndexed { index, text ->
            SolutionStep(
                stepNumber = index + 1,
                stepText = text,
                videoTimestamp = defaultTimestamp,
            )
        }
    }

    private fun cleanupStepText(raw: String): String {
        var text = unescapeJsonLikeText(raw)
            .replace(Regex("^解题步骤\\s*\\d+\\s*"), "")
            .replace(Regex("\"(analysis|steps|title|content|final_answer)\"\\s*:\\s*"), "")
            .replace(Regex("\\$\\$(.*?)\\$\\$", RegexOption.DOT_MATCHES_ALL), "$1")
            .replace(Regex("(?<![A-Za-z])n(?=(\\\\|[A-Z\\u4e00-\\u9fa5]))"), "\n")
            .replace("\\(", "")
            .replace("\\)", "")
            .replace("\\[", "")
            .replace("\\]", "")
            .replace("\\,", " ")
            .replace("\\;", " ")
            .replace("\\:", " ")
            .replace("\\!", "")
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\\"", "\"")
            .replace("\\\\", "\n")

        return text
            .replace(Regex("[ \t]+"), " ")
            .replace(" \n", "\n")
            .replace("\n ", "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
            .trim('"', ',', '，')
    }

    private fun unescapeJsonLikeText(raw: String): String {
        return raw
            .replace("\\r\\n", "\n")
            .replace("\\n", "\n")
            .replace("\\t", " ")
            .replace("\\\"", "\"")
            .replace("\\/", "/")
            .trim()
    }
}

sealed interface ResultUiState {
    // 增加 message 字段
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
