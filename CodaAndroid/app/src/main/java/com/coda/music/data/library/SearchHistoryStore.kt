package com.coda.music.data.library

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** 最近搜索：最多 10 条，去重、最新的排最前。 */
class SearchHistoryStore(context: Context) {

    private val prefs = context.getSharedPreferences("coda_search_history", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<String>> = _items

    private fun load(): List<String> = runCatching {
        val array = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf { it.isNotBlank() } }
    }.getOrDefault(emptyList())

    fun record(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        val next = (listOf(trimmed) + _items.value.filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_ITEMS)
        _items.value = next
        save(next)
    }

    fun remove(keyword: String) {
        val next = _items.value.filterNot { it == keyword }
        _items.value = next
        save(next)
    }

    fun clear() {
        _items.value = emptyList()
        save(emptyList())
    }

    private fun save(items: List<String>) {
        prefs.edit().putString(KEY, JSONArray(items).toString()).apply()
    }

    companion object {
        private const val KEY = "history"
        private const val MAX_ITEMS = 10
    }
}
