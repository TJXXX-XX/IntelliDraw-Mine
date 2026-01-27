package com.futurecoders.intellidrawsolver.ui.screens.result

import androidx.compose.animation.*
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.model.SolutionStep
import com.futurecoders.intellidrawsolver.ui.theme.*

@Composable
fun ResultScreen(
    onNavigateUp: () -> Unit = {},
    viewModel: ResultViewModel = viewModel()
) {
    val uiState = viewModel.uiState

    // Background Gradient for the whole screen
    val bgBrush = Brush.verticalGradient(
        colors = listOf(SurfaceLight, Color.White)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush)
    ) {
        when (uiState) {
            is ResultUiState.Loading -> LoadingView()
            is ResultUiState.Success -> SuccessView(uiState.solution, onNavigateUp)
            is ResultUiState.Error -> ErrorView(uiState.message, onNavigateUp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuccessView(solution: SolutionResponse, onNavigateUp: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Main Content List
        LazyColumn(
            contentPadding = PaddingValues(top = 300.dp, bottom = 32.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Text(
                    text = "解题步骤",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextDark,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
            itemsIndexed(solution.solutionSteps) { index, step ->
                TimelineStepItem(
                    step = step,
                    isLast = index == solution.solutionSteps.lastIndex,
                    onClick = { /* Jump to timestamp */ }
                )
            }
        }

        // Floating Header Area (Video Player)
        // Stays at top but scrolls underneath? No, let's keep it fixed at top for now, simpler.
        // Actually, let's make it a fixed header.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Transparent) // Transparent to show background
        ) {
            // New Top Bar
            TopAppBar(
                title = { Text(solution.problemTitle, maxLines = 1, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
            
            // Floating Video Card
            VideoPlayerCard(
                videoUrl = solution.solutionVideoUrl,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(200.dp)
                    .shadow(16.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black)
            )
        }
    }
}



@Preview
@Composable
fun ResultPreview() {
    IntelliDrawSolverTheme {
        SuccessView(
            SolutionResponse(
                problemTitle = "示例子题目", 
                solutionVideoUrl = "",
                solutionSteps = listOf(
                    SolutionStep(1, "第一步解析内容...", 0),
                    SolutionStep(2, "第二步解析内容...", 5000)
                )
            ), 
            {}
        )
    }
}

@Composable
fun TimelineStepItem(step: SolutionStep, isLast: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clickable(onClick = onClick)
    ) {
        // Timeline Line
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(2.dp, TechBlue, CircleShape)
                    .background(SurfaceLight, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${step.stepNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TechBlue,
                    fontWeight = FontWeight.Bold
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(80.dp) // Minimum height
                        .background(TechBlue.copy(alpha = 0.2f))
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        // Content Card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = step.stepText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextDark,
                    lineHeight = 24.sp
                )
                
                // Timestamp pill (Optional)
                if (step.videoTimestamp > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = TechBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "跳转至视频",
                            style = MaterialTheme.typography.labelSmall,
                            color = TechBlue
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VideoPlayerCard(videoUrl: String, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.background(Color.DarkGray), contentAlignment = Alignment.Center) {
            Text("Video Player", color = Color.White)
        }
        return
    }
    
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    
    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
        }
    }
    
    DisposableEffect(lifecycleOwner) {
        onDispose { exoPlayer.release() }
    }
    
    AndroidView(
        factory = { PlayerView(it).apply { player = exoPlayer } },
        modifier = modifier
    )
}

@Composable
fun LoadingView() {
    // 加载阶段文字
    val loadingSteps = listOf(
        "正在上传图片...",
        "AI 正在识别题目...",
        "AI 正在思考解法...",
        "正在生成解题步骤...",
        "正在渲染动画视频..."
    )
    
    // 当前显示的步骤索引，每隔一段时间切换
    var currentStep by remember { mutableIntStateOf(0) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    
    // 定时更新步骤和时间
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3000) // 每3秒切换一次步骤
            currentStep = (currentStep + 1).coerceAtMost(loadingSteps.size - 1)
        }
    }
    
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            elapsedSeconds++
        }
    }
    
    // 呼吸动画
    val infiniteTransition = rememberInfiniteTransition(label = "loading")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(BgGradientStart, BgGradientEnd)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            // 主标题
            Text(
                text = "🧠 AI 解题中",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = Color.White
            )
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // 进度圈
            CircularProgressIndicator(
                color = TechCyan,
                strokeWidth = 4.dp,
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer { this.alpha = alpha }
            )
            
            Spacer(modifier = Modifier.height(32.dp))
            
            // 当前步骤文字（带动画切换）
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    fadeIn(animationSpec = tween(300)) togetherWith
                    fadeOut(animationSpec = tween(300))
                },
                label = "step"
            ) { step ->
                Text(
                    text = loadingSteps[step],
                    style = MaterialTheme.typography.bodyLarge,
                    color = TechCyan
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            // 已用时间
            Text(
                text = "已等待 ${elapsedSeconds} 秒",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.6f)
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // 预估时间提示
            Text(
                text = "首次解题通常需要 30-60 秒，请耐心等待",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
fun ErrorView(message: String, onNavigateUp: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Text("出错了", style = MaterialTheme.typography.titleLarge, color = ErrorRed)
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, color = TextGray)
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onNavigateUp, colors = ButtonDefaults.buttonColors(containerColor = TechBlue)) {
                Text("返回")
            }
        }
    }
}


