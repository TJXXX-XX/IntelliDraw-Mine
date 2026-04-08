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
import retrofit2.HttpException
import java.net.URLDecoder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import kotlin.math.max

class ResultViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {

    var uiState by mutableStateOf<ResultUiState>(ResultUiState.Loading("正在处理中..."))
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
            uiState = ResultUiState.Error("请求失败，请重试")
        }
    }

    private fun loadHistoryDetail(historyId: Int) {
        viewModelScope.launch {
            uiState = ResultUiState.Loading("正在处理中...")
            try {
                // 浠庡巻鍙茶褰曡繘鍏ワ細鍏堟竻绌烘棫缂撳瓨锛岄伩鍏嶈鐢ㄥ叾瀹冮鐩殑 interactiveJson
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
                if (e is HttpException && e.code() == 401) {
                    uiState = ResultUiState.Error("请求失败，请重试")
                } else {
                    uiState = ResultUiState.Error(e.message ?: "鍔犺浇鍘嗗彶璁板綍澶辫触")
                }
            }
        }
    }

    private fun solveProblem(imageUri: Uri) {
        viewModelScope.launch {
            uiState = ResultUiState.Loading("正在处理中...")
            try {
                // 鏂扮殑瑙ｉ寮€濮嬪墠娓呯悊鏃х殑 3D 鐘舵€侊紝閬垮厤涓荤晫闈㈡寜閽鐢ㄥ埌閿欒 JSON
                InteractiveTaskManager.clearAll()

                val context = getApplication<Application>().applicationContext
                val inputStream = context.contentResolver.openInputStream(imageUri)
                val imageBytes = inputStream?.readBytes()
                inputStream?.close()

                if (imageBytes == null) {
                    uiState = ResultUiState.Error("请求失败，请重试")
                    return@launch
                }

                val imageSizeKB = imageBytes.size / 1024
                Log.d("ResultViewModel", "鍥剧墖澶у皬: ${imageSizeKB}KB")
                if (imageSizeKB < 10) {
                    uiState = ResultUiState.Error("请求失败，请重试")
                    return@launch
                }

                val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", "photo.jpg", requestBody)
                val response = RetrofitInstance.api.solveProblem(image = imagePart)
                val normalizedResponse = normalizeSolutionResponse(
                    response.copy(solutionVideoUrl = normalizeVideoUrl(response.solutionVideoUrl))
                )

                // ====== 鏍稿績淇敼鍖?1锛氬己鍒朵繚鎸?Loading 鐩村埌鎷垮埌姝ラ ======
                if (normalizedResponse.solutionSteps.isEmpty()) {
                    val statusMsg = normalizedResponse.problemTitle.takeIf { it.isNotBlank() && it != "AI 姝ｅ湪鎬濊€?.." } 
                        ?: "棰樼洰涓婁紶鎴愬姛锛屾鍦ㄦ帓闃熷鐞?.."
                    uiState = ResultUiState.Loading(statusMsg)
                } else {
                    uiState = ResultUiState.Success(normalizedResponse)
                }
                // =======================================================

                // 缂撳瓨鏈€杩戜竴娆＄殑 3D 鏁版嵁锛氫紭鍏?interactiveJson锛屽叾娆℃墠鏄?interactiveTaskId锛堣疆璇級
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
                if (e is HttpException && e.code() == 401) {
                    uiState = ResultUiState.Error("请求失败，请重试")
                } else {
                    uiState = ResultUiState.Error(e.message ?: "鏈煡缃戠粶閿欒")
                }
            }
        }
    }

    private fun pollVideoStatus(taskId: String) {
        videoState = VideoLoadState.Loading(0)

        viewModelScope.launch {
            var retryCount = 0
            val maxRetries = 300

            while (retryCount < maxRetries) {
                try {
                    val currentDelay = if (uiState is ResultUiState.Loading) 800L else 3000L
                    delay(currentDelay)

                    val response = RetrofitInstance.api.getVideoStatus(taskId)
                    Log.d(
                        "ResultViewModel",
                        "poll status=${response.videoStatus}, steps=${response.solutionSteps.size}",
                    )

                    if (response.solutionSteps.isNotEmpty()) {
                        if (uiState is ResultUiState.Loading) {
                            uiState = ResultUiState.Success(normalizeSolutionResponse(response))
                        } else {
                            updateSolutionSteps(response)
                        }
                    } else if (uiState is ResultUiState.Loading) {
                        uiState = ResultUiState.Loading(response.problemTitle)
                    }

                    updateProblemTitle(response.problemTitle)

                    if (response.interactiveStatus == "ready" && !response.interactiveJson.isNullOrBlank()) {
                        InteractiveTaskManager.interactiveJson = response.interactiveJson
                    }

                    when (response.videoStatus) {
                        "ready" -> {
                            val normalizedVideoUrl = normalizeVideoUrl(response.solutionVideoUrl)
                            if (normalizedVideoUrl != null) {
                                videoState = VideoLoadState.Ready(normalizedVideoUrl)
                                updateVideoUrl(normalizedVideoUrl)
                            } else {
                                videoState = VideoLoadState.Error("Video generation failed")
                            }
                            return@launch
                        }

                        "error" -> {
                            videoState = VideoLoadState.Error("Video generation failed")
                            return@launch
                        }

                        "rendering" -> {
                            videoState = VideoLoadState.Loading(50)
                        }
                    }

                    retryCount++
                } catch (e: Exception) {
                    Log.e("ResultViewModel", "poll failed: ${e.message}", e)
                    delay(2000)
                    retryCount++
                }
            }

            videoState = VideoLoadState.Error("Video generation failed")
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

    // 浜や簰 JSON 鎸変綘鐨勯渶姹傦細涓嶅湪 Result 椤佃疆璇紝杩涘叆 InteractiveActivity 鏃跺彧鎷夊彇涓€娆°€?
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
            Log.w("ResultViewModel", "瑙嗛 URL 褰掍竴鍖栧け璐? $videoUrl", e)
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
            .ifBlank { if (fallbackTitle.isNotBlank()) fallbackTitle.take(32) else "棰樼洰瑙ｆ瀽" }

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
                    normalized += step.copy(stepText = "鏆傛棤鍙睍绀虹殑瑙ｉ姝ラ")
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
                extracted += "棰樼洰鍒嗘瀽\n$cleaned"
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
            .replace(Regex("^\u6B65\u9AA4\\s*\\d+\\s*"), "")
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
        var text = fixPossibleMojibakePerLine(fixPossibleMojibake(unescapeJsonLikeText(raw)))
            .replace(Regex("^\u6B65\u9AA4\\s*\\d+\\s*"), "")
            .replace(Regex("\"(analysis|steps|title|content|final_answer)\"\\s*:\\s*"), "")
            .replace(Regex("\\$\\$(.*?)\\$\\$", RegexOption.DOT_MATCHES_ALL), "$1")
            .replace(Regex("(?<![A-Za-z])n(?=(\\\\|[A-Z\\u4e00-\\u9fa5]))"), "\n")
            .replace("\\,", " ")
            .replace("\\;", " ")
            .replace("\\:", " ")
            .replace("\\!", "")
            .replace("\\left", "")
            .replace("\\right", "")
            .replace("\\times", "times")
            .replace("\\cdot", "cdot")
            .replace("\\div", "div")
            .replace("\\pm", "pm")
            .replace("\\mp", "mp")
            .replace("\\leq", "leq")
            .replace("\\geq", "geq")
            .replace("\\neq", "neq")
            .replace("\\approx", "approx")
            .replace("\\infty", "infty")
            .replace("\\therefore", "therefore")
            .replace("\\because", "because")
            .replace("\\triangle", "triangle")
            .replace("\\circ", "circ")
            .replace("\\degree", "deg")
            .replace("\\rightarrow", "rightarrow")
            .replace("\\leftarrow", "leftarrow")
            .replace("\\leftrightarrow", "leftrightarrow")
            .replace("\\perp", "perp")
            .replace("\\parallel", "parallel")
            .replace("\\subset", "subset")
            .replace("\\subseteq", "subseteq")
            .replace("\\cap", "cap")
            .replace("\\cup", "cup")
            .replace("\\\"", "\"")
            .replace("\\\\", "\n")
            .replace("*", "\u00D7")

        text = normalizeMathKeywords(text)
        text = normalizeDisplayMath(text)

        return text
            .replace(Regex("[ \t]+"), " ")
            .replace(" \n", "\n")
            .replace("\n ", "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
            .trim('"', ',', '.', ';', ':')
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

    private fun fixPossibleMojibake(input: String): String {
        if (input.isBlank()) return input
        val suspicious = Regex("[鍙鍚鍒鍔鍜鍞鍟鍢鍤鍥鍦鍧鍪鍩鍫鍬鍭鏄鏈鏉鏍鏁鏃鎴璁楠]").containsMatchIn(input)
        if (!suspicious) return input
        return try {
            val repaired = String(input.toByteArray(Charset.forName("GBK")), Charsets.UTF_8)
            val oldHan = input.count { it in '\u4e00'..'\u9fff' }
            val newHan = repaired.count { it in '\u4e00'..'\u9fff' }
            if (newHan >= oldHan) repaired else input
        } catch (_: Exception) {
            input
        }
    }

    private fun fixPossibleMojibakePerLine(input: String): String {
        return input.lineSequence().map { fixPossibleMojibake(it) }.joinToString("\n")
    }

    private fun normalizeDisplayMath(input: String): String {
        var text = input
            .replace(Regex("\\((\\d+)\\)\\s*/\\s*\\((\\d+)\\)"), "$1/$2")
            .replace(Regex("\\((\\d+/\\d+)\\)"), "$1")

        val superscript = mapOf(
            '0' to '\u2070', '1' to '\u00B9', '2' to '\u00B2', '3' to '\u00B3',
            '4' to '\u2074', '5' to '\u2075', '6' to '\u2076', '7' to '\u2077',
            '8' to '\u2078', '9' to '\u2079', '+' to '\u207A', '-' to '\u207B',
            '=' to '\u207C', '(' to '\u207D', ')' to '\u207E', 'n' to '\u207F'
        )
        val subscript = mapOf(
            '0' to '\u2080', '1' to '\u2081', '2' to '\u2082', '3' to '\u2083',
            '4' to '\u2084', '5' to '\u2085', '6' to '\u2086', '7' to '\u2087',
            '8' to '\u2088', '9' to '\u2089', '+' to '\u208A', '-' to '\u208B',
            '=' to '\u208C', '(' to '\u208D', ')' to '\u208E'
        )

        fun toSup(exp: String): String = exp.map { superscript[it] ?: it }.joinToString("")
        fun toSub(exp: String): String = exp.map { subscript[it] ?: it }.joinToString("")

        text = text.replace(Regex("([A-Za-z0-9\\)\\]])\\^\\{([0-9+\\-=()n]{1,8})\\}")) {
            "${it.groupValues[1]}${toSup(it.groupValues[2])}"
        }
        text = text.replace(Regex("([A-Za-z0-9\\)\\]])\\^([0-9+\\-=()n]{1,8})")) {
            "${it.groupValues[1]}${toSup(it.groupValues[2])}"
        }
        text = text.replace(Regex("(\\d)\\^(?=\\s|$|[,.;:!?)])"), "$1\u00B0")
        text = text.replace("^\u00B0", "\u00B0")

        text = text.replace(Regex("\\\\frac\\{([0-9+\\-]{1,4})\\}\\{([0-9+\\-]{1,4})\\}")) { m ->
            "${toSup(m.groupValues[1])}\u2044${toSub(m.groupValues[2])}"
        }
        text = text.replace(Regex("(?<!\\w)(\\d{1,3})\\s*/\\s*(\\d{1,3})(?!\\w)")) {
            "${toSup(it.groupValues[1])}\u2044${toSub(it.groupValues[2])}"
        }
        text = text.replace(Regex("\\((\\d+(?:[./]\\d+)?)\\)"), "$1")
        return text
    }

    private fun normalizeMathKeywords(input: String): String {
        var text = input
        val greekMap = mapOf(
            "alpha" to "\u03B1",
            "beta" to "\u03B2",
            "gamma" to "\u03B3",
            "theta" to "\u03B8",
            "lambda" to "\u03BB",
            "pi" to "\u03C0",
        )

        // \alpha / \theta -> α / θ
        greekMap.forEach { (name, symbol) ->
            text = text.replace(Regex("(?i)\\\\$name"), symbol)
        }

        text = text.replace(
            Regex("(?i)\\b(sin|cos|tan|cot|sec|csc)\\s*\\\\?(alpha|beta|gamma|theta|lambda|pi)(?![a-z])")
        ) { m ->
            val trig = m.groupValues[1].lowercase()
            val greek = greekMap[m.groupValues[2].lowercase()] ?: m.groupValues[2]
            trig + greek
        }

        // \vec{DC1} / vecDC1 -> →DC1
        text = text.replace(Regex("(?i)\\\\vec\\s*\\{\\s*([A-Za-z][A-Za-z0-9]*)\\s*\\}")) { m ->
            "\u2192${m.groupValues[1]}"
        }
        text = text.replace(Regex("(?i)\\bvec\\s*([A-Za-z][A-Za-z0-9]*)\\b")) { m ->
            "\u2192${m.groupValues[1]}"
        }

        // \sqrt{2} / sqrt2 -> √2
        text = text.replace(Regex("(?i)\\\\sqrt\\s*\\{\\s*([^{}\\s]+)\\s*\\}")) { m ->
            "\u221A${m.groupValues[1]}"
        }
        text = text.replace(Regex("(?i)\\bsqrt\\s*([A-Za-z0-9]+)\\b")) { m ->
            "\u221A${m.groupValues[1]}"
        }

        val map = mapOf(
            "subseteq" to "\u2286",
            "subset" to "\u2282",
            "supseteq" to "\u2287",
            "supset" to "\u2283",
            "cap" to "\u2229",
            "cup" to "\u222A",
            "theta" to "\u03B8",
            "alpha" to "\u03B1",
            "beta" to "\u03B2",
            "gamma" to "\u03B3",
            "lambda" to "\u03BB",
            "pi" to "\u03C0",
            "perp" to "\u22A5",
            "parallel" to "\u2225",
            "angle" to "\u2220",
            "triangle" to "\u25B3",
            "circ" to "\u00B0",
            "deg" to "\u00B0",
            "times" to "\u00D7",
            "cdot" to "\u00B7",
            "div" to "\u00F7",
            "pm" to "\u00B1",
            "mp" to "\u2213",
            "leq" to "\u2264",
            "geq" to "\u2265",
            "neq" to "\u2260",
            "approx" to "\u2248",
            "infty" to "\u221E",
            "therefore" to "\u2234",
            "because" to "\u2235",
            "rightarrow" to "\u2192",
            "leftarrow" to "\u2190",
            "leftrightarrow" to "\u2194",
        )

        val pattern = Regex(
            "(?i)(?<![a-z])(subseteq|subset|supseteq|supset|cap|cup|theta|alpha|beta|gamma|lambda|pi|perp|parallel|angle|triangle|circ|deg|times|cdot|div|pm|mp|leq|geq|neq|approx|infty|therefore|because|rightarrow|leftarrow|leftrightarrow)(?![a-z])"
        )

        text = pattern.replace(text) { match ->
            map[match.value.lowercase()] ?: match.value
        }
        return text
    }
}

sealed interface ResultUiState {
    data class Loading(val message: String = "Generating solution steps...") : ResultUiState
    data class Success(val solution: SolutionResponse) : ResultUiState
    data class Error(val message: String) : ResultUiState
}

sealed interface VideoLoadState {
    object Idle : VideoLoadState
    data class Loading(val progress: Int) : VideoLoadState
    data class Ready(val videoUrl: String) : VideoLoadState
    data class Error(val message: String) : VideoLoadState
}
