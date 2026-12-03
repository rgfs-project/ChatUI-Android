package com.rgfs.chatui.util

import android.database.sqlite.SQLiteFullException
import android.util.Log
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * Keeps one failed step from taking the app down. Every coroutine a screen or the app starts
 * runs with one of these handlers: the error is logged and, where someone is looking, shown as a
 * sentence instead of a crash.
 */
object Failures {
    private const val TAG = "ChatUI"

    /** A handler that logs [t] and passes a readable message to [show]. */
    fun handler(show: (String) -> Unit = {}): CoroutineExceptionHandler = CoroutineExceptionHandler { _, t ->
        Log.e(TAG, "Unhandled error", t)
        runCatching { show(message(t)) }
    }

    /** Logs [t] and carries on. */
    val logOnly: CoroutineExceptionHandler = handler()

    /** What to tell the user about [t]. */
    fun message(t: Throwable): String = when (t) {
        is SQLiteFullException -> "The phone's storage is full. Free some space and try again."
        is OutOfMemoryError -> "The phone ran out of memory. Close other apps or use a smaller model."
        is FileNotFoundException -> "A file the app needs is missing: ${t.message ?: "unknown file"}"
        is IOException -> if (t.message?.contains("ENOSPC") == true || t.message?.contains("No space left") == true) {
            "The phone's storage is full. Free some space and try again."
        } else {
            "Couldn't read or write a file: ${t.message ?: t.javaClass.simpleName}"
        }
        else -> "Something went wrong: ${t.message ?: t.javaClass.simpleName}"
    }
}
