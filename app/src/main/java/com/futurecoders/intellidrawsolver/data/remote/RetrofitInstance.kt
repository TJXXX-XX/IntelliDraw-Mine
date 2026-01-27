package com.futurecoders.intellidrawsolver.data.remote

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * 提供一个全局的 Retrofit 单例，用于创建 ApiService。
 */
object RetrofitInstance {

    // TODO: 将 BASE_URL 替换为你的实际服务器地址
    private const val BASE_URL = "http://10.0.2.2:8080/"

    /**
     * 懒加载的 Retrofit 实例。
     * 只有在第一次被访问时才会创建。
     */
    private val retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    /**
     * 懒加载的 ApiService 实例。
     */
    val api: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }
}
