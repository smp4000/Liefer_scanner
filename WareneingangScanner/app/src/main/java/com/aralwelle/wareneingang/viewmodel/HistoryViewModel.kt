package com.aralwelle.wareneingang.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aralwelle.wareneingang.data.HistorySession
import com.aralwelle.wareneingang.data.RetrofitClient
import kotlinx.coroutines.launch

class HistoryViewModel : ViewModel() {

    private val _sessions = MutableLiveData<List<HistorySession>>()
    val sessions: LiveData<List<HistorySession>> = _sessions

    private val _loading = MutableLiveData(false)
    val loading: LiveData<Boolean> = _loading

    private val _error = MutableLiveData<String?>()
    val error: LiveData<String?> = _error

    fun loadHistory() {
        viewModelScope.launch {
            _loading.value = true
            try {
                val response = RetrofitClient.api.history()
                _sessions.value = response.sessions ?: emptyList()
            } catch (e: Exception) {
                _error.value = "Netzwerkfehler: ${e.message}"
            } finally {
                _loading.value = false
            }
        }
    }
}
