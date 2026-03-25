package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

/**
 * 3D 交互 JSON 状态响应（由后端 /api/interactive/status/{taskId} 提供）
 */
data class InteractiveStatusResponse(
    @SerializedName("taskId")
    val taskId: String,

    @SerializedName("status")
    val status: String, // rendering, ready, error

    @SerializedName("interactiveJson")
    val interactiveJson: String? = null,

    @SerializedName("progress")
    val progress: Int = 0,

    @SerializedName("message")
    val message: String = "",
)

