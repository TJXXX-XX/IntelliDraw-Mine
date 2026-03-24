package com.futurecoders.intellidrawsolver.data.local

import android.content.Context
import android.content.SharedPreferences

object TokenManager {
    private const val PREFS_NAME = "intellidraw_prefs"
    private const val KEY_TOKEN = "jwt_token"

    private lateinit var prefs: SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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
