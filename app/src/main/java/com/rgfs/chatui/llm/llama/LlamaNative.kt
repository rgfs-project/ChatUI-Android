package com.rgfs.chatui.llm.llama

/** llama.cpp through JNI (src/main/cpp/llama_jni.cpp). Text is UTF-8 bytes both ways. */
internal object LlamaNative {
    /** Called with each piece of the reply; return false to stop. */
    fun interface PieceCallback {
        fun onPiece(bytes: ByteArray): Boolean
    }

    @Volatile private var loaded: Boolean? = null

    /** Loads the library and llama.cpp's CPU backends once; false where it wasn't built (x86_64). */
    @Synchronized
    fun ensureLoaded(nativeLibraryDir: String): Boolean {
        loaded?.let { return it }
        val ok = try {
            System.loadLibrary("chatui_llama")
            init(nativeLibraryDir)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
        loaded = ok
        return ok
    }

    external fun init(nativeLibraryDir: String)
    external fun load(path: ByteArray, contextTokens: Int, threads: Int): Long

    /** llama.cpp's last error message since the last load, or null. */
    external fun lastError(): String?
    external fun free(handle: Long)
    external fun contextSize(handle: Long): Int
    external fun used(handle: Long): Int
    external fun clear(handle: Long)
    external fun countTokens(handle: Long, text: ByteArray): Int
    external fun applyTemplate(handle: Long, roles: Array<String>, contents: Array<ByteArray>, addAssistant: Boolean): ByteArray?

    /** Returns {prompt tokens, reply tokens, prefill µs, decode µs, status}. */
    external fun generate(
        handle: Long, prompt: ByteArray, temperature: Float, topK: Int, topP: Float, minP: Float,
        presencePenalty: Float, maxTokens: Int, callback: PieceCallback,
    ): LongArray

    const val STATUS_OK = 0L
    const val STATUS_CONTEXT_FULL = 1L
    const val STATUS_STOPPED = 2L
}
