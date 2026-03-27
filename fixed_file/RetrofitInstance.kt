package com.futurecoders.intellidrawsolver.data.remote

import okhttp3.Interceptor
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit
import com.futurecoders.intellidrawsolver.data.local.TokenManager

object RetrofitInstance {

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
        val requestBuilder = chain.request().newBuilder()
        val token = TokenManager.token

        if (!token.isNullOrEmpty()) {
            requestBuilder.addHeader("Authorization", "Bearer $token")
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
            .baseUrl("http://localhost/") // This is just a placeholder, interceptor will override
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
