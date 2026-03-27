package com.futurecoders.intellidrawsolver.data.remote

import com.futurecoders.intellidrawsolver.data.model.HistoryDetailResponse
import com.futurecoders.intellidrawsolver.data.model.HistoryResponse
import com.futurecoders.intellidrawsolver.data.model.InteractiveStatusResponse
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.model.VideoStatusResponse
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.DELETE

/**
 * 定义与后端服务器通信的 API 接口。
 * 使用 Retrofit 注解来描述 HTTP 请求。
 */
interface ApiService {

    @POST("/api/auth/register")
    suspend fun register(@Body user: Map<String, String>): Map<String, String>

    @FormUrlEncoded
    @POST("/api/auth/login")
    suspend fun login(
        @Field("username") username: String,
        @Field("password") password: String
    ): Map<String, String>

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
    
    /**
     * 查询视频渲染状态和解题步骤
     *
     * @param taskId 任务ID
     * @return 完整的解题响应，包含实时更新的步骤和视频状态
     */
    @GET("/api/video/status/{taskId}")
    suspend fun getVideoStatus(
        @Path("taskId") taskId: String
    ): SolutionResponse

    @GET("/api/history/")
    suspend fun getUserHistory(): List<HistoryResponse>

    @GET("/api/history/{historyId}")
    suspend fun getHistoryDetail(
        @Path("historyId") historyId: Int
    ): HistoryDetailResponse

    @DELETE("/api/history/{historyId}")
    suspend fun deleteHistory(
        @Path("historyId") historyId: Int
    ): Map<String, String>

    @GET("/api/interactive/status/{taskId}")
    suspend fun getInteractiveStatus(
        @Path("taskId") taskId: String
    ): InteractiveStatusResponse
}

