package com.futurecoders.intellidrawsolver.data.model

import com.google.gson.annotations.SerializedName

/**
 * 表示单个解题步骤的数据模型。
 * @property stepNumber 步骤序号。
 * @property stepText 步骤的详细文字描述。
 * @property videoTimestamp 该步骤在视频中对应的时间点（毫秒）。
 */
data class SolutionStep(
    @SerializedName("stepNumber")
    val stepNumber: Int,

    @SerializedName("stepText")
    val stepText: String,

    @SerializedName("videoTimestamp")
    val videoTimestamp: Long = 0L // 默认为0，以兼容可能没有时间戳的旧数据
)
