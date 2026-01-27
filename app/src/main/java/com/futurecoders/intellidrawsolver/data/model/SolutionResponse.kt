package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

data class SolutionResponse(
    @SerializedName("problemTitle")
    val problemTitle: String,

    @SerializedName("solutionVideoUrl")
    val solutionVideoUrl: String,

    @SerializedName("solutionSteps")
    val solutionSteps: List<SolutionStep>
)
