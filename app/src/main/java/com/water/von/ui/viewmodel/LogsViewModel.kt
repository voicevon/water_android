package com.water.von.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.water.von.data.LogEntry
import com.water.von.data.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogItemUi(
    val entry: LogEntry,
    val photoFile: File?
)

/**
 * 历史日志查询页面 ViewModel
 * - 按日缓存原始日志列表，关键字检索采用 200ms 防抖 + 内存过滤，不再每次按键重读磁盘
 * - 在 IO 线程预先解析照片 File，避免 Composable 内同步调用 File.exists()
 */
class LogsViewModel(application: Application) : AndroidViewModel(application) {
    private val logManager = LogManager.getInstance(application)

    private val _selectedDate = MutableStateFlow("")
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _searchKeyword = MutableStateFlow("")
    val searchKeyword: StateFlow<String> = _searchKeyword.asStateFlow()

    private val _logsList = MutableStateFlow<List<LogItemUi>>(emptyList())
    val logsList: StateFlow<List<LogItemUi>> = _logsList.asStateFlow()

    @Volatile
    private var cachedDayItems: List<LogItemUi> = emptyList()
    private var filterJob: Job? = null

    init {
        val today = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
        setDateAndLoad(today)
    }

    fun setDateAndLoad(dateStr: String) {
        _selectedDate.value = dateStr
        loadLogsFromDisk()
    }

    fun setKeyword(keyword: String) {
        _searchKeyword.value = keyword
        filterJob?.cancel()
        filterJob = viewModelScope.launch(Dispatchers.Default) {
            delay(200L)
            applyFilter(cachedDayItems, keyword)
        }
    }

    fun loadLogsFromDisk() {
        viewModelScope.launch(Dispatchers.IO) {
            val date = _selectedDate.value
            val raw = logManager.readLogs(date)
            val resolved = raw.map { entry ->
                LogItemUi(
                    entry = entry,
                    photoFile = if (entry.imagePath.isNotEmpty()) logManager.getPhotoFile(entry.imagePath) else null
                )
            }
            cachedDayItems = resolved
            applyFilter(resolved, _searchKeyword.value)
        }
    }

    private fun applyFilter(items: List<LogItemUi>, keyword: String) {
        _logsList.value = if (keyword.isBlank()) {
            items
        } else {
            items.filter { it.entry.message.contains(keyword, ignoreCase = true) }
        }
    }
}
