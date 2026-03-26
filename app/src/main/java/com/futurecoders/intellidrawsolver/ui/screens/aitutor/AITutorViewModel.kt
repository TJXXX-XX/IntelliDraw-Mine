package com.futurecoders.intellidrawsolver.ui.screens.aitutor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.model.AITutorRequest
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * AI助教ViewModel
 */
class AITutorViewModel : ViewModel() {
    
    var uiState by mutableStateOf<AITutorUiState>(AITutorUiState.Idle)
        private set
    
    // 当前会话ID
    private var currentConversationId: String? = null
    
    // 聊天消息列表
    var chatMessages by mutableStateOf<List<ChatMessage>>(emptyList())
        private set
    
    /**
     * 发送消息给AI助教（阻塞模式）
     */
    fun sendMessage(userMessage: String) {
        if (userMessage.isBlank()) return
        
        // 添加用户消息
        val userMsg = ChatMessage(
            text = userMessage,
            isUser = true,
            timestamp = System.currentTimeMillis()
        )
        chatMessages = chatMessages + userMsg
        
        // 更新状态为加载中
        uiState = AITutorUiState.Loading
        
        viewModelScope.launch {
            try {
                // 调用API
                val response = RetrofitInstance.aiTutorApi.chatWithAITutor(
                    AITutorRequest(
                        userMessage = userMessage,
                        conversationId = currentConversationId
                    )
                )
                
                // 更新会话ID
                currentConversationId = response.conversationId
                
                // 添加AI回复
                val aiMsg = ChatMessage(
                    text = response.aiResponse,
                    isUser = false,
                    timestamp = System.currentTimeMillis(),
                    question = response.question,
                    answer = response.answer
                )
                chatMessages = chatMessages + aiMsg
                
                uiState = AITutorUiState.Success
                
            } catch (e: Exception) {
                // 添加错误消息
                val errorMsg = ChatMessage(
                    text = "抱歉，AI助教暂时无法响应。错误: ${e.message}",
                    isUser = false,
                    timestamp = System.currentTimeMillis(),
                    isError = true
                )
                chatMessages = chatMessages + errorMsg
                
                uiState = AITutorUiState.Error(e.message ?: "未知错误")
            }
        }
    }

    /**
     * 发送消息给AI助教（流式模式）
     */
    fun sendMessageStream(userMessage: String) {
        if (userMessage.isBlank()) return
        
        // UI 预热逻辑保持不变
        val userMsg = ChatMessage(text = userMessage, isUser = true, timestamp = System.currentTimeMillis())
        val aiPlaceholder = ChatMessage(text = "...", isUser = false, timestamp = System.currentTimeMillis(), isStreaming = true)
        chatMessages = chatMessages + userMsg + aiPlaceholder
        uiState = AITutorUiState.Loading

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // 关键：确保调用发生在 IO 线程
                val response = RetrofitInstance.aiTutorApi.chatWithAITutorStream(
                    AITutorRequest(userMessage, currentConversationId)
                )

                var accumulatedResponse = ""
                
                // 使用 byteStream().bufferedReader()
                response.byteStream().use { inputStream ->
                    val reader = inputStream.bufferedReader()
                    var line: String?
                    
                    while (true) {
                        // 读取一行，捕获可能的 IO 异常
                        line = try { reader.readLine() } catch (e: Exception) { null }
                        if (line == null) break // 流结束
                        
                        println("收到流数据: $line")
                        
                        if (line.startsWith("data:")) {
                            val jsonStr = line.substring(5).trim()
                            if (jsonStr.isEmpty()) continue
                            
                            try {
                                val jsonObject = org.json.JSONObject(jsonStr)
                                val event = jsonObject.optString("event")
                                
                                if (event == "message") {
                                    val chunk = jsonObject.optString("answer")
                                    println("解析到消息块: $chunk")
                                    accumulatedResponse += chunk
                                    
                                    // 切回主线程更新 UI State
                                    withContext(Dispatchers.Main) {
                                        val currentList = chatMessages.toMutableList()
                                        if (currentList.isNotEmpty()) {
                                            currentList[currentList.size - 1] = currentList.last().copy(
                                                text = accumulatedResponse,
                                                isStreaming = true
                                            )
                                            chatMessages = currentList
                                        }
                                    }
                                } else if (event == "message_end") {
                                    // 标记流结束，并更新conversation_id
                                    val newConversationId = jsonObject.optString("conversation_id")
                                    if (newConversationId.isNotEmpty()) {
                                        currentConversationId = newConversationId
                                        println("更新会话ID: $newConversationId")
                                    }
                                    
                                    withContext(Dispatchers.Main) {
                                        val currentList = chatMessages.toMutableList()
                                        if (currentList.isNotEmpty()) {
                                            currentList[currentList.size - 1] = currentList.last().copy(isStreaming = false)
                                            chatMessages = currentList
                                        }
                                    }
                                    break
                                }
                            } catch (jsonError: Exception) {
                                println("JSON解析错误: ${jsonError.message}")
                                jsonError.printStackTrace()
                            }
                        } else {
                            // 如果后端发来的是纯文本（非SSE格式），也让它显示出来
                            println("收到非SSE格式数据，按纯文本处理: $line")
                            accumulatedResponse += line
                            withContext(Dispatchers.Main) {
                                val currentList = chatMessages.toMutableList()
                                if (currentList.isNotEmpty()) {
                                    currentList[currentList.size - 1] = currentList.last().copy(
                                        text = accumulatedResponse,
                                        isStreaming = true
                                    )
                                    chatMessages = currentList
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    uiState = AITutorUiState.Success
                }
                
            } catch (e: Exception) {
                // 这里会捕获到真正的原因，比如：SocketTimeoutException, ProtocolException
                println("Streaming Error Trace: ${e.stackTraceToString()}")
                withContext(Dispatchers.Main) {
                    uiState = AITutorUiState.Error(e.message ?: "连接失败")
                    
                    // 更新最后一条消息为错误提示
                    val currentList = chatMessages.toMutableList()
                    if (currentList.isNotEmpty()) {
                        currentList[currentList.size - 1] = currentList.last().copy(
                            text = "报错详情: ${e.javaClass.simpleName} - ${e.message}",
                            isError = true
                        )
                        chatMessages = currentList
                    }
                }
            }
        }
    }
    
    /**
     * 设置初始问题（用于从其他地方传入问题）
     */
    fun setInitialQuestion(question: String) {
        if (question.isNotBlank()) {
            sendMessageStream(question)
        }
    }
    
    /**
     * 清空聊天记录
     */
    fun clearChat() {
        chatMessages = emptyList()
        currentConversationId = null
        uiState = AITutorUiState.Idle
    }
    
    /**
     * 发送欢迎消息
     */
    fun sendWelcomeMessage() {
        if (chatMessages.isEmpty()) {
            sendMessage("你好")
        }
    }
}

/**
 * AI助教UI状态
 */
sealed interface AITutorUiState {
    object Idle : AITutorUiState
    object Loading : AITutorUiState
    object Success : AITutorUiState
    data class Error(val message: String) : AITutorUiState
}

/**
 * 聊天消息数据类
 */
data class ChatMessage(
    val text: String,
    val isUser: Boolean,
    val timestamp: Long,
    val question: String = "",
    val answer: String = "",
    val isError: Boolean = false,
    val isTest: Boolean = false,  // 是否为测试消息
    val isStreaming: Boolean = false  // 是否为流式传输中的消息
)
