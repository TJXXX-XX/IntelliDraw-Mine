package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

data class HistoryResponse(
    @SerializedName("id")
    val id: Int,
    @SerializedName("question_id")
    val questionId: Int,
    @SerializedName("problem_text")
    val problemText: String,
    @SerializedName("problem_title")
    val problemTitle: String,
    @SerializedName("image_url")
    val imageUrl: String?,
    @SerializedName("created_at")
    val createdAt: String
)

data class HistoryDetailResponse(
    @SerializedName("id")
    val id: Int,
    @SerializedName("problem_text")
    val problemText: String,
    @SerializedName("problem_title")
    val problemTitle: String,
    @SerializedName("image_url")
    val imageUrl: String?,
    @SerializedName("solutionSteps")
    val solutionSteps: List<SolutionStep>,
    @SerializedName("solutionVideoUrl")
    val solutionVideoUrl: String?,

    @SerializedName("interactiveJson")
    val interactiveJson: String?,
    @SerializedName("created_at")
    val createdAt: String
)
