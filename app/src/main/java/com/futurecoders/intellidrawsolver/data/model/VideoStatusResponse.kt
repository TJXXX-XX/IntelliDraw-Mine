package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

/**
 * 视频状态响应
 */
data class VideoStatusResponse(
    @SerializedName("taskId")
    val taskId: String,
    
    @SerializedName("status")
    val status: String,  // rendering, ready, error
    
    @SerializedName("videoUrl")
    val videoUrl: String? = null,
    
    @SerializedName("progress")
    val progress: Int = 0,
    
    @SerializedName("message")
    val message: String = ""
)
