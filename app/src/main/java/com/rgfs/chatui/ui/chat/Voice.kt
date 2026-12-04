package com.rgfs.chatui.ui.chat

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.rgfs.chatui.R
import com.rgfs.chatui.voice.Recorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Speech to text with Android's own recognizer, on the device where the phone has it (Android 12+
 * with an offline model), otherwise the phone's default recognizer asked to prefer offline. Phones
 * with no recognizer at all record the microphone and hand the audio to [transcriber], the loaded
 * model, when it can hear.
 */
class VoiceInput(private val context: Context) : RecognitionListener {
    var listening by mutableStateOf(false)
        private set

    /** How loud the voice is, 0 to 1. */
    var level by mutableFloatStateOf(0f)
        private set

    /** The words heard so far. */
    var partial by mutableStateOf("")
        private set

    var onResult: (String) -> Unit = {}
    var onError: (String) -> Unit = {}

    /**
     * Opens another app's voice input screen (FUTO Voice Input, the Google app, ...), for phones
     * with no speech service; false when no app offers one.
     */
    var openSpeechApp: (Intent) -> Boolean = { false }

    /** The speech app was closed without words. */
    var onCancel: () -> Unit = {}

    /** Turns recorded speech (WAV) into text, or null when the loaded model can't hear. */
    var transcriber: (suspend (ByteArray) -> String)? = null

    private var recognizer: SpeechRecognizer? = null
    private val scope = MainScope()
    private var recorder: Recorder? = null
    private var recording: Job? = null

    val available: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context) ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ||
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null ||
            transcriber != null

    fun start() {
        if (listening) return
        val r = recognizer ?: create() ?: run {
            val transcribe = transcriber
            when {
                // A speech app knows speech best; the model is the last resort.
                openSpeechApp(recognizeIntent()) -> {
                    partial = ""
                    listening = true
                }
                transcribe != null -> record(transcribe)
                else -> onError(context.getString(R.string.voice_unavailable))
            }
            return
        }
        recognizer = r
        partial = ""
        level = 0f
        listening = true
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true),
        )
    }

    private fun recognizeIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

    /** What the speech app heard, or null when it was closed without words. */
    internal fun speechAppResult(text: String?) {
        listening = false
        level = 0f
        if (text.isNullOrBlank()) onCancel() else onResult(text)
    }

    /** Records until the speaker pauses, then has the model write down what was said. */
    private fun record(transcribe: suspend (ByteArray) -> String) {
        val rec = Recorder()
        recorder = rec
        partial = ""
        level = 0f
        listening = true
        recording = scope.launch {
            try {
                val wav = rec.record(onLevel = { level = it })
                recorder = null
                if (wav == null) {
                    listening = false
                    return@launch
                }
                partial = context.getString(R.string.transcribing)
                val text = transcribe(wav)
                listening = false
                partial = ""
                if (text.isNotBlank()) onResult(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                listening = false
                partial = ""
                onError(e.message ?: context.getString(R.string.voice_failed))
            } finally {
                recorder = null
                level = 0f
            }
        }
    }

    /** Stops listening and keeps what was heard. */
    fun stop() {
        recognizer?.stopListening()
        recorder?.stop()
    }

    fun cancel() {
        recognizer?.cancel()
        recording?.cancel()
        recording = null
        recorder = null
        listening = false
        partial = ""
    }

    fun destroy() {
        recognizer?.destroy()
        recognizer = null
        scope.cancel()
        listening = false
    }

    private fun create(): SpeechRecognizer? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
        else -> null
    }?.also { it.setRecognitionListener(this) }

    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
    override fun onEndOfSpeech() {
        level = 0f
    }

    override fun onRmsChanged(rmsdB: Float) {
        level = levelOf(rmsdB)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { partial = it }
    }

    override fun onResults(results: Bundle?) {
        listening = false
        level = 0f
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty().ifEmpty { partial }
        partial = ""
        if (text.isNotBlank()) onResult(text)
    }

    override fun onError(error: Int) {
        listening = false
        level = 0f
        val heard = partial
        partial = ""
        when (error) {
            // Silence or nothing understood: just stop, keeping anything heard.
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT -> if (heard.isNotBlank()) onResult(heard)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> onError(context.getString(R.string.voice_permission))
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                onError(context.getString(R.string.voice_offline))
            else -> onError(context.getString(R.string.voice_failed))
        }
    }

    companion object {
        /** Recognizers report roughly -2 dB (silence) to 10 dB (loud speech). */
        fun levelOf(rmsdB: Float): Float = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
    }
}

/** A [VoiceInput] tied to the screen; asks for the microphone the first time. */
@Composable
internal fun rememberVoiceInput(
    onResult: (String) -> Unit,
    onError: (String) -> Unit,
    transcriber: (suspend (ByteArray) -> String)? = null,
    onCancel: () -> Unit = {},
): Pair<VoiceInput, () -> Unit> {
    val context = LocalContext.current
    val voice = remember { VoiceInput(context.applicationContext) }
    val result by rememberUpdatedState(onResult)
    val error by rememberUpdatedState(onError)
    voice.onResult = { result(it) }
    voice.onError = { error(it) }
    voice.transcriber = transcriber
    val cancel by rememberUpdatedState(onCancel)
    voice.onCancel = { cancel() }
    val speechApp = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val text = if (r.resultCode == android.app.Activity.RESULT_OK) r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        voice.speechAppResult(text)
    }
    voice.openSpeechApp = { intent ->
        intent.resolveActivity(context.packageManager) != null && runCatching { speechApp.launch(intent) }.isSuccess
    }
    DisposableEffect(voice) { onDispose { voice.destroy() } }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice.start() else error(context.getString(R.string.voice_permission))
    }
    val start = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.start()
        } else {
            permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    return voice to start
}

/**
 * What the composer shows while listening: a gradient that ripples across it, brighter and
 * wider as the voice gets louder, the words heard so far, and buttons to cancel or finish.
 */
@Composable
internal fun ListeningPanel(level: Float, partial: String, onCancel: () -> Unit, onDone: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val loudness by animateFloatAsState(level, spring(stiffness = 300f), label = "level")
    val transition = rememberInfiniteTransition(label = "ripple")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.primary)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                val w = size.width
                // Two soft bands of color drift across; their glow follows the voice.
                for (i in 0..1) {
                    val center = ((phase + i * 0.5f) % 1f) * w * 1.4f - w * 0.2f
                    val radius = w * (0.25f + 0.35f * loudness)
                    drawRect(
                        Brush.radialGradient(
                            listOf(palette[i + 1].copy(alpha = 0.18f + 0.42f * loudness), Color.Transparent),
                            center = Offset(center, size.height),
                            radius = radius,
                        ),
                    )
                }
                drawRect(Brush.horizontalGradient(palette.map { it.copy(alpha = 0.06f + 0.1f * loudness) }, startX = -w * phase, endX = w * (2 - phase)))
            }
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCancel) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cancel)) }
        Box(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                partial.ifEmpty { stringResource(R.string.listening) },
                style = MaterialTheme.typography.bodyLarge,
                color = if (partial.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        FilledIconButton(onClick = onDone) { Icon(painterResource(R.drawable.ic_check), stringResource(R.string.done)) }
    }
}
