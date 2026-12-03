package com.rgfs.chatui.llm

/** Model families with their own recommended sampling settings. */
enum class ModelFamily {
    Gemma, Qwen, Claude, Other;

    companion object {
        fun of(name: String): ModelFamily {
            val n = name.lowercase()
            return when {
                "gemma" in n -> Gemma
                "qwen" in n -> Qwen
                n.startsWith("claude") -> Claude
                else -> Other
            }
        }
    }
}

data class Sampling(
    val temperature: Double,
    val topP: Double,
    val topK: Int,
    /** Discourages repeating tokens already in the reply; null leaves it off. */
    val presencePenalty: Float? = null,
)

/**
 * The model makers' recommended settings (from the Unsloth docs, see PLAN.md). Null means the
 * defaults stored in the model file.
 */
fun samplingFor(family: ModelFamily, thinking: Boolean): Sampling? = when (family) {
    ModelFamily.Gemma -> Sampling(temperature = 1.0, topP = 0.95, topK = 64)
    ModelFamily.Qwen -> if (thinking) {
        Sampling(temperature = 1.0, topP = 0.95, topK = 20, presencePenalty = 1.5f)
    } else {
        Sampling(temperature = 0.7, topP = 0.8, topK = 20, presencePenalty = 1.5f)
    }
    // Claude's own defaults are best; it doesn't take sampling settings with reasoning on.
    ModelFamily.Claude, ModelFamily.Other -> null
}

/**
 * A readable name from a model file name: "gemma-4-E2B-it.litertlm" becomes "Gemma 4 E2B",
 * "Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm" becomes "Gemma3 1B". Build tags (instruction
 * tuning, quantization, prefill and KV-cache sizes) are dropped; other words are kept.
 */
fun displayName(fileName: String): String {
    var stem = fileName.substringBeforeLast('.')
    // GGUF files name their quantization ("UD-Q4_K_XL", "Q8_0", "IQ3_XXS", "BF16"); keep it, at the end.
    val quant = Regex("""(?i)(?:[-_.](UD))?[-_.]((?:I?Q\d(?:_[A-Z0-9]+)*)|BF16|F16|F32)$""").find(stem)
    var suffix = ""
    if (fileName.endsWith(".gguf", ignoreCase = true) && quant != null) {
        stem = stem.substring(0, quant.range.first)
        suffix = " " + listOfNotNull(quant.groupValues[1].takeIf { it.isNotEmpty() }, quant.groupValues[2]).joinToString("-").uppercase()
    }
    val dropped = setOf("it", "instruct", "litert", "lm", "litertlm", "int4", "int8", "q4", "q8", "chat", "qat", "multi", "prefill", "web")
    val tagPrefixes = listOf("seq", "ekv", "ctx")
    val words = stem.split('-', '_', ' ')
        .filter { w -> w.isNotBlank() && w.lowercase() !in dropped && tagPrefixes.none { w.lowercase().startsWith(it) } }
    return words.joinToString(" ") { w ->
        val lower = w.lowercase()
        when {
            lower.startsWith("gemma") -> "Gemma" + w.drop(5)
            lower.startsWith("qwen") -> "Qwen" + w.drop(4)
            // Sizes read in capitals ("4B", "E2B", "135M"); other names keep their own case ("SmolLM2").
            Regex("""(?i)[a-z]?\d+(\.\d+)?[bmk]""").matches(w) -> w.uppercase()
            else -> w.replaceFirstChar { it.uppercase() }
        }
    }.ifBlank { stem } + suffix
}
