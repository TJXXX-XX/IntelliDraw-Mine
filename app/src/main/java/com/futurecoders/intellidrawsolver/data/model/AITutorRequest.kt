package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

/**
 * AI助教聊天请求数据模型
 */
data class AITutorRequest(
    @SerializedName("user_message")
    val userMessage: String,
    
    @SerializedName("conversation_id")
    val conversationId: String? = null
)
