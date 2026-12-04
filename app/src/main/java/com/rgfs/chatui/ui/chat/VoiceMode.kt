package com.rgfs.chatui.ui.chat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rgfs.chatui.R
import com.rgfs.chatui.markdown.Markdown
import kotlinx.coroutines.delay

/** Where a voice conversation is: hearing you, waiting for the reply, or reading it out. */
enum class VoicePhase { Listening, Thinking, Speaking, Paused }

/**
 * What to do next in a voice conversation, given what the chat shows. Kept apart from the
 * screen so the turn-taking can be tested without a microphone or a speaker.
 *
 * @param sentAfter the id of the chat's last message when the words were sent, or null.
 * @return the reply to read out once it's finished, or null while there's none yet.
 */
internal fun finishedReply(messages: List<Message>, sentAfter: Long?, isGenerating: Boolean): Message? {
    if (isGenerating) return null
    val last = messages.lastOrNull() ?: return null
    // A reply that was already there when the words were sent doesn't count.
    if (last.role != Role.Assistant || last.streaming || last.id == sentAfter) return null
    return last
}

/**
 * Hands-free chat: listen, send what was heard, read the reply aloud, then listen again. Uses the
 * phone's own speech recognition and text-to-speech, so it works offline where the phone can.
 * Tap the circle to interrupt a reply; mute pauses listening; the cross ends voice mode.
 */
@Composable
internal fun VoiceMode(
    messages: List<Message>,
    isGenerating: Boolean,
    canSend: Boolean,
    onSend: (String) -> Unit,
    onStop: () -> Unit,
    onClose: () -> Unit,
    transcriber: (suspend (ByteArray) -> String)? = null,
) {
    val speaker = LocalSpeaker.current
    var phase by remember { mutableStateOf(VoicePhase.Listening) }
    var muted by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sentAfter by remember { mutableStateOf<Long?>(null) }
    var heard by remember { mutableStateOf("") }

    val (voice, startListening) = rememberVoiceInput(
        onResult = { text ->
            if (canSend && text.isNotBlank()) {
                heard = text
                sentAfter = messages.lastOrNull()?.id ?: -1L
                phase = VoicePhase.Thinking
                onSend(text)
            }
        },
        onError = {
            error = it
            phase = VoicePhase.Paused
        },
        transcriber = transcriber,
        // Closing the speech app pauses voice mode rather than opening it again.
        onCancel = { phase = VoicePhase.Paused },
    )

    fun close() {
        voice.cancel()
        speaker?.stop()
        onClose()
    }

    DisposableEffect(Unit) { onDispose { speaker?.stop() } }

    // Listen whenever it's your turn; a pause with nothing said starts listening again.
    LaunchedEffect(phase, muted, voice.listening) {
        if (phase == VoicePhase.Listening && !muted && !voice.listening) {
            delay(400)
            error = null
            startListening()
        }
        if (muted && voice.listening) voice.cancel()
    }

    // Once the reply is written, read it out.
    val reply = finishedReply(messages, sentAfter, isGenerating)
    LaunchedEffect(phase, reply?.id, reply?.text) {
        if (phase != VoicePhase.Thinking || reply == null) return@LaunchedEffect
        val spoken = Markdown.toSpeech(reply.text)
        if (speaker == null || spoken.isBlank()) {
            phase = VoicePhase.Listening
        } else {
            speaker.toggle(reply.id, spoken)
            phase = VoicePhase.Speaking
        }
    }

    // When the reading ends, it's your turn again.
    LaunchedEffect(phase, speaker?.speakingId) {
        if (phase == VoicePhase.Speaking && speaker?.speakingId == null) phase = VoicePhase.Listening
    }

    val status = error ?: when {
        muted -> stringResource(R.string.voice_paused)
        phase == VoicePhase.Listening -> voice.partial.ifEmpty { stringResource(R.string.listening) }
        phase == VoicePhase.Thinking -> stringResource(R.string.voice_thinking)
        phase == VoicePhase.Speaking -> stringResource(R.string.voice_tap_to_interrupt)
        else -> stringResource(R.string.voice_paused)
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        VoiceModeContent(
            phase = if (muted && phase == VoicePhase.Listening) VoicePhase.Paused else phase,
            level = voice.level,
            status = status,
            isError = error != null,
            muted = muted,
            onOrb = {
                when (phase) {
                    VoicePhase.Speaking -> speaker?.stop()
                    VoicePhase.Thinking -> onStop()
                    VoicePhase.Paused -> phase = VoicePhase.Listening
                    VoicePhase.Listening -> voice.stop()
                }
            },
            onMute = { muted = !muted },
            onClose = ::close,
        )
    }
}

/** The voice mode screen itself: the orb, one line of status, and Mute and End at the bottom. */
@Composable
internal fun VoiceModeContent(
    phase: VoicePhase,
    level: Float,
    status: String,
    isError: Boolean,
    muted: Boolean,
    onOrb: () -> Unit,
    onMute: () -> Unit,
    onClose: () -> Unit,
) {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.weight(1f))
                Orb(
                    phase = phase,
                    level = level,
                    modifier = Modifier
                        .size(220.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = stringResource(R.string.voice_tap_to_interrupt),
                            onClick = onOrb,
                        ),
                )
                Spacer(Modifier.size(40.dp))
                Text(
                    status,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 480.dp).heightIn(min = 96.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(
                        onClick = onMute,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Icon(
                            painterResource(if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic),
                            stringResource(if (muted) R.string.unmute else R.string.mute),
                        )
                    }
                    FilledIconButton(
                        onClick = onClose,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.end_voice))
                    }
                }
            }
        }
}

/**
 * The circle at the centre: it swells with your voice while listening, breathes slowly while the
 * reply is written, and ripples while it's read out.
 */
@Composable
private fun Orb(phase: VoicePhase, level: Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val loudness by animateFloatAsState(if (phase == VoicePhase.Listening) level else 0f, spring(stiffness = 300f), label = "loudness")
    val transition = rememberInfiniteTransition(label = "orb")
    val breath by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1_600), RepeatMode.Reverse), label = "breath")
    val spin by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(4_000, easing = LinearEasing)), label = "spin")
    val scale = when (phase) {
        VoicePhase.Listening -> 0.78f + 0.22f * loudness
        VoicePhase.Thinking -> 0.7f + 0.06f * breath
        VoicePhase.Speaking -> 0.86f + 0.08f * breath
        VoicePhase.Paused -> 0.7f
    }
    val alpha = if (phase == VoicePhase.Paused) 0.4f else 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f * scale
            val angle = spin * 2f * Math.PI.toFloat()
            val shift = Offset(kotlin.math.cos(angle), kotlin.math.sin(angle)) * (radius * 0.35f)
            // A soft halo, then the orb: the accent blending into a lighter tint that slowly turns.
            drawCircle(colors.primary.copy(alpha = 0.12f * alpha), radius = radius * (1.12f + 0.1f * loudness))
            drawCircle(
                Brush.radialGradient(
                    listOf(lerp(colors.primary, Color.White, 0.55f).copy(alpha = alpha), colors.primary.copy(alpha = alpha)),
                    center = center + shift,
                    radius = radius * 1.4f,
                ),
                radius = radius,
            )
        }
    }
}
