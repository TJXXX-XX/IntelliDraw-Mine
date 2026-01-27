package com.futurecoders.intellidrawsolver.data.remote

import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import okhttp3.MultipartBody
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/**
 * 定义与后端服务器通信的 API 接口。
 * 使用 Retrofit 注解来描述 HTTP 请求。
 */
interface ApiService {

    /**
     * 上传问题图片到服务器进行求解。
     *
     * @param image 包含问题图片的 MultipartBody.Part。服务器会用 "image" 这个 key 来接收文件。
     * @return 包含解题步骤和视频 URL 的 SolutionResponse。
     */
    @Multipart
    @POST("/api/solve")
    suspend fun solveProblem(
        @Part image: MultipartBody.Part
    ): SolutionResponse
}
