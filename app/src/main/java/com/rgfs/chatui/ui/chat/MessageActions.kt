package com.rgfs.chatui.ui.chat

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import com.rgfs.chatui.ui.components.ActionMenu
import com.rgfs.chatui.ui.components.MenuAction
import com.rgfs.chatui.R
import com.rgfs.chatui.markdown.Markdown
import kotlinx.coroutines.launch

/**
 * Reads replies aloud with Android's own text-to-speech, which works offline with the phone's
 * installed voices. One reply at a time; the engine starts on first use.
 */
class Speaker(private val context: Context) {
    /** The message being read, or null. */
    var speakingId by mutableStateOf<Long?>(null)
        private set

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<Long, String>? = null

    fun toggle(id: Long, text: String) {
        if (speakingId == id) {
            stop()
            return
        }
        speakingId = id
        val engine = tts
        if (engine != null && ready) {
            speak(engine, id, text)
            return
        }
        pending = id to text
        if (engine == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                val next = pending
                pending = null
                val created = tts
                if (ready && next != null && created != null) speak(created, next.first, next.second) else speakingId = null
            }.also { it.setOnUtteranceProgressListener(listener) }
        }
    }

    fun stop() {
        tts?.stop()
        pending = null
        speakingId = null
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        ready = false
        speakingId = null
    }

    private fun speak(engine: TextToSpeech, id: Long, text: String) {
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString())
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finished(utteranceId)
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = finished(utteranceId)
        override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)

        private fun finished(utteranceId: String?) {
            if (speakingId?.toString() == utteranceId) speakingId = null
        }
    }
}

val LocalSpeaker = staticCompositionLocalOf<Speaker?> { null }

@Composable
fun rememberSpeaker(): Speaker {
    val context = LocalContext.current
    val speaker = remember { Speaker(context) }
    DisposableEffect(speaker) { onDispose { speaker.shutdown() } }
    return speaker
}

/** Copy, Read aloud, Share and, on the last reply, a ⋮ menu with Regenerate. */
@Composable
fun ReplyActions(message: Message, canRegenerate: Boolean, onRegenerate: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val speaker = LocalSpeaker.current
    val colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    val shareTitle = stringResource(R.string.share)

    // Pull the row left so the first icon lines up with the reply text.
    Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("reply", message.text))) }
            },
            colors = colors,
        ) {
            Icon(painterResource(R.drawable.ic_content_copy), stringResource(R.string.copy))
        }
        if (speaker != null) {
            val speaking = speaker.speakingId == message.id
            IconButton(onClick = { speaker.toggle(message.id, Markdown.toSpeech(message.text)) }, colors = colors) {
                Icon(
                    painterResource(if (speaking) R.drawable.ic_stop else R.drawable.ic_volume_up),
                    stringResource(if (speaking) R.string.stop_reading else R.string.read_aloud)
                )
            }
        }
        IconButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message.text)
                context.startActivity(Intent.createChooser(send, shareTitle))
            },
            colors = colors,
        ) {
            Icon(painterResource(R.drawable.ic_share), shareTitle)
        }
        if (canRegenerate) {
            Box {
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }, colors = colors) {
                    Icon(painterResource(R.drawable.ic_more_vert), stringResource(R.string.more_options))
                }
                ActionMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    groups = listOf(listOf(MenuAction(stringResource(R.string.regenerate), R.drawable.ic_refresh, onClick = onRegenerate))),
                )
            }
        }
        // Which model wrote this reply.
        message.model?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
