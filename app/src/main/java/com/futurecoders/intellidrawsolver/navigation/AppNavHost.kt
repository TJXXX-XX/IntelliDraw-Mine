package com.futurecoders.intellidrawsolver.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.futurecoders.intellidrawsolver.ui.screens.camera.CameraScreen
import com.futurecoders.intellidrawsolver.ui.screens.home.HomeScreen
import com.futurecoders.intellidrawsolver.ui.screens.result.ResultScreen
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// 1. 定义所有导航路由
sealed class Screen(val route: String) {
    object Home : Screen("home")
    object Camera : Screen("camera")
    // 修改点 1: 为 Result 屏幕的路由添加参数占位符
    object Result : Screen("result/{imageUri}") {
        // 辅助函数，用于构建带有实际参数的路由
        fun createRoute(imageUri: Uri): String {
            val encodedUri = URLEncoder.encode(imageUri.toString(), StandardCharsets.UTF_8.name())
            return "result/$encodedUri"
        }
    }
    object History : Screen("history")
    object ManualInput : Screen("manual_input")
}

// 2. 构建导航图
@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    startDestination: String = Screen.Home.route
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = startDestination,
        modifier = modifier
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToCamera = { navController.navigate(Screen.Camera.route) },
                onNavigateToHistory = { navController.navigate(Screen.History.route) },
                onNavigateToManualInput = { navController.navigate(Screen.ManualInput.route) },
                onImageSelected = { uri -> 
                    navController.navigate(Screen.Result.createRoute(uri))
                }
            )
        }

        composable(Screen.Camera.route) {
            // 修改点 2: 在导航回调中，使用 createRoute 构建完整的路由并跳转
            CameraScreen(
                onNavigateToResult = { imageUri ->
                    navController.navigate(Screen.Result.createRoute(imageUri))
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        // 修改点 3: 定义 result 屏幕的 composable，并声明它有一个 "imageUri" 参数
        composable(
            route = Screen.Result.route,
            arguments = listOf(navArgument("imageUri") { type = NavType.StringType })
        ) {
            ResultScreen(onNavigateUp = { navController.navigateUp() })
        }

        composable(Screen.History.route) {
            // HistoryScreen 的占位符
        }

        composable(Screen.ManualInput.route) {
            // ManualInputScreen 的占位符
        }
    }
}
