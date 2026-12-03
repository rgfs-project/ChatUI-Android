package com.rgfs.chatui.ui.settings

import com.rgfs.chatui.util.Failures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.R
import com.rgfs.chatui.benchmark.Benchmark
import com.rgfs.chatui.benchmark.BenchmarkResult
import com.rgfs.chatui.benchmark.BenchmarkStore
import com.rgfs.chatui.llm.EngineState
import com.rgfs.chatui.llm.LlmEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class BenchmarkViewModel(engine: LlmEngine, private val benchmark: Benchmark, private val store: BenchmarkStore) : ViewModel() {
    /** The loaded model's name, or null if none is ready. */
    val model: StateFlow<String?> = engine.state
        .map { (it as? EngineState.Ready)?.model?.name }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), (engine.state.value as? EngineState.Ready)?.model?.name)
    val results: StateFlow<List<BenchmarkResult>> = store.results

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val failed = Failures.handler { _error.value = it; _running.value = false }

    fun run() {
        if (_running.value) return
        _running.value = true
        _error.value = null
        viewModelScope.launch(failed) {
            try {
                store.add(benchmark.run())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.message ?: "The benchmark failed."
            } finally {
                _running.value = false
            }
        }
    }

    fun clear() = viewModelScope.launch(failed) { store.clear() }
}

@Composable
fun BenchmarkScreen(viewModel: BenchmarkViewModel, onBack: () -> Unit) {
    val model by viewModel.model.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val running by viewModel.running.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    BenchmarkContent(model, results, running, error, onBack, viewModel::run, { viewModel.clear() })
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BenchmarkContent(
    model: String?,
    results: List<BenchmarkResult>,
    running: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRun: () -> Unit,
    onClear: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(R.string.benchmark)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) } },
                actions = {
                    if (results.isNotEmpty() && !running) {
                        IconButton(onClick = onClear) { Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.benchmark_clear)) }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "run") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = MaterialTheme.shapes.extraLarge,
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            model ?: stringResource(R.string.benchmark_no_model),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(R.string.benchmark_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button(onClick = onRun, enabled = model != null && !running, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                                Icon(painterResource(R.drawable.ic_speed), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(stringResource(if (running) R.string.benchmark_running else R.string.benchmark_run))
                            }
                            if (running) ContainedLoadingIndicator(Modifier.size(40.dp))
                        }
                    }
                }
            }
            if (results.isNotEmpty()) {
                item(key = "header") {
                    Text(
                        stringResource(R.string.benchmark_results),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 12.dp),
                    )
                }
            }
            items(results, key = { it.at }) { ResultCard(it) }
        }
    }
}

@Composable
private fun ResultCard(result: BenchmarkResult) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(result.model, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(result.at))
            Text(
                "${result.runtime} · ${result.backend} · ${result.contextTokens} tokens · $date",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.benchmark_reading), stringResource(R.string.tokens_per_second, number(result.prefillTokensPerSecond)), Modifier.weight(1f))
                Stat(stringResource(R.string.benchmark_writing), stringResource(R.string.tokens_per_second, number(result.decodeTokensPerSecond)), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.benchmark_first_word), stringResource(R.string.seconds_short, String.format(Locale.getDefault(), "%.2f", result.timeToFirstTokenMs / 1000)), Modifier.weight(1f))
                val memory = when {
                    result.memoryMb <= 0 -> "–"
                    result.memoryMb >= 1024 -> stringResource(R.string.gigabytes_short, String.format(Locale.getDefault(), "%.1f", result.memoryMb / 1024.0))
                    else -> stringResource(R.string.megabytes_short, result.memoryMb.toString())
                }
                Stat(stringResource(R.string.benchmark_memory), memory, Modifier.weight(1f))
            }
        }
    }
}

/** A labelled figure: the label small, the number large. Read out as one item. */
@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.clearAndSetSemantics { contentDescription = "$label: $value" },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}

private fun number(value: Double): String =
    if (value >= 100) value.toInt().toString() else String.format(Locale.getDefault(), "%.1f", value)
