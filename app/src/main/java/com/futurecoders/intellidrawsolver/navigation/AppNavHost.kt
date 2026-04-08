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
import com.futurecoders.intellidrawsolver.ui.screens.auth.AuthScreen
import com.futurecoders.intellidrawsolver.ui.screens.result.ResultScreen
import com.futurecoders.intellidrawsolver.ui.screens.history.HistoryScreen
import com.futurecoders.intellidrawsolver.ui.screens.settings.SettingsScreen
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// 定义所有导航路由
sealed class Screen(val route: String) {
    object Auth : Screen("auth")
    object Home : Screen("home")
    object Camera : Screen("camera")
    // 为 Result 屏幕的路由添加参数占位符
    object Result : Screen("result?imageUri={imageUri}&historyId={historyId}") {
        fun createRouteFromCamera(imageUri: Uri): String {
            val encodedUri = URLEncoder.encode(imageUri.toString(), StandardCharsets.UTF_8.name())
            return "result?imageUri=$encodedUri"
        }
        fun createRouteFromHistory(historyId: Int): String {
            return "result?historyId=$historyId"
        }
    }
    object History : Screen("history")
    object Settings : Screen("settings")
    object ManualInput : Screen("manual_input")
}

// 构建导航图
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
        composable(Screen.Auth.route) {
            AuthScreen(
                onAuthSuccess = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Auth.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Home.route) {
            HomeScreen(
                onNavigateToCamera = { navController.navigate(Screen.Camera.route) },
                onNavigateToHistory = { navController.navigate(Screen.History.route) },
                onNavigateToManualInput = { navController.navigate(Screen.ManualInput.route) },
                onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                onImageSelected = { uri -> 
                    navController.navigate(Screen.Result.createRouteFromCamera(uri))
                }
            )
        }

        composable(Screen.Camera.route) {
            // 在导航回调中，使用 createRoute 构建完整的路由并跳转
            CameraScreen(
                onNavigateToResult = { imageUri ->
                    navController.navigate(Screen.Result.createRouteFromCamera(imageUri))
                },
                onNavigateBack = { navController.navigateUp() }
            )
        }

        composable(
            route = Screen.Result.route,
            arguments = listOf(
                navArgument("imageUri") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("historyId") { type = NavType.StringType; nullable = true; defaultValue = "-1" }
            )
        ) {backStackEntry ->
            ResultScreen(
                onNavigateUp = { navController.navigateUp() },
                savedStateHandle = backStackEntry.savedStateHandle
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = { navController.navigateUp() },
                onLogout = {
                    navController.navigate(Screen.Auth.route) {
                        popUpTo(Screen.Home.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.History.route) {
            HistoryScreen(
                onNavigateBack = { navController.navigateUp() },
                onHistoryItemClick = { historyId ->
                    // 跳转到 ResultScreen 展示该记录详情
                    navController.navigate(Screen.Result.createRouteFromHistory(historyId))
                }
            )
        }

        composable(Screen.ManualInput.route) {
            // ManualInputScreen 占位
        }
    }
}
