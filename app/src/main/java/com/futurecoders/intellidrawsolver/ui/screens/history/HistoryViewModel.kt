package com.futurecoders.intellidrawsolver.ui.screens.history

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.futurecoders.intellidrawsolver.data.model.HistoryResponse
import com.futurecoders.intellidrawsolver.data.remote.RetrofitInstance
import kotlinx.coroutines.launch

class HistoryViewModel : ViewModel() {
    var historyList by mutableStateOf<List<HistoryResponse>>(emptyList())
        private set
    
    var isLoading by mutableStateOf(false)
        private set
        
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun fetchHistory() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            try {
                historyList = RetrofitInstance.api.getUserHistory()
            } catch (e: Exception) {
                errorMessage = e.message ?: "获取历史记录失败"
            } finally {
                isLoading = false
            }
        }
    }
}