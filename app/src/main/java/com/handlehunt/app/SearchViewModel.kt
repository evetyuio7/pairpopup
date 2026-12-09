package com.handlehunt.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchState(
    val handle: String = "",
    val total: Int = 0,
    val results: List<CheckResult> = emptyList(),
    val running: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null
)
class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val checker = ProfileChecker()
    private val mutableState = MutableStateFlow(SearchState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var generation = 0
    fun search(raw: String) {
        val handle = ProfileRules.normalize(raw)
        val error = ProfileRules.validate(handle)
        if (error != null) { mutableState.update { it.copy(error = error) }; return }
        job?.cancel()
        val token = ++generation
        mutableState.value = SearchState(handle = handle, running = true)
        job = viewModelScope.launch {
            try {
                val sites = withContext(Dispatchers.IO) { SiteCatalog.load(getApplication()) }
                if (token != generation) return@launch
                mutableState.update { it.copy(total = sites.size) }
                checker.search(sites, handle).collect { result ->
                    if (token == generation) mutableState.update { it.copy(results = it.results + result) }
                }
            } catch (e: CancellationException) { throw e }
              catch (_: Exception) {
                if (token == generation) mutableState.update { it.copy(error = "Could not load sites or complete search.") }
            } finally {
                if (token == generation) mutableState.update { it.copy(running = false) }
            }
        }
    }
    fun cancel() {
        generation++
        job?.cancel()
        job = null
        mutableState.update { it.copy(running = false, cancelled = true) }
    }
}
