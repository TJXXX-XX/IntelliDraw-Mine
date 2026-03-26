package com.futurecoders.intellidrawsolver

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.futurecoders.intellidrawsolver.data.local.TokenManager
import com.futurecoders.intellidrawsolver.data.local.InteractiveTaskManager
import com.futurecoders.intellidrawsolver.navigation.AppNavHost
import com.futurecoders.intellidrawsolver.navigation.Screen
import com.futurecoders.intellidrawsolver.ui.theme.IntelliDrawSolverTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 初始化Token管理器
        TokenManager.init(this)
        InteractiveTaskManager.init(this)

        setContent {
            IntelliDrawSolverTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // 判断是否有登录Token，如果有直接进主页，否则进登录页
                    val startDest = if (TokenManager.token != null) Screen.Home.route else "auth"
                    AppNavHost(startDestination = startDest)
                }
            }
        }
    }
}