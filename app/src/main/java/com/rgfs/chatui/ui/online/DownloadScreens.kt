package com.rgfs.chatui.ui.online

import com.rgfs.chatui.util.Failures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rgfs.chatui.R
import com.rgfs.chatui.data.Settings
import com.rgfs.chatui.data.ZimEntity
import com.rgfs.chatui.llm.LocalModel
import com.rgfs.chatui.online.Download
import com.rgfs.chatui.online.Downloads
import com.rgfs.chatui.online.KiwixCatalog
import com.rgfs.chatui.online.ModelCatalog
import com.rgfs.chatui.online.ModelOffer
import com.rgfs.chatui.online.ZimOffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Model and library downloads (online add-ons). */
class DownloadsViewModel(
    private val downloads: Downloads,
    private val catalog: KiwixCatalog,
    models: StateFlow<List<LocalModel>>,
    libraries: StateFlow<List<ZimEntity>>,
    settings: Flow<Settings>,
    /** Where models download to, or null without shared storage. */
    private val modelDir: () -> File?,
    /** Where libraries download to. */
    private val libraryDir: () -> File?,
) : ViewModel() {
    val active: StateFlow<List<Download>> = downloads.active
    val models = models
    val libraries = libraries
    private val settings = settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val failed = Failures.handler { _message.value = it }

    private val _offers = MutableStateFlow<List<ZimOffer>?>(null)
    val zimOffers: StateFlow<List<ZimOffer>?> = _offers.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    fun downloadModel(offer: ModelOffer) = start(offer.url, modelDir(), offer.fileName, offer.name, offer.sizeBytes)
    fun downloadZim(offer: ZimOffer) = start(offer.url, libraryDir(), offer.fileName, offer.title, offer.sizeBytes)
    fun cancel(download: Download) = downloads.cancel(download.id)
    fun dismiss(download: Download) = downloads.dismiss(download.id)
    fun dismissMessage() { _message.value = null }

    private fun start(url: String, dir: File?, name: String, title: String, size: Long) {
        if (dir == null) {
            _message.value = "Shared storage isn't available right now."
            return
        }
        if (size > 0 && dir.usableSpace < size + SPACE_MARGIN) {
            _message.value = "Not enough free storage: this needs ${gigabytes(size)}."
            return
        }
        // The phone's download manager can be turned off or refuse the request.
        runCatching { downloads.start(url, File(dir, name), title, wifiOnly = settings.value.wifiOnly) }
            .onFailure { _message.value = "Couldn't start the download: ${it.message ?: it.javaClass.simpleName}" }
    }

    fun search(query: String) {
        viewModelScope.launch(failed) {
            _searching.value = true
            try {
                _offers.value = catalog.search(query, language = Locale.getDefault().isO3Language.takeIf { it.isNotEmpty() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "Couldn't load the catalog: ${e.message}"
            } finally {
                _searching.value = false
            }
        }
    }

    companion object {
        private const val SPACE_MARGIN = 500L shl 20
    }
}

fun gigabytes(bytes: Long): String =
    if (bytes >= 1_000_000_000) String.format(Locale.getDefault(), "%.1f GB", bytes / 1e9) else String.format(Locale.getDefault(), "%d MB", bytes / 1_000_000)

@Composable
fun GetModelsScreen(viewModel: DownloadsViewModel, onBack: () -> Unit) {
    val active by viewModel.active.collectAsStateWithLifecycle()
    val models by viewModel.models.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    GetModelsContent(
        offers = ModelCatalog.offers,
        downloaded = models.filter { it.isFile }.map { File(it.path).name }.toSet(),
        active = active,
        message = message,
        onBack = onBack,
        onDownload = viewModel::downloadModel,
        onCancel = viewModel::cancel,
        onDismiss = viewModel::dismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun GetModelsContent(
    offers: List<ModelOffer>,
    downloaded: Set<String>,
    active: List<Download>,
    message: String?,
    onBack: () -> Unit,
    onDownload: (ModelOffer) -> Unit,
    onCancel: (Download) -> Unit,
    onDismiss: (Download) -> Unit,
) {
    DownloadScaffold(R.string.get_models, onBack) {
        message?.let { item(key = "message") { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(4.dp)) } }
        items(offers, key = { it.fileName }) { offer ->
            OfferCard(
                title = offer.name,
                details = "${offer.runtime} · ${gigabytes(offer.sizeBytes)}",
                body = offer.note,
                downloaded = offer.fileName in downloaded,
                download = active.firstOrNull { File(it.target).name == offer.fileName },
                onDownload = { onDownload(offer) },
                onCancel = onCancel,
                onDismiss = onDismiss,
            )
        }
    }
}

@Composable
fun CatalogScreen(viewModel: DownloadsViewModel, onBack: () -> Unit) {
    val active by viewModel.active.collectAsStateWithLifecycle()
    val libraries by viewModel.libraries.collectAsStateWithLifecycle()
    val offers by viewModel.zimOffers.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (offers == null) viewModel.search("") }
    CatalogContent(
        offers = offers,
        searching = searching,
        downloaded = libraries.map { it.fileName }.toSet(),
        active = active,
        message = message,
        onBack = onBack,
        onSearch = viewModel::search,
        onDownload = viewModel::downloadZim,
        onCancel = viewModel::cancel,
        onDismiss = viewModel::dismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CatalogContent(
    offers: List<ZimOffer>?,
    searching: Boolean,
    downloaded: Set<String>,
    active: List<Download>,
    message: String?,
    onBack: () -> Unit,
    onSearch: (String) -> Unit,
    onDownload: (ZimOffer) -> Unit,
    onCancel: (Download) -> Unit,
    onDismiss: (Download) -> Unit,
) {
    val query = rememberTextFieldState()
    DownloadScaffold(R.string.get_libraries, onBack) {
        item(key = "search") {
            OutlinedTextField(
                state = query,
                label = { Text(stringResource(R.string.search_catalog)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = { onSearch(query.text.toString()) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            )
        }
        message?.let { item(key = "message") { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(4.dp)) } }
        if (searching) {
            item(key = "loading") { LoadingIndicator(Modifier.fillMaxWidth().wrapContentWidth().padding(24.dp)) }
        } else if (offers != null && offers.isEmpty()) {
            item(key = "empty") { Text(stringResource(R.string.catalog_empty), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp)) }
        }
        if (!searching) {
            items(offers.orEmpty(), key = { it.url }) { offer ->
                OfferCard(
                    title = offer.title,
                    details = listOfNotNull(
                        gigabytes(offer.sizeBytes).takeIf { offer.sizeBytes > 0 },
                        if (offer.articleCount > 0) stringResource(R.string.articles_count, "%,d".format(offer.articleCount)) else null,
                        when (offer.flavour) {
                            "maxi", "full" -> stringResource(R.string.flavour_full)
                            "nopic" -> stringResource(R.string.flavour_nopic)
                            "mini" -> stringResource(R.string.flavour_mini)
                            else -> null
                        },
                    ).joinToString(" · "),
                    body = offer.summary,
                    downloaded = offer.fileName in downloaded,
                    download = active.firstOrNull { File(it.target).name == offer.fileName },
                    onDownload = { onDownload(offer) },
                    onCancel = onCancel,
                    onDismiss = onDismiss,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadScaffold(title: Int, onBack: () -> Unit, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back)) } },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** One downloadable file: what it is, then Download, its progress, or that it's already here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OfferCard(
    title: String,
    details: String,
    body: String,
    downloaded: Boolean,
    download: Download?,
    onDownload: () -> Unit,
    onCancel: (Download) -> Unit,
    onDismiss: (Download) -> Unit,
) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                when {
                    download != null && download.state != Download.State.Failed -> IconButton(onClick = { onCancel(download) }) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cancel_download))
                    }
                    downloaded -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.downloaded), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
                    }
                    else -> FilledTonalButton(onClick = { download?.let(onDismiss); onDownload() }) { Text(stringResource(R.string.download)) }
                }
            }
            if (body.isNotBlank()) {
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            if (download != null) {
                if (download.state == Download.State.Failed) {
                    Text(download.error ?: "The download failed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                } else {
                    val progress = download.progress
                    if (progress != null) {
                        LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    } else {
                        LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    }
                    Text(
                        download.error ?: if (download.totalBytes > 0) "${gigabytes(download.downloadedBytes)} of ${gigabytes(download.totalBytes)}" else gigabytes(download.downloadedBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
