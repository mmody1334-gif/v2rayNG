package com.v2ray.ang.ui.tgproxy

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.TgProxyEntry
import com.v2ray.ang.handler.TgProxyManager
import com.v2ray.ang.ui.base.BaseViewModel
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** One proxy row; [id] ("server:port") is the stable identity. */
data class TgProxyItemUi(
    val id: String,
    val entry: TgProxyEntry,
    /** Median connect time measured from this phone; null when not measured yet or failed. */
    val phoneMs: Int?,
    /** Phone rounds answered; null while not measured yet. */
    val phoneOk: Int?,
)

data class TgProxyUiState(
    val loaded: Boolean = false,
    val loadFailed: Boolean = false,
    val testing: Boolean = false,
    val items: List<TgProxyItemUi> = emptyList(),
)

class TgProxyViewModel(application: Application) : BaseViewModel(application) {

    private val _state = MutableStateFlow(TgProxyUiState())
    val state: StateFlow<TgProxyUiState> = _state.asStateFlow()

    private var entries: Map<String, TgProxyEntry> = emptyMap()
    private var order: List<String> = emptyList()
    private val phone = mutableMapOf<String, TgProxyManager.PhoneResult>()
    private var pingJob: Job? = null

    fun load() {
        launchLoading {
            val data = withContext(Dispatchers.IO) {
                try {
                    TgProxyManager.fetchData()
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "TgProxy: load failed", e)
                    null
                }
            }
            val list = data?.proxies?.filter { TgProxyManager.isValid(it) }
            if (list == null) {
                _state.update { it.copy(loadFailed = true) }
                return@launchLoading
            }
            entries = list.associateBy { TgProxyManager.idOf(it) }
            order = list.map { TgProxyManager.idOf(it) }.distinct()
            phone.clear()
            publish(loaded = true)
            pingAll()
        }
    }

    /** Measures every proxy from this phone; a newer run cancels the previous one. */
    fun pingAll() {
        pingJob?.cancel()
        phone.clear()
        publish()
        _state.update { it.copy(testing = true) }
        pingJob = viewModelScope.launch {
            val gate = Semaphore(PARALLEL)
            coroutineScope {
                order.map { id ->
                    async(Dispatchers.IO) {
                        val e = entries[id] ?: return@async
                        gate.withPermit {
                            val samples = List(TgProxyManager.PHONE_ROUNDS) {
                                TgProxyManager.connectMs(e.server, e.port)
                            }
                            val result = TgProxyManager.PhoneResult(
                                TgProxyManager.median(samples), samples.count { it != null }
                            )
                            withContext(Dispatchers.Main) {
                                phone[id] = result
                                publish()
                            }
                        }
                    }
                }.awaitAll()
            }
            _state.update { it.copy(testing = false) }
        }
    }

    /** Best proxy by phone measurement, falling back to the collector's top pick. */
    fun fastest(): TgProxyEntry? = _state.value.items.firstOrNull { it.phoneMs != null }?.entry
        ?: _state.value.items.firstOrNull()?.entry

    private fun publish(loaded: Boolean? = null) {
        val snapshot = phone.toMap()
        val ranked = TgProxyManager.rank(order, snapshot)
        val items = ranked.mapNotNull { id ->
            val e = entries[id] ?: return@mapNotNull null
            TgProxyItemUi(id, e, snapshot[id]?.ms, snapshot[id]?.ok)
        }
        _state.update {
            it.copy(
                loaded = loaded ?: it.loaded,
                loadFailed = false,
                items = items,
            )
        }
    }

    private companion object {
        const val PARALLEL = 12
    }
}
