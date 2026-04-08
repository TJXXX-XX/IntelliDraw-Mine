package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

data class SolutionResponse(
    @SerializedName("problemTitle")
    val problemTitle: String,

    @SerializedName("imageUrl")
    val imageUrl: String? = null,
    
    @SerializedName("solutionVideoUrl")
    val solutionVideoUrl: String? = null,  // 可选，视频可能还在渲染

    @SerializedName("solutionSteps")
    val solutionSteps: List<SolutionStep>,
    
    @SerializedName("videoTaskId")
    val videoTaskId: String? = null,  // 视频渲染任务ID
    
    @SerializedName("videoStatus")
    val videoStatus: String = "ready",  // ready, rendering, error

    @SerializedName("interactiveTaskId")
    val interactiveTaskId: String? = null,  // 3D 交互 JSON 渲染任务ID

    @SerializedName("interactiveStatus")
    val interactiveStatus: String = "rendering" , // ready, rendering, error

    @SerializedName("interactiveJson")
    val interactiveJson: String? = null  // 可直接渲染的 3D 交互 JSON
)

