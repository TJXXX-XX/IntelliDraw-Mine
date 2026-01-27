package com.futurecoders.intellidrawsolver.data.remote

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * 提供一个全局的 Retrofit 单例，用于创建 ApiService。
 */
object RetrofitInstance {

    // TODO: 将 BASE_URL 替换为你的实际服务器地址
    // 替换为您电脑的实际 IPv4 地址
    private const val BASE_URL = "http://192.168.1.6:8080/"

    /**
     * 自定义 OkHttpClient，设置较长的超时时间以适应 AI 处理
     */
    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)    // 连接超时 30 秒
            .readTimeout(180, TimeUnit.SECONDS)      // 读取超时 3 分钟
            .writeTimeout(60, TimeUnit.SECONDS)      // 写入超时 1 分钟
            .build()
    }

    /**
     * 懒加载的 Retrofit 实例。
     * 只有在第一次被访问时才会创建。
     */
    private val retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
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
