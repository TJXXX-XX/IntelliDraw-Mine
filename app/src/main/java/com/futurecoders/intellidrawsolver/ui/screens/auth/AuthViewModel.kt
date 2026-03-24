package com.futurecoders.intellidrawsolver.ui.screens.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import kotlinx.coroutines.launch

class AuthViewModel : ViewModel() {
    var username by mutableStateOf("")
    var password by mutableStateOf("")
    var isLoading by mutableStateOf(false)
    var errorMessage by mutableStateOf<String?>(null)
    var isLoginMode by mutableStateOf(true)

    fun authenticate(onSuccess: () -> Unit) {
        if (username.isBlank() || password.isBlank()) {
            errorMessage = "用户名和密码不能为空"
            return
        }

        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                if (isLoginMode) {
                    val response = RetrofitInstance.api.login(username, password)
                    TokenManager.token = response["access_token"]
                    onSuccess()
                } else {
                    val registerParams = mapOf("username" to username, "password" to password)
                    val response = RetrofitInstance.api.register(registerParams)
                    TokenManager.token = response["access_token"]
                    onSuccess()
                }
            } catch (e: Exception) {
                errorMessage = e.message ?: "网络请求失败，请检查网络"
            } finally {
                isLoading = false
            }
        }
    }
}