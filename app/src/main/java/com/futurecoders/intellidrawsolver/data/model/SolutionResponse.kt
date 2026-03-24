package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

data class SolutionResponse(
    @SerializedName("problemTitle")
    val problemTitle: String,

    @SerializedName("solutionVideoUrl")
    val solutionVideoUrl: String? = null,  // 可选，视频可能还在渲染

    @SerializedName("solutionSteps")
    val solutionSteps: List<SolutionStep>,
    
    @SerializedName("videoTaskId")
    val videoTaskId: String? = null,  // 视频渲染任务ID
    
    @SerializedName("videoStatus")
    val videoStatus: String = "ready"  // ready, rendering, error
)

