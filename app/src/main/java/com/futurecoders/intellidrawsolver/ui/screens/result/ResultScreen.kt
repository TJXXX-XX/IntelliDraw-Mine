package com.futurecoders.intellidrawsolver.ui.screens.result

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.futurecoders.intellidrawsolver.data.model.SolutionResponse
import com.futurecoders.intellidrawsolver.data.model.SolutionStep
import com.futurecoders.intellidrawsolver.ui.theme.AccentGreen
import com.futurecoders.intellidrawsolver.ui.theme.HighlightColor
import com.futurecoders.intellidrawsolver.ui.theme.IntelliDrawSolverTheme
import com.futurecoders.intellidrawsolver.ui.theme.PrimaryBlue
import com.futurecoders.intellidrawsolver.ui.theme.StepCardBg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ResultScreen(
    onNavigateUp: () -> Unit = {},
    viewModel: ResultViewModel = viewModel()
) {
    val uiState = viewModel.uiState

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB)) // 使用新设计的背景色
    ) {
        // 根据UI状态显示不同内容
        when (uiState) {
            is ResultUiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = PrimaryBlue)
                }
            }
            is ResultUiState.Success -> {
                ResultSuccessContent(solution = uiState.solution, onNavigateUp = onNavigateUp)
            }
            is ResultUiState.Error -> {
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "加载失败: ${uiState.message}",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultSuccessContent(
    solution: SolutionResponse,
    onNavigateUp: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // 修复点1：将 solution.problemTitle 传递给 TopAppBar
        TopAppBar(problemTitle = solution.problemTitle, onNavigateUp = onNavigateUp)

        VideoPlayer(
            videoUrl = solution.solutionVideoUrl,
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .padding(16.dp)
        )

        SolutionStepsList(
            steps = solution.solutionSteps,
            onStepClick = { timestamp ->
                // TODO: 在这里处理视频跳转逻辑
            },
            modifier = Modifier.weight(1f)
        )
    }
}

// 修复点2：TopAppBar 函数现在接收 problemTitle 参数
@Composable
private fun TopAppBar(problemTitle: String, onNavigateUp: () -> Unit) {
    val techGradient = Brush.linearGradient(
        colors = listOf(PrimaryBlue.copy(0.8f), PrimaryBlue.copy(0.2f))
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(techGradient)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        IconButton(onClick = onNavigateUp, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Color.White)
        }
        Text(
            text = problemTitle, // 修复点3：使用从参数传递过来的标题
            color = Color.White,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
        )
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionIcon(icon = Icons.Default.BookmarkBorder, description = "收藏") { /* TODO */ }
            ActionIcon(icon = Icons.Default.Download, description = "下载") { /* TODO */ }
            ActionIcon(icon = Icons.Default.Share, description = "分享") { /* TODO */ }
        }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    var isClicked by remember { mutableStateOf(false) }
    val iconSize by animateDpAsState(if (isClicked) 28.dp else 24.dp, label = "iconSize")
    val coroutineScope = rememberCoroutineScope()

    IconButton(
        onClick = {
            isClicked = true
            onClick()
            coroutineScope.launch {
                delay(100)
                isClicked = false
            }
        },
        modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(0.1f))
    ) {
        Icon(imageVector = icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun VideoPlayer(
    videoUrl: String,
    modifier: Modifier = Modifier,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
) {
    if (LocalInspectionMode.current) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(0.8f))
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(listOf(AccentGreen, PrimaryBlue)),
                    shape = RoundedCornerShape(16.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text("视频播放器", color = Color.White)
        }
        return
    }

    val context = LocalContext.current
    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_RESUME -> exoPlayer.play()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = { PlayerView(it).apply { player = exoPlayer } },
        modifier = modifier.clip(RoundedCornerShape(16.dp))
    )
}


@Composable
private fun SolutionStepsList(steps: List<SolutionStep>, onStepClick: (Long) -> Unit, modifier: Modifier = Modifier) {
    var selectedStepId by remember { mutableIntStateOf(-1) }

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Text(
                text = "详细解题步骤",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = PrimaryBlue,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        }

        items(steps, key = { it.stepNumber }) { step ->
            SolutionStepCard(
                step = step,
                isSelected = selectedStepId == step.stepNumber,
                onClick = {
                    selectedStepId = step.stepNumber
                    onStepClick(step.videoTimestamp)
                }
            )
        }
    }
}

@Composable
private fun SolutionStepCard(step: SolutionStep, isSelected: Boolean, onClick: () -> Unit) {
    val cardElevation by animateDpAsState(if (isSelected) 8.dp else 2.dp, label = "cardElevation")

    Card(
        modifier = Modifier.fillMaxWidth().shadow(cardElevation, RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = if (isSelected) HighlightColor else StepCardBg),
        border = BorderStroke(width = if (isSelected) 2.dp else 0.dp, color = if (isSelected) AccentGreen else Color.Transparent)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier.size(28.dp).clip(CircleShape).background(if (isSelected) AccentGreen else PrimaryBlue.copy(0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${step.stepNumber}",
                    color = if (isSelected) Color.White else PrimaryBlue,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = step.stepText,
                color = Color(0xFF1E293B),
                fontSize = 15.sp,
                lineHeight = 22.sp,
                modifier = Modifier.weight(1f)
            )
            AnimatedVisibility(visible = isSelected, enter = fadeIn(), exit = fadeOut()) {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "选中",
                    tint = AccentGreen,
                    modifier = Modifier.size(20.dp).align(Alignment.CenterVertically)
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "成功状态预览")
@Composable
fun ResultScreenSuccessPreview() {
    val fakeSolution = SolutionResponse(
        problemTitle = "证明平行四边形对角相等",
        solutionSteps = listOf(
            SolutionStep(1, "连接AC，构造辅助线。因为四边形是平行四边形，所以AB平行且等于CD，AD平行且等于BC。", 1000L),
            SolutionStep(2, "在△ABC和△CDA中，AB=CD，BC=AD，AC=CA（公共边），所以△ABC≌△CDA（SSS）。", 3500L),
            SolutionStep(3, "由全等可知，∠B=∠D，∠BAC=∠DCA，∠BCA=∠DAC，即平行四边形对角相等、内错角相等。", 6200L)
        ),
        solutionVideoUrl = "http://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
    )
    IntelliDrawSolverTheme {
        ResultSuccessContent(solution = fakeSolution, onNavigateUp = {})
    }
}

@Preview(showBackground = true, name = "加载状态预览")
@Composable
fun ResultScreenLoadingPreview() {
    IntelliDrawSolverTheme {
        Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF9FAFB)), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = PrimaryBlue)
        }
    }
}
