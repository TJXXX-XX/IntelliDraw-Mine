package com.futurecoders.intellidrawsolver.data.remote

import com.futurecoders.intellidrawsolver.BuildConfig
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitInstance {

    private val BASE_URL: String = BuildConfig.SERVER_BASE_URL

    val baseHttpUrl: HttpUrl = BASE_URL.toHttpUrl()

    private val dynamicBaseUrlInterceptor = Interceptor { chain ->
        var request = chain.request()
        val customUrl = TokenManager.serverUrl.toHttpUrlOrNull()
        if (customUrl != null) {
            val newUrl = request.url.newBuilder()
                .scheme(customUrl.scheme)
                .host(customUrl.host)
                .port(customUrl.port)
                .build()
            request = request.newBuilder()
                .url(newUrl)
                .build()
        }
        chain.proceed(request)
    }

    private val authInterceptor = Interceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        val requestBuilder = request.newBuilder()

        // 只有当不是登录或注册请求时，才添加 Token
        if (!path.contains("/api/auth/login") && !path.contains("/api/auth/register")) {
            val token = TokenManager.token
            if (!token.isNullOrEmpty()) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }
        }
        chain.proceed(requestBuilder.build())
    }

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(dynamicBaseUrlInterceptor)
            .addInterceptor(authInterceptor)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
    }

    val api: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }

    val aiTutorApi: AITutorApiService by lazy {
        retrofit.create(AITutorApiService::class.java)
    }
}
