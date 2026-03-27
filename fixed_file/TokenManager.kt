package com.futurecoders.intellidrawsolver.data.local

import android.content.Context
import android.content.SharedPreferences

object TokenManager {
    private const val PREFS_NAME = "intellidraw_prefs"
    private const val KEY_TOKEN = "jwt_token"
    private const val KEY_SERVER_URL = "server_url"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    var serverUrl: String
        get() = if (::prefs.isInitialized) prefs.getString(KEY_SERVER_URL, "http://192.168.26.35:8081/") ?: "http://192.168.26.35:8081/" else "http://192.168.26.35:8081/"
        set(value) {
            if (::prefs.isInitialized) {
                var url = value
                if (!url.startsWith("http")) {
                    url = "http://$url/"
                }
                if (!url.endsWith("/")) {
                    url = "$url/"
                }
                prefs.edit().putString(KEY_SERVER_URL, url).apply()
            }
        }

    var token: String?
        get() = if (::prefs.isInitialized) prefs.getString(KEY_TOKEN, null) else null
        set(value) {
            if (::prefs.isInitialized) {
                prefs.edit().putString(KEY_TOKEN, value).apply()
            }
        }
    
    fun clearToken() {
        if (::prefs.isInitialized) {
            prefs.edit().remove(KEY_TOKEN).apply()
        }
    }
}
