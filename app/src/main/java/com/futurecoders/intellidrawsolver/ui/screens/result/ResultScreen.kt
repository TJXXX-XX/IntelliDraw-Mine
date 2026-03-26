package com.futurecoders.intellidrawsolver.ui.screens.result

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.futurecoders.intellidrawsolver.ui.components.InlineLatexText
import com.futurecoders.intellidrawsolver.ui.theme.BgGradientEnd
import com.futurecoders.intellidrawsolver.ui.theme.BgGradientStart
import com.futurecoders.intellidrawsolver.ui.theme.ErrorRed
import com.futurecoders.intellidrawsolver.ui.theme.IntelliDrawSolverTheme
import com.futurecoders.intellidrawsolver.ui.theme.SurfaceLight
import com.futurecoders.intellidrawsolver.ui.theme.TechBlue
import com.futurecoders.intellidrawsolver.ui.theme.TechCyan
import com.futurecoders.intellidrawsolver.ui.theme.TextDark
import com.futurecoders.intellidrawsolver.ui.theme.TextGray
import android.content.Intent
import android.widget.Toast
import kotlinx.coroutines.delay

@Composable
fun ResultScreen(
    onNavigateUp: () -> Unit = {},
    viewModel: ResultViewModel = viewModel(),
) {
    val uiState = viewModel.uiState
    val videoState = viewModel.videoState
    val bgBrush = Brush.verticalGradient(colors = listOf(SurfaceLight, Color.White))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgBrush),
    ) {
        when (uiState) {
            is ResultUiState.Loading -> LoadingView()
            is ResultUiState.Success -> SuccessWithBottomTabs(
                solution = uiState.solution,
                videoState = videoState,
                onNavigateUp = onNavigateUp,
            )
            is ResultUiState.Error -> ErrorView(uiState.message, onNavigateUp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuccessWithBottomTabs(
    solution: SolutionResponse,
    videoState: VideoLoadState,
    onNavigateUp: () -> Unit,
) {
    var showAITutorDialog by remember { mutableStateOf(false) }
    val aiTutorViewModel: com.futurecoders.intellidrawsolver.ui.screens.aitutor.AITutorViewModel =
        viewModel()

    val context = LocalContext.current
    val bottomBarHeight = 72.dp
    // 动态测量“顶部区域”高度，避免 LazyColumn 滚动时盖住最上面的 TopBar/视频。
    var headerHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val headerHeightDp = with(density) { headerHeightPx.toDp() }
    val lazyTopPadding = if (headerHeightPx > 0) headerHeightDp + 12.dp else 300.dp

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(1f)
                .onGloballyPositioned { coordinates ->
                    headerHeightPx = coordinates.size.height
                },
        ) {
            TopAppBar(
                title = {
                    Text(
                        text = solution.problemTitle,
                        maxLines = 1,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )

            VideoPlayerCardWithState(
                videoState = videoState,
                fallbackUrl = solution.solutionVideoUrl,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(200.dp)
                    .shadow(16.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black),
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(top = lazyTopPadding, bottom = bottomBarHeight + 24.dp),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f),
        ) {
            item {
                Text(
                    text = "解题步骤",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextDark,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }

            itemsIndexed(solution.solutionSteps) { index, step ->
                TimelineStepItem(
                    step = step,
                    isLast = index == solution.solutionSteps.lastIndex,
                    onClick = {},
                )
            }
        }

        FloatingActionButton(
            onClick = { showAITutorDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = bottomBarHeight + 16.dp)
                .shadow(8.dp, CircleShape),
            containerColor = TechBlue,
        ) {
            Icon(
                imageVector = Icons.Filled.Chat,
                contentDescription = "AI 助教",
                tint = Color.White,
            )
        }

        if (showAITutorDialog) {
            com.futurecoders.intellidrawsolver.ui.screens.aitutor.AITutorBottomSheet(
                onDismiss = { showAITutorDialog = false },
                viewModel = aiTutorViewModel,
            )
        }

        // 底部栏仅作为按钮：点击“实时交互”= 原来的“进入3D交互”
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomBarHeight),
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
            color = Color.White,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                // 复制 InteractiveActivity 底部两个按钮的样式（颜色/间距/高度）
                Button(
                    onClick = { /* 当前页就是解题步骤 */ },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFE3F2FD),
                        contentColor = Color(0xFF2196F3),
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        disabledElevation = 0.dp,
                    ),
                    contentPadding = PaddingValues(vertical = 0.dp),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "解题步骤",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF2196F3),
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = {
                        val json = solution.interactiveJson?.takeIf { it.isNotBlank() }
                        val taskId = solution.interactiveTaskId?.takeIf { it.isNotBlank() }
                        if (json.isNullOrBlank() && taskId.isNullOrBlank()) {
                            Toast.makeText(context, "当前没有可用的3D交互数据", Toast.LENGTH_LONG).show()
                            return@Button
                        }

                        val intent = Intent(context, com.futurecoders.intellidrawsolver.InteractiveActivity::class.java)
                        if (!json.isNullOrBlank()) {
                            intent.putExtra("interactiveJson", json)
                        } else {
                            intent.putExtra("interactiveTaskId", taskId)
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF2196F3),
                        contentColor = Color.White,
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp,
                        pressedElevation = 0.dp,
                        disabledElevation = 0.dp,
                    ),
                    contentPadding = PaddingValues(vertical = 0.dp),
                    shape = RoundedCornerShape(4.dp),
                ) {
                    Text(
                        text = "实时交互",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}


@Preview
@Composable
fun ResultPreview() {
    IntelliDrawSolverTheme {
        SuccessWithBottomTabs(
            solution = SolutionResponse(
                problemTitle = "\u793a\u4f8b\u51e0\u4f55\u9898",
                solutionVideoUrl = "",
                solutionSteps = listOf(
                    SolutionStep(
                        stepNumber = 1,
                        stepText = "\u6761\u4ef6\u5206\u6790\nAB = AC, \u6240\u4ee5 AO = OC = AC/2.",
                        videoTimestamp = 0,
                    ),
                    SolutionStep(
                        stepNumber = 2,
                        stepText = "\u5411\u91cf\u8ba1\u7b97\nDC \\times DC_1 = vmatrix i & j & k \\\\ 1 & 0 & -1 \\\\ 1 & 0 & 1 vmatrix = (0, -2, 0)",
                        videoTimestamp = 5000,
                    ),
                ),
            ),
            videoState = VideoLoadState.Idle,
            onNavigateUp = {},
        )
    }
}

@Composable
fun VideoPlayerCardWithState(
    videoState: VideoLoadState,
    fallbackUrl: String?,
    modifier: Modifier = Modifier,
) {
    when (videoState) {
        is VideoLoadState.Idle -> {
            if (!fallbackUrl.isNullOrBlank()) {
                VideoPlayerCard(videoUrl = fallbackUrl, modifier = modifier)
            } else {
                VideoLoadingPlaceholder(progress = 0, message = "\u6b63\u5728\u51c6\u5907\u89c6\u9891...", modifier = modifier)
            }
        }
        is VideoLoadState.Loading -> {
            VideoLoadingPlaceholder(
                progress = videoState.progress,
                message = "\u6b63\u5728\u751f\u6210\u89c6\u9891...",
                modifier = modifier,
            )
        }
        is VideoLoadState.Ready -> {
            VideoPlayerCard(videoUrl = videoState.videoUrl, modifier = modifier)
        }
        is VideoLoadState.Error -> {
            if (!fallbackUrl.isNullOrBlank()) {
                VideoPlayerCard(videoUrl = fallbackUrl, modifier = modifier)
            } else {
                VideoErrorPlaceholder(message = videoState.message, modifier = modifier)
            }
        }
    }
}

@Composable
fun VideoLoadingPlaceholder(progress: Int, message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(Color(0xFF1A1A2E)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.size(48.dp),
                color = TechBlue,
                trackColor = Color.White.copy(alpha = 0.2f),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = message, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            if (progress > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$progress%",
                    color = TechBlue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun VideoErrorPlaceholder(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(Color(0xFF1A1A2E)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "\u89c6\u9891\u52a0\u8f7d\u5931\u8d25",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = message, color = Color.Gray, fontSize = 12.sp)
        }
    }
}

@Composable
fun TimelineStepItem(step: SolutionStep, isLast: Boolean, onClick: () -> Unit) {
    val formattedStep = remember(step.stepText) { formatStepContent(step.stepText) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .clickable(onClick = onClick),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(2.dp, TechBlue, CircleShape)
                    .background(SurfaceLight, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${step.stepNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TechBlue,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(80.dp)
                        .background(TechBlue.copy(alpha = 0.2f)),
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                if (formattedStep.title.isNotBlank()) {
                    Text(
                        text = formattedStep.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextDark,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 24.sp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }

                InlineLatexText(
                    text = formattedStep.body,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (step.videoTimestamp > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            tint = TechBlue,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "\u53ef\u8df3\u8f6c\u5230\u89c6\u9891\u8bb2\u89e3\u7247\u6bb5",
                            style = MaterialTheme.typography.labelSmall,
                            color = TechBlue,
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
        Box(
            modifier = modifier.background(Color.DarkGray),
            contentAlignment = Alignment.Center,
        ) {
            Text("视频播放器", color = Color.White)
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
        modifier = modifier,
    )
}

private data class FormattedStepContent(
    val title: String,
    val body: String,
)

private fun formatStepContent(raw: String): FormattedStepContent {
    val normalized = raw
        .replace("\r\n", "\n")
        .replace("\\n", "\n")
        .replace(Regex("([。；：:])(?!\\n)"), "$1\n")
        .replace(Regex("(?<!\\n)([1-9]\\d*[.、])"), "\n$1")
        .replace(Regex("(?<=[\\u4e00-\\u9fa5])(?=[A-Za-z0-9])"), " ")
        .replace(Regex("(?<=[A-Za-z0-9])(?=[\\u4e00-\\u9fa5])"), " ")
        .replace(Regex("[ ]{2,}"), " ")
        .replace(" \n", "\n")
        .trim()

    val lines = normalized.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) {
        return FormattedStepContent(title = "", body = raw)
    }

    val firstLine = lines.first()
    val title = if (lines.size > 1 && firstLine.length <= 24) firstLine else ""
    val body = if (title.isBlank()) lines.joinToString("\n") else lines.drop(1).joinToString("\n")
    return FormattedStepContent(title = title, body = body.ifBlank { firstLine })
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun LoadingView() {
    val loadingSteps = listOf(
        "\u6b63\u5728\u8bc6\u522b\u9898\u76ee...",
        "\u6b63\u5728\u8c03\u7528 AI \u89e3\u9898...",
        "\u6b63\u5728\u6574\u7406\u6b65\u9aa4...",
        "\u6b63\u5728\u751f\u6210\u8bb2\u89e3...",
        "\u6b63\u5728\u751f\u6210\u89c6\u9891...",
    )

    var currentStep by remember { mutableIntStateOf(0) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(3000)
            currentStep = (currentStep + 1).coerceAtMost(loadingSteps.lastIndex)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            elapsedSeconds++
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "loading")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(BgGradientStart, BgGradientEnd))),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
        ) {
            Text(
                text = "AI \u6b63\u5728\u89e3\u9898",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )

            Spacer(modifier = Modifier.height(32.dp))

            CircularProgressIndicator(
                color = TechCyan,
                strokeWidth = 4.dp,
                modifier = Modifier
                    .size(80.dp)
                    .graphicsLayer { this.alpha = alpha },
            )

            Spacer(modifier = Modifier.height(32.dp))

            AnimatedContent(
                targetState = currentStep,
                label = "step",
            ) { step ->
                Text(
                    text = loadingSteps[step],
                    style = MaterialTheme.typography.bodyLarge,
                    color = TechCyan,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "\u5df2\u7b49\u5f85 ${elapsedSeconds} \u79d2",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "\u590d\u6742\u9898\u76ee\u53ef\u80fd\u9700\u8981 30 \u5230 60 \u79d2\uff0c\u8bf7\u7a0d\u7b49\u3002",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
fun ErrorView(message: String, onNavigateUp: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp),
        ) {
            Text(
                text = "\u89e3\u6790\u5931\u8d25",
                style = MaterialTheme.typography.titleLarge,
                color = ErrorRed,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = message, color = TextGray)
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onNavigateUp,
                colors = ButtonDefaults.buttonColors(containerColor = TechBlue),
            ) {
                Text("\u8fd4\u56de")
            }
        }
    }
}
