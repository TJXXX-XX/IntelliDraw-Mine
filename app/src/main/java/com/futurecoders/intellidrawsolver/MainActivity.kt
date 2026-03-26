package com.futurecoders.intellidrawsolver

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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

                    // 获取当前的 Context（Compose 里专用的上下文获取方式）
                    val context = LocalContext.current

                    // 判断是否有登录Token，如果有直接进主页，否则进登录页
                    val startDest = if (TokenManager.token != null) Screen.Home.route else "auth"

                    // 【黑科技合并法】：使用 Box 把按钮“悬浮”在他们页面的右下角
                    Box(modifier = Modifier.fillMaxSize()) {

                        // 1. 底层：原封不动保留 A 组同学的页面导航
                        AppNavHost(startDestination = startDest)

                        // 2. 顶层：你的 3D 交互入口按钮
                        Button(
                            onClick = {
                                val interactiveJson = InteractiveTaskManager.interactiveJson
                                val interactiveTaskId = InteractiveTaskManager.taskId

                                if (interactiveJson.isNullOrBlank() && interactiveTaskId.isNullOrEmpty()) {
                                    // 没有可用的交互任务（通常是还没做解题，或命中了题库缓存但未生成交互 JSON）
                                    android.widget.Toast.makeText(
                                        context,
                                        "当前没有可用的3D交互结果，请先解题后再点击。",
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                    return@Button
                                }

                                // 魔法发生的地方：从 Compose 跳转到你的 XML 经典页面
                                val intent = Intent(context, InteractiveActivity::class.java)
                                if (!interactiveJson.isNullOrBlank()) {
                                    intent.putExtra("interactiveJson", interactiveJson)
                                } else {
                                    intent.putExtra("interactiveTaskId", interactiveTaskId)
                                }
                                context.startActivity(intent)
                            },
                            modifier = Modifier
                                .align(Alignment.BottomEnd) // 放在右下角
                                .padding(16.dp)             // 距离边缘留点空隙
                        ) {
                            Text("进入3D交互")
                        }
                    }
                }
            }
        }
    }
}