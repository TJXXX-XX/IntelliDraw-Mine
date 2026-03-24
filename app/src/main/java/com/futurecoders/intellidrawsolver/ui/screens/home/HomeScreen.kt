package com.futurecoders.intellidrawsolver.ui.screens.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.futurecoders.intellidrawsolver.ui.theme.*

@Composable
fun HomeScreen(
    onNavigateToCamera: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToManualInput: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onImageSelected: (Uri) -> Unit
) {
    val context = LocalContext.current
    
    // Gallery Launcher - 选择后复制到本地存储
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { sourceUri ->
            try {
                // 复制图片到应用缓存目录
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                val cacheFile = java.io.File(context.cacheDir, "selected_image_${System.currentTimeMillis()}.jpg")
                inputStream?.use { input ->
                    cacheFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                // 使用本地文件 URI
                val localUri = Uri.fromFile(cacheFile)
                onImageSelected(localUri)
            } catch (e: Exception) {
                e.printStackTrace()
                android.widget.Toast.makeText(context, "无法读取图片: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Animation: Infinite pulsing for the scanner ring
    val infiniteTransition = rememberInfiniteTransition(label = "scanner_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    // Background Gradient
    val bgBrush = Brush.verticalGradient(
        colors = listOf(BgGradientStart, BgGradientEnd)
    )

    Scaffold(
        containerColor = Color.Transparent
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(padding)
        ) {
            // Settings Button
            IconButton(
                onClick = onNavigateToSettings,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp, end = 16.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = TextWhite
                )
            }

            // 1. Header Section
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 64.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "IntelliDraw",
                    style = MaterialTheme.typography.displaySmall,
                    color = TextWhite,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "AI 数学解题助手",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextGray,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            // 2. Central Scanner Hero
            Box(
                modifier = Modifier.align(Alignment.Center),
                contentAlignment = Alignment.Center
            ) {
                // Pulsing Rings
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .scale(pulseScale)
                        .border(2.dp, TechBlue.copy(alpha = pulseAlpha), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .scale(pulseScale * 0.9f)
                        .border(1.dp, TechPurple.copy(alpha = pulseAlpha), CircleShape)
                )

                // Main Camera Button
                Button(
                    onClick = onNavigateToCamera,
                    modifier = Modifier
                        .size(160.dp)
                        .padding(8.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TechBlue,
                        contentColor = TextWhite
                    ),
                    elevation = ButtonDefaults.buttonElevation(
                        defaultElevation = 12.dp,
                        pressedElevation = 6.dp
                    )
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "Camera",
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "拍照解题",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 3. Bottom Utility Bar
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 48.dp, start = 24.dp, end = 24.dp)
                    .fillMaxWidth()
                    .height(80.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(GlassBg)
                    .border(1.dp, GlassBorder, RoundedCornerShape(24.dp)),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                UtilityButton(
                    icon = Icons.Default.Image,
                    label = "相册",
                    onClick = { galleryLauncher.launch("image/*") }
                )
                UtilityButton(
                    icon = Icons.Default.Keyboard,
                    label = "手动输入",
                    onClick = onNavigateToManualInput
                )
                UtilityButton(
                    icon = Icons.Default.History,
                    label = "历史记录",
                    onClick = onNavigateToHistory
                )
            }
        }
    }
}

@Composable
fun UtilityButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = TextGray,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextGray,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreviewNew() {
    IntelliDrawSolverTheme {
        HomeScreen({}, {}, {}, {}, { _ -> })
    }
}
