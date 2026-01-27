package com.futurecoders.intellidrawsolver.ui.screens.result

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * ResultScreen 的 ViewModel。
 * 修改点1: 继承自 AndroidViewModel 以访问 Application Context。
 * 修改点2: 构造函数接收 savedStateHandle 以获取导航参数。
 */
class ResultViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    var uiState by mutableStateOf<ResultUiState>(ResultUiState.Loading)
        private set

    init {
        // 从导航参数中获取编码后的 Uri 字符串
        val encodedUri = savedStateHandle.get<String>("imageUri")
        if (encodedUri != null) {
            // 解码 Uri 字符串并触发解题流程
            val imageUri = Uri.parse(URLDecoder.decode(encodedUri, StandardCharsets.UTF_8.name()))
            solveProblem(imageUri)
        } else {
            // 如果没有获取到 Uri，则直接报告错误
            uiState = ResultUiState.Error("图片地址不存在")
        }
    }

    /**
     * 使用真实的图片 Uri 从服务器获取解题数据。
     */
    private fun solveProblem(imageUri: Uri) {
        viewModelScope.launch {
            uiState = ResultUiState.Loading
            try {
                // 修改点3: 使用 ContentResolver 将 Uri 转换为图片的二进制数据
                val context = getApplication<Application>().applicationContext
                val inputStream = context.contentResolver.openInputStream(imageUri)
                val imageBytes = inputStream?.readBytes()
                inputStream?.close()

                if (imageBytes == null) {
                    uiState = ResultUiState.Error("无法读取图片文件")
                    return@launch
                }
                
                // 图片大小检查
                val imageSizeKB = imageBytes.size / 1024
                android.util.Log.d("ResultViewModel", "图片大小: ${imageSizeKB} KB")
                
                if (imageSizeKB < 10) {
                    uiState = ResultUiState.Error("图片太小 (${imageSizeKB}KB)，请选择更清晰的图片")
                    return@launch
                }
                
                if (imageSizeKB < 50) {
                    android.util.Log.w("ResultViewModel", "警告: 图片可能质量较低 (${imageSizeKB}KB)")
                }

                // 修改点4: 使用真实的图片数据创建 MultipartBody.Part
                val requestBody = imageBytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                val imagePart = MultipartBody.Part.createFormData("image", "photo.jpg", requestBody)

                // 调用 API 发起网络请求
                val response = RetrofitInstance.api.solveProblem(image = imagePart)
                uiState = ResultUiState.Success(response)

            } catch (e: Exception) {
                uiState = ResultUiState.Error(e.message ?: "未知网络错误")
            }
        }
    }
}

// UI 状态的定义保持不变
sealed interface ResultUiState {
    object Loading : ResultUiState
    data class Success(val solution: SolutionResponse) : ResultUiState
    data class Error(val message: String) : ResultUiState
}
