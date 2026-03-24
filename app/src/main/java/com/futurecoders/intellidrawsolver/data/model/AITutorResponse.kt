package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

/**
 * AI助教聊天响应数据模型
 */
data class AITutorResponse(
    @SerializedName("ai_response")
    val aiResponse: String,
    
    @SerializedName("conversation_id")
    val conversationId: String,
    
    @SerializedName("question")
    val question: String,
    
    @SerializedName("answer")
    val answer: String,
    
    @SerializedName("status")
    val status: String = "success"
)
