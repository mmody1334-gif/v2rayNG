package com.v2ray.ang.ui.tgproxy

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.TgProxyEntry
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.handler.TgProxyManager
import com.v2ray.ang.ui.base.BaseComponentActivity
import com.v2ray.ang.ui.compose.AppTopBar
import com.v2ray.ang.util.LogUtil

class TgProxyActivity : BaseComponentActivity() {

    private val viewModel: TgProxyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) viewModel.load()
    }

    @Composable
    override fun ScreenContent() {
        TgProxyScreen(
            viewModel = viewModel,
            onBackClick = { finish() },
            onOpen = { openInTelegram(it) }
        )
    }

    /** Hands the proxy to Telegram; falls back to the t.me web link when no app handles tg://. */
    private fun openInTelegram(p: TgProxyEntry) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, TgProxyManager.telegramLink(p).toUri()))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, TgProxyManager.webLink(p).toUri()))
            } catch (e: ActivityNotFoundException) {
                LogUtil.e(AppConfig.TAG, "TgProxy: no app to open ${TgProxyManager.idOf(p)}", e)
                toastError(R.string.tgproxy_no_telegram)
            }
        }
    }
}

@Composable
fun TgProxyScreen(viewModel: TgProxyViewModel, onBackClick: () -> Unit, onOpen: (TgProxyEntry) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.tgproxy_title),
                onBackClick = onBackClick,
                isLoading = isLoading || state.testing,
                actions = {
                    if (state.loaded) {
                        IconButton(onClick = { viewModel.pingAll() }, enabled = !state.testing) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh_24dp),
                                contentDescription = stringResource(R.string.tgproxy_retest)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when {
                state.loadFailed && !state.loaded -> item(key = "error") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(stringResource(R.string.tgproxy_load_failed))
                        TextButton(onClick = { viewModel.load() }) {
                            Text(stringResource(R.string.collector_retry))
                        }
                    }
                }

                state.loaded && state.items.isEmpty() -> item(key = "empty") {
                    Text(
                        stringResource(R.string.tgproxy_empty),
                        modifier = Modifier.padding(24.dp)
                    )
                }

                state.loaded -> {
                    item(key = "intro") {
                        Text(
                            text = stringResource(R.string.tgproxy_intro, state.items.size),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    item(key = "fastest") {
                        Button(
                            onClick = { viewModel.fastest()?.let(onOpen) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.tgproxy_connect_fastest))
                        }
                    }
                    items(state.items, key = { it.id }) { row ->
                        ProxyCard(row, onOpen = { onOpen(row.entry) })
                    }
                }
            }
        }
    }
}

@Composable
private fun ProxyCard(item: TgProxyItemUi, onOpen: () -> Unit) {
    val e = item.entry
    val pingText = when {
        item.phoneOk == null -> stringResource(R.string.tgproxy_testing)
        item.phoneMs == null -> stringResource(R.string.tgproxy_unreachable)
        else -> "${item.phoneMs}ms"
    }
    val stable = stringResource(R.string.tgproxy_stable, e.ok, e.rounds)
    val typeText = stringResource(
        when (e.type) {
            "faketls" -> R.string.tgproxy_type_faketls
            "secure" -> R.string.tgproxy_type_secure
            else -> R.string.tgproxy_type_classic
        }
    )
    val openLabel = stringResource(R.string.tgproxy_open, e.server)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "$openLabel, $pingText, $stable, $typeText"
                onClick(label = openLabel) { onOpen(); true }
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = e.flag.ifBlank { "✈️" }, fontSize = 26.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = e.server,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$typeText · $stable",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = pingText,
                fontWeight = FontWeight.Bold,
                color = when {
                    item.phoneMs == null -> MaterialTheme.colorScheme.onSurfaceVariant
                    item.phoneMs < 300 -> Color(0xFF2E9E6B)
                    item.phoneMs < 800 -> Color(0xFFC99A1E)
                    else -> Color(0xFFD9534F)
                }
            )
        }
    }
}
