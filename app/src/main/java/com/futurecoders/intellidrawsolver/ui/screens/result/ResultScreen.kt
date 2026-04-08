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

import androidx.compose.foundation.combinedClickable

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

import androidx.compose.foundation.layout.navigationBarsPadding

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

import androidx.compose.material.icons.filled.OpenInFull

import androidx.compose.material.icons.rounded.PlayCircle

import androidx.compose.material3.Button

import androidx.compose.material3.ButtonDefaults

import androidx.compose.material3.Card

import androidx.compose.material3.CardDefaults

import androidx.compose.material3.CircularProgressIndicator

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.Icon

import androidx.compose.material3.IconButton

import androidx.compose.material3.MaterialTheme

import androidx.compose.material3.Surface

import androidx.compose.material3.Text

import androidx.compose.material3.TopAppBar

import androidx.compose.material3.TopAppBarDefaults

import androidx.compose.material3.HorizontalDivider

import androidx.compose.ui.layout.ContentScale

import coil.compose.AsyncImage

import java.net.URLDecoder

import java.nio.charset.StandardCharsets

import androidx.lifecycle.SavedStateHandle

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

import androidx.lifecycle.LifecycleEventObserver

import androidx.lifecycle.compose.LocalLifecycleOwner

import androidx.lifecycle.viewmodel.compose.viewModel

import androidx.media3.common.C

import androidx.media3.common.MediaItem

import androidx.media3.common.util.UnstableApi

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

    savedStateHandle: SavedStateHandle? = null,

    ) {

    val uiState = viewModel.uiState

    val videoState = viewModel.videoState

    val bgBrush = Brush.verticalGradient(colors = listOf(SurfaceLight, Color.White))



    val encodedUri = savedStateHandle?.get<String>("imageUri")

    val decodedUri = remember(encodedUri) {

        if (encodedUri != null && encodedUri != "{imageUri}") {

            URLDecoder.decode(encodedUri, StandardCharsets.UTF_8.name())

        } else null

    }



    Column(

        modifier = Modifier

            .fillMaxSize()

            .background(bgBrush),

        ) {

        when (uiState) {

            is ResultUiState.Loading -> LoadingView(message = uiState.message)

            is ResultUiState.Success -> SuccessWithBottomTabs(

                solution = uiState.solution,

                videoState = videoState,

                onNavigateUp = onNavigateUp,

                imageUri = decodedUri,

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

    imageUri: String? = null,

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

    val lazyTopPadding = headerHeightDp



    Box(modifier = Modifier.fillMaxSize()) {

        // 顶部导航栏：悬浮在最上方

        Column(

            modifier = Modifier

                .align(Alignment.TopCenter)

                .fillMaxWidth()

                .zIndex(1f)

                .background(Color.White.copy(alpha = 0.9f)) // 略微透明背景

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

        }



        LazyColumn(

            modifier = Modifier.fillMaxSize().zIndex(0f),

            contentPadding = PaddingValues(top = lazyTopPadding, bottom = bottomBarHeight + 24.dp),

            ) {

            // --- 1. 用户上传的图片 (原视频位置) ---

            item {

                Card(

                    modifier = Modifier

                        .padding(16.dp)

                        .fillMaxWidth()

                        .height(240.dp), // 设置合适的高度

                    shape = RoundedCornerShape(16.dp),

                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)

                ) {

                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {

                        val imageToDisplay = if (!imageUri.isNullOrBlank()) imageUri else solution.imageUrl

                        if (!imageToDisplay.isNullOrBlank()) {

                            AsyncImage(

                                model = imageToDisplay,

                                contentDescription = "用户上传的题目",

                                modifier = Modifier.fillMaxSize(),

                                contentScale = ContentScale.Fit // 确保题目不被裁切遮挡

                            )

                        } else {

                            // 如果没有任何图片，显示一个占位图或提示

                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {

                                Text("暂无题目图片", color = Color.Gray)

                            }

                        }

                    }

                }

            }



            // --- 2. 解题步骤标题 ---

            item {

                Text(

                    text = "解题步骤",

                    style = MaterialTheme.typography.titleLarge,

                    color = TextDark,

                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),

                    )

            }



            // --- 3. 步骤列表 ---

            itemsIndexed(solution.solutionSteps) { index, step ->

                TimelineStepItem(

                    step = step,

                    isLast = index == solution.solutionSteps.lastIndex,

                    onLongPress = {

                        // 长按时打开AI助教并传入步骤内容

                        aiTutorViewModel.setInitialQuestion("请帮我详细解释这个步骤：\n\n${step.stepText}")

                        showAITutorDialog = true

                    }

                )

            }



            // --- 新增：优雅的分割线 ---

            item {

                Column(

                    modifier = Modifier

                        .padding(horizontal = 24.dp, vertical = 8.dp)

                        .fillMaxWidth()

                ) {

                    HorizontalDivider(

                        thickness = 1.dp,

                        color = TechBlue.copy(alpha = 0.1f) // 使用淡蓝色，保持视觉统一

                    )

                }

            }



            // --- 底部：视频播放器 ---

            item {

                Column(modifier = Modifier.padding(bottom = 32.dp)) {

                    Row(

                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),

                        verticalAlignment = Alignment.CenterVertically

                    ) {

                        // 给视频标题加一个小图标，看起来更专业

                        Icon(

                            Icons.Rounded.PlayCircle,

                            contentDescription = null,

                            tint = TechBlue,

                            modifier = Modifier.size(20.dp)

                        )

                        Spacer(Modifier.width(8.dp))

                        Text(

                            text = "视频讲解",

                            style = MaterialTheme.typography.titleLarge,

                            color = TextDark

                        )

                    }



                    VideoPlayerCardWithState(

                        videoState = videoState,

                        fallbackUrl = solution.solutionVideoUrl,

                        modifier = Modifier

                            .padding(horizontal = 16.dp)

                            .fillMaxWidth()

                            .height(210.dp)

                            .shadow(12.dp, RoundedCornerShape(24.dp))

                            .clip(RoundedCornerShape(24.dp))

                            .background(Color.Black)

                    )

                }

            }

        }



        if (showAITutorDialog) {

            com.futurecoders.intellidrawsolver.ui.screens.aitutor.AITutorBottomSheet(

                onDismiss = { showAITutorDialog = false },

                viewModel = aiTutorViewModel,

                )

        }



        // 统一底部操作栏：问助教 + 3D交互

        Surface(

            modifier = Modifier

                .align(Alignment.BottomCenter)

                .fillMaxWidth()

                .navigationBarsPadding() // 确保适配安卓底栏高度

                .height(72.dp),

            tonalElevation = 8.dp,

            shadowElevation = 16.dp,

            color = Color.White,

            ) {

            Row(

                modifier = Modifier

                    .fillMaxSize()

                    .padding(horizontal = 16.dp, vertical = 12.dp),

                horizontalArrangement = Arrangement.spacedBy(12.dp)

            ) {

                // 按钮 A：问助教

                Button(

                    onClick = { showAITutorDialog = true }, // 触发原有的助教弹窗逻辑

                    modifier = Modifier.weight(1f).fillMaxHeight(),

                    colors = ButtonDefaults.buttonColors(

                        containerColor = Color(0xFFF1F5F9), // 浅灰色，作为次要功能

                        contentColor = TechBlue

                    ),

                    shape = RoundedCornerShape(12.dp),

                    contentPadding = PaddingValues(0.dp)

                ) {

                    Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))

                    Spacer(Modifier.width(8.dp))

                    Text("问助教", fontSize = 15.sp, fontWeight = FontWeight.Bold)

                }



                // 按钮 B：3D 交互

                // 只要 interactiveStatus 是 ready 且 JSON 存在即解锁，不被 videoStatus 绑架

                val canOpen3D = !solution.interactiveJson.isNullOrBlank() || !solution.interactiveTaskId.isNullOrBlank()



                Button(

                    onClick = {

                        if (!canOpen3D) {

                            Toast.makeText(context, "3D渲染中，请稍后...", Toast.LENGTH_SHORT).show()

                            return@Button

                        }

                        val intent = Intent(context, com.futurecoders.intellidrawsolver.InteractiveActivity::class.java)

                        intent.putExtra("interactiveJson", solution.interactiveJson)
                        intent.putExtra("interactiveTaskId", solution.interactiveTaskId)

                        context.startActivity(intent)

                    },

                    modifier = Modifier.weight(1f).fillMaxHeight(),

                    colors = ButtonDefaults.buttonColors(

                        containerColor = if (canOpen3D) TechBlue else Color.LightGray

                    )

                ) {

                    Icon(Icons.Filled.OpenInFull, contentDescription = null, modifier = Modifier.size(18.dp))

                    Spacer(Modifier.width(8.dp))

                    Text("3D交互", fontSize = 15.sp, fontWeight = FontWeight.Bold)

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

fun TimelineStepItem(step: SolutionStep, isLast: Boolean, onLongPress: () -> Unit) {

    val formattedStep = remember(step.stepText) { formatStepContent(step.stepText) }

    val context = LocalContext.current



    Row(

        modifier = Modifier

            .fillMaxWidth()

            .padding(horizontal = 24.dp)

            .combinedClickable(

                onClick = { /* 普通点击不做任何事 */ },

                onLongClick = {

                    // 长按时复制到剪贴板

                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager

                    val clip = android.content.ClipData.newPlainText("解题步骤", step.stepText)

                    clipboard.setPrimaryClip(clip)



                    // 显示提示

                    Toast.makeText(context, "已复制步骤内容，正在打开AI助教", Toast.LENGTH_SHORT).show()



                    // 触发回调打开AI助教

                    onLongPress()

                }

            ),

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



                // 移除了视频跳转提示，改为长按复制并问AI助教

            }

        }

    }

}



@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPlayerCard(videoUrl: String, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.background(Color.DarkGray), contentAlignment = Alignment.Center) {
            Text("视频播放器预览", color = Color.White)
        }
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 监控 URL 变化
    LaunchedEffect(videoUrl) {
        android.util.Log.d("DEBUG_PLAYER", "播放器组件加载 URL: $videoUrl")
    }

    // 只有当 URL 真正改变时才重建播放器
    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context)
            .setSeekBackIncrementMs(5000)
            .setSeekForwardIncrementMs(5000)
            .build().apply {
                val mediaItem = MediaItem.fromUri(videoUrl)
                setMediaItem(mediaItem)
                prepare()
                playWhenReady = true
                repeatMode = ExoPlayer.REPEAT_MODE_ONE
                
                // --- 新增：错误监听器 ---
                addListener(object : androidx.media3.common.Player.Listener {
                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        // 这行代码会让你在 Android Studio 的 Logcat 里看到具体的报错原因（如 404, Connection Timeout）
                        android.util.Log.e("ExoPlayer_Error", "播放失败! URL: $videoUrl", error)
                        // 在手机屏幕上弹窗，方便小白直接看原因
                        android.widget.Toast.makeText(context, "播放失败: ${error.errorCodeName}", android.widget.Toast.LENGTH_LONG).show()
                    }
                })
                // --- 结束 ---
            }
    }

    DisposableEffect(videoUrl) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> exoPlayer.play()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            android.util.Log.w("DEBUG_PLAYER", "释放播放器实例: $videoUrl")
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                player = exoPlayer
                useController = true
                setBackgroundColor(android.graphics.Color.BLACK)
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                // 确保视频充满容器
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        },
        update = { view ->
            if (view.player != exoPlayer) {
                view.player = exoPlayer
            }
        },
        modifier = modifier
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



@Composable

fun LoadingView(message: String) {

    var elapsedSeconds by remember { mutableIntStateOf(0) }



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



            // 【关键】：直接展示后端传来的节点进度！

            Text(

                text = message,

                style = MaterialTheme.typography.bodyLarge,

                color = TechCyan,

                )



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
