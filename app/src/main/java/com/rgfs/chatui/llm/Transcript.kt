package com.rgfs.chatui.llm

/** Tidies what a model wrote when asked to transcribe speech, leaving only the words spoken. */
object Transcript {
    private val label = Regex("""^\s*(transcript(ion)?|text)\s*:\s*""", RegexOption.IGNORE_CASE)
    private val silence = Regex("""^\W*(no speech|silence|inaudible|\[?blank( audio)?]?)\W*$""", RegexOption.IGNORE_CASE)

    fun clean(raw: String): String {
        var text = raw.trim().replace(label, "").trim()
        // A model may wrap the words in quotes; the words are what was said.
        if (text.length >= 2 && text.first() in "\"“'" && text.last() in "\"”'") text = text.substring(1, text.length - 1).trim()
        return if (silence.matches(text)) "" else text
    }
}
