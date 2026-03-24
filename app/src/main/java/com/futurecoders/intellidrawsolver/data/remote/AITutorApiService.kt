package com.futurecoders.intellidrawsolver.data.remote

import com.futurecoders.intellidrawsolver.data.model.AITutorRequest
import com.futurecoders.intellidrawsolver.data.model.AITutorResponse
import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Streaming

/**
 * AI助教API服务接口
 */
interface AITutorApiService {

    /**
     * 与AI助教进行对话（阻塞模式）
     *
     * @param request AI助教聊天请求
     * @return AI助教聊天响应
     */
    @POST("/api/ai-tutor/chat")
    suspend fun chatWithAITutor(
        @Body request: AITutorRequest
    ): AITutorResponse

    /**
     * 与AI助教进行流式对话
     *
     * @param request AI助教聊天请求
     * @return 流式响应体
     */
    @POST("/api/ai-tutor/chat-stream")
    @Streaming
    suspend fun chatWithAITutorStream(
        @Body request: AITutorRequest
    ): ResponseBody
}
