package com.rgfs.chatui.online

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** A download in progress, or one that just ended. */
data class Download(
    val id: Long,
    /** Where the file goes when it's done. */
    val target: String,
    val title: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val state: State,
    val error: String? = null,
) {
    enum class State { Waiting, Running, Paused, Done, Failed }

    val progress: Float? get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else null
}

/**
 * Large downloads (models, ZIM files) through the system's DownloadManager, which resumes after
 * lost connections and shows a notification. Files download under a temporary name and are
 * renamed when complete, so nothing half-written is ever listed; [onFinished] then runs.
 */
class Downloads(private val context: Context, private val onFinished: (File) -> Unit) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.rgfs.chatui.util.Failures.logOnly)
    private var watcher: Job? = null

    private val _active = MutableStateFlow<List<Download>>(emptyList())
    val active: StateFlow<List<Download>> = _active.asStateFlow()

    init {
        if (prefs.all.isNotEmpty()) watch()
    }

    /** Starts downloading [url] into [target]; returns false if it's already downloading. */
    fun start(url: String, target: File, title: String, wifiOnly: Boolean): Boolean {
        if (_active.value.any { it.target == target.path && it.state != Download.State.Failed }) return false
        target.parentFile?.mkdirs()
        val partial = File(target.path + PARTIAL)
        partial.delete()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setDestinationUri(Uri.fromFile(partial))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(!wifiOnly)
            .setAllowedOverRoaming(false)
        val id = manager.enqueue(request)
        prefs.edit().putString(id.toString(), "${target.path}\t$title").apply()
        watch()
        return true
    }

    fun cancel(id: Long) {
        manager.remove(id)
        forget(id)
        refresh()
    }

    /** Clears a failed download from the list. */
    fun dismiss(id: Long) {
        forget(id)
        _active.value = _active.value.filterNot { it.id == id }
    }

    private fun forget(id: Long) {
        val target = prefs.getString(id.toString(), null)?.substringBefore('\t')
        target?.let { File(it + PARTIAL).delete() }
        prefs.edit().remove(id.toString()).apply()
    }

    private fun watch() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            while (isActive) {
                refresh()
                if (prefs.all.isEmpty()) break
                delay(POLL_MS)
            }
        }
    }

    private fun refresh() {
        val known = prefs.all.mapNotNull { (key, value) ->
            val id = key.toLongOrNull() ?: return@mapNotNull null
            val (target, title) = value.toString().split('\t', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
            Triple(id, target, title)
        }
        val failed = _active.value.filter { it.state == Download.State.Failed }
        val now = known.map { (id, target, title) ->
            val row = manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
                if (!c.moveToFirst()) {
                    null
                } else {
                    Row(
                        status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                        reason = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON)),
                        done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                        total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    )
                }
            }
            val download = Download(id, target, title, row?.done ?: 0, row?.total ?: -1, stateOf(row?.status), row?.let { errorOf(it) })
            when (download.state) {
                Download.State.Done -> finish(id, target)
                Download.State.Failed -> forget(id)
                else -> Unit
            }
            download
        }
        _active.value = (now + failed).filter { it.state != Download.State.Done }.distinctBy { it.id }
    }

    private fun finish(id: Long, target: String) {
        val partial = File(target + PARTIAL)
        val file = File(target)
        prefs.edit().remove(id.toString()).apply()
        if (partial.exists()) {
            file.delete()
            if (partial.renameTo(file)) onFinished(file)
        }
    }

    private class Row(val status: Int, val reason: Int, val done: Long, val total: Long)

    private fun stateOf(status: Int?) = when (status) {
        DownloadManager.STATUS_PENDING -> Download.State.Waiting
        DownloadManager.STATUS_RUNNING -> Download.State.Running
        DownloadManager.STATUS_PAUSED -> Download.State.Paused
        DownloadManager.STATUS_SUCCESSFUL -> Download.State.Done
        else -> Download.State.Failed
    }

    private fun errorOf(row: Row): String? = when {
        row.status == DownloadManager.STATUS_PAUSED -> when (row.reason) {
            DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "Waiting for Wi-Fi"
            DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for a connection"
            DownloadManager.PAUSED_WAITING_TO_RETRY -> "Retrying soon"
            else -> "Paused"
        }
        row.status == DownloadManager.STATUS_FAILED -> when (row.reason) {
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free storage"
            DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage isn't available"
            in 400..599 -> "The server answered ${row.reason}"
            else -> "The download failed"
        }
        else -> null
    }

    companion object {
        private const val PARTIAL = ".download"
        private const val POLL_MS = 1_000L
    }
}
