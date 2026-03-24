package com.futurecoders.intellidrawsolver.ui.screens.aitutor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import com.futurecoders.intellidrawsolver.ui.components.InlineLatexText

/**
 * AI助教底部弹窗 - 支持流式响应
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AITutorBottomSheet(
    onDismiss: () -> Unit,
    viewModel: AITutorViewModel
) {
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true // 建议设为 true，确保交互的一致性
    )
    val focusRequester = remember { FocusRequester() }

    // 弹窗弹出时请求焦点
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        // 关键 2: 使用 Scaffold 锁定底部布局
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            // 保持头部随页面滚动/拖动
            topBar = { AITutorHeader(onClose = onDismiss) },
            // 关键 3: bottomBar 里的东西不会随 Column 滚动，且配合 imePadding
            bottomBar = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding() // 适配底部系统栏
                        .imePadding()           // 核心：键盘弹出时自动垫高
                ) {
                    AITutorInputField(viewModel = viewModel, focusRequester = focusRequester)
                }
            }
        ) { innerPadding ->
            // 聊天内容区域
            AITutorChatContent(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding), // 自动避开 topBar 和 bottomBar
                viewModel = viewModel
            )
        }
    }
}

@Composable
fun AITutorHeader(onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                "AI 助教",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                "解答解析中的每一步困惑",
                style = MaterialTheme.typography.labelSmall,
                color = Color.Gray
            )
        }
        IconButton(
            onClick = onClose,
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color(0xFFF3F4F6))
        ) {
            Icon(Icons.Default.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
}

@Composable
private fun AITutorChatContent(modifier: Modifier, viewModel: AITutorViewModel) {
    val chatMessages by viewModel::chatMessages
    val uiState by viewModel::uiState
    val listState = rememberLazyListState()

    LaunchedEffect(chatMessages.size) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.size - 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(chatMessages) { message ->
            ChatMessageBubble(message = message)
        }
        if (uiState is AITutorUiState.Loading) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    TutorAvatar()
                    Spacer(modifier = Modifier.width(12.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF6366F1)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatMessageBubble(message: ChatMessage) {
    val isUser = message.isUser
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        if (!isUser) { TutorAvatar(); Spacer(modifier = Modifier.width(8.dp)) }
        Surface(
            color = if (isUser) Color(0xFF6366F1) else Color(0xFFF3F4F6),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            modifier = Modifier.widthIn(max = 280.dp)
        ) {
            Box(modifier = Modifier.padding(12.dp)) {
                if (isUser) {
                    Text(text = message.text, color = Color.White, fontSize = 14.sp)
                } else {
                    InlineLatexText(text = message.text, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun TutorAvatar() {
    Surface(
        modifier = Modifier.size(34.dp),
        shape = CircleShape,
        color = Color(0xFF6366F1).copy(alpha = 0.1f),
        border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.2f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                "AI",
                style = TextStyle( // 现在这里导入正确了
                    color = Color(0xFF6366F1),
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AITutorInputField(
    viewModel: AITutorViewModel,
    focusRequester: FocusRequester
) {
    var userInput by remember { mutableStateOf("") }
    val uiState by viewModel::uiState

    Surface(
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = userInput,
                onValueChange = { userInput = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester), // 添加焦点请求器
                placeholder = { Text("追问解析中的步骤...", fontSize = 14.sp) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFFF9FAFB),
                    unfocusedContainerColor = Color(0xFFF9FAFB),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                maxLines = 3,
                shape = RoundedCornerShape(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            IconButton(
                onClick = {
                    if (userInput.isNotBlank() && uiState !is AITutorUiState.Loading) {
                        viewModel.sendMessageStream(userInput)  // 改为流式模式
                        userInput = ""
                    }
                },
                modifier = Modifier
                    .size(42.dp)
                    .background(
                        if (userInput.isNotBlank()) Color(0xFF6366F1) else Color(0xFFE5E7EB),
                        CircleShape
                    )
            ) {
                Icon(
                    Icons.Default.Send,
                    contentDescription = "发送",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
